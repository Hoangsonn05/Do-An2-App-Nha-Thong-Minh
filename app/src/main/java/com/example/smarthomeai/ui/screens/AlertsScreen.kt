package com.example.smarthomeai.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.example.smarthomeai.cloud.CloudDeviceUiBridge
import com.example.smarthomeai.cloud.CloudEventRecord
import com.example.smarthomeai.cloud.CloudMapper
import com.example.smarthomeai.cloud.rememberActiveCloudDeviceBridge
import com.example.smarthomeai.data.*
import com.example.smarthomeai.ui.components.*
import com.example.smarthomeai.ui.theme.*

internal data class ActivityEntry(
    val id: String,
    val title: String,
    val timeLabel: String,
    val timestamp: Long,
    val seq: Long,
    val fromCloud: Boolean
)

internal fun mapCloudEventToAlertType(type: String): AlertType = when {
    type.startsWith("smoke_") -> AlertType.SMOKE
    type in setOf(
        "motion_alarm",
        "proximity_alarm",
        "alarm_started",
        "motion_entry",
        "motion_waiting",
        "motion_home",
        "motion_detected",
        "proximity_detected",
        "alarm_silent"
    ) -> AlertType.MOTION
    type in setOf("servo_overdue", "servo_blocked", "exit_waiting") -> AlertType.DOOR
    else -> AlertType.ENVIRONMENT
}

internal fun mapCloudEventToAlertItem(
    event: CloudEventRecord,
    reviewed: Boolean = false
): AlertItem? {
    if (event.severity != "warn" && event.severity != "critical") return null
    val ts = event.deviceTs?.takeIf { it > 0L } ?: event.receivedAt
    val timeLabel = if (ts > 0L) "${nowString(ts)} · Cloud" else "Cloud"
    return AlertItem(
        type = mapCloudEventToAlertType(event.type),
        title = cloudEventTitle(event.type),
        time = timeLabel,
        id = "cloud:${event.id}",
        timestamp = ts,
        reviewed = reviewed
    )
}

internal fun mergeCloudAlerts(
    localAlerts: List<AlertItem>,
    cloudEvents: List<CloudEventRecord>,
    reviewedCloudAlertIds: Set<String>,
    localEvents: List<DeviceEvent> = emptyList()
): List<AlertItem> {
    if (cloudEvents.isEmpty()) return localAlerts
    val localAlertIds = localAlerts.map { it.id }.toSet()
    val seenStreamSeq = HashSet<Pair<String, Long>>(localAlerts.size + localEvents.size)
    val seenKindSeqTs = HashSet<Triple<String, Long, Long>>(localEvents.size)
    val seenTypeTs = HashSet<Pair<AlertType, Long>>(localAlerts.size)

    for (alert in localAlerts) {
        if (alert.timestamp > 0L) {
            seenTypeTs += alert.type to alert.timestamp
        }
        val colonIdx = alert.id.lastIndexOf(':')
        if (colonIdx > 0 && colonIdx < alert.id.lastIndex) {
            val streamPart = alert.id.substring(0, colonIdx)
            val seqPart = alert.id.substring(colonIdx + 1).toLongOrNull()
            if (seqPart != null && streamPart.isNotBlank()) {
                seenStreamSeq += streamPart to seqPart
                runCatching { CloudMapper.toCloudStream(streamPart) }.getOrNull()?.let { cloudStream ->
                    seenStreamSeq += cloudStream to seqPart
                }
            }
        }
    }

    for (local in localEvents) {
        val belongsToAlert = local.id in localAlertIds ||
            (local.incidentKey != null && local.incidentKey in localAlertIds)
        if (!belongsToAlert) continue
        seenStreamSeq += local.stream to local.seq
        runCatching { CloudMapper.toCloudStream(local.stream) }.getOrNull()?.let { cloudStream ->
            seenStreamSeq += cloudStream to local.seq
        }
        if (local.timestamp > 0L) {
            seenKindSeqTs += Triple(local.kind, local.seq, local.timestamp)
        }
    }

    val cloudAlerts = ArrayList<AlertItem>(cloudEvents.size)
    for (event in cloudEvents) {
        if ((event.stream to event.seq) in seenStreamSeq) continue
        val deviceTs = event.deviceTs?.takeIf { it > 0L }
        if (deviceTs != null && Triple(event.type, event.seq, deviceTs) in seenKindSeqTs) continue
        val item = mapCloudEventToAlertItem(
            event = event,
            reviewed = "cloud:${event.id}" in reviewedCloudAlertIds
        ) ?: continue
        if (item.id in localAlertIds) continue
        if (deviceTs != null && (item.type to deviceTs) in seenTypeTs) continue
        cloudAlerts += item
    }
    if (cloudAlerts.isEmpty()) return localAlerts
    return (cloudAlerts + localAlerts)
        .distinctBy { it.id }
        .sortedByDescending { it.timestamp }
}

