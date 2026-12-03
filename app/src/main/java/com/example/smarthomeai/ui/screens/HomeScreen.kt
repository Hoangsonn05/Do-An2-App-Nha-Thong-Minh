package com.example.smarthomeai.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.smarthomeai.cloud.CloudDeviceUiBridge
import com.example.smarthomeai.cloud.CloudUiBridge
import com.example.smarthomeai.cloud.DataSource
import com.example.smarthomeai.cloud.DataSourceResolver
import com.example.smarthomeai.cloud.GatewayStateSnapshot
import com.example.smarthomeai.cloud.rememberActiveCloudDeviceBridge
import com.example.smarthomeai.data.*
import com.example.smarthomeai.ui.components.*
import com.example.smarthomeai.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(state: SmartHomeState, onSetDevice: (DeviceType, Boolean) -> Unit,
               onMode: (HomeMode) -> Unit, onRefresh: () -> Unit, onNavigate: (String) -> Unit,
               onClothesline: (Boolean) -> Unit = {}, onRainRetraction: (Boolean) -> Unit = {},
               cloudBridge: CloudUiBridge? = rememberActiveCloudBridge(),
               deviceBridge: CloudDeviceUiBridge? = rememberActiveCloudDeviceBridge(),
               onWindow: (Boolean) -> Unit = {},
               onFan: (Boolean) -> Unit = {},
               onSmokeConfig: (Boolean, Int, Boolean) -> Unit = { _, _, _ -> }) {
    val cloudSnapshot = if (deviceBridge != null) {
        deviceBridge.cloudSnapshot.collectAsState().value
    } else {
        null
    }
    var nowMs by remember(state.esp32Online, state.lastSeen, cloudSnapshot) {
        mutableLongStateOf(System.currentTimeMillis())
    }
    val resolvedSource = remember(state.esp32Online, state.lastSeen, cloudSnapshot, nowMs) {
        DataSourceResolver.resolve(
            esp32Online = state.esp32Online,
            localLastSeen = state.lastSeen,
            snapshot = cloudSnapshot,
            nowMs = nowMs
        )
    }
    LaunchedEffect(state.esp32Online, state.lastSeen, cloudSnapshot) {
        while (!state.esp32Online) {
            val currentResolved = DataSourceResolver.resolve(
                esp32Online = state.esp32Online,
                localLastSeen = state.lastSeen,
                snapshot = cloudSnapshot,
                nowMs = nowMs
            )
            val staleRemainingMs = currentResolved.updatedAt
                ?.takeIf { !currentResolved.isStale }
                ?.let { (it + DataSourceResolver.STALE_THRESHOLD_MS + 1L) - nowMs }
            val controlRemainingMs = if (currentResolved.canRemoteControl) {
                cloudSnapshot?.deviceState?.receivedAt
                    ?.let { (it + DataSourceResolver.DEVICE_CONTROL_FRESH_MS + 1L) - nowMs }
            } else {
                null
            }
            val nextDeadlineRemaining = listOfNotNull(staleRemainingMs, controlRemainingMs).minOrNull()
                ?: break
            if (nextDeadlineRemaining <= 0L) {
                nowMs = maxOf(System.currentTimeMillis(), nowMs + 1L)
                continue
            }
            val stepMs = minOf(nextDeadlineRemaining, 30_000L)
            delay(stepMs)
            nowMs = maxOf(System.currentTimeMillis(), nowMs + stepMs)
        }
    }
    val cloudFallbackSnapshot = cloudSnapshot?.takeIf { resolvedSource.source == DataSource.CLOUD }
    val effectiveCloudState = cloudFallbackSnapshot?.effectiveState
    val canControl = state.esp32Online || resolvedSource.canRemoteControl
    val displayState = remember(state, effectiveCloudState, resolvedSource.canRemoteControl) {
        if (cloudFallbackSnapshot != null && effectiveCloudState != null) {
            projectCloudDisplayState(state, effectiveCloudState, resolvedSource.canRemoteControl)
        } else {
            state
        }
    }

    val unreadAlerts = remember(state.esp32Online, state.alerts, state.deviceEvents, cloudSnapshot) {
        if (state.esp32Online) {
            state.alerts.count { !it.reviewed }
        } else {
            mergeCloudAlerts(
                localAlerts = state.alerts,
                cloudEvents = cloudSnapshot?.recentEvents.orEmpty(),
                reviewedCloudAlertIds = emptySet(),
                localEvents = state.deviceEvents
            ).count { !it.reviewed }
        }
    }

    AppPage("Nhà của tôi", "", "home", onNavigate, unreadAlerts = unreadAlerts) {
        item {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val (pillText, pillColor, pillBg) = when {
                        state.esp32Online -> Triple("ESP32 đã kết nối", Blue600, Blue50)
                        resolvedSource.canRemoteControl -> Triple("ESP32 trực tuyến (Cloud)", GreenOk, GreenSoft)
                        else -> Triple("ESP32 mất kết nối", OrangeWarn, YellowSoft)
                    }
                    StatusPill(pillText, pillColor, pillBg)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onRefresh) { Text("Làm mới") }
                }
                DataSourceStatusRow(
                    resolved = resolvedSource,
                    fallbackLoading = cloudSnapshot?.loading == true,
                    fallbackErrorMessage = cloudSnapshot?.errorMessage
                )
            }
        }
        if (cloudBridge != null) {
            item {
                CloudHomeBannerFromBridge(
                    bridge = cloudBridge,
                    onReauth = { onNavigate("login") },
                    onOpenManagement = { onNavigate("settings") },
                    deviceBridge = deviceBridge
                )
            }
        }
        item { SecurityCard(displayState, onMode, canControl = canControl) }
        item { DoorControlCard(displayState, onSetDevice, canControl = canControl) { onNavigate("camera") } }
        item {
            WhiteCard(Modifier.fillMaxWidth()) {
                if (cloudFallbackSnapshot != null) {
                    Text(
                        text = if (resolvedSource.canRemoteControl) {
                            "Đang hiển thị dữ liệu trực tiếp qua Cloud"
                        } else {
                            "Đang hiển thị dữ liệu Cloud · chỉ đọc"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (resolvedSource.isStale) OrangeWarn else GreenOk,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                val tempText = if (cloudFallbackSnapshot != null) {
                    cloudFallbackSnapshot.effectiveTemp()?.let { "$it°C" } ?: "—"
                } else {
                    state.temperature?.let { "$it°C" } ?: "—"
                }
                val humText = if (cloudFallbackSnapshot != null) {
                    cloudFallbackSnapshot.effectiveHum()?.let { "$it%" } ?: "—"
                } else {
                    state.humidity?.let { "$it%" } ?: "—"
                }
                val rainText = if (cloudFallbackSnapshot != null) {
                    when (effectiveCloudState?.raining) {
                        true -> "Đang mưa"
                        false -> "Không mưa"
                        null -> "—"
                    }
                } else {
                    when (state.hardware?.raining) {
                        true -> "Đang mưa"; false -> "Không mưa"; null -> "—"
                    }
                }
                val motionText = if (cloudFallbackSnapshot != null) {
                    when (effectiveCloudState?.motion) {
                        true -> "Phát hiện"
                        false -> "Không có"
                        null -> "Chưa có dữ liệu"
                    }
                } else {
                    when {
                        state.lastSeen == 0L || (state.security?.warmup ?: 0) > 0 -> "Chưa có dữ liệu"
                        state.motionDetected -> "Phát hiện"
                        else -> "Không có"
                    }
                }
                val smokePpm = if (cloudFallbackSnapshot != null) {
                    cloudFallbackSnapshot.effectiveSmokePpm()
                } else {
                    state.hardware?.smokePpm
                }
                val smokeText = smokePpm?.let { "$it ppm" } ?: "—"
                val longSensors = if (cloudFallbackSnapshot != null) {
                    effectiveCloudState?.longSensors
                } else state.hardware?.longSensors
                if (longSensors != null) {
                    val lux = longSensors.lightLux?.let { "%,.1f lx".format(it) } ?: "—"
                    val door = when (longSensors.reedClosed) {
                        true -> "Đóng"
                        false -> "Mở"
                        null -> "—"
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Reading("Độ sáng", lux, Modifier.weight(1f))
                        Reading("Tiếp điểm cửa", door, Modifier.weight(1f))
                    }
                    val reader = when {
                        !state.esp32Online && cloudFallbackSnapshot == null -> "Chưa có dữ liệu trực tiếp"
                        longSensors.rfidReady == true -> "Đầu đọc sẵn sàng"
                        longSensors.rfidReady == false -> "Mất kết nối đầu đọc"
                        else -> "—"
                    }
                    val scans = longSensors.rfidScans?.takeIf { state.esp32Online }
                    val scanText = scans?.let { " · Lượt đọc từ khi khởi động: $it" }.orEmpty()
                    Text("Mưa ADC: ${longSensors.rainRaw ?: "—"} · LCD: ${sensorReady(longSensors.lcdReady)}")
                    Text("RFID: $reader$scanText")
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Reading("Nhiệt độ", tempText, Modifier.weight(1f))
                    Reading("Độ ẩm", humText, Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Reading("Mưa", rainText, Modifier.weight(1f))
                    Reading("Chuyển động", motionText, Modifier.weight(1f))
                }
                val cloudSmokeHazard = cloudFallbackSnapshot != null &&
                    (effectiveCloudState?.smokeAlert == true || (smokePpm != null && smokePpm >= state.smokeLimit))
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Reading(
                        title = "Khói MQ-2",
                        value = smokeText,
                        modifier = Modifier.weight(1f),
                        valueColor = if ((cloudFallbackSnapshot == null && state.smokeHazardActive) || cloudSmokeHazard) RedAlert else TextDark
                    )
                }
                if (cloudFallbackSnapshot != null) {
                    val footerStatus = if (resolvedSource.canRemoteControl) {
                        "ESP32 online"
                    } else {
                        val gatewayStatusText = when (cloudFallbackSnapshot.gatewayState?.online) {
                            true -> "online"
                            false -> "offline"
                            null -> "chưa rõ"
                        }
                        "Gateway $gatewayStatusText"
                    }
                    Text(
                        text = "Cập nhật Cloud lúc ${resolvedSource.updatedAt?.let(::timeOnly) ?: "—"} · $footerStatus",
                        modifier = Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (resolvedSource.isStale) OrangeWarn else TextGray
                    )
                } else if (!state.esp32Online && state.lastSeen > 0) {
                    Text("Cập nhật lần cuối lúc ${timeOnly(state.lastSeen)}",
                        Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = TextGray)
                }
                TextButton(onClick = { onNavigate("env") }) { Text("Xem tất cả cảm biến") }
            }
        }
        if (cloudFallbackSnapshot != null) {
            item {
                CloudReadOnlySummaryCard(
                    snapshot = cloudFallbackSnapshot,
                    resolved = resolvedSource
                )
            }
        }
        item {
            WhiteCard(Modifier.fillMaxWidth()) { DeviceControlRow(displayState, DeviceType.LIGHT, onSetDevice, canControl = canControl) }
        }
        item { ClotheslineCard(displayState, onClothesline, onRainRetraction, canControl = canControl) }
        item { SmokeVentilationCard(displayState, onWindow, onFan, onSmokeConfig, canControl = canControl) }
        item { AlarmControlCard(displayState, onSetDevice, canControl = canControl) }

    }
}

private fun projectCloudDisplayState(
    state: SmartHomeState,
    effective: GatewayStateSnapshot,
    canRemoteControl: Boolean
): SmartHomeState {
    val baseHw = state.hardware
    val hasExtendedCloudFields = effective.raining != null ||
        effective.clothesRetracted != null ||
        effective.rainRetractEnabled != null ||
        effective.doorBlocked != null ||
        effective.smokePpm != null ||
        effective.smokeAlert != null ||
        effective.window != null ||
        effective.fan != null ||
        effective.longSensors != null
    val projectedHw = if (canRemoteControl || hasExtendedCloudFields) {
        (baseHw ?: HardwareStatus(profile = "cloud-direct")).copy(
            obstacle = effective.doorBlocked,
            distanceCm = null,
            securityProfile = null,
            alarmOutput = null,
            alarmSource = null,
            raining = effective.raining,
            hasClothesline = true,
            clothesRetracted = effective.clothesRetracted,
            rainRetractEnabled = effective.rainRetractEnabled ?: baseHw?.rainRetractEnabled,
            hasMq2 = baseHw?.hasMq2 == true || effective.smokePpm != null || effective.smokeAlert != null,
            smokePpm = effective.smokePpm ?: baseHw?.smokePpm,
            smokeAlert = effective.smokeAlert ?: baseHw?.smokeAlert,
            hasWindow = baseHw?.hasWindow == true || effective.window != null,
            windowOpen = effective.window ?: baseHw?.windowOpen,
            hasFan = baseHw?.hasFan == true || effective.fan != null,
            fanOn = effective.fan ?: baseHw?.fanOn,
            longSensors = effective.longSensors ?: baseHw?.longSensors
        )
    } else {
        baseHw
    }
    return state.copy(
        temperature = effective.temp ?: state.temperature,
        humidity = effective.hum ?: state.humidity,
        motionDetected = effective.motion ?: state.motionDetected,
        light = effective.light ?: state.light,
        doorOpen = effective.door ?: state.doorOpen,
        alarm = effective.alarm ?: state.alarm,
        mode = effective.mode ?: state.mode,
        monitoring = effective.monitoring ?: state.monitoring,
        hardware = projectedHw
    )
}

private fun SmartHomeState.manualControlsReady(canControl: Boolean = esp32Online): Boolean {
    val protecting = if (esp32Online) security?.protecting == true else monitoring
    return canControl && mode != HomeMode.AWAY && !protecting && !modeBusy && !ruleBusy && !alarmSettingsBusy &&
        commands.values.none { it.phase == CommandPhase.SENDING }
}

@Composable
fun DoorControlCard(
    state: SmartHomeState,
    onSetDevice: (DeviceType, Boolean) -> Unit,
    onCamera: () -> Unit
) = DoorControlCard(
    state = state,
    onSetDevice = onSetDevice,
    canControl = state.esp32Online,
    onCamera = onCamera
)

@Composable
fun DoorControlCard(
    state: SmartHomeState,
    onSetDevice: (DeviceType, Boolean) -> Unit,
    canControl: Boolean,
    onCamera: () -> Unit
) {
    val hardware=state.hardware
    val blocked=hardware?.doorBlocked==true
    val busy=state.commands[DeviceType.DOOR]?.phase==CommandPhase.SENDING
    val hasStatus = state.lastSeen != 0L || canControl
    val protecting = if (state.esp32Online) state.security?.protecting == true else state.monitoring
    WhiteCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            IconBadge(Icons.Default.MeetingRoom,Blue600,Blue50)
            Column(Modifier.weight(1f).padding(start=12.dp)) {
                Text("Cửa chính",style=MaterialTheme.typography.titleMedium)
                Text(
                    when {
                        !hasStatus -> "Chưa có trạng thái"
                        !canControl -> "Lần cuối: ${if(state.doorOpen) "mở" else "đóng"}"
                        state.doorOpen -> "Cửa đang mở"
                        else -> "Cửa đã đóng"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextGray
                )
            }
            if(canControl && blocked) StatusPill("Có vật cản",OrangeWarn,YellowSoft)
        }
        if (state.esp32Online && state.doorOpen && hardware?.usesDoorRules == true && state.mode == HomeMode.HOME) {
            Text("Tự đóng sau ${hardware.autoCloseSeconds} giây không có vật cản.",
                style = MaterialTheme.typography.bodySmall, color = TextGray)
            hardware.autoCloseRemaining?.let { remaining ->
                Text("Thiết bị báo: còn $remaining giây để tự đóng.", style = MaterialTheme.typography.bodySmall, color = TextGray)
            }
        }
        if(canControl && state.doorOpen && blocked) Text(if(!state.esp32Online) "Đang giữ cửa mở (Cloud). Dọn vật cản để đóng cửa." else if(hardware?.distanceCm==null) "Đang giữ cửa mở. Kiểm tra cảm biến khoảng cách." else "Đang giữ cửa mở. Dọn vật cản để cửa tự đóng.",style=MaterialTheme.typography.bodySmall,color=OrangeWarn)
        if(protecting) Text("Chọn Về nhà hoặc quét khuôn mặt để mở cửa.",style=MaterialTheme.typography.bodySmall,color=TextGray)
        Row(Modifier.fillMaxWidth().padding(top=10.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Button(onClick={onSetDevice(DeviceType.DOOR,true)},enabled=state.manualControlsReady(canControl) && !state.doorOpen,
                modifier=Modifier.weight(1f).semantics {contentDescription=state.deviceLabel(DeviceType.DOOR)}) {Text("Mở cửa")}
            OutlinedButton(onClick={onSetDevice(DeviceType.DOOR,false)},enabled=state.manualControlsReady(canControl) && state.doorOpen && !blocked,modifier=Modifier.weight(1f)) {Text("Đóng cửa")}
        }
        TextButton(onClick=onCamera,modifier=Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Face,null,modifier=Modifier.size(18.dp));Spacer(Modifier.width(8.dp));Text("Quét mặt để mở cửa")
        }
        if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.commands[DeviceType.DOOR]?.let {command ->
            Text(command.message,style=MaterialTheme.typography.bodySmall,color=if(command.phase==CommandPhase.ERROR) RedAlert else TextGray)
        }
    }
}

