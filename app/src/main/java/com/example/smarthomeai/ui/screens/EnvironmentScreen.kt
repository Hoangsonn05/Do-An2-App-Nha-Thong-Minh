package com.example.smarthomeai.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.smarthomeai.cloud.CloudDeviceSnapshot
import com.example.smarthomeai.cloud.CloudDeviceUiBridge
import com.example.smarthomeai.cloud.CloudTelemetrySnapshot
import com.example.smarthomeai.cloud.DataSource
import com.example.smarthomeai.cloud.DataSourceResolver
import com.example.smarthomeai.cloud.ResolvedDataSource
import com.example.smarthomeai.cloud.rememberActiveCloudDeviceBridge
import com.example.smarthomeai.data.*
import com.example.smarthomeai.ui.components.*
import com.example.smarthomeai.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

internal fun mergeCloudTelemetrySamples(
    localSamples: List<SensorSample>,
    cloudTelemetry: List<CloudTelemetrySnapshot>,
    requireTempHum: Boolean = true
): List<SensorSample> {
    if (cloudTelemetry.isEmpty()) return localSamples.sortedBy { it.timestamp }
    val buckets = LinkedHashMap<Long, SensorSample>(localSamples.size + cloudTelemetry.size)
    for (local in localSamples) {
        buckets[local.timestamp / 60_000L] = local
    }
    for (record in cloudTelemetry) {
        val ts = record.deviceTs?.takeIf { it > 0L } ?: record.receivedAt
        if (ts <= 0L) continue
        val temp = record.temp
        val hum = record.hum
        val smokePpm = record.smokePpm
        if (requireTempHum) {
            if (temp == null || hum == null) continue
        } else if (smokePpm == null) {
            continue
        }
        val bucket = ts / 60_000L
        val existing = buckets[bucket]
        if (existing == null) {
            buckets[bucket] = SensorSample(
                timestamp = ts,
                temperature = temp ?: 0,
                humidity = hum ?: 0,
                smokePpm = smokePpm
            )
        } else if (existing.smokePpm == null && smokePpm != null) {
            buckets[bucket] = existing.copy(smokePpm = smokePpm)
        }
    }
    return buckets.values.sortedBy { it.timestamp }
}

