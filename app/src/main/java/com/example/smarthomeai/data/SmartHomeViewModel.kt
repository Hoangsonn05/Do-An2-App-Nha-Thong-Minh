package com.example.smarthomeai.data

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.smarthomeai.cloud.CloudCommandCoordinator
import com.example.smarthomeai.cloud.CloudCommandOutcome
import com.example.smarthomeai.cloud.CloudCommandType
import com.example.smarthomeai.cloud.CloudComponents
import com.example.smarthomeai.cloud.CloudDeviceSnapshot
import com.example.smarthomeai.cloud.CloudDeviceUiBridge
import com.example.smarthomeai.cloud.CloudDeviceUiBridgeRegistry
import com.example.smarthomeai.cloud.CloudEventRecord
import com.example.smarthomeai.cloud.CloudFallbackObserver
import com.example.smarthomeai.cloud.CloudFoundationFactory
import com.example.smarthomeai.cloud.CloudGatewaySync
import com.example.smarthomeai.cloud.CloudHomeManager
import com.example.smarthomeai.cloud.CloudSessionSyncEvaluator
import com.example.smarthomeai.cloud.CloudStatus
import com.example.smarthomeai.cloud.CloudUiBridgeRegistry
import com.example.smarthomeai.cloud.CloudUiState
import com.example.smarthomeai.cloud.DataSourceResolver
import com.example.smarthomeai.cloud.EventSeverity
import com.example.smarthomeai.cloud.GatewaySyncUiState
import com.example.smarthomeai.cloud.toGatewayInput
import com.example.smarthomeai.ui.components.cloudEventTitle
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.Collections

internal class CloudCriticalAlertTracker(
    private val maxTrackedIds: Int = MAX_TRACKED_CLOUD_ALERT_IDS
) {
    private var baselinePending: Boolean = true
    private val notifiedEventIds = LinkedHashSet<String>()

    @Synchronized
    fun markBaselinePending() {
        baselinePending = true
    }

    @Synchronized
    fun resetSession() {
        baselinePending = true
        notifiedEventIds.clear()
    }

    @Synchronized
    fun clear() {
        baselinePending = true
        notifiedEventIds.clear()
    }

    @Synchronized
    fun selectNewAlerts(
        events: List<CloudEventRecord>,
        esp32Online: Boolean,
        notifyEnabled: Boolean,
        smokeAlertsEnabled: Boolean
    ): List<CloudEventRecord> {
        if (esp32Online) {
            baselinePending = true
            return emptyList()
        }
        if (baselinePending) {
            events.forEach { rememberIdLocked(it.id) }
            baselinePending = false
            return emptyList()
        }
        if (!notifyEnabled || events.isEmpty()) return emptyList()
        val selected = mutableListOf<CloudEventRecord>()
        for (event in events) {
            if (event.severity != EventSeverity.CRITICAL.wireValue) continue
            if (event.id in notifiedEventIds) continue
            if (event.type.startsWith("smoke_") && !smokeAlertsEnabled) continue
            rememberIdLocked(event.id)
            selected += event
        }
        return selected
    }

    private fun rememberIdLocked(id: String) {
        if (notifiedEventIds.size >= maxTrackedIds) {
            val oldest = notifiedEventIds.firstOrNull()
            if (oldest != null) {
                notifiedEventIds.remove(oldest)
            }
        }
        notifiedEventIds.add(id)
    }

    companion object {
        const val MAX_TRACKED_CLOUD_ALERT_IDS: Int = 200
    }
}

