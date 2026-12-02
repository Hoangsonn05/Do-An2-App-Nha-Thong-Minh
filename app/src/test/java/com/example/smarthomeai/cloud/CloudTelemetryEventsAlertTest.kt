package com.example.smarthomeai.cloud

import com.example.smarthomeai.data.AlertItem
import com.example.smarthomeai.data.AlertType
import com.example.smarthomeai.data.CloudCriticalAlertTracker
import com.example.smarthomeai.data.DeviceEvent
import com.example.smarthomeai.data.HomeMode
import com.example.smarthomeai.data.SensorSample
import com.example.smarthomeai.ui.screens.mapCloudEventToAlertItem
import com.example.smarthomeai.ui.screens.mergeActivityEntries
import com.example.smarthomeai.ui.screens.mergeCloudAlerts
import com.example.smarthomeai.ui.screens.mergeCloudTelemetrySamples
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CloudTelemetryEventsAlertTest {

    private companion object {
        const val T0: Long = 1_795_305_600_000L
        const val UID_A: String = "test_user_uA"
        const val HOME_A: String = "home_A_0001"
        const val DEV_1: String = "dev_esp_0001"
    }

    private fun readyCloudState(): CloudUiState = CloudUiState(
        status = CloudStatus.READY,
        currentUid = UID_A,
        homes = listOf(CloudHome(id = HOME_A, name = "Nha Chinh", role = CloudRole.OWNER)),
        selectedHomeId = HOME_A
    )

    @Test
    fun parseGatewayStateValues_parsesFourNewBooleanFields_andDefaultsToNullWhenAbsent() {
        val full = RtdbDeviceRepository.parseGatewayStateValues(
            rawOnline = true,
            rawReportedBy = "dev_uid_1",
            rawReceivedAt = T0 + 1_000L,
            rawDeviceTs = T0 + 900L,
            rawTemp = 28,
            rawHum = 65,
            rawMotion = false,
            rawLight = true,
            rawDoor = true,
            rawAlarm = false,
            rawMonitoring = true,
            rawMode = "HOME",
            rawSmokePpm = 120,
            rawSmokeAlert = false,
            rawWindow = false,
            rawFan = false,
            rawClothesRetracted = true,
            rawRaining = true,
            rawRainRetractEnabled = true,
            rawDoorBlocked = true
        )
        assertNotNull(full)
        assertEquals(true, full!!.clothesRetracted)
        assertEquals(true, full.raining)
        assertEquals(true, full.rainRetractEnabled)
        assertEquals(true, full.doorBlocked)

        val legacy = RtdbDeviceRepository.parseGatewayStateValues(
            rawOnline = true,
            rawReportedBy = UID_A,
            rawReceivedAt = T0 + 2_000L,
            rawDeviceTs = null,
            rawTemp = 27,
            rawHum = 60,
            rawMotion = false,
            rawLight = false,
            rawDoor = false,
            rawAlarm = false,
            rawMonitoring = false,
            rawMode = "AWAY",
            rawClothesRetracted = "invalid",
            rawRaining = 1
        )
        assertNotNull(legacy)
        assertNull(legacy!!.clothesRetracted)
        assertNull(legacy.raining)
        assertNull(legacy.rainRetractEnabled)
        assertNull(legacy.doorBlocked)
    }

    @Test
    fun cloudFallbackObserver_populatesRecentTelemetryAscending_andDerivesLatestTelemetry() = runTest {
        val repo = FakeCloudDeviceRepository(initialUid = UID_A)
        repo.seedDevice(
            HOME_A,
            CloudDevice(DEV_1, "ESP32", "esp32-smarthome", DeviceStatus.ACTIVE, 100L, UID_A)
        )
        repo.seedDeviceStateSnapshot(
            HOME_A,
            DEV_1,
            GatewayStateSnapshot(
                online = true,
                reportedBy = "dev_uid_1",
                receivedAt = T0 + 10_000L,
                temp = 29,
                hum = 63,
                mode = HomeMode.HOME,
                clothesRetracted = false,
                raining = false,
                rainRetractEnabled = true,
                doorBlocked = false
            )
        )
        repo.seedRecentTelemetry(
            HOME_A,
            DEV_1,
            listOf(
                CloudTelemetrySnapshot(
                    recordId = "202612021005_d",
                    temp = 30,
                    hum = 60,
                    receivedAt = T0 + 300_000L,
                    deviceTs = T0 + 299_000L,
                    smokePpm = 140
                ),
                CloudTelemetrySnapshot(
                    recordId = "202612021000_d",
                    temp = 28,
                    hum = 65,
                    receivedAt = T0 + 60_000L,
                    deviceTs = T0 + 59_000L,
                    smokePpm = 110
                )
            )
        )

        val observer = CloudFallbackObserver(
            scope = backgroundScope,
            cloudStateFlow = MutableStateFlow(readyCloudState()),
            esp32OnlineFlow = MutableStateFlow(false),
            deviceRepository = repo
        )
        advanceTimeBy(CloudFallbackObserver.DEFAULT_FALLBACK_DEBOUNCE_MS)
        runCurrent()

        assertEquals(1, repo.activeTelemetryListeners.get())
        assertEquals(1, repo.observeRecentTelemetryCalls.get())
        assertEquals(4, repo.totalAllActiveListeners)

        val snap = observer.cloudSnapshot.value
        assertNotNull(snap)
        assertEquals(2, snap!!.recentTelemetry.size)
        assertEquals("202612021000_d", snap.recentTelemetry[0].recordId)
        assertEquals("202612021005_d", snap.recentTelemetry[1].recordId)
        assertEquals("202612021005_d", snap.latestTelemetry?.recordId)
        assertEquals(false, snap.effectiveState?.clothesRetracted)
        assertEquals(true, snap.effectiveState?.rainRetractEnabled)
    }

    @Test
    fun mergeCloudTelemetrySamples_convertsDeduplicatesByMinute_andHandlesSmokeOnly() {
        val minute0 = 1_795_305_600_000L
        val localSamples = listOf(
            SensorSample(timestamp = minute0 + 5_000L, temperature = 27, humidity = 62, smokePpm = null)
        )
        val cloudTelemetry = listOf(
            // Same minute as local -> keeps local temp/hum, enriches smokePpm
            CloudTelemetrySnapshot(
                recordId = "202612021000_d",
                temp = 28,
                hum = 64,
                receivedAt = minute0 + 20_000L,
                deviceTs = minute0 + 15_000L,
                smokePpm = 135
            ),
            // Smoke-only record in minute +2 -> skipped when requireTempHum=true, included when requireTempHum=false
            CloudTelemetrySnapshot(
                recordId = "202612021002_d",
                temp = null,
                hum = null,
                receivedAt = minute0 + 120_000L,
                deviceTs = minute0 + 120_000L,
                smokePpm = 420
            ),
            // Full record in minute +1 -> included and sorted between minute 0 and +2
            CloudTelemetrySnapshot(
                recordId = "202612021001_d",
                temp = 29,
                hum = 61,
                receivedAt = minute0 + 70_000L,
                deviceTs = minute0 + 65_000L,
                smokePpm = 180
            )
        )

        val tempHumMerged = mergeCloudTelemetrySamples(
            localSamples = localSamples,
            cloudTelemetry = cloudTelemetry,
            requireTempHum = true
        )
        assertEquals(2, tempHumMerged.size)
        assertEquals(27, tempHumMerged[0].temperature)
        assertEquals(135, tempHumMerged[0].smokePpm)
        assertEquals(29, tempHumMerged[1].temperature)
        assertEquals(61, tempHumMerged[1].humidity)

        val smokeMerged = mergeCloudTelemetrySamples(
            localSamples = localSamples,
            cloudTelemetry = cloudTelemetry,
            requireTempHum = false
        )
        assertEquals(3, smokeMerged.size)
        assertEquals(135, smokeMerged[0].smokePpm)
        assertEquals(180, smokeMerged[1].smokePpm)
        assertEquals(420, smokeMerged[2].smokePpm)
    }

    @Test
    fun alertsScreenHelpers_mapWarnCritical_ignoreInfo_respectReviewedIds_andDedupActivity() {
        val smokeEvent = CloudEventRecord(
            id = "d_0123456789abcdef_5",
            type = "smoke_detected",
            severity = "critical",
            stream = "0123456789abcdef",
            seq = 5L,
            receivedAt = T0 + 5_000L,
            deviceTs = T0 + 4_500L
        )
        val rainEvent = CloudEventRecord(
            id = "d_0123456789abcdef_4",
            type = "rain_started",
            severity = "warn",
            stream = "0123456789abcdef",
            seq = 4L,
            receivedAt = T0 + 4_000L,
            deviceTs = T0 + 3_500L
        )
        val infoEvent = CloudEventRecord(
            id = "d_0123456789abcdef_3",
            type = "light_manual_on",
            severity = "info",
            stream = "0123456789abcdef",
            seq = 3L,
            receivedAt = T0 + 3_000L,
            deviceTs = T0 + 2_500L
        )

        assertNull(mapCloudEventToAlertItem(infoEvent))
        val mappedSmoke = mapCloudEventToAlertItem(smokeEvent)!!
        assertEquals("cloud:d_0123456789abcdef_5", mappedSmoke.id)
        assertEquals(AlertType.SMOKE, mappedSmoke.type)
        assertEquals("Phát hiện khói vượt ngưỡng", mappedSmoke.title)
        assertFalse(mappedSmoke.reviewed)

        val localAlert = AlertItem(
            type = AlertType.DOOR,
            title = "Cửa mở lâu",
            time = "10:00",
            id = "local_1",
            timestamp = T0 + 1_000L
        )
        val mergedAlerts = mergeCloudAlerts(
            localAlerts = listOf(localAlert),
            cloudEvents = listOf(smokeEvent, rainEvent, infoEvent),
            reviewedCloudAlertIds = setOf("cloud:d_0123456789abcdef_4")
        )
        assertEquals(3, mergedAlerts.size)
        assertEquals("cloud:d_0123456789abcdef_5", mergedAlerts[0].id)
        assertFalse(mergedAlerts[0].reviewed)
        assertEquals("cloud:d_0123456789abcdef_4", mergedAlerts[1].id)
        assertTrue(mergedAlerts[1].reviewed)
        assertEquals("local_1", mergedAlerts[2].id)

        // Local DeviceEvent already synced from LAN with same seq/timestamp/kind -> deduplicated against Cloud event
        val localEventSameSeq = DeviceEvent(
            id = "aabbccdd-gen:4",
            seq = 4L,
            stream = "aabbccdd-gen",
            boot = 1L,
            incident = 0L,
            kind = "rain_started",
            timestamp = T0 + 3_500L,
            uptime = 30_000L
        )
        val activity = mergeActivityEntries(
            localEvents = listOf(localEventSameSeq),
            cloudEvents = listOf(smokeEvent, rainEvent, infoEvent)
        )
        assertEquals(3, activity.size)
        assertEquals("cloud:d_0123456789abcdef_5", activity[0].id)
        assertTrue(activity[0].fromCloud)
        assertEquals("aabbccdd-gen:4", activity[1].id)
        assertFalse(activity[1].fromCloud)
        assertEquals("cloud:d_0123456789abcdef_3", activity[2].id)
        assertTrue(activity[2].fromCloud)
    }

    @Test
    fun mergeCloudAlerts_deduplicatesLanAndCloudAlertsByStreamSeqAndDeviceTs() {
        val localDirectAlert = AlertItem(
            type = AlertType.SMOKE,
            title = "Phát hiện khói vượt ngưỡng",
            time = "10:00",
            id = "aabbccdd-gen:5",
            timestamp = T0 + 4_500L
        )
        val localIncidentAlert = AlertItem(
            type = AlertType.MOTION,
            title = "Cảm biến chuyển động kích hoạt báo động",
            time = "10:01",
            id = "incident:1:2",
            timestamp = T0 + 9_500L,
            incidentKey = "incident:1:2"
        )
        val localEvents = listOf(
            DeviceEvent(
                id = "aabbccdd-gen:6",
                seq = 6L,
                stream = "aabbccdd-gen",
                boot = 1L,
                incident = 2L,
                kind = "motion_alarm",
                timestamp = T0 + 9_500L,
                uptime = 40_000L
            )
        )
        val cloudEvents = listOf(
            CloudEventRecord(
                id = "g_${CloudMapper.toCloudStream("aabbccdd-gen")}_5",
                type = "smoke_detected",
                severity = "critical",
                stream = CloudMapper.toCloudStream("aabbccdd-gen"),
                seq = 5L,
                receivedAt = T0 + 5_000L,
                deviceTs = T0 + 4_500L
            ),
            CloudEventRecord(
                id = "d_0123456789abcdef_6",
                type = "motion_alarm",
                severity = "critical",
                stream = "0123456789abcdef",
                seq = 6L,
                receivedAt = T0 + 10_000L,
                deviceTs = T0 + 9_500L
            ),
            CloudEventRecord(
                id = "d_0123456789abcdef_7",
                type = "rain_started",
                severity = "warn",
                stream = "0123456789abcdef",
                seq = 7L,
                receivedAt = T0 + 12_000L,
                deviceTs = T0 + 11_500L
            )
        )

        val merged = mergeCloudAlerts(
            localAlerts = listOf(localIncidentAlert, localDirectAlert),
            cloudEvents = cloudEvents,
            reviewedCloudAlertIds = emptySet(),
            localEvents = localEvents
        )
        assertEquals(3, merged.size)
        assertEquals("cloud:d_0123456789abcdef_7", merged[0].id)
        assertEquals("incident:1:2", merged[1].id)
        assertEquals("aabbccdd-gen:5", merged[2].id)
    }

    @Test
    fun cloudCriticalAlertTracker_filtersHistory_dedupsIds_respectsLanAndSettings_andResetsOnLogout() {
        val tracker = CloudCriticalAlertTracker(maxTrackedIds = 200)

        val historicalCritical = CloudEventRecord(
            id = "d_stream_1",
            type = "smoke_detected",
            severity = "critical",
            stream = "stream",
            seq = 1L,
            receivedAt = T0 - 1_000L
        )
        val warnEvent = CloudEventRecord(
            id = "d_stream_2",
            type = "rain_started",
            severity = "warn",
            stream = "stream",
            seq = 2L,
            receivedAt = T0 + 1_000L
        )
        val newSmoke = CloudEventRecord(
            id = "d_stream_3",
            type = "smoke_detected",
            severity = "critical",
            stream = "stream",
            seq = 3L,
            receivedAt = T0 - 500L // even if server timestamp < client clock, new event after baseline still notifies
        )
        val newMotion = CloudEventRecord(
            id = "d_stream_4",
            type = "motion_alarm",
            severity = "critical",
            stream = "stream",
            seq = 4L,
            receivedAt = T0 + 3_000L
        )

        // First Cloud snapshot after login/offline seeds baseline without firing historical events
        assertTrue(
            tracker.selectNewAlerts(
                events = listOf(historicalCritical),
                esp32Online = false,
                notifyEnabled = true,
                smokeAlertsEnabled = true
            ).isEmpty()
        )

        // LAN online -> zero notifications & marks baseline pending again
        assertTrue(
            tracker.selectNewAlerts(
                events = listOf(historicalCritical, newSmoke, newMotion),
                esp32Online = true,
                notifyEnabled = true,
                smokeAlertsEnabled = true
            ).isEmpty()
        )

        // Transition LAN -> offline re-seeds baseline with events already active during LAN
        assertTrue(
            tracker.selectNewAlerts(
                events = listOf(historicalCritical),
                esp32Online = false,
                notifyEnabled = true,
                smokeAlertsEnabled = true
            ).isEmpty()
        )

        // notifyEnabled = false -> zero notifications (baseline already seeded)
        assertTrue(
            tracker.selectNewAlerts(
                events = listOf(historicalCritical, newSmoke, newMotion),
                esp32Online = false,
                notifyEnabled = false,
                smokeAlertsEnabled = true
            ).isEmpty()
        )

        // smokeAlertsEnabled = false -> smoke_detected suppressed, motion_alarm notified once
        val onlyMotion = tracker.selectNewAlerts(
            events = listOf(historicalCritical, warnEvent, newSmoke, newMotion),
            esp32Online = false,
            notifyEnabled = true,
            smokeAlertsEnabled = false
        )
        assertEquals(listOf("d_stream_4"), onlyMotion.map { it.id })

        // Re-enable smokeAlertsEnabled: d_stream_4 is deduped, d_stream_3 notifies now
        val onlySmoke = tracker.selectNewAlerts(
            events = listOf(historicalCritical, warnEvent, newSmoke, newMotion),
            esp32Online = false,
            notifyEnabled = true,
            smokeAlertsEnabled = true
        )
        assertEquals(listOf("d_stream_3"), onlySmoke.map { it.id })

        // Re-emitting same events -> zero duplicate notifications
        assertTrue(
            tracker.selectNewAlerts(
                events = listOf(newSmoke, newMotion),
                esp32Online = false,
                notifyEnabled = true,
                smokeAlertsEnabled = true
            ).isEmpty()
        )

        // Logout / resetSession -> clears dedup set & re-seeds on next snapshot
        tracker.resetSession()
        assertTrue(
            tracker.selectNewAlerts(
                events = listOf(newSmoke, newMotion),
                esp32Online = false,
                notifyEnabled = true,
                smokeAlertsEnabled = true
            ).isEmpty()
        )

        val afterResetFresh = CloudEventRecord(
            id = "d_stream_5",
            type = "alarm_started",
            severity = "critical",
            stream = "stream",
            seq = 5L,
            receivedAt = T0 + 11_000L
        )
        val firedFresh = tracker.selectNewAlerts(
            events = listOf(newSmoke, newMotion, afterResetFresh),
            esp32Online = false,
            notifyEnabled = true,
            smokeAlertsEnabled = true
        )
        assertEquals(listOf("d_stream_5"), firedFresh.map { it.id })
    }
}