internal fun mergeActivityEntries(
    localEvents: List<DeviceEvent>,
    cloudEvents: List<CloudEventRecord>
): List<ActivityEntry> {
    if (cloudEvents.isEmpty()) {
        return localEvents.sortedByDescending { it.seq }.take(40).map { event ->
            ActivityEntry(
                id = event.id,
                title = event.title,
                timeLabel = event.timeLabel,
                timestamp = event.timestamp,
                seq = event.seq,
                fromCloud = false
            )
        }
    }

    val seenIds = HashSet<String>(localEvents.size + cloudEvents.size)
    val seenStreamSeq = HashSet<Pair<String, Long>>(localEvents.size + cloudEvents.size)
    val seenKindSeqTs = HashSet<Triple<String, Long, Long>>(localEvents.size + cloudEvents.size)
    val merged = ArrayList<ActivityEntry>(localEvents.size + cloudEvents.size)

    for (local in localEvents) {
        seenIds += local.id
        seenStreamSeq += local.stream to local.seq
        runCatching { CloudMapper.toCloudStream(local.stream) }.getOrNull()?.let { cloudStream ->
            seenStreamSeq += cloudStream to local.seq
        }
        if (local.timestamp > 0L) {
            seenKindSeqTs += Triple(local.kind, local.seq, local.timestamp)
        }
        merged += ActivityEntry(
            id = local.id,
            title = local.title,
            timeLabel = local.timeLabel,
            timestamp = local.timestamp,
            seq = local.seq,
            fromCloud = false
        )
    }

    for (cloud in cloudEvents) {
        if (cloud.id in seenIds) continue
        if ((cloud.stream to cloud.seq) in seenStreamSeq) continue
        val deviceTs = cloud.deviceTs?.takeIf { it > 0L }
        if (deviceTs != null && Triple(cloud.type, cloud.seq, deviceTs) in seenKindSeqTs) continue
        seenIds += cloud.id
        seenStreamSeq += cloud.stream to cloud.seq
        val ts = deviceTs ?: cloud.receivedAt
        val timeLabel = if (ts > 0L) "${nowString(ts)} · Cloud" else "Cloud"
        merged += ActivityEntry(
            id = "cloud:${cloud.id}",
            title = cloudEventTitle(cloud.type),
            timeLabel = timeLabel,
            timestamp = ts,
            seq = cloud.seq,
            fromCloud = true
        )
    }

    return merged
        .sortedWith(
            compareByDescending<ActivityEntry> { it.timestamp }
                .thenByDescending { it.seq }
        )
        .take(40)
}