@Composable
fun AlarmControlCard(
    state: SmartHomeState,
    onSetDevice: (DeviceType, Boolean) -> Unit,
    onSettings: (() -> Unit)? = null,
    canControl: Boolean = state.esp32Online
) {
    val hasBuzzer=state.hardware?.hasBuzzer!=false
    val near = state.esp32Online && state.proximityAlert
    val active = if (state.esp32Online) state.alarmActive else state.alarm
    WhiteCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            IconBadge(if(hasBuzzer) Icons.Default.NotificationsActive else Icons.Default.WarningAmber,
                if(canControl && active) OrangeWarn else TextGray,if(canControl && active) YellowSoft else OffGray)
            Column(Modifier.weight(1f).padding(start=12.dp)) {
                Text(state.deviceLabel(DeviceType.ALARM),style=MaterialTheme.typography.titleMedium)
                Text(when {
                    !canControl -> "Chờ kết nối để cập nhật"
                    !state.esp32Online -> if (state.alarm) "Còi đang kêu (Cloud)" else "Không có cảnh báo (Cloud)"
                    near && active -> "Cảnh báo: vật trong vùng 2–10 cm"
                    state.alarm && state.security?.needsAttention==true -> "Đang báo động bảo vệ"
                    state.alarm -> "Còi đang kêu"
                    state.security?.needsAttention==true -> if(state.security.phase==SecurityPhase.ENTRY_DELAY) "Đang chờ xác nhận chủ nhà" else if(state.hardware?.alarmSettings?.enabledFor(state.mode)==false) "Đã tắt báo động tự động · sự cố chờ xác nhận" else if(state.hardware?.alarmSettings==null) "Còi đã tự dừng · sự cố chờ xác nhận" else "Còi đã dừng · sự cố chờ xác nhận"
                    state.hardware?.usesDoorRules==true && state.hardware.distanceCm==null -> "Chưa có dữ liệu khoảng cách"
                    else -> "Không có cảnh báo"
                },
                    style=MaterialTheme.typography.bodySmall,color=if(canControl && active) OrangeWarn else TextGray)
            }
        }

        if(state.esp32Online && near && active) Text("Kiểm tra vùng cảm biến, sau đó chọn Ở nhà để xác nhận sự cố.",style=MaterialTheme.typography.bodySmall,color=OrangeWarn)
        OutlinedButton(onClick={onSetDevice(DeviceType.ALARM,!state.alarm)},enabled=state.manualControlsReady(canControl) && (state.alarm || !near),
            modifier=Modifier.fillMaxWidth().padding(top=8.dp).semantics {contentDescription=state.deviceLabel(DeviceType.ALARM)}) {
            Text(if(state.alarm) "Dừng thử" else if(hasBuzzer) "Thử còi" else "Thử LED vàng")
        }
        Text("Thử bằng tay tự dừng sau ${if (state.security?.demoModes == true) 3 else state.hardware?.alarmSettings?.durationSeconds ?: 60} giây.",style=MaterialTheme.typography.bodySmall,color=TextGray)
        onSettings?.let { item -> TextButton(onClick=item) {Text("Điều chỉnh báo động")} }
        state.commands[DeviceType.ALARM]?.let { command ->
            if(command.phase==CommandPhase.SENDING) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(command.message,style=MaterialTheme.typography.bodySmall,color=if(command.phase==CommandPhase.ERROR) RedAlert else TextGray)
        }
    }
}

