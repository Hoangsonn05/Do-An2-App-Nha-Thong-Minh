package com.example.smarthomeai.cloud

import com.example.smarthomeai.data.HomeMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CloudDirectControlTest {

    private companion object {
        const val T0: Long = 1_795_305_600_000L
        const val UID_A: String = "test_user_uA"
        const val HOME_A: String = "home_A_0001"
        const val DEV_1: String = "dev_esp32_001"
    }

    private fun readyCloudState(
        uid: String = UID_A,
        homeId: String = HOME_A
    ): CloudUiState = CloudUiState(
        status = CloudStatus.READY,
        currentUid = uid,
        homes = listOf(CloudHome(id = homeId, name = "Nha Chinh", role = CloudRole.OWNER)),
        selectedHomeId = homeId
    )

    @Test
    fun rtdbPaths_validatesDirectStateCommandsAndAcks_andRejectsInvalidCmdId() {
        assertEquals(
            "homes/$HOME_A/deviceData/$DEV_1/state/device",
            RtdbPaths.deviceDirectStatePath(HOME_A, DEV_1)
        )
        assertEquals(
            "homes/$HOME_A/deviceData/$DEV_1/commands",
            RtdbPaths.deviceCommandsPath(HOME_A, DEV_1)
        )
        assertEquals(
            "homes/$HOME_A/deviceData/$DEV_1/commands/cmd_12345678",
            RtdbPaths.deviceCommandPath(HOME_A, DEV_1, "cmd_12345678")
        )
        assertEquals(
            "homes/$HOME_A/deviceData/$DEV_1/acks",
            RtdbPaths.deviceAcksPath(HOME_A, DEV_1)
        )
        assertEquals(
            "homes/$HOME_A/deviceData/$DEV_1/acks/cmd_12345678",
            RtdbPaths.deviceAckPath(HOME_A, DEV_1, "cmd_12345678")
        )

        val invalidCmdIds = listOf("", "short", "bad/slash", "bad.dot", "bad#hash", "cmd space 123")
        for (bad in invalidCmdIds) {
            try {
                RtdbPaths.deviceCommandPath(HOME_A, DEV_1, bad)
                fail("Expected IllegalArgumentException for cmdId='$bad'")
            } catch (_: IllegalArgumentException) {
                // expected
            }
            try {
                RtdbPaths.deviceAckPath(HOME_A, DEV_1, bad)
                fail("Expected IllegalArgumentException for ack cmdId='$bad'")
            } catch (_: IllegalArgumentException) {
                // expected
            }
        }
    }

    @Test
    fun buildCommandPayload_supportsAll7Types_andRejectsInvalidTtlParamsOrSecrets() {
        val ts = CloudMapper.SERVER_TIMESTAMP_PLACEHOLDER
        val booleanTypes = listOf(
            CloudCommandType.LIGHT_SET to "light.set",
            CloudCommandType.DOOR_SET to "door.set",
            CloudCommandType.ALARM_SET to "alarm.set",
            CloudCommandType.CLOTHES_SET to "clothes.set",
            CloudCommandType.WINDOW_SET to "window.set",
            CloudCommandType.FAN_SET to "fan.set"
        )
        for ((type, expectedWire) in booleanTypes) {
            val payload = CloudMapper.buildCommandPayload(
                type = type,
                params = mapOf("on" to true),
                createdByUid = UID_A,
                timestampValue = ts,
                ttlMs = 30_000L
            )
            assertEquals(expectedWire, payload["type"])
            assertEquals(mapOf("on" to true), payload["params"])
            assertEquals(UID_A, payload["createdBy"])
            assertEquals("pending", payload["status"])
            assertEquals(ts, payload["createdAt"])
            assertEquals(30_000L, payload["ttlMs"])
        }

        val modeAway = CloudMapper.buildCommandPayload(
            type = CloudCommandType.MODE_SET,
            params = mapOf("mode" to "AWAY"),
            createdByUid = UID_A,
            timestampValue = ts
        )
        assertEquals("mode.set", modeAway["type"])
        assertEquals(mapOf("mode" to "AWAY"), modeAway["params"])
        assertEquals(CloudMapper.DEFAULT_COMMAND_TTL_MS, modeAway["ttlMs"])

        // Invalid TTL bounds
        for (badTtl in listOf(0L, 999L, 300_001L)) {
            try {
                CloudMapper.buildCommandPayload(
                    type = CloudCommandType.LIGHT_SET,
                    params = mapOf("on" to true),
                    createdByUid = UID_A,
                    timestampValue = ts,
                    ttlMs = badTtl
                )
                fail("Expected failure for ttlMs=$badTtl")
            } catch (_: IllegalArgumentException) {
                // expected
            }
        }

        // Invalid params: empty, wrong type, missing required key, extra key, invalid mode, or deviceKey secret
        val invalidCases = listOf<Pair<CloudCommandType, Map<String, Any>>>(
            CloudCommandType.LIGHT_SET to emptyMap(),
            CloudCommandType.LIGHT_SET to mapOf("on" to "true"),
            CloudCommandType.LIGHT_SET to mapOf("mode" to "HOME"),
            CloudCommandType.LIGHT_SET to mapOf("on" to true, "value" to 1),
            CloudCommandType.MODE_SET to mapOf("mode" to "SLEEP"),
            CloudCommandType.MODE_SET to mapOf("on" to true),
            CloudCommandType.MODE_SET to mapOf("mode" to "deviceKey123"),
            CloudCommandType.DOOR_SET to mapOf("deviceKey" to "secret")
        )
        for ((type, badParams) in invalidCases) {
            try {
                CloudMapper.buildCommandPayload(
                    type = type,
                    params = badParams,
                    createdByUid = UID_A,
                    timestampValue = ts
                )
                fail("Expected failure for type=$type params=$badParams")
            } catch (_: IllegalArgumentException) {
                // expected
            }
        }
    }

    @Test
    fun parseAckValues_handlesAllValidResultsAndRejectsMalformedInputs() {
        for ((wire, expected) in listOf(
            "ok" to CloudAckResult.OK,
            "rejected" to CloudAckResult.REJECTED,
            "failed" to CloudAckResult.FAILED,
            "expired" to CloudAckResult.EXPIRED
        )) {
            val ack = RtdbDeviceRepository.parseAckValues(
                expectedCmdId = "cmd_12345678",
                rawCmdId = "cmd_12345678",
                rawResult = wire,
                rawReportedBy = "esp32_uid",
                rawReceivedAt = T0,
                rawDeviceTs = T0 - 250L
            )
            assertNotNull(ack)
            assertEquals("cmd_12345678", ack!!.cmdId)
            assertEquals(expected, ack.result)
            assertEquals("esp32_uid", ack.reportedBy)
            assertEquals(T0, ack.receivedAt)
            assertEquals(T0 - 250L, ack.deviceTs)
        }

        val noDeviceTs = RtdbDeviceRepository.parseAckValues(
            expectedCmdId = "cmd_12345678",
            rawCmdId = "cmd_12345678",
            rawResult = "ok",
            rawReportedBy = "esp32_uid",
            rawReceivedAt = T0,
            rawDeviceTs = null
        )
        assertNotNull(noDeviceTs)
        assertNull(noDeviceTs!!.deviceTs)

        // Mismatched cmdId, unknown result, missing reportedBy, non-positive receivedAt -> null
        assertNull(
            RtdbDeviceRepository.parseAckValues(
                expectedCmdId = "cmd_12345678",
                rawCmdId = "cmd_other_99",
                rawResult = "ok",
                rawReportedBy = "esp32_uid",
                rawReceivedAt = T0
            )
        )
        assertNull(
            RtdbDeviceRepository.parseAckValues(
                expectedCmdId = "cmd_12345678",
                rawCmdId = "cmd_12345678",
                rawResult = "pending",
                rawReportedBy = "esp32_uid",
                rawReceivedAt = T0
            )
        )
        assertNull(
            RtdbDeviceRepository.parseAckValues(
                expectedCmdId = "cmd_12345678",
                rawCmdId = "cmd_12345678",
                rawResult = "ok",
                rawReportedBy = "",
                rawReceivedAt = T0
            )
        )
        assertNull(
            RtdbDeviceRepository.parseAckValues(
                expectedCmdId = "cmd_12345678",
                rawCmdId = "cmd_12345678",
                rawResult = "ok",
                rawReportedBy = "esp32_uid",
                rawReceivedAt = 0L
            )
        )
    }

    @Test
    fun dataSourceResolver_enablesRemoteControlWhenDeviceStateFresh_andRespectsLanAndExpiry() {
        val freshDeviceSnapshot = CloudDeviceSnapshot(
            deviceId = DEV_1,
            gatewayState = GatewayStateSnapshot(online = false, receivedAt = T0 - 120_000L),
            deviceState = GatewayStateSnapshot(
                online = true,
                reportedBy = "esp32_uid",
                receivedAt = T0,
                deviceTs = T0 - 200L,
                light = true,
                mode = HomeMode.HOME
            )
        )

        // 1. LAN always wins with canRemoteControl = false
        val lanResolved = DataSourceResolver.resolve(
            esp32Online = true,
            localLastSeen = T0 + 10_000L,
            snapshot = freshDeviceSnapshot,
            nowMs = T0 + 5_000L
        )
        assertEquals(DataSource.LAN, lanResolved.source)
        assertFalse(lanResolved.canRemoteControl)

        // 2. Offline LAN + fresh deviceState <= 60s -> canRemoteControl=true even with slight local clock skew
        val remoteAtBoundary = DataSourceResolver.resolve(
            esp32Online = false,
            localLastSeen = T0 + 5_000L,
            snapshot = freshDeviceSnapshot,
            nowMs = T0 + DataSourceResolver.DEVICE_CONTROL_FRESH_MS
        )
        assertEquals(DataSource.CLOUD, remoteAtBoundary.source)
        assertTrue(remoteAtBoundary.canRemoteControl)
        assertEquals(true, remoteAtBoundary.deviceOnline)
        assertFalse(remoteAtBoundary.isStale)

        // 3. 1ms past 60s -> falls back to read-only CLOUD (canRemoteControl = false)
        val pastControlWindow = DataSourceResolver.resolve(
            esp32Online = false,
            localLastSeen = T0 - 10_000L,
            snapshot = freshDeviceSnapshot,
            nowMs = T0 + DataSourceResolver.DEVICE_CONTROL_FRESH_MS + 1L
        )
        assertEquals(DataSource.CLOUD, pastControlWindow.source)
        assertFalse(pastControlWindow.canRemoteControl)
        assertFalse(pastControlWindow.isStale)

        // 4. deviceState.online == false -> canRemoteControl = false and stale
        val offlineDeviceSnapshot = freshDeviceSnapshot.copy(
            deviceState = freshDeviceSnapshot.deviceState!!.copy(online = false, receivedAt = T0)
        )
        val offlineDeviceResolved = DataSourceResolver.resolve(
            esp32Online = false,
            localLastSeen = T0 - 10_000L,
            snapshot = offlineDeviceSnapshot,
            nowMs = T0 + 1_000L
        )
        assertEquals(DataSource.CLOUD, offlineDeviceResolved.source)
        assertFalse(offlineDeviceResolved.canRemoteControl)
        assertEquals(false, offlineDeviceResolved.deviceOnline)
        assertTrue(offlineDeviceResolved.isStale)

        // 5. Gateway-only fallback stays read-only
        val gatewayOnly = CloudDeviceSnapshot(
            deviceId = DEV_1,
            gatewayState = GatewayStateSnapshot(online = true, receivedAt = T0 + 10_000L)
        )
        val gatewayResolved = DataSourceResolver.resolve(
            esp32Online = false,
            localLastSeen = T0,
            snapshot = gatewayOnly,
            nowMs = T0 + 20_000L
        )
        assertEquals(DataSource.CLOUD, gatewayResolved.source)
        assertFalse(gatewayResolved.canRemoteControl)
        assertNull(gatewayResolved.deviceOnline)
    }

    @Test
    fun cloudFallbackObserver_receivesDeviceAndGatewayState_prefersNewerEffectiveState_andCancelsCleanly() = runTest {
        val repo = FakeCloudDeviceRepository(initialUid = UID_A)
        repo.seedDevice(
            HOME_A,
            CloudDevice(DEV_1, "ESP32", "esp32-smarthome", DeviceStatus.ACTIVE, 100L, UID_A)
        )
        repo.seedGatewayStateSnapshot(
            HOME_A,
            DEV_1,
            GatewayStateSnapshot(online = true, receivedAt = T0, light = false, temp = 25)
        )
        repo.seedDeviceStateSnapshot(
            HOME_A,
            DEV_1,
            GatewayStateSnapshot(online = true, receivedAt = T0 + 10_000L, light = true, temp = 28)
        )

        val cloudFlow = MutableStateFlow(readyCloudState())
        val esp32OnlineFlow = MutableStateFlow(false)
        val observer = CloudFallbackObserver(
            scope = backgroundScope,
            cloudStateFlow = cloudFlow,
            esp32OnlineFlow = esp32OnlineFlow,
            deviceRepository = repo,
            debounceMs = CloudFallbackObserver.FAST_FALLBACK_DEBOUNCE_MS
        )

        advanceTimeBy(CloudFallbackObserver.FAST_FALLBACK_DEBOUNCE_MS - 1L)
        runCurrent()
        assertEquals(0, repo.totalAllActiveListeners)

        advanceTimeBy(1L)
        runCurrent()
        assertEquals(4, repo.totalAllActiveListeners)
        assertEquals(1, repo.activeDeviceStateListeners.get())
        val snap = observer.cloudSnapshot.value
        assertNotNull(snap)
        assertEquals(true, snap!!.effectiveState?.light)
        assertEquals(28, snap.effectiveState?.temp)

        // Newer gatewayState overrides older deviceState in effectiveState
        repo.seedGatewayStateSnapshot(
            HOME_A,
            DEV_1,
            GatewayStateSnapshot(online = true, receivedAt = T0 + 20_000L, light = false, temp = 30)
        )
        runCurrent()
        assertEquals(false, observer.cloudSnapshot.value?.effectiveState?.light)
        assertEquals(30, observer.cloudSnapshot.value?.effectiveState?.temp)

        // LAN online cancels all 4 listeners immediately
        esp32OnlineFlow.value = true
        runCurrent()
        assertEquals(0, repo.totalAllActiveListeners)
        assertNull(observer.cloudSnapshot.value)

        // Go offline again then sign out -> cancels all listeners
        esp32OnlineFlow.value = false
        advanceTimeBy(CloudFallbackObserver.FAST_FALLBACK_DEBOUNCE_MS)
        runCurrent()
        assertEquals(4, repo.totalAllActiveListeners)

        cloudFlow.value = CloudUiState(status = CloudStatus.SIGNED_OUT)
        runCurrent()
        assertEquals(0, repo.totalAllActiveListeners)
        assertNull(observer.cloudSnapshot.value)
    }

    @Test
    fun cloudCommandCoordinator_handlesAllAckOutcomesTimeoutAndErrorsWithoutLeakingListeners() = runTest {
        val repo = FakeCloudDeviceRepository(initialUid = UID_A)
        var counter = 0
        val coordinator = CloudCommandCoordinator(
            deviceRepository = repo,
            idGenerator = { "cmd_test_${++counter}" },
            timeoutMs = 2_000L
        )

        // 1. OK, REJECTED, EXPIRED, FAILED
        val cases = listOf(
            CloudAckResult.OK to CloudCommandOutcome.Accepted::class,
            CloudAckResult.REJECTED to CloudCommandOutcome.Rejected::class,
            CloudAckResult.EXPIRED to CloudCommandOutcome.Expired::class,
            CloudAckResult.FAILED to CloudCommandOutcome.Failed::class
        )
        for ((ackResult, expectedClass) in cases) {
            repo.onCommandSent = { homeId, deviceId, cmdId, _ ->
                repo.seedCommandAck(
                    homeId,
                    deviceId,
                    cmdId,
                    CloudCommandAck(
                        cmdId = cmdId,
                        result = ackResult,
                        reportedBy = "esp32_uid",
                        receivedAt = T0
                    )
                )
            }
            val outcome = coordinator.execute(
                uid = UID_A,
                homeId = HOME_A,
                deviceId = DEV_1,
                type = CloudCommandType.LIGHT_SET,
                params = mapOf("on" to true)
            )
            assertTrue("Expected ${expectedClass.simpleName} but got $outcome", expectedClass.isInstance(outcome))
            assertEquals(0, repo.activeAckListeners.get())
        }

        // 2. Timeout (no ACK emitted within timeoutMs)
        repo.onCommandSent = null
        val deferredTimeout = async {
            coordinator.execute(
                uid = UID_A,
                homeId = HOME_A,
                deviceId = DEV_1,
                type = CloudCommandType.DOOR_SET,
                params = mapOf("on" to false)
            )
        }
        runCurrent()
        assertEquals(1, repo.activeAckListeners.get())
        advanceTimeBy(2_000L)
        runCurrent()
        val timeoutOutcome = deferredTimeout.await()
        assertTrue(timeoutOutcome is CloudCommandOutcome.Timeout)
        assertEquals(0, repo.activeAckListeners.get())

        // 3. PermissionDenied & Offline errors on sendCommand
        repo.failNext(CloudError.PermissionDenied, "Denied")
        val deniedOutcome = coordinator.execute(
            uid = UID_A,
            homeId = HOME_A,
            deviceId = DEV_1,
            type = CloudCommandType.ALARM_SET,
            params = mapOf("on" to true)
        )
        assertTrue(deniedOutcome is CloudCommandOutcome.Error && deniedOutcome.error == CloudError.PermissionDenied)

        repo.failNext(CloudError.Offline, "No network")
        val offlineOutcome = coordinator.execute(
            uid = UID_A,
            homeId = HOME_A,
            deviceId = DEV_1,
            type = CloudCommandType.MODE_SET,
            params = mapOf("mode" to "AWAY")
        )
        assertTrue(offlineOutcome is CloudCommandOutcome.Error && offlineOutcome.error == CloudError.Offline)
        assertEquals(0, repo.activeAckListeners.get())
    }
}