@Composable
fun AlertsScreen(state: SmartHomeState, onReview: (String) -> Unit, onReviewAll: () -> Unit, onNavigate: (String) -> Unit, selectedAlert: String? = null,
                 deviceBridge: CloudDeviceUiBridge? = rememberActiveCloudDeviceBridge()) {
    val cloudSnapshot = if (deviceBridge != null) {
        deviceBridge.cloudSnapshot.collectAsState().value
    } else {
        null
    }
    val cloudEvents = if (!state.esp32Online) cloudSnapshot?.recentEvents.orEmpty() else emptyList()
    var reviewedCloudAlertIds by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val reviewedCloudSet = remember(reviewedCloudAlertIds) { reviewedCloudAlertIds.toSet() }
    var onlyUnread by rememberSaveable { mutableStateOf(false) }
    var category by rememberSaveable { mutableStateOf<AlertType?>(null) }
    var expandedIncident by rememberSaveable { mutableStateOf<String?>(null) }
    var showFilter by remember { mutableStateOf(false) }
    var showActivity by rememberSaveable { mutableStateOf(false) }
    val categories = listOf(null to "Mọi loại", AlertType.STRANGER to "Người lạ", AlertType.MOTION to "Chuyển động", AlertType.DOOR to "Cửa", AlertType.ENVIRONMENT to "Môi trường", AlertType.SMOKE to "Khói / Khí gas")
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(selectedAlert) {
        if (selectedAlert != null) {
            onlyUnread = false
            category = null
            showActivity = false
            listState.scrollToItem(0)
        }
    }
    val allAlerts = remember(state.alerts, state.deviceEvents, cloudEvents, reviewedCloudSet) {
        mergeCloudAlerts(state.alerts, cloudEvents, reviewedCloudSet, state.deviceEvents)
    }
    val unreadCount = allAlerts.count { !it.reviewed }
    val alerts = allAlerts.filter { (!onlyUnread || !it.reviewed) && (category == null || it.type == category) }
        .sortedByDescending { it.id == selectedAlert }
    val activityEntries = remember(state.deviceEvents, cloudEvents) {
        mergeActivityEntries(state.deviceEvents, cloudEvents)
    }
    AppPage("Nhật ký", "", "alerts", onNavigate, unreadAlerts = unreadCount, listState = listState) {
        state.syncMessage?.let { message -> item { Text(message,style=MaterialTheme.typography.bodySmall,color=OrangeWarn) } }
        item {
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                FilterChip(!showActivity,{showActivity=false},label={Text("Cảnh báo")})
                FilterChip(showActivity,{showActivity=true},label={Text("Hoạt động")})
            }
        }
        if(showActivity) {
            if(activityEntries.isEmpty()) item {EmptyHint("Chưa có hoạt động được đồng bộ từ ESP32.")}
            items(activityEntries,key={it.id}) {entry ->
                WhiteCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(entry.title,style=MaterialTheme.typography.bodyMedium,modifier=Modifier.weight(1f))
                        if (entry.fromCloud) {
                            StatusPill("Cloud", GreenOk, GreenSoft)
                        }
                    }
                    Text(entry.timeLabel,style=MaterialTheme.typography.bodySmall,color=TextGray)
                }
            }
        }
        if(!showActivity) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("$unreadCount chưa kiểm tra", style = MaterialTheme.typography.bodyMedium, color = TextGray, modifier = Modifier.weight(1f))
                TextButton(
                    onClick = {
                        val cloudIds = allAlerts.map { it.id }.filter { it.startsWith("cloud:") }
                        if (cloudIds.isNotEmpty()) {
                            reviewedCloudAlertIds = (reviewedCloudAlertIds + cloudIds).distinct()
                        }
                        if (state.alerts.any { !it.reviewed }) {
                            onReviewAll()
                        }
                    },
                    enabled = allAlerts.any { !it.reviewed }
                ) { Text("Đánh dấu tất cả") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(onlyUnread, { onlyUnread = !onlyUnread }, label = { Text("Chưa kiểm tra") })
                Box {
                    OutlinedButton(onClick = { showFilter = true }) {
                        Icon(Icons.Default.FilterList, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                        Text(categories.firstOrNull { it.first == category }?.second ?: "Mọi loại")
                    }
                    DropdownMenu(showFilter, { showFilter = false }) {
                        categories.forEach { (type, label) -> DropdownMenuItem(text = { Text(label) }, onClick = { category = type; showFilter = false }) }
                    }
                }
            }
        }
        if(alerts.isEmpty()) item { EmptyHint(if(allAlerts.isEmpty()) "Chưa có cảnh báo." else "Không có cảnh báo phù hợp.") }
        items(alerts, key = { it.id }) { alert ->
            WhiteCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(when(alert.type) { AlertType.STRANGER -> Icons.Default.PersonSearch; AlertType.DOOR -> Icons.Default.MeetingRoom; AlertType.ENVIRONMENT -> Icons.Default.Thermostat; AlertType.SMOKE -> Icons.Default.WarningAmber; else -> Icons.Default.Sensors },
                        null, tint = if(alert.reviewed) TextGray else if(alert.type == AlertType.SMOKE) RedAlert else OrangeWarn, modifier = Modifier.padding(top = 2.dp).size(24.dp))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        if (alert.id == selectedAlert) Text("Sự kiện từ thông báo", color = Blue600, style = MaterialTheme.typography.labelMedium)
                        Text(alert.title, style = MaterialTheme.typography.bodyMedium)
                        Text(alert.time, style = MaterialTheme.typography.bodySmall, color = TextGray)
                    }
                }
                if(alert.imagePath != null) EvidencePhoto(alert.imagePath)
                alert.incidentKey?.let { key ->
                    TextButton(onClick={expandedIncident=if(expandedIncident==key) null else key}) {
                        Text(if(expandedIncident==key) "Thu gọn diễn biến" else "Xem diễn biến")
                    }
                    if(expandedIncident==key) {
                        state.deviceEvents.filter { it.incidentKey==key }.sortedBy { it.seq }.forEach { event ->
                            Column(Modifier.padding(start=12.dp,top=8.dp,bottom=4.dp)) {
                                Text(event.title,style=MaterialTheme.typography.bodyMedium)
                                Text(event.timeLabel,style=MaterialTheme.typography.bodySmall,color=TextGray)
                            }
                        }
                        Text("Ghi trên ESP32. Chỉ có ảnh khi camera điện thoại được mở.",style=MaterialTheme.typography.bodySmall,color=TextGray)
                    }
                }
                if(alert.reviewed) Text("Đã kiểm tra", style = MaterialTheme.typography.bodySmall, color = TextGray, modifier = Modifier.padding(start = 36.dp, top = 10.dp))
                else TextButton(
                    onClick = {
                        if (alert.id.startsWith("cloud:")) {
                            if (alert.id !in reviewedCloudAlertIds) {
                                reviewedCloudAlertIds = reviewedCloudAlertIds + alert.id
                            }
                        } else {
                            onReview(alert.id)
                        }
                    },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Icon(Icons.Default.Done, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Đã kiểm tra")
                }
            }
        }
        }
    }
}
@Composable
private fun EvidencePhoto(path: String) {
    var image by remember(path) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(path) {
        image = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            BitmapFactory.decodeFile(path)?.asImageBitmap()
        }
    }
    Spacer(Modifier.height(14.dp))
    image?.let { Image(it, "Ảnh khuôn mặt tại thời điểm cảnh báo", Modifier.fillMaxWidth().height(190.dp), contentScale = ContentScale.Fit) }
        ?: Text("Ảnh không còn khả dụng.", style = MaterialTheme.typography.bodySmall, color = TextGray)
}