@Composable
fun ClotheslineCard(
    state: SmartHomeState,
    onClothesline: (Boolean) -> Unit,
    onRainRetraction: (Boolean) -> Unit,
    canControl: Boolean = state.esp32Online
) {
    val hardware=state.hardware
    val cloudOnlyControl = !state.esp32Online && canControl
    WhiteCard(Modifier.fillMaxWidth()) {
        Text("Giàn phơi",style=MaterialTheme.typography.titleMedium)
        if(hardware?.hasClothesline!=true && !cloudOnlyControl) {
            Text("Nạp firmware mới và nối servo giàn phơi vào GPIO19 để sử dụng.",style=MaterialTheme.typography.bodySmall,color=TextGray)
        } else {
            Text(
                when {
                    !canControl -> "Mất kết nối · trạng thái lần cuối"
                    hardware?.clothesRetracted == true -> "Đã thu vào"
                    hardware?.clothesRetracted == false -> "Đang phơi ngoài"
                    cloudOnlyControl -> "Điều khiển qua Cloud · chờ thiết bị cập nhật vị trí"
                    else -> "Chưa rõ vị trí servo"
                },
                style = MaterialTheme.typography.bodyMedium
            )
            Text(when(hardware?.raining) {true -> "Cảm biến đang báo mưa";false -> "Cảm biến không báo mưa";null -> "Chưa có dữ liệu mưa"},style=MaterialTheme.typography.bodySmall,color=TextGray)
            val clothesEnabled = canControl && !state.clothesBusy && !state.modeBusy && !state.alarmSettingsBusy
            val lanOnlyEnabled = state.esp32Online && !state.clothesBusy && !state.modeBusy && !state.alarmSettingsBusy
            val rainBlocked = canControl && hardware?.raining==true && hardware.rainRetractEnabled==true
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Button(onClick={onClothesline(true)},enabled=clothesEnabled && hardware?.clothesRetracted!=true,modifier=Modifier.weight(1f)) {Text("Thu vào")}
                OutlinedButton(onClick={onClothesline(false)},enabled=clothesEnabled && hardware?.clothesRetracted!=false && !rainBlocked,modifier=Modifier.weight(1f)) {Text("Phơi ra")}
            }
            Row(verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Tự thu khi mưa",style=MaterialTheme.typography.bodyMedium)
                    Text("Vẫn chạy khi đóng app. Hết mưa giữ nguyên vị trí thu.",style=MaterialTheme.typography.bodySmall,color=TextGray)
                }
                SmartSwitch(hardware?.rainRetractEnabled==true,onRainRetraction,lanOnlyEnabled && hardware?.rainRetractEnabled!=null,"Tự thu khi mưa")
            }
            if(rainBlocked) Text("Đang mưa: giàn phơi được giữ ở vị trí thu.",style=MaterialTheme.typography.bodySmall,color=OrangeWarn)
            if(state.clothesBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.clothesMessage?.let { Text(it,style=MaterialTheme.typography.bodySmall,color=TextGray) }
        }
    }
}

@Composable
private fun Reading(title: String, value: String, modifier: Modifier = Modifier, valueColor: Color = TextDark) {
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.bodySmall, color = TextGray)
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = valueColor)
    }
}


private fun sensorReady(value: Boolean?): String = when (value) {
    true -> "Kết nối"
    false -> "Chưa nhận"
    null -> "—"
}