@Composable
fun EnvironmentScreen(state: SmartHomeState, onRefresh: () -> Unit, onNavigate: (String) -> Unit,
                      onEnvironmentConfig: (Boolean, Int, Int, Int) -> Unit = { _, _, _, _ -> },
                      onBack: () -> Unit = { onNavigate("home") }, mainPage: Boolean = false,
                      onSmokeConfig: (Boolean, Int, Boolean) -> Unit = { _, _, _ -> },
                      deviceBridge: CloudDeviceUiBridge? = rememberActiveCloudDeviceBridge()) {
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
    val refreshAll: () -> Unit = {
        if (!state.esp32Online) {
            deviceBridge?.retrySync()
        }
        onRefresh()
    }
    var metric by rememberSaveable { mutableStateOf("temp") }
    var range by rememberSaveable { mutableStateOf(HistoryRange.LIVE) }
    LaunchedEffect(cloudFallbackSnapshot, state.liveSamples.isEmpty()) {
        if (cloudFallbackSnapshot != null &&
            range == HistoryRange.LIVE &&
            state.liveSamples.isEmpty() &&
            cloudFallbackSnapshot.recentTelemetry.isNotEmpty()
        ) {
            range = HistoryRange.DAY
        }
    }
    var exportRange by rememberSaveable { mutableStateOf(HistoryRange.DAY) }
    var showConfig by rememberSaveable { mutableStateOf(false) }
    var showSmokeConfig by rememberSaveable { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var exportSamples by remember { mutableStateOf(emptyList<SensorSample>()) }
    var exportMessage by remember { mutableStateOf<String?>(null) }
    var showLogs by rememberSaveable { mutableStateOf(false) }
    var metricMenu by remember { mutableStateOf(false) }
    var logFilter by rememberSaveable { mutableStateOf("all") }
    val samples = remember(range, metric, state.liveSamples, state.samples, cloudFallbackSnapshot) {
        when {
            range == HistoryRange.LIVE -> state.liveSamples.inRange(HistoryRange.LIVE)
            cloudFallbackSnapshot != null -> mergeCloudTelemetrySamples(
                localSamples = state.samples,
                cloudTelemetry = cloudFallbackSnapshot.recentTelemetry,
                requireTempHum = metric != "smoke"
            ).inRange(range)
            else -> state.samples.inRange(range)
        }
    }
    val chartSamples = if(metric == "smoke") samples.filter { it.smokePpm != null } else samples
    val summary = when(metric) {
        "temp" -> summarize(samples, true)
        "hum" -> summarize(samples, false)
        else -> summarizeSmoke(samples)
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if(uri != null) {
            val selected = exportSamples
            exporting = true
            scope.launch {
                val success = withContext(Dispatchers.IO) {
                    runCatching {
                        val stream = requireNotNull(context.contentResolver.openOutputStream(uri, "wt"))
                        stream.bufferedWriter(Charsets.UTF_8).use { it.write(sensorCsv(selected)) }
                    }.isSuccess
                }
                exporting = false
                exportMessage = if(success) "Đã xuất ${selected.size} số đo (${exportRange.label}) vào tệp CSV." else "Không lưu được tệp. Hãy chọn vị trí khác và thử lại."
            }
        }
    }
    val logs = state.logs.filter { logFilter == "all" || if(logFilter == "motion") it.kind == "motion" else it.kind != "motion" }
    AppPage("Cảm biến", "", if(mainPage) "sensors" else "env", onNavigate, if(mainPage) null else onBack) {
        item { ConnectionCard(state, refreshAll, cloudOnline = resolvedSource.canRemoteControl) }
        if (!state.esp32Online) {
            item {
                DataSourceStatusRow(
                    resolved = resolvedSource,
                    fallbackLoading = cloudSnapshot?.loading == true,
                    fallbackErrorMessage = cloudSnapshot?.errorMessage
                )
            }
        }
        item { LiveSensorsCard(state, cloudFallbackSnapshot, resolvedSource) }
        item {
            WhiteCard(Modifier.fillMaxWidth()) {
                SettingsLink("Cảnh báo môi trường", Icons.Default.Thermostat,
                    if (state.environmentAlerts) "${state.coldLimit}–${state.temperatureLimit}°C" else "Đang tắt") {
                    showConfig = true
                }
                HorizontalDivider(color = Outline)
                SettingsLink("Cảnh báo khói MQ-2 & Thông gió", Icons.Default.Air,
                    if (state.smokeAlertsEnabled) "Từ ${state.smokeLimit} ppm · ${if (state.effectiveSmokeAuto) "Tự thông gió" else "Chỉ báo"}" else "Đang tắt") {
                    showSmokeConfig = true
                }
            }
        }
        item {
            WhiteCard(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        TextButton(onClick = { metricMenu = true }, contentPadding = PaddingValues(0.dp)) {
                            Text(when(metric) { "temp" -> "Nhiệt độ"; "hum" -> "Độ ẩm"; else -> "Khói MQ-2" }, style = MaterialTheme.typography.titleMedium)
                            Icon(Icons.Default.ArrowDropDown, null)
                        }
                        DropdownMenu(metricMenu, { metricMenu = false }) {
                            DropdownMenuItem(text = { Text("Nhiệt độ") }, onClick = { metric = "temp"; metricMenu = false })
                            DropdownMenuItem(text = { Text("Độ ẩm") }, onClick = { metric = "hum"; metricMenu = false })
                            DropdownMenuItem(text = { Text("Khói MQ-2") }, onClick = { metric = "smoke"; metricMenu = false })
                        }
                    }
                    IconButton(onClick = refreshAll) { Icon(Icons.Default.Refresh, "Làm mới dữ liệu", tint = TextGray) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HistoryRange.entries.forEach { option -> FilterChip(range == option, { range = option }, label = { Text(option.label) }) }
                }
                if(chartSamples.size < 2) EmptyHint(
                    if(metric == "smoke") "Chưa đủ số đo khói MQ-2 (ppm) để vẽ biểu đồ."
                    else if(range==HistoryRange.LIVE) "Đang chờ dữ liệu trực tiếp. Cập nhật khoảng mỗi giây."
                    else "Chưa đủ dữ liệu. App lưu một mẫu mỗi phút khi kết nối."
                )
                else {
                    if(metric == "smoke") {
                        SensorChart(chartSamples, false, valueSelector = { (it.smokePpm ?: 0).toFloat() }, labelName = "khói MQ-2 (ppm)")
                    } else {
                        SensorChart(chartSamples, metric == "temp")
                    }
                    val format = SimpleDateFormat(when(range) {HistoryRange.WEEK->"dd/MM HH:mm";HistoryRange.LIVE->"HH:mm:ss";HistoryRange.DAY->"HH:mm"}, Locale("vi", "VN"))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(format.format(Date(chartSamples.first().timestamp)), style = MaterialTheme.typography.bodySmall, color = TextGray)
                        Text(format.format(Date(chartSamples.last().timestamp)), style = MaterialTheme.typography.bodySmall, color = TextGray)
                    }
                }
                summary?.let {
                    val unit = when(metric) { "temp" -> "°C"; "hum" -> "%"; else -> " ppm" }
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Statistic("Thấp nhất", "${it.minimum}$unit")
                        Statistic("Trung bình", "${String.format(Locale.US, "%.1f", it.average)}$unit")
                        Statistic("Cao nhất", "${it.maximum}$unit")
                    }
                }
                Text("${samples.size} mẫu · ${if(range==HistoryRange.LIVE) "60 giây gần nhất" else "khoảng thiếu dữ liệu không nối đường"}.", style = MaterialTheme.typography.bodySmall, color = TextGray, modifier = Modifier.padding(top = 14.dp))
                TextButton(onClick = {
                    exportRange = range
                    exportSamples = samples.toList()
                    exportMessage = null
                    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                    export.launch("SmartHome-${when(range) {HistoryRange.LIVE->"tructiep";HistoryRange.DAY->"24h";HistoryRange.WEEK->"7ngay"}}-$stamp.csv")
                }, enabled = samples.isNotEmpty() && !exporting) {
                    Icon(Icons.Default.FileDownload, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                    Text(if(exporting) "Đang lưu…" else "Xuất dữ liệu CSV")
                }
                exportMessage?.let { Text(it, color = Blue600, style = MaterialTheme.typography.bodySmall) }
            }
        }
        item {
            SectionTitle("Nhật ký hoạt động", action = if(showLogs) "Thu gọn" else "Xem") { showLogs = !showLogs }
            if(showLogs) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("all" to "Tất cả", "motion" to "Chuyển động", "device" to "Điều khiển").forEach { (key, label) ->
                    FilterChip(logFilter == key, { logFilter = key }, label = { Text(label) })
                }
            }
        }
        if(showLogs) {
            if(logs.isEmpty()) item { EmptyHint("Chưa có hoạt động trong nhóm này.") }
            else items(logs.take(40)) { log ->
                WhiteCard(Modifier.fillMaxWidth()) {
                    Text(log.title, style = MaterialTheme.typography.bodyMedium)
                    Text(log.time, style = MaterialTheme.typography.bodySmall, color = TextGray)
                }
            }
        }
    }
    if(showConfig) EnvironmentConfigDialog(state, { showConfig = false }) { enabled, temp, hum, cold ->
        onEnvironmentConfig(enabled, temp, hum, cold); showConfig = false
    }
    if(showSmokeConfig) SmokeConfigDialog(state, { showSmokeConfig = false }) { alerts, limit, auto ->
        onSmokeConfig(alerts, limit, auto); showSmokeConfig = false
    }
}