class SmartHomeViewModel internal constructor(
    app: Application,
    cloudComponents: CloudComponents
) : AndroidViewModel(app) {
    constructor(app: Application) : this(app, CloudFoundationFactory.create(app))

    private data class CloudControlTarget(
        val uid: String,
        val homeId: String,
        val deviceId: String,
        val effectiveMode: HomeMode,
        val monitoring: Boolean,
        val smokeAlert: Boolean?,
        val smokePpm: Int?
    )

    private val storage = Storage(app)
    private val notifier = Notifier(app)
    private val auth = AuthRepository(app)
    private val network = Mutex()
    private val cloudCommandMutex = Mutex()
    private val _state = MutableStateFlow(storage.load().copy(userEmail = auth.currentEmail))
    val state = _state.asStateFlow()
    private val _loggedIn = MutableStateFlow(auth.isSignedIn())
    val loggedIn = _loggedIn.asStateFlow()
    val firebaseConfigured get() = auth.configured
    private val cloudManager = CloudHomeManager(viewModelScope, cloudComponents.session, cloudComponents.repository, singleHomeMode = true)
    val cloudState: StateFlow<CloudUiState> = cloudManager.state
    private val gatewayInputFlow = _state
        .map { it.toGatewayInput() }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
    private val gatewaySync: CloudGatewaySync? = cloudComponents.deviceRepository?.let { deviceRepo ->
        CloudGatewaySync(
            scope = viewModelScope,
            cloudStateFlow = cloudManager.state,
            gatewayInputFlow = gatewayInputFlow,
            deviceRepository = deviceRepo,
            workContext = Dispatchers.IO
        )
    }
    private val esp32OnlineFlow = _state
        .map { it.esp32Online }
        .distinctUntilChanged()
    private val cloudFallbackObserver: CloudFallbackObserver? = cloudComponents.deviceRepository?.let { deviceRepo ->
        CloudFallbackObserver(
            scope = viewModelScope,
            cloudStateFlow = cloudManager.state,
            esp32OnlineFlow = esp32OnlineFlow,
            deviceRepository = deviceRepo,
            debounceMs = CloudFallbackObserver.FAST_FALLBACK_DEBOUNCE_MS,
            workContext = Dispatchers.IO
        )
    }
    private val cloudCommandCoordinator: CloudCommandCoordinator? =
        cloudComponents.deviceRepository?.let { CloudCommandCoordinator(it) }
    private val activeCloudCommandJobs = Collections.synchronizedSet(mutableSetOf<Job>())
    private val deviceUiBridge: CloudDeviceUiBridge? = if (gatewaySync != null || cloudFallbackObserver != null) {
        object : CloudDeviceUiBridge {
            override val gatewaySync: StateFlow<GatewaySyncUiState> =
                this@SmartHomeViewModel.gatewaySync?.gatewaySync
                    ?: MutableStateFlow(GatewaySyncUiState()).asStateFlow()

            override val cloudSnapshot: StateFlow<CloudDeviceSnapshot?> =
                cloudFallbackObserver?.cloudSnapshot
                    ?: MutableStateFlow<CloudDeviceSnapshot?>(null).asStateFlow()

            override fun retrySync() {
                this@SmartHomeViewModel.gatewaySync?.retrySync()
                cloudFallbackObserver?.retry()
            }
        }
    } else {
        null
    }
    val cloudSnapshot: StateFlow<CloudDeviceSnapshot?> =
        deviceUiBridge?.cloudSnapshot ?: MutableStateFlow<CloudDeviceSnapshot?>(null).asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val cloudControlReady: StateFlow<Boolean> = combine(
        _loggedIn,
        esp32OnlineFlow,
        cloudManager.state.map {
            it.status == CloudStatus.READY &&
                !it.currentUid.isNullOrBlank() &&
                !it.selectedHomeId.isNullOrBlank()
        }.distinctUntilChanged(),
        cloudSnapshot
    ) { isLoggedIn, esp32Online, cloudReady, snapshot ->
        if (!isLoggedIn || esp32Online || !cloudReady || snapshot == null) null else snapshot
    }.transformLatest { snapshot ->
        if (snapshot == null) {
            emit(false)
            return@transformLatest
        }
        val now = System.currentTimeMillis()
        val resolved = DataSourceResolver.resolve(
            esp32Online = false,
            localLastSeen = _state.value.lastSeen,
            snapshot = snapshot,
            nowMs = now
        )
        val deviceState = snapshot.deviceState
        if (!resolved.canRemoteControl || deviceState == null) {
            emit(false)
            return@transformLatest
        }
        emit(true)
        val remainingMs = (deviceState.receivedAt + DataSourceResolver.DEVICE_CONTROL_FRESH_MS + 1L) - now
        if (remainingMs > 0L) {
            delay(remainingMs)
        }
        emit(false)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _reauthRequired = MutableStateFlow(false)
    val reauthRequired: StateFlow<Boolean> = _reauthRequired.asStateFlow()
    private var observedCloudUid: String? = null
    private var lastSample = 0L
    private var lastMotionAlert = 0L
    private var lastProximityAlert = 0L
    private var overdueHandled = false
    private var environmentGate = EnvironmentEvents()
    private val smokeCoordinator = SmokeVentilationCoordinator()
    private val cloudAlertTracker = CloudCriticalAlertTracker()
    private var clockSyncedBoot = ""
    private val faceAccess = com.example.smarthomeai.face.FaceAccessSession()

    init {
        CloudUiBridgeRegistry.register(cloudManager)
        deviceUiBridge?.let { CloudDeviceUiBridgeRegistry.register(it) }
        viewModelScope.launch {
            combine(
                _loggedIn,
                cloudManager.state.map { it.status to it.currentUid }.distinctUntilChanged()
            ) { isLoggedIn, (status, uid) ->
                Triple(isLoggedIn, status, uid)
            }.distinctUntilChanged().collect { (isLoggedIn, status, uid) ->
                val decision = CloudSessionSyncEvaluator.evaluate(
                    firebaseConfigured = auth.configured,
                    localLoggedIn = isLoggedIn,
                    prevObservedUid = observedCloudUid,
                    cloudStatus = status,
                    cloudUid = uid
                )
                observedCloudUid = decision.nextObservedUid
                _reauthRequired.value = decision.shouldRequireReauth
                cloudManager.setReauthRequired(decision.shouldRequireReauth)
                if (decision.shouldRefreshUserEmail) {
                    val freshEmail = auth.currentEmail
                    if (!freshEmail.isNullOrBlank()) {
                        _state.update { it.copy(userEmail = freshEmail) }
                    }
                }
                if (!isLoggedIn || status != CloudStatus.READY) {
                    cancelCloudCommandJobs()
                }
            }
        }
        viewModelScope.launch {
            esp32OnlineFlow.collect { online ->
                if (online) {
                    cancelCloudCommandJobs()
                    cloudAlertTracker.markBaselinePending()
                }
            }
        }
        viewModelScope.launch {
            cloudSnapshot.collect { snapshot ->
                val current = _state.value
                if (current.esp32Online || snapshot == null) {
                    cloudAlertTracker.markBaselinePending()
                    return@collect
                }
                if (snapshot.loading) return@collect
                val alertsToNotify = cloudAlertTracker.selectNewAlerts(
                    events = snapshot.recentEvents,
                    esp32Online = false,
                    notifyEnabled = current.notifyEnabled,
                    smokeAlertsEnabled = current.smokeAlertsEnabled
                )
                alertsToNotify.forEach { event ->
                    notifier.notify(
                        cloudEventTitle(event.type),
                        "Cảnh báo từ xa qua Cloud · Chạm để xem Nhật ký.",
                        "cloud:${event.id}"
                    )
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) { val saved = storage.samples(); _state.update { it.copy(samples = (saved + it.samples).distinctBy { p -> p.timestamp }.sortedBy { p -> p.timestamp }) } }
        viewModelScope.launch(Dispatchers.IO) {
            _state.collectLatest { delay(500); storage.save(it) }
        }
        viewModelScope.launch(Dispatchers.IO) {
            while(isActive) {
                if (_loggedIn.value) network.withLock { if(_loggedIn.value) refreshLocked() }
                delay(1_000)
            }
        }
    }
    fun login(email: String, password: String, onResult: (String?) -> Unit) {
        if (email.isBlank() || password.isBlank()) { onResult("Vui lòng nhập email và mật khẩu"); return }
        if (!auth.configured) { finishLogin(email.trim()); onResult(null); return }
        auth.login(email.trim(), password) { error ->
            if (error == null) finishLogin(auth.currentEmail ?: email.trim())
            onResult(error)
        }
    }
    fun register(email: String, password: String, onResult: (String?) -> Unit) {
        if (email.isBlank() || password.length < 6) { onResult("Nhập email và mật khẩu ít nhất 6 ký tự"); return }
        if (!auth.configured) { finishLogin(email.trim()); onResult(null); return }
        auth.register(email.trim(), password) { error ->
            if (error == null) finishLogin(auth.currentEmail ?: email.trim())
            onResult(error)
        }
    }
    fun loginWithGoogle(activity: Activity, done: (String?) -> Unit) {
        if (!auth.configured) { done("Chưa cấu hình đăng nhập Google"); return }
        auth.signInWithGoogle(activity) { error ->
            if(error == null) finishLogin(auth.currentEmail ?: "Google")
            done(error)
        }
    }
    private fun finishLogin(email: String) {
        cloudAlertTracker.resetSession()
        _reauthRequired.value = false
        cloudManager.setReauthRequired(false)
        _state.update { it.copy(userEmail = email) }; _loggedIn.value = true; refresh()
    }
    fun logout() {
        cancelCloudCommandJobs()
        cloudAlertTracker.resetSession()
        verifyLiveFace(null)
        observedCloudUid = null
        _reauthRequired.value = false
        cloudManager.onSignedOut()
        auth.signOut()
        _loggedIn.value = false
        _state.update {
            it.copy(
                userEmail = null,
                esp32Online = false,
                commands = emptyMap(),
                modeBusy = false,
                ventilationBusy = false,
                clothesBusy = false,
                faceDoorMessage = null
            )
        }
    }

    fun selectCloudHome(homeId: String) = cloudManager.selectHome(homeId)
    fun createCloudHome(name: String) = cloudManager.createHome(name)
    fun leaveSelectedCloudHome() = cloudManager.leaveSelectedHome()
    fun removeCloudMember(memberUid: String) = cloudManager.removeMember(memberUid)
    fun retryCloud() = cloudManager.retry()
    fun dismissCloudFeedback() = cloudManager.dismissFeedback()

    override fun onCleared() {
        cancelCloudCommandJobs()
        deviceUiBridge?.let { CloudDeviceUiBridgeRegistry.unregister(it) }
        cloudFallbackObserver?.clear()
        gatewaySync?.clear()
        CloudUiBridgeRegistry.unregister(cloudManager)
        cloudManager.clear()
        super.onCleared()
    }

    fun refresh() { viewModelScope.launch(Dispatchers.IO) { network.withLock { if(_loggedIn.value) refreshLocked() } } }
    private fun refreshLocked(): SensorData? {
        val s = _state.value
        val data = Esp32Client.readSensor(s.esp32Ip,s.deviceKey)
        if(data == null) _state.update { it.copy(esp32Online=false,connectionMessage=Esp32Client.lastError ?: "Không nhận được dữ liệu ESP32.") }
        else {
            val autoPlan = applySensor(data)
            data.security?.let { security ->
                val boot = "${security.stream}:${security.boot}"
                if(!data.clockReady && clockSyncedBoot != boot && Esp32Client.syncClock(s.esp32Ip,s.deviceKey)) clockSyncedBoot = boot
                syncEventsLocked(security)
            }
            if (autoPlan.alertTitle != null && !smokeCoordinator.hasEventAlertInCurrentEpisode) {
                smokeCoordinator.onSensorAlertEmitted()
                addAlert(AlertType.SMOKE, autoPlan.alertTitle)
            }
            if (autoPlan.hasCommands) {
                return executeAutoVentilationLocked(autoPlan) ?: data
            }
        }
        return data
    }
    private fun executeAutoVentilationLocked(plan: AutoVentilationPlan): SensorData? {
        val s = _state.value
        val windowSent = if (plan.openWindow) Esp32Client.sendWindow(s.esp32Ip, true, s.deviceKey) else false
        val fanSent = if (plan.turnOnFan) Esp32Client.sendFan(s.esp32Ip, true, s.deviceKey) else false
        val lastErr = Esp32Client.lastError
        val refreshed = Esp32Client.readSensor(s.esp32Ip, s.deviceKey)
        val actionTitle = when {
            plan.openWindow && plan.turnOnFan -> "Có khói vượt ngưỡng · Tự động mở cửa sổ và bật quạt"
            plan.openWindow -> "Có khói vượt ngưỡng · Tự động mở cửa sổ"
            else -> "Có khói vượt ngưỡng · Tự động bật quạt"
        }
        val anySent = windowSent || fanSent
        val statusMsg = if (anySent) actionTitle else lastErr ?: "Chưa gửi được lệnh thông gió tự động."
        _state.update { current ->
            current.copy(
                light = refreshed?.light ?: current.light,
                doorOpen = refreshed?.door ?: current.doorOpen,
                alarm = refreshed?.alarm ?: current.alarm,
                security = refreshed?.security ?: current.security,
                hardware = refreshed?.hardware ?: current.hardware,
                lastSeen = if (refreshed != null) System.currentTimeMillis() else current.lastSeen,
                ventilationMessage = statusMsg,
                logs = if (anySent) (listOf(LogItem("smoke", actionTitle, nowString())) + current.logs).take(200) else current.logs
            )
        }
        return refreshed
    }
    private fun syncEventsLocked(security: SecurityStatus) {
        val s = _state.value
        val cursor = if(s.eventStream == security.stream) s.eventCursor else 0L
        val batch = Esp32Client.readEvents(s.esp32Ip,cursor,s.deviceKey)
        if(batch == null || batch.stream != security.stream) {
            _state.update { it.copy(syncMessage=Esp32Client.lastError ?: "Chưa đồng bộ được nhật ký thiết bị.") }; return
        }
        val fresh = batch.events.filter { it.seq > cursor && s.deviceEvents.none { old -> old.id == it.id } }
        val events = mergeDeviceEvents(s.deviceEvents, fresh)
        val mergedAutoVentIds = fresh.filter { event ->
            event.kind == "smoke_auto_vent" &&
                events.any { prev -> prev.kind == "smoke_detected" && prev.stream == event.stream &&
                    prev.boot == event.boot && prev.seq + 1 == event.seq }
        }.map { it.id }.toSet()
        val eventAlerts = fresh.mapNotNull { event ->
            if (event.id in mergedAutoVentIds) return@mapNotNull null
            if (smokeCoordinator.shouldSuppressSmokeHazardEventAlert(event.kind)) return@mapNotNull null
            val type = when (event.kind) {
                "motion_home", "motion_waiting" -> AlertType.MOTION
                "rain_started", "rain_cleared" -> AlertType.ENVIRONMENT
                "servo_overdue", "servo_blocked", "exit_waiting" -> AlertType.DOOR
                "smoke_detected", "smoke_auto_vent", "smoke_cleared" -> AlertType.SMOKE
                else -> return@mapNotNull null
            }
            val title = when (event.kind) {
                "rain_started" -> if (fresh.any { it.kind == "clothes_rain_retract" && it.boot == event.boot &&
                    it.seq == event.seq + 1 }) "Trời bắt đầu mưa · Giàn phơi đã thu vào" else "Trời bắt đầu mưa"
                "rain_cleared" -> "Trời đã tạnh mưa"
                "smoke_detected" -> if (fresh.any { it.kind == "smoke_auto_vent" && it.boot == event.boot &&
                    it.seq == event.seq + 1 }) "Phát hiện khói vượt ngưỡng · Đã mở cửa sổ và bật quạt" else event.title
                "smoke_cleared" -> "Nồng độ khói đã về mức an toàn"
                else -> event.title
            }
            AlertItem(type, title, event.timeLabel, id = event.id, timestamp = event.timestamp)
        }
        smokeCoordinator.onSmokeEventsSynced(fresh.map { it.kind })
        _state.update {
            val incidents = mergeIncidentAlerts(it.alerts, fresh, events)
            it.copy(deviceEvents = events,
                alerts = (eventAlerts.asReversed() + incidents).distinctBy { alert -> alert.id }.take(100),
                eventStream = batch.stream, eventCursor = batch.next - 1,
                syncMessage = if (cursor < batch.oldest - 1) "ESP32 chỉ giữ 64 sự kiện gần nhất; một phần lịch sử cũ không còn trên thiết bị." else null,
                logs = (fresh.asReversed().map { e ->
                    val logKind = when {
                        e.kind.startsWith("motion_") -> "motion"
                        e.kind.startsWith("smoke_") || e.kind.startsWith("window_") || e.kind.startsWith("fan_") -> "smoke"
                        else -> "esp32"
                    }
                    LogItem(logKind, e.title, e.timeLabel)
                } + it.logs).take(200))
        }
        if (fresh.isNotEmpty()) cleanupEvidence()
        if (_state.value.notifyEnabled) {
            val currentIds = fresh.filter { it.boot == security.boot }.map { it.id }.toSet()
            eventAlerts.filter {
                it.id in currentIds && (it.type != AlertType.SMOKE || _state.value.smokeAlertsEnabled)
            }.forEach(::notifyAlert)
            val incidentKeys = fresh.filter {
                it.boot == security.boot && it.kind in setOf("motion_alarm", "proximity_alarm", "motion_entry", "alarm_silent")
            }.mapNotNull { it.incidentKey }.distinct()
            _state.value.alerts.filter { it.id in incidentKeys }.forEach(::notifyAlert)
        }
    }
    fun setDevice(type: DeviceType, on: Boolean) {
        val s = _state.value
        if (s.esp32Online) {
            if(!_loggedIn.value || s.modeBusy || s.ruleBusy || s.alarmSettingsBusy || s.mode == HomeMode.AWAY || s.security?.protecting == true || s.commands[type]?.phase == CommandPhase.SENDING) return
            _state.update { it.copy(commands=it.commands + (type to DeviceCommand(CommandPhase.SENDING,"Đang gửi lệnh…"))) }
            viewModelScope.launch(Dispatchers.IO) { network.withLock { if(_loggedIn.value) commandLocked(type,on) } }
            return
        }

        val target = activeCloudControlTarget() ?: return
        if (s.modeBusy || s.ruleBusy || s.alarmSettingsBusy ||
            target.effectiveMode == HomeMode.AWAY || target.monitoring ||
            s.commands[type]?.phase == CommandPhase.SENDING
        ) return

        val cmdType = when (type) {
            DeviceType.LIGHT -> CloudCommandType.LIGHT_SET
            DeviceType.DOOR -> CloudCommandType.DOOR_SET
            DeviceType.ALARM -> CloudCommandType.ALARM_SET
        }
        _state.update {
            it.copy(commands = it.commands + (type to DeviceCommand(CommandPhase.SENDING, "Đang gửi lệnh qua Cloud…")))
        }
        launchCloudCommand {
            cloudCommandMutex.withLock {
                var resultApplied = false
                try {
                    if (!_loggedIn.value || _state.value.esp32Online) return@withLock
                    val coordinator = cloudCommandCoordinator ?: return@withLock
                    val outcome = coordinator.execute(
                        uid = target.uid,
                        homeId = target.homeId,
                        deviceId = target.deviceId,
                        type = cmdType,
                        params = mapOf("on" to on)
                    )
                    val (ok, message) = formatCloudOutcome(outcome)
                    val actionDesc = if (ok) {
                        if (type == DeviceType.ALARM) {
                            if (on) "Bật thử còi qua Cloud" else "Tắt còi qua Cloud"
                        } else if (on) {
                            "Bật / Mở (Cloud)"
                        } else {
                            "Tắt / Đóng (Cloud)"
                        }
                    } else {
                        "Chưa xác nhận (Cloud)"
                    }
                    resultApplied = true
                    _state.update { current ->
                        current.copy(
                            commands = current.commands + (
                                type to DeviceCommand(
                                    if (ok) CommandPhase.SUCCESS else CommandPhase.ERROR,
                                    message
                                )
                            ),
                            logs = (listOf(
                                LogItem(type.key, "${current.deviceLabel(type)}: $actionDesc", nowString())
                            ) + current.logs).take(200)
                        )
                    }
                } finally {
                    if (!resultApplied) {
                        _state.update { current ->
                            if (current.commands[type]?.phase == CommandPhase.SENDING) {
                                current.copy(commands = current.commands - type)
                            } else {
                                current
                            }
                        }
                    }
                }
            }
        }
    }
    private fun commandLocked(type: DeviceType, on: Boolean): Boolean {
        _state.update { it.copy(commands=it.commands + (type to DeviceCommand(CommandPhase.SENDING,"Đang chờ ESP32 xác nhận…"))) }
        val s = _state.value
        val accepted = Esp32Client.sendCommand(s.esp32Ip,type.key,on,s.deviceKey)
        val error = Esp32Client.lastError
        val data = refreshLocked()
        val reported = when(type) { DeviceType.LIGHT -> data?.light; DeviceType.DOOR -> data?.door; DeviceType.ALARM -> data?.alarm }
        val ok = accepted && reported == on
        val message = if(ok) {
            if(type==DeviceType.ALARM) alarmCommandFeedback(on,data?.hardware?.nearObject==true && data.hardware.proximityAlarmEnabled!=false,if (data?.security?.demoModes == true) 3 else data?.hardware?.alarmSettings?.durationSeconds ?: 60) else "ESP32 đã xác nhận"
        } else error ?: "Chưa xác nhận được trạng thái. Kiểm tra thiết bị rồi thử lại."
        _state.update { it.copy(commands=it.commands + (type to DeviceCommand(if(ok) CommandPhase.SUCCESS else CommandPhase.ERROR,message)),
            logs=(listOf(LogItem(type.key,"${s.deviceLabel(type)}: ${if(ok && type==DeviceType.ALARM) message else if(ok) (if(on) "Bật / Mở" else "Tắt / Đóng") else "Chưa xác nhận"}",nowString()))+it.logs).take(200)) }
        return ok
    }
    fun setMode(mode: HomeMode) {
        val s = _state.value
        if (s.esp32Online) {
            if(mode != HomeMode.HOME && s.security?.demoModes != true) {
                _state.update {it.copy(modeMessage="Nạp firmware bản demo để dùng chế độ Ra ngoài.")};return
            }
            if(!_loggedIn.value || s.modeBusy || s.ruleBusy || s.alarmSettingsBusy || s.commands.values.any { it.phase == CommandPhase.SENDING }) return
            if(s.security == null) {
                _state.update { it.copy(modeMessage="Cần kết nối firmware ESP32 v3 để sử dụng chế độ tự động.") }; return
            }
            _state.update { it.copy(modeBusy=true,modeMessage="Đang áp dụng ${mode.label.lowercase()}…") }
            viewModelScope.launch(Dispatchers.IO) {
                network.withLock {
                    try { if(_loggedIn.value) applyModeLocked(mode) }
                    finally { _state.update { it.copy(modeBusy=false) } }
                }
            }
            return
        }

        if (!_loggedIn.value || s.modeBusy || s.ruleBusy || s.alarmSettingsBusy || s.commands.values.any { it.phase == CommandPhase.SENDING }) return
        val target = activeCloudControlTarget()
        if (target == null) {
            _state.update { it.copy(modeMessage = "Cần kết nối firmware ESP32 v3 để sử dụng chế độ tự động.") }
            return
        }
        if (mode != HomeMode.HOME && mode != HomeMode.AWAY) {
            _state.update { it.copy(modeMessage = "Điều khiển Cloud chỉ hỗ trợ chế độ Ở nhà hoặc Ra ngoài.") }
            return
        }
        _state.update { it.copy(modeBusy = true, modeMessage = "Đang áp dụng ${mode.label.lowercase()} qua Cloud…") }
        launchCloudCommand {
            cloudCommandMutex.withLock {
                try {
                    if (!_loggedIn.value || _state.value.esp32Online) return@withLock
                    val coordinator = cloudCommandCoordinator ?: return@withLock
                    val outcome = coordinator.execute(
                        uid = target.uid,
                        homeId = target.homeId,
                        deviceId = target.deviceId,
                        type = CloudCommandType.MODE_SET,
                        params = mapOf("mode" to mode.name)
                    )
                    val (ok, message) = formatCloudOutcome(outcome)
                    _state.update {
                        it.copy(
                            modeMessage = if (ok) "${mode.label}: $message" else message,
                            logs = if (ok) {
                                (listOf(LogItem("mode", "Chế độ ${mode.label} (Cloud)", nowString())) + it.logs).take(200)
                            } else {
                                it.logs
                            }
                        )
                    }
                } finally {
                    _state.update { it.copy(modeBusy = false) }
                }
            }
        }
    }
    private fun applyModeLocked(mode: HomeMode): Boolean {
        val s = _state.value
        val accepted = Esp32Client.sendMode(s.esp32Ip,mode,s.deviceKey)
        val error = Esp32Client.lastError
        val data = refreshLocked()
        val ok = accepted && data?.security?.mode == mode
        _state.update { it.copy(modeMessage=if(ok) "${mode.label}: ESP32 đã áp dụng" else error ?: "Chưa xác nhận được chế độ. Kiểm tra kết nối rồi thử lại.") }
        return ok
    }
    fun verifyLiveFace(name: String?) {
        faceAccess.observe(name?.takeIf { _loggedIn.value && it in _state.value.registeredUsers },SystemClock.elapsedRealtime())
    }
    fun openDoorForFace(name: String) {
        val s=_state.value
        if(!_loggedIn.value || !s.esp32Online || s.modeBusy || s.ruleBusy || s.clothesBusy || s.alarmSettingsBusy ||
            s.commands.values.any { it.phase==CommandPhase.SENDING } || name !in s.registeredUsers ||
            !faceAccess.canOpen(name,SystemClock.elapsedRealtime())) return
        _state.update { it.copy(modeBusy=true,faceDoorMessage="Đang gửi lệnh mở cửa…") }
        viewModelScope.launch(Dispatchers.IO) { network.withLock {
            try {
                if(!_loggedIn.value || name !in _state.value.registeredUsers || !faceAccess.consume(name,SystemClock.elapsedRealtime())) {
                    _state.update { it.copy(faceDoorMessage="Hãy quét lại khuôn mặt để mở cửa.") };return@withLock
                }
                // Firmware requires HOME before opening when AWAY protection is active.
                val ready=if(_state.value.security?.mode?.let {it!=HomeMode.HOME}==true) applyModeLocked(HomeMode.HOME) else true
                val ok=ready && commandLocked(DeviceType.DOOR,true)
                if (ok) addAlert(AlertType.DOOR, "Cửa mở bằng khuôn mặt · $name", sendNotification = false)
                _state.update { it.copy(faceDoorMessage=if(ok) "Đã mở cửa · $name" else
                    (if(!ready) it.modeMessage else it.commands[DeviceType.DOOR]?.message) ?: "Chưa mở được cửa. Hãy thử lại.") }
            } finally { _state.update { it.copy(modeBusy=false) } }
        } }
    }
    fun setClothesline(retracted: Boolean) = updateClothesline(retracted,null)
    fun setRainRetraction(enabled: Boolean) = updateClothesline(null,enabled)
    fun setWindow(open: Boolean) {
        val s = _state.value
        if (s.esp32Online) {
            if (!_loggedIn.value || s.ventilationBusy || s.modeBusy || s.alarmSettingsBusy) return
            when (val decision = smokeCoordinator.evaluateWindowCommand(s, open)) {
                is ManualVentilationDecision.Rejected -> {
                    _state.update { it.copy(ventilationMessage = decision.reason) }
                    return
                }
                ManualVentilationDecision.Allowed -> Unit
            }
            _state.update { it.copy(ventilationBusy = true, ventilationMessage = "Đang chờ ESP32 xác nhận…") }
            viewModelScope.launch(Dispatchers.IO) {
                network.withLock {
                    try {
                        if (!_loggedIn.value) return@withLock
                        val current = _state.value
                        when (val recheck = smokeCoordinator.evaluateWindowCommand(current, open)) {
                            is ManualVentilationDecision.Rejected -> {
                                _state.update { it.copy(ventilationMessage = recheck.reason) }
                                return@withLock
                            }
                            ManualVentilationDecision.Allowed -> Unit
                        }
                        val accepted = Esp32Client.sendWindow(current.esp32Ip, open, current.deviceKey)
                        val error = Esp32Client.lastError
                        val hardware = refreshLocked()?.hardware
                        val ok = accepted && hardware?.windowOpen == open
                        val message = if (ok) {
                            "ESP32 đã xác nhận ${if (open) "mở cửa sổ" else "đóng cửa sổ"}."
                        } else {
                            error ?: "Chưa xác nhận được trạng thái cửa sổ. Kiểm tra kết nối rồi thử lại."
                        }
                        _state.update {
                            it.copy(
                                ventilationMessage = message,
                                logs = if (ok) (listOf(LogItem("smoke", if (open) "Đã mở cửa sổ" else "Đã đóng cửa sổ", nowString())) + it.logs).take(200) else it.logs
                            )
                        }
                    } finally {
                        _state.update { it.copy(ventilationBusy = false) }
                    }
                }
            }
            return
        }

        val target = activeCloudControlTarget() ?: return
        if (s.ventilationBusy || s.modeBusy || s.alarmSettingsBusy) return
        val limit = s.smokeLimit.coerceIn(MIN_SMOKE_LIMIT_PPM, MAX_SMOKE_LIMIT_PPM)
        val smokeHazard = target.smokeAlert == true || (target.smokePpm != null && target.smokePpm >= limit)
        if (!open && smokeHazard && s.smokeAutoVentilation) {
            _state.update { it.copy(ventilationMessage = SmokeVentilationCoordinator.SAFETY_LOCK_MESSAGE) }
            return
        }
        if (!smokeHazard && (target.effectiveMode == HomeMode.AWAY || target.monitoring)) {
            _state.update { it.copy(ventilationMessage = SmokeVentilationCoordinator.AWAY_LOCK_MESSAGE) }
            return
        }
        _state.update { it.copy(ventilationBusy = true, ventilationMessage = "Đang gửi lệnh qua Cloud…") }
        launchCloudCommand {
            cloudCommandMutex.withLock {
                try {
                    if (!_loggedIn.value || _state.value.esp32Online) return@withLock
                    val coordinator = cloudCommandCoordinator ?: return@withLock
                    val outcome = coordinator.execute(
                        uid = target.uid,
                        homeId = target.homeId,
                        deviceId = target.deviceId,
                        type = CloudCommandType.WINDOW_SET,
                        params = mapOf("on" to open)
                    )
                    val (ok, message) = formatCloudOutcome(outcome)
                    _state.update {
                        it.copy(
                            ventilationMessage = if (ok) "$message (${if (open) "mở cửa sổ" else "đóng cửa sổ"})." else message,
                            logs = if (ok) (listOf(LogItem("smoke", if (open) "Đã mở cửa sổ (Cloud)" else "Đã đóng cửa sổ (Cloud)", nowString())) + it.logs).take(200) else it.logs
                        )
                    }
                } finally {
                    _state.update { it.copy(ventilationBusy = false) }
                }
            }
        }
    }
    fun setFan(on: Boolean) {
        val s = _state.value
        if (s.esp32Online) {
            if (!_loggedIn.value || s.ventilationBusy || s.modeBusy || s.alarmSettingsBusy) return
            when (val decision = smokeCoordinator.evaluateFanCommand(s, on)) {
                is ManualVentilationDecision.Rejected -> {
                    _state.update { it.copy(ventilationMessage = decision.reason) }
                    return
                }
                ManualVentilationDecision.Allowed -> Unit
            }
            _state.update { it.copy(ventilationBusy = true, ventilationMessage = "Đang chờ ESP32 xác nhận…") }
            viewModelScope.launch(Dispatchers.IO) {
                network.withLock {
                    try {
                        if (!_loggedIn.value) return@withLock
                        val current = _state.value
                        when (val recheck = smokeCoordinator.evaluateFanCommand(current, on)) {
                            is ManualVentilationDecision.Rejected -> {
                                _state.update { it.copy(ventilationMessage = recheck.reason) }
                                return@withLock
                            }
                            ManualVentilationDecision.Allowed -> Unit
                        }
                        val accepted = Esp32Client.sendFan(current.esp32Ip, on, current.deviceKey)
                        val error = Esp32Client.lastError
                        val hardware = refreshLocked()?.hardware
                        val ok = accepted && hardware?.fanOn == on
                        val message = if (ok) {
                            "ESP32 đã xác nhận ${if (on) "bật quạt thông gió" else "tắt quạt thông gió"}."
                        } else {
                            error ?: "Chưa xác nhận được trạng thái quạt. Kiểm tra kết nối rồi thử lại."
                        }
                        _state.update {
                            it.copy(
                                ventilationMessage = message,
                                logs = if (ok) (listOf(LogItem("smoke", if (on) "Đã bật quạt thông gió" else "Đã tắt quạt thông gió", nowString())) + it.logs).take(200) else it.logs
                            )
                        }
                    } finally {
                        _state.update { it.copy(ventilationBusy = false) }
                    }
                }
            }
            return
        }

        val target = activeCloudControlTarget() ?: return
        if (s.ventilationBusy || s.modeBusy || s.alarmSettingsBusy) return
        val limit = s.smokeLimit.coerceIn(MIN_SMOKE_LIMIT_PPM, MAX_SMOKE_LIMIT_PPM)
        val smokeHazard = target.smokeAlert == true || (target.smokePpm != null && target.smokePpm >= limit)
        if (!on && smokeHazard && s.smokeAutoVentilation) {
            _state.update { it.copy(ventilationMessage = SmokeVentilationCoordinator.SAFETY_LOCK_MESSAGE) }
            return
        }
        if (!smokeHazard && (target.effectiveMode == HomeMode.AWAY || target.monitoring)) {
            _state.update { it.copy(ventilationMessage = SmokeVentilationCoordinator.AWAY_LOCK_MESSAGE) }
            return
        }
        _state.update { it.copy(ventilationBusy = true, ventilationMessage = "Đang gửi lệnh qua Cloud…") }
        launchCloudCommand {
            cloudCommandMutex.withLock {
                try {
                    if (!_loggedIn.value || _state.value.esp32Online) return@withLock
                    val coordinator = cloudCommandCoordinator ?: return@withLock
                    val outcome = coordinator.execute(
                        uid = target.uid,
                        homeId = target.homeId,
                        deviceId = target.deviceId,
                        type = CloudCommandType.FAN_SET,
                        params = mapOf("on" to on)
                    )
                    val (ok, message) = formatCloudOutcome(outcome)
                    _state.update {
                        it.copy(
                            ventilationMessage = if (ok) "$message (${if (on) "bật quạt thông gió" else "tắt quạt thông gió"})." else message,
                            logs = if (ok) (listOf(LogItem("smoke", if (on) "Đã bật quạt thông gió (Cloud)" else "Đã tắt quạt thông gió (Cloud)", nowString())) + it.logs).take(200) else it.logs
                        )
                    }
                } finally {
                    _state.update { it.copy(ventilationBusy = false) }
                }
            }
        }
    }
    fun setSmokeConfig(alertsEnabled: Boolean, thresholdPpm: Int, autoVentilation: Boolean) {
        val cleanLimit = thresholdPpm.coerceIn(MIN_SMOKE_LIMIT_PPM, MAX_SMOKE_LIMIT_PPM)
        _state.update {
            it.copy(
                smokeAlertsEnabled = alertsEnabled,
                smokeLimit = cleanLimit,
                smokeAutoVentilation = autoVentilation
            )
        }
        val s = _state.value
        if (!_loggedIn.value || !s.esp32Online || s.hardware?.smokeAutoEnabled == null) return
        if (s.ventilationBusy || s.modeBusy || s.alarmSettingsBusy) return
        _state.update { it.copy(ventilationBusy = true, ventilationMessage = "Đang lưu cấu hình cảnh báo khói…") }
        viewModelScope.launch(Dispatchers.IO) {
            network.withLock {
                try {
                    if (!_loggedIn.value) return@withLock
                    val current = _state.value
                    val accepted = Esp32Client.sendSmokeConfig(current.esp32Ip, autoVentilation, cleanLimit, current.deviceKey)
                    val error = Esp32Client.lastError
                    val reported = refreshLocked()?.hardware
                    val ok = accepted &&
                        reported?.smokeAutoEnabled == autoVentilation &&
                        reported.smokeThresholdPpm == cleanLimit
                    val message = if (ok) {
                        "ESP32 đã lưu cấu hình cảnh báo khói (${cleanLimit} ppm)."
                    } else {
                        error ?: "Đã lưu trên ứng dụng; chưa xác nhận được cấu hình khói với ESP32."
                    }
                    _state.update {
                        it.copy(
                            ventilationMessage = message,
                            logs = if (ok) (listOf(LogItem("smoke", "Đã đổi thiết lập cảnh báo khói (${cleanLimit} ppm)", nowString())) + it.logs).take(200) else it.logs
                        )
                    }
                } finally {
                    _state.update { it.copy(ventilationBusy = false) }
                }
            }
        }
    }
    fun setAlarmSettings(settings: AlarmSettings) {
        val current = _state.value
        if(!_loggedIn.value || !current.esp32Online || current.hardware?.alarmSettings == null ||
            current.alarmSettingsBusy || current.modeBusy || current.ruleBusy || current.clothesBusy ||
            current.commands.values.any { it.phase == CommandPhase.SENDING } || settings.durationSeconds !in 5..60) return
        _state.update { it.copy(alarmSettingsBusy=true,alarmSettingsMessage="Đang lưu thiết lập báo động…") }
        viewModelScope.launch(Dispatchers.IO) { network.withLock {
            try {
                if(!_loggedIn.value) return@withLock
                val accepted = Esp32Client.sendAlarmSettings(current.esp32Ip,settings,current.deviceKey)
                val error = Esp32Client.lastError
                val reported = refreshLocked()?.hardware?.alarmSettings
                _state.update { it.copy(alarmSettingsMessage=if(accepted && reported == settings)
                    "Đã lưu trên ESP32. Thiết lập vẫn áp dụng khi đóng app."
                    else error ?: "Chưa xác nhận được thiết lập báo động. Hãy kết nối lại và thử lại.") }
            } finally { _state.update { it.copy(alarmSettingsBusy=false) } }
        } }
    }
    private fun updateClothesline(retracted: Boolean?, autoRain: Boolean?) {
        val s=_state.value
        if (s.esp32Online) {
            if(!_loggedIn.value || s.hardware?.hasClothesline!=true || s.clothesBusy || s.modeBusy || s.alarmSettingsBusy) return
            _state.update { it.copy(clothesBusy=true,clothesMessage="Đang chờ ESP32 xác nhận…") }
            viewModelScope.launch(Dispatchers.IO) { network.withLock {
                try {
                    if(!_loggedIn.value) return@withLock
                    val current=_state.value
                    val accepted=if(retracted!=null) Esp32Client.sendClothesline(current.esp32Ip,retracted,current.deviceKey)
                        else Esp32Client.sendRainRetraction(current.esp32Ip,autoRain!!,current.deviceKey)
                    val error=Esp32Client.lastError
                    val hardware=refreshLocked()?.hardware
                    val ok=accepted && (if(retracted!=null) hardware?.clothesRetracted==retracted else hardware?.rainRetractEnabled==autoRain)
                    val message=if(ok) { if(retracted!=null) "ESP32 đã xác nhận vị trí ${if(retracted) "thu vào" else "phơi ra"}." else "ESP32 đã lưu thiết lập tự thu khi mưa." }
                        else error ?: "Chưa xác nhận được trạng thái giàn phơi. Kiểm tra kết nối rồi thử lại."
                    _state.update { it.copy(clothesMessage=message) }
                } finally { _state.update { it.copy(clothesBusy=false) } }
            } }
            return
        }

        if (retracted == null) return
        val target = activeCloudControlTarget() ?: return
        if (s.clothesBusy || s.modeBusy || s.alarmSettingsBusy) return
        _state.update { it.copy(clothesBusy = true, clothesMessage = "Đang gửi lệnh qua Cloud…") }
        launchCloudCommand {
            cloudCommandMutex.withLock {
                try {
                    if (!_loggedIn.value || _state.value.esp32Online) return@withLock
                    val coordinator = cloudCommandCoordinator ?: return@withLock
                    val outcome = coordinator.execute(
                        uid = target.uid,
                        homeId = target.homeId,
                        deviceId = target.deviceId,
                        type = CloudCommandType.CLOTHES_SET,
                        params = mapOf("on" to retracted)
                    )
                    val (ok, message) = formatCloudOutcome(outcome)
                    _state.update {
                        it.copy(
                            clothesMessage = if (ok) {
                                "$message (${if (retracted) "thu vào" else "phơi ra"})."
                            } else {
                                message
                            },
                            logs = if (ok) {
                                (listOf(
                                    LogItem(
                                        "clothesline",
                                        if (retracted) "Thu giàn phơi (Cloud)" else "Phơi giàn phơi (Cloud)",
                                        nowString()
                                    )
                                ) + it.logs).take(200)
                            } else {
                                it.logs
                            }
                        )
                    }
                } finally {
                    _state.update { it.copy(clothesBusy = false) }
                }
            }
        }
    }

    private fun activeCloudControlTarget(nowMs: Long = System.currentTimeMillis()): CloudControlTarget? {
        val s = _state.value
        if (!_loggedIn.value || s.esp32Online || cloudCommandCoordinator == null) return null
        val cloud = cloudManager.state.value
        val uid = cloud.currentUid?.takeIf { it.isNotBlank() } ?: return null
        val homeId = cloud.selectedHomeId?.takeIf { it.isNotBlank() } ?: return null
        if (cloud.status != CloudStatus.READY) return null
        val snapshot = cloudSnapshot.value ?: return null
        val deviceId = snapshot.deviceId.takeIf { it.isNotBlank() } ?: return null
        val resolved = DataSourceResolver.resolve(
            esp32Online = false,
            localLastSeen = s.lastSeen,
            snapshot = snapshot,
            nowMs = nowMs
        )
        if (!resolved.canRemoteControl) return null
        val effective = snapshot.effectiveState ?: return null
        return CloudControlTarget(
            uid = uid,
            homeId = homeId,
            deviceId = deviceId,
            effectiveMode = effective.mode ?: s.mode,
            monitoring = effective.monitoring ?: false,
            smokeAlert = effective.smokeAlert,
            smokePpm = effective.smokePpm
        )
    }

    private fun formatCloudOutcome(outcome: CloudCommandOutcome): Pair<Boolean, String> = when (outcome) {
        is CloudCommandOutcome.Accepted -> true to CloudCommandCoordinator.DEFAULT_ACCEPTED_MESSAGE
        is CloudCommandOutcome.Rejected -> false to outcome.message
        is CloudCommandOutcome.Expired -> false to outcome.message
        is CloudCommandOutcome.Failed -> false to outcome.message
        is CloudCommandOutcome.Timeout -> false to outcome.message
        is CloudCommandOutcome.Error -> false to outcome.message
    }

    private fun launchCloudCommand(block: suspend () -> Unit) {
        val job = viewModelScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            block()
        }
        activeCloudCommandJobs.add(job)
        job.invokeOnCompletion { activeCloudCommandJobs.remove(job) }
        job.start()
    }

    private fun cancelCloudCommandJobs() {
        val jobs = synchronized(activeCloudCommandJobs) { activeCloudCommandJobs.toList() }
        jobs.forEach { it.cancel() }
    }
    fun setRules(night: Boolean, door: Boolean) {
        val s = _state.value
        if(!s.esp32Online || s.ruleBusy || s.modeBusy) return
        _state.update { it.copy(ruleBusy=true) }
        viewModelScope.launch(Dispatchers.IO) { network.withLock {
            try {
                val accepted = Esp32Client.sendRules(s.esp32Ip,night,door,s.deviceKey)
                val error = Esp32Client.lastError
                val data = refreshLocked()
                val ok = accepted && data?.nightLight == night && data.doorReminder == door
                _state.update { it.copy(connectionMessage=if(ok) null else error ?: "Chưa lưu được quy tắc.") }
            } finally { _state.update { it.copy(ruleBusy=false) } }
        } }
    }
    fun setTiming(exit: Int, entry: Int, hold: Int) {
        val s = _state.value
        if(!s.esp32Online || s.security == null || s.security.protecting || s.ruleBusy || s.modeBusy || listOf(exit,entry,hold).any { it !in 5..120 }) return
        _state.update { it.copy(ruleBusy=true) }
        viewModelScope.launch(Dispatchers.IO) { network.withLock {
            try {
                val accepted = Esp32Client.sendTiming(s.esp32Ip,exit,entry,hold,s.deviceKey)
                val error = Esp32Client.lastError
                val data = refreshLocked()?.security
                val ok = accepted && data?.exitSeconds == exit && data.entrySeconds == entry && data.holdSeconds == hold
                _state.update { it.copy(connectionMessage=if(ok) "ESP32 đã lưu thời gian." else error ?: "Chưa xác nhận được thiết lập thời gian.") }
            } finally { _state.update { it.copy(ruleBusy=false) } }
        } }
    }
    private fun applySensor(d: SensorData): AutoVentilationPlan {
        val now = System.currentTimeMillis()
        val previous = _state.value
        val motionStarted = d.motion && !previous.motionDetected
        val smokePpm = d.hardware?.smokePpm
        val sample = if(d.temp != null && d.hum != null && now - lastSample >= 60_000) SensorSample(now, d.temp, d.hum, smokePpm) else null
        if(sample != null) { storage.recordSample(sample); lastSample = now }
        _state.update {
            it.copy(temperature = d.temp, humidity = d.hum, motionDetected = d.motion,
                light = d.light ?: it.light, doorOpen = d.door ?: it.doorOpen, alarm = d.alarm ?: it.alarm,
                esp32Online = true, lastSeen = now, connectionMessage = null,
                rulesSupported = d.nightLight != null && d.doorReminder != null,
                nightLightEnabled = d.nightLight ?: false, doorReminderEnabled = d.doorReminder ?: false,
                clockReady = d.clockReady, security = d.security, hardware = d.hardware,
                faceDoorMessage=if(previous.doorOpen && d.door==false) null else it.faceDoorMessage,
                mode = d.security?.mode ?: it.mode, monitoring = d.security?.protecting ?: it.monitoring,
                samples = if(sample == null) it.samples else (it.samples + sample).filter { p -> now - p.timestamp <= HISTORY_WINDOW },
                liveSamples=if(d.temp!=null && d.hum!=null) (it.liveSamples+SensorSample(now,d.temp,d.hum,smokePpm)).filter {p->now-p.timestamp<=60_000}.takeLast(60) else it.liveSamples,
                logs = if(motionStarted && d.security?.demoModes != true) (listOf(LogItem("motion", "Phát hiện chuyển động", nowString())) + it.logs).take(200) else it.logs)
        }
        if (d.security?.demoModes != true && motionStarted &&
            d.security?.protecting != true &&
            (lastMotionAlert == 0L || SystemClock.elapsedRealtime() - lastMotionAlert > 1_000)) {
            lastMotionAlert = SystemClock.elapsedRealtime()
            addAlert(AlertType.MOTION, "Phát hiện chuyển động trước cửa")
        }
        if(d.security == null && d.doorOverdue && !overdueHandled && d.doorReminder == true) {
            overdueHandled = true
            addAlert(AlertType.DOOR, "Cửa đang ở trạng thái mở quá 2 phút")
        }
        if(!d.doorOverdue) overdueHandled = false
        val elapsed=SystemClock.elapsedRealtime()
        if(d.hardware?.nearObject==true && d.hardware.proximityAlarmEnabled!=false && previous.proximityAlert!=true &&
            (lastProximityAlert==0L || elapsed-lastProximityAlert>=60_000)) {
            lastProximityAlert=elapsed
            addAlert(AlertType.DOOR,"Phát hiện vật gần cửa trong vùng 2–10 cm")
        }
        val config = _state.value
        environmentGate.evaluate(config.environmentAlerts, d.temp, d.hum, config.temperatureLimit,
            config.coldLimit, config.humidityLimit).forEach { addAlert(AlertType.ENVIRONMENT, it) }
        return smokeCoordinator.onSensorUpdated(config, d.hardware, elapsed)
    }
    private fun addAlert(type: AlertType, title: String, imagePath: String? = null, sendNotification: Boolean = true) {
        val alert = AlertItem(type, title, nowString(), imagePath = imagePath)
        _state.update { it.copy(alerts = (listOf(alert) + it.alerts).take(100)) }
        if (sendNotification && _state.value.notifyEnabled) notifyAlert(alert)
        cleanupEvidence()
    }
    private fun notifyAlert(alert: AlertItem) {
        notifier.notify(alert.title, "Chạm để xem trong Nhật ký.", alert.id)
    }

    private fun cleanupEvidence() {
        val retained=_state.value.alerts.mapNotNull { it.imagePath }.toSet()
        File(getApplication<Application>().filesDir,"evidence").listFiles()?.forEach {
            if(it.absolutePath !in retained) it.delete()
        }
    }
    fun reviewAlert(id: String) { _state.update { it.copy(alerts = it.alerts.map { a -> if(a.id == id) a.copy(reviewed = true) else a }) } }
    fun reviewAll() { _state.update { it.copy(alerts = it.alerts.map { a -> a.copy(reviewed = true) }) } }
    fun setRegisteredUsers(names: List<String>) { _state.update { it.copy(registeredUsers = names) } }
    fun registerFace(name: String) { _state.update { it.copy(registeredUsers = (it.registeredUsers + name).distinct()) } }
    fun removeFace(name: String) {
        verifyLiveFace(null)
        com.example.smarthomeai.face.FaceStore(getApplication()).remove(name)
        _state.update { it.copy(registeredUsers = it.registeredUsers - name) }
    }
    fun onFaceRecognized(name: String?, similarity: Int, image: Bitmap?) {
        if(!_loggedIn.value) return
        _state.update { it.copy(
            recognizedName = name ?: "Người lạ", recognizedAccuracy = similarity,
            faces = (listOf(FaceRecord(name ?: "Người lạ", nowString(), name != null)) + it.faces).take(100))
        }
        if(name == null) {
            viewModelScope.launch(Dispatchers.IO) {
                val path = image?.let { bitmap ->
                    runCatching {
                        val dir = File(getApplication<Application>().filesDir, "evidence").apply { mkdirs() }
                        val file = File(dir, "${java.util.UUID.randomUUID()}.jpg")
                        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                        file.absolutePath
                    }.getOrNull()
                }
                addAlert(AlertType.STRANGER, "Phát hiện người lạ", path)
                if(_state.value.security == null && _state.value.autoAlarm && _state.value.monitoring && _loggedIn.value) setDevice(DeviceType.ALARM, true)
            }
        }
    }
    fun setEsp32Ip(ip: String) { setConnection(ip,_state.value.deviceKey) }
    fun setConnection(ip: String, key: String) {
        verifyLiveFace(null)
        if(!Esp32Client.validIp(ip) || (key.isNotEmpty() && !Esp32Client.validKey(key))) return
        if(_state.value.modeBusy || _state.value.ruleBusy || _state.value.clothesBusy || _state.value.ventilationBusy || _state.value.alarmSettingsBusy || _state.value.commands.values.any { it.phase == CommandPhase.SENDING }) return
        viewModelScope.launch(Dispatchers.IO) { network.withLock {
            if (_state.value.esp32Ip != ip) {
                environmentGate = EnvironmentEvents()
                smokeCoordinator.reset()
            }
            _state.update { it.copy(esp32Ip=ip,deviceKey=key,esp32Online=false,lastSeen=0,temperature=null,humidity=null,
                security=null,hardware=null,rulesSupported=false,commands=emptyMap(),connectionMessage=null,syncMessage=null,faceDoorMessage=null,clothesMessage=null,alarmSettingsMessage=null,ventilationMessage=null,liveSamples=emptyList()) }
            if(_loggedIn.value) refreshLocked()
        } }
    }
    fun setAutoAlarm(enabled: Boolean) { _state.update { it.copy(autoAlarm = enabled) } }
    fun setNotify(enabled: Boolean) { _state.update { it.copy(notifyEnabled = enabled) } }
    fun setEnvironmentAlerts(enabled: Boolean, temperature: Int, humidity: Int, cold: Int) {
        _state.update { it.copy(environmentAlerts = enabled, temperatureLimit = temperature.coerceIn(20, 50),
            humidityLimit = humidity.coerceIn(40, 95), coldLimit = cold.coerceIn(0, 19)) }
    }
}