@Composable
fun LiveSensorsCard(
    state: SmartHomeState,
    cloudSnapshot: CloudDeviceSnapshot? = null,
    resolvedSource: ResolvedDataSource? = null
) {
    if (cloudSnapshot != null && resolvedSource?.source == DataSource.CLOUD) {
        val effective = cloudSnapshot.effectiveState
        val temp = cloudSnapshot.effectiveTemp()
        val hum = cloudSnapshot.effectiveHum()
        val smokePpm = cloudSnapshot.effectiveSmokePpm()
        val cloudSmokeHazard = effective?.smokeAlert == true || (smokePpm != null && smokePpm >= state.smokeLimit)
        val updatedLabel = resolvedSource.updatedAt?.takeIf { it > 0L }?.let(::timeOnly) ?: "—"
        WhiteCard(Modifier.fillMaxWidth()) {
            Text(
                text = if (resolvedSource.canRemoteControl) "Dữ liệu trực tiếp (Cloud)" else "Dữ liệu từ Cloud",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "Nguồn: Cloud · cập nhật lúc $updatedLabel",
                style = MaterialTheme.typography.bodySmall,
                color = if (resolvedSource.isStale) OrangeWarn else TextGray
            )
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Nhiệt độ DHT22", style = MaterialTheme.typography.bodySmall, color = TextGray)
                    Text(
                        text = temp?.let { "$it°C" } ?: "—",
                        style = MaterialTheme.typography.headlineMedium,
                        color = if (state.environmentAlerts && (temp ?: Int.MIN_VALUE) >= state.temperatureLimit) RedAlert else Blue600
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text("Độ ẩm", style = MaterialTheme.typography.bodySmall, color = TextGray)
                    Text(
                        text = hum?.let { "$it%" } ?: "—",
                        style = MaterialTheme.typography.headlineMedium,
                        color = if (state.environmentAlerts && (hum ?: Int.MIN_VALUE) >= state.humidityLimit) RedAlert else Blue600
                    )
                }
            }
            HorizontalDivider(color = Outline)
            SensorDetail(
                "Chuyển động",
                when (effective?.motion) {
                    true -> "Phát hiện"
                    false -> "Không phát hiện"
                    null -> "Chưa có dữ liệu"
                }
            )
            effective?.doorBlocked?.let { blocked ->
                SensorDetail("Vật cản cửa", if (blocked) "Có vật cản" else "Không có vật cản")
            }
            SensorDetail(
                "Mưa",
                when (effective?.raining) {
                    true -> "Có mưa"
                    false -> "Không có mưa"
                    null -> "Chưa có dữ liệu"
                }
            )
            effective?.clothesRetracted?.let { retracted ->
                SensorDetail("Giàn phơi", if (retracted) "Đã thu vào" else "Đang phơi ngoài")
            }
            SensorDetail(
                "Khói MQ-2",
                when {
                    smokePpm != null -> if (cloudSmokeHazard) "$smokePpm ppm · Vượt ngưỡng" else "$smokePpm ppm"
                    effective?.smokeAlert == true -> "Phát hiện khói"
                    else -> "Chưa có dữ liệu"
                }
            )
            effective?.window?.let { win ->
                SensorDetail("Cửa sổ", if (win) "Đang mở" else "Đã đóng")
            }
            effective?.fan?.let { fan ->
                SensorDetail("Quạt thông gió", if (fan) "Đang bật" else "Đang tắt")
            }
            SensorDetail(
                "Báo động",
                when (effective?.alarm) {
                    true -> "Đang bật"
                    false -> "Đang tắt"
                    null -> "Chưa có dữ liệu"
                }
            )
            if (resolvedSource.isStale) {
                Text(
                    "Dữ liệu Cloud có thể đã cũ · đang chờ thiết bị cập nhật.",
                    style = MaterialTheme.typography.bodySmall,
                    color = OrangeWarn,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            Text(
                if (state.environmentAlerts) "Nóng từ ${state.temperatureLimit}°C · Lạnh từ ${state.coldLimit}°C trở xuống."
                else "Bật Cảnh báo môi trường bên dưới để nhận thông báo vượt ngưỡng.",
                style = MaterialTheme.typography.bodySmall,
                color = TextGray,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
        return
    }
    val h=state.hardware
    WhiteCard(Modifier.fillMaxWidth()) {
        Text(if(state.esp32Online) "Dữ liệu trực tiếp" else "Dữ liệu lần cuối",style=MaterialTheme.typography.titleMedium)
        Text("Wi-Fi nội bộ · cập nhật khoảng mỗi giây",style=MaterialTheme.typography.bodySmall,color=TextGray)
        Row(Modifier.fillMaxWidth().padding(vertical=12.dp),horizontalArrangement=Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Nhiệt độ DHT22",style=MaterialTheme.typography.bodySmall,color=TextGray)
                Text(state.temperature?.let {"$it°C"} ?: "—",style=MaterialTheme.typography.headlineMedium,
                    color=if(state.esp32Online && state.environmentAlerts && (state.temperature ?: Int.MIN_VALUE)>=state.temperatureLimit) RedAlert else Blue600)
            }
            Column(Modifier.weight(1f)) {
                Text("Độ ẩm",style=MaterialTheme.typography.bodySmall,color=TextGray)
                Text(state.humidity?.let {"$it%"} ?: "—",style=MaterialTheme.typography.headlineMedium,
                    color=if(state.esp32Online && state.environmentAlerts && (state.humidity ?: Int.MIN_VALUE)>=state.humidityLimit) RedAlert else Blue600)
            }
        }
        HorizontalDivider(color=Outline)
        SensorDetail("Chuyển động",when {state.lastSeen==0L -> "Chưa có dữ liệu";(state.security?.warmup ?: 0)>0 -> "Đang ổn định";state.motionDetected -> "Phát hiện";else -> "Không phát hiện"})
        SensorDetail("Hồng ngoại",h?.obstacle?.let {if(it) "Có vật cản" else "Không có vật cản"} ?: "Chưa có dữ liệu")
        SensorDetail("Mưa",h?.raining?.let {if(it) "Có mưa" else "Không có mưa"} ?: "Chưa có dữ liệu")
        SensorDetail("Khoảng cách",h?.distanceCm?.let {"%.1f cm".format(Locale.US,it)} ?: "Chưa có phản hồi")
        SensorDetail(
            "Khói MQ-2",
            when {
                h?.smokePpm != null -> if (state.smokeHazardActive) "${h.smokePpm} ppm · Vượt ngưỡng" else "${h.smokePpm} ppm"
                h?.hasMq2 == true -> if (!state.esp32Online) "Mất kết nối" else "Đang làm nóng cảm biến"
                else -> "Chưa gắn cảm biến"
            }
        )
        if (h?.hasWindow == true) {
            SensorDetail("Cửa sổ", when (h.windowOpen) { true -> "Đang mở"; false -> "Đã đóng"; null -> "Chưa rõ" })
        }
        if (h?.hasFan == true) {
            SensorDetail("Quạt thông gió", when (h.fanOn) { true -> "Đang bật"; false -> "Đang tắt"; null -> "Chưa rõ" })
        }
        SensorDetail("Báo động",if(state.lastSeen==0L) "Chưa có dữ liệu" else if(state.alarmActive) "Đang bật" else "Đang tắt")
        if(!state.esp32Online) Text("Chờ kết nối lại để nhận số đo mới.",style=MaterialTheme.typography.bodySmall,color=OrangeWarn)
        Text(if(state.environmentAlerts) "Nóng từ ${state.temperatureLimit}°C · Lạnh từ ${state.coldLimit}°C trở xuống." else "Bật Cảnh báo môi trường bên dưới để nhận thông báo vượt ngưỡng.",style=MaterialTheme.typography.bodySmall,color=TextGray,modifier=Modifier.padding(top=8.dp))
    }
}

@Composable
private fun SensorDetail(label: String,value: String) {
    Row(Modifier.fillMaxWidth().padding(top=10.dp),horizontalArrangement=Arrangement.SpaceBetween) {
        Text(label,style=MaterialTheme.typography.bodyMedium,color=TextGray)
        Text(value,style=MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Statistic(label: String, value: String) {
    Column {
        Text(value, style = MaterialTheme.typography.titleLarge, color = Blue600)
        Text(label, style = MaterialTheme.typography.bodySmall, color = TextGray)
    }
}

@Composable
fun EnvironmentConfigDialog(state: SmartHomeState, onDismiss: () -> Unit, onSave: (Boolean, Int, Int, Int) -> Unit) {
    var enabled by rememberSaveable { mutableStateOf(state.environmentAlerts) }
    var temp by rememberSaveable { mutableFloatStateOf(state.temperatureLimit.toFloat()) }
    var cold by rememberSaveable { mutableFloatStateOf(state.coldLimit.toFloat()) }
    var humidity by rememberSaveable { mutableFloatStateOf(state.humidityLimit.toFloat()) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Cảnh báo môi trường") }, text = {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Bật cảnh báo", modifier = Modifier.weight(1f))
                SmartSwitch(enabled, { enabled = it })
            }
            Text("Nóng từ ${temp.roundToInt()}°C", modifier = Modifier.padding(top = 12.dp))
            Slider(temp, { temp = it }, valueRange = 20f..50f, steps = 29, enabled = enabled)
            Text("Lạnh từ ${cold.roundToInt()}°C trở xuống", modifier = Modifier.padding(top = 12.dp))
            Slider(cold, { cold = it }, valueRange = 0f..19f, steps = 18, enabled = enabled)
            Text("Độ ẩm từ ${humidity.roundToInt()}%", modifier = Modifier.padding(top = 12.dp))
            Slider(humidity, { humidity = it }, valueRange = 40f..95f, steps = 54, enabled = enabled)
            Text("Áp dụng khi app nhận dữ liệu mới từ ESP32. Cảnh báo được lưu trong nhật ký và không tự bật còi.", style = MaterialTheme.typography.bodySmall, color = TextGray)
        }
    }, confirmButton = { TextButton(onClick = { onSave(enabled, temp.roundToInt(), humidity.roundToInt(), cold.roundToInt()) }) { Text("Lưu thiết lập") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } })
}
