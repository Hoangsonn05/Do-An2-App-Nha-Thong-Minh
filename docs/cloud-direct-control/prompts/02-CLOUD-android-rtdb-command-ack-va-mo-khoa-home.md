# PROMPT 02 — CLOUD-B2: ANDROID `RtdbDeviceRepository` (`sendCommand` / `observeAck` / `observeDeviceState`), `SmartHomeViewModel` VÀ MỞ KHÓA ĐIỀU KHIỂN CLOUD TRÊN `HomeScreen`

> **Quy trình bắt buộc trong cùng cuộc hội thoại:** Chạy tuần tự **NHÁNH A — MODEL TRIỂN KHAI** → dừng sau commit và báo người dùng chuyển sang **NHÁNH B — MODEL KIỂM THỬ ĐỘC LẬP**. Không gộp hai nhánh, không bắt người dùng gửi lại prompt.

---

## 1. Vai trò và nhiệm vụ

- **NHÁNH A (Model Triển Khai):** Là Senior Android Kotlin / Jetpack Compose & Firebase RTDB Engineer bổ sung luồng điều khiển & đọc trạng thái thiết bị trực tiếp qua Cloud (`observeDeviceState`, `sendCommand`, `observeAck`, `CloudCommandCoordinator`), nối vào `SmartHomeViewModel` theo nguyên tắc **LAN-First / Zero-Regression** (không chạm luồng LAN hiện hữu khi `esp32Online == true`), mở khóa các nút điều khiển trên `HomeScreen` (và `DeviceControlRow`, `SecurityCard`, `SmokeVentilationCard`, `ClotheslineCard`), sửa bẫy `OwnerConfirmation` khi điều khiển qua Cloud, và viết bộ unit test `CloudDirectControlTest.kt` (**không chạy Gradle ở Nhánh A**).
- **NHÁNH B (Model Kiểm Thử Độc Lập):** Là Independent Android QA Engineer đọc Handoff + `git diff` của Nhánh A, đối chiếu từng bất biến LAN/Cloud/Concurrency/Safety, bổ sung test nếu thiếu độ phủ và trực tiếp chạy toàn bộ JVM unit test + `assembleDebug` cùng kịch bản kiểm thử 2 mạng (LAN & 4G) tại Mục 14.

### Quy trình bắt buộc theo từng nhánh

#### NHÁNH A — MODEL TRIỂN KHAI (15 bước)
1. Kiểm tra `git rev-parse HEAD` và `git status --porcelain` theo Mục 2.
2. Đọc lại toàn bộ các file mục tiêu trong Mục 6 và tham chiếu `OwnerConfirmation.kt`, `FakeCloudDeviceRepository.kt`, `DataSourceResolverTest.kt`, `CloudFallbackObserverTest.kt`.
3. Đối chiếu từng yêu cầu ở Mục 4–13 với source thực tế.
4. Chốt phương án kỹ thuật chi tiết theo Mục 9–12 (đảm bảo tương thích ngược 100% constructor/signature cho toàn bộ test cũ).
5. Triển khai toàn bộ các file thuộc Mục 6, kèm viết file unit test mới `CloudDirectControlTest.kt` (**không chạy**).
6. Không mở rộng phạm vi ra ngoài danh sách file ở Mục 6.
7. Chỉ chạy **static checks** quy định tại Mục 15.
8. **KHÔNG chạy unit tests.**
9. **KHÔNG chạy Android instrumented tests.**
10. **KHÔNG chạy emulator / dev server.**
11. **KHÔNG chạy Gradle build / bundle.**
12. **KHÔNG chạy benchmark hoặc workload xác minh.**
13. Xuất **Handoff Report** đúng mẫu Mục 16.
14. Tạo **01 Git commit tiếng Việt** theo Mục 18 (`git add` tường minh chỉ các file thuộc Mục 6, **TUYỆT ĐỐI KHÔNG `git push`**).
15. **DỪNG** hoàn toàn và thông báo rõ để người dùng chuyển sang **Model Kiểm thử độc lập (Nhánh B)** ngay trong cuộc hội thoại.

#### NHÁNH B — MODEL KIỂM THỬ ĐỘC LẬP (10 bước)
1. Đọc báo cáo Handoff của Nhánh A.
2. Đọc toàn bộ `git show --stat HEAD` và `git diff HEAD~1..HEAD`.
3. Kiểm tra code thực tế đối chiếu tiêu chí hoàn thành (Mục 14) và các bất biến bảo toàn (Mục 13).
4. Viết bổ sung test độc lập nếu thiếu độ phủ và trực tiếp chạy toàn bộ lệnh kiểm thử tại Mục 14 (`testDebugUnitTest`, `assembleDebug`).
5. **KHÔNG** tự ý sửa code sản xuất trong `app/src/main/`.
6. **KHÔNG** tự vá lỗi phát hiện được trong code của Nhánh A.
7. Phân loại mọi lỗi phát hiện theo `CRITICAL` / `HIGH` / `MEDIUM` / `LOW`.
8. Cung cấp bằng chứng tái hiện cụ thể (`file:dòng`, tên test, assertion/log).
9. Xuất báo cáo kiểm thử độc lập (ghi rõ tổng số test pass/fail/skip).
10. Nếu phát hiện lỗi cần sửa: **DỪNG** và yêu cầu người dùng phê duyệt prompt sửa lỗi riêng. Nếu `PASS` hoàn toàn: xác nhận đủ điều kiện chuyển sang **Prompt 03**.

---

## 2. Checkpoint đầu vào

- **Điều kiện tiên quyết:** **Prompt 01 (CLOUD-B1)** đã hoàn tất Nhánh A + Nhánh B (`PASS`) và đã test thành công luồng ESP32 ↔ Firebase Console (`state/device`, `commands`, `acks`).
- **Branch:** `feat/cloud-direct-control` (nằm ngay sau commit của Prompt 01).
- **Working tree bắt buộc:** Không có thay đổi chưa commit trong `app/src/main/java/com/example/smarthomeai/cloud/`, `data/`, `ui/screens/HomeScreen.kt`, `ui/components/`, `MainActivity.kt`, và `app/src/test/.../cloud/`. *(Nếu còn các thay đổi cục bộ của người dùng ở `face/` hoặc `CameraScreens.kt`, giữ nguyên và TUYỆT ĐỐI không chạm hoặc `git add`.)*
- **Lệnh kiểm tra đầu phiên:**
  ```powershell
  git rev-parse --short HEAD; git status --porcelain -- app/src/main/java/com/example/smarthomeai/cloud app/src/main/java/com/example/smarthomeai/data app/src/main/java/com/example/smarthomeai/ui/screens/HomeScreen.kt app/src/main/java/com/example/smarthomeai/ui/components app/src/main/java/com/example/smarthomeai/MainActivity.kt app/src/test/java/com/example/smarthomeai/cloud
  ```

---

## 3. Trạng thái hiện tại đã xác minh

1. `RtdbPaths.kt:145-181`: Đã có `deviceGatewayStatePath`, `deviceConfigPath`, `deviceTelemetryPath`, `deviceEventsPath`; **chưa có** đường dẫn `state/device`, `commands/$cmdId`, `acks/$cmdId`.
2. `CloudDeviceModels.kt:185-212`: `CloudDeviceSnapshot` chỉ giữ `gatewayState`, `latestTelemetry`, `recentEvents` (chưa có `deviceState`); `ResolvedDataSource` chưa có `deviceOnline` hay `canRemoteControl`.
3. `CloudDeviceRepository.kt:9-81`: Chỉ có `observeGatewayState`, `observeLatestTelemetry`, `observeRecentEvents`, chưa có `observeDeviceState`, `sendCommand`, `observeAck`.
4. `RtdbDeviceRepository.kt:144-188, 474-510, 836-895`: Đã có sẵn các hàm dùng lại được ngay: `observeDeviceQuery(...)`, `writeCreateOnly(...)`, `parseGatewayStateValues(...)`, `containsForbiddenSecretKey(...)`.
5. `CloudFallbackObserver.kt:50-54, 140-265`: Chỉ lắng nghe 3 nhánh (`GATEWAY_STATE`, `TELEMETRY`, `EVENTS`) với `DEFAULT_FALLBACK_DEBOUNCE_MS = 5_000L`.
6. `DataSourceResolver.kt:31-79`: So sánh `cloudReceivedAt > safeLocalLastSeen` và đặt `isStale = ... || (snapshot.gatewayState?.online == false)` — chưa nhận biết `deviceState` trực tiếp từ ESP32.
7. `SmartHomeViewModel.kt:301-566`: Tất cả hàm điều khiển (`setDevice`, `setMode`, `setWindow`, `setFan`, `updateClothesline`) đều return sớm ngay khi `!s.esp32Online` và chạy trong `network.withLock`.
8. `HomeScreen.kt:82-330`, `Components.kt:152-174`, `SecurityCard.kt:50-87`, `SmokeVentilationCard.kt:63-260`, `CloudSyncStatus.kt:58-64`: Đang hiển thị Cloud ở chế độ `"chỉ đọc"` và khóa toàn bộ nút khi `!state.esp32Online`.
9. `MainActivity.kt:53` + `OwnerConfirmation.kt:40-49`: `rememberOwnerConfirmation(state.deviceKey, state.esp32Online && state.hardware?.authRequired == false)` sẽ làm **vô hiệu hóa vĩnh viễn nút Xác nhận** mở cửa / tắt bảo vệ khi `esp32Online == false`, máy không có khóa màn hình và `deviceKey == ""`.

---

## 4. Mục tiêu cụ thể

1. Mở rộng tầng Cloud thuần Kotlin (`RtdbPaths`, `CloudDeviceModels`, `CloudMapper`, `CloudDeviceRepository`) và triển khai thực tế trong `RtdbDeviceRepository` cho `observeDeviceState`, `sendCommand`, `observeAck` (tùy chọn `cancelCommand` khi timeout).
2. Cập nhật `CloudFallbackObserver` và `DataSourceResolver` lắng nghe thêm `state/device` song song với `state/gateway`, tự động tính `canRemoteControl` khi `deviceState` đang `online == true` và tươi trong `<= 60 giây`.
3. Tạo `CloudCommandCoordinator` thuần Kotlin (tách biệt hoàn toàn khỏi `network` Mutex của LAN) và nối vào `SmartHomeViewModel` để **khi LAN offline nhưng Cloud sẵn sàng**, các thao tác Đèn / Cửa / Còi / Chế độ (`HOME`/`AWAY`) / Cửa sổ / Quạt / Giàn phơi được gửi qua RTDB `commands` và chờ xác nhận từ `acks`.
4. Mở khóa nút điều khiển và đồng bộ trạng thái hiển thị từ `state/device` trên `HomeScreen` + các Card liên quan, sửa triệt để bẫy `OwnerConfirmation` ở `MainActivity.kt`, đồng thời giữ nguyên **100%** hành vi LAN cũ khi `state.esp32Online == true`.

---

## 5. Phạm vi chức năng

### Trong phạm vi
- Tầng Cloud: `RtdbPaths.kt`, `CloudDeviceModels.kt`, `CloudMapper.kt`, `CloudDeviceRepository.kt`, `RtdbDeviceRepository.kt`, `CloudFallbackObserver.kt`, `DataSourceResolver.kt`, thêm mới `CloudCommandCoordinator.kt`.
- Tầng ViewModel: `SmartHomeViewModel.kt` (thêm nhánh điều khiển Cloud độc lập khi `!s.esp32Online`, giữ nguyên 100% nhánh LAN).
- Tầng UI: `HomeScreen.kt`, `Components.kt` (`DeviceControlRow`), `SecurityCard.kt`, `SmokeVentilationCard.kt`, `CloudSyncStatus.kt`, `MainActivity.kt`.
- Tầng Test: cập nhật `FakeCloudDeviceRepository.kt` (đáp ứng 3 hàm mới của interface) và thêm mới `CloudDirectControlTest.kt`.

### Ngoài phạm vi
- **Không** sửa `cloud-rules/**` và `esp32/**`.
- **Không** sửa `EnvironmentScreen.kt` và `AlertsScreen.kt` (thuộc Prompt 03).
- **Không** thêm các trường `clothesRetracted`/`raining`/`doorBlocked`/`longSensors` vào `state/device` (thuộc Prompt 03).
- **Không** sửa `CloudGatewaySync.kt`, `Esp32Client.kt`, `Storage.kt`, `Notifier.kt`, `RtdbCloudRepository.kt`.
- **Không** chạm các file trong `face/**` và `CameraScreens.kt`.

---

## 6. File được phép sửa

### Sửa đổi (`WRITE`)
1. `app/src/main/java/com/example/smarthomeai/cloud/RtdbPaths.kt`
2. `app/src/main/java/com/example/smarthomeai/cloud/CloudDeviceModels.kt`
3. `app/src/main/java/com/example/smarthomeai/cloud/CloudMapper.kt`
4. `app/src/main/java/com/example/smarthomeai/cloud/CloudDeviceRepository.kt`
5. `app/src/main/java/com/example/smarthomeai/cloud/RtdbDeviceRepository.kt`
6. `app/src/main/java/com/example/smarthomeai/cloud/CloudFallbackObserver.kt`
7. `app/src/main/java/com/example/smarthomeai/cloud/DataSourceResolver.kt`
8. `app/src/main/java/com/example/smarthomeai/data/SmartHomeViewModel.kt`
9. `app/src/main/java/com/example/smarthomeai/ui/screens/HomeScreen.kt`
10. `app/src/main/java/com/example/smarthomeai/ui/components/Components.kt`
11. `app/src/main/java/com/example/smarthomeai/ui/components/SecurityCard.kt`
12. `app/src/main/java/com/example/smarthomeai/ui/components/SmokeVentilationCard.kt`
13. `app/src/main/java/com/example/smarthomeai/ui/components/CloudSyncStatus.kt`
14. `app/src/main/java/com/example/smarthomeai/MainActivity.kt`
15. `app/src/test/java/com/example/smarthomeai/cloud/FakeCloudDeviceRepository.kt`

### Thêm mới (`NEW`)
1. `app/src/main/java/com/example/smarthomeai/cloud/CloudCommandCoordinator.kt`
2. `app/src/test/java/com/example/smarthomeai/cloud/CloudDirectControlTest.kt`

---

## 7. File bị cấm sửa

- Toàn bộ `cloud-rules/**` và `esp32/**`.
- `app/src/main/java/com/example/smarthomeai/data/Esp32Client.kt`, `Storage.kt`, `Notifier.kt`, `Models.kt`, `HardwareStatus.kt`.
- `app/src/main/java/com/example/smarthomeai/cloud/CloudGatewaySync.kt`, `RtdbCloudRepository.kt`, `CloudHomeManager.kt`.
- `app/src/main/java/com/example/smarthomeai/ui/screens/EnvironmentScreen.kt`, `AlertsScreen.kt`, `CameraScreens.kt`, `SettingsScreen.kt`.
- Toàn bộ `app/src/main/java/com/example/smarthomeai/face/**`.
- Mọi file test hiện hữu ngoài `FakeCloudDeviceRepository.kt` (không sửa hoặc làm yếu test cũ).

---

## 8. Dependency

- **Phụ thuộc đầu vào:** Commit hoàn tất của **Prompt 01 (CLOUD-B1)**.
- **Làm đầu vào bắt buộc cho:** **Prompt 03 (CLOUD-B3)**.

---

## 9. Kiến trúc triển khai

1. **`RtdbPaths.kt` (thuần Kotlin):**
   - `deviceDirectStatePath(homeId, deviceId)` → `"homes/$validHomeId/deviceData/$validDeviceId/state/device"`
   - `deviceCommandsPath(homeId, deviceId)` → `"homes/$validHomeId/deviceData/$validDeviceId/commands"`
   - `deviceCommandPath(homeId, deviceId, cmdId)` → `"homes/$validHomeId/deviceData/$validDeviceId/commands/$validCmdId"` (dùng `requireValidEntityId(cmdId, "cmdId")`)
   - `deviceAcksPath(homeId, deviceId)` → `"homes/$validHomeId/deviceData/$validDeviceId/acks"`
   - `deviceAckPath(homeId, deviceId, cmdId)` → `"homes/$validHomeId/deviceData/$validDeviceId/acks/$validCmdId"`
2. **`CloudDeviceModels.kt` (thuần Kotlin, bảo toàn constructor cũ bằng default params):**
   - `enum class CloudCommandType(val wireValue: String)`: `LIGHT_SET("light.set")`, `DOOR_SET("door.set")`, `ALARM_SET("alarm.set")`, `MODE_SET("mode.set")`, `CLOTHES_SET("clothes.set")`, `WINDOW_SET("window.set")`, `FAN_SET("fan.set")`.
   - `enum class CloudAckResult(val wireValue: String)`: `OK("ok")`, `FAILED("failed")`, `REJECTED("rejected")`, `EXPIRED("expired")` + `fromWire(value: String?)`.
   - `data class CloudCommandAck(val cmdId: String, val result: CloudAckResult, val reportedBy: String? = null, val receivedAt: Long, val deviceTs: Long? = null)`.
   - `CloudDeviceSnapshot`: thêm `val deviceState: GatewayStateSnapshot? = null` (cuối hoặc có default `null`), thêm:
     ```kotlin
     val effectiveState: GatewayStateSnapshot?
         get() = when {
             deviceState != null && gatewayState != null ->
                 if (deviceState.receivedAt >= gatewayState.receivedAt) deviceState else gatewayState
             else -> deviceState ?: gatewayState
         }
     ```
     Cập nhật `bestReceivedAt` và `bestDeviceTs` tính thêm `deviceState`.
   - `ResolvedDataSource`: thêm cuối constructor `val deviceOnline: Boolean? = null`, `val canRemoteControl: Boolean = false`.
3. **`CloudMapper.kt`:**
   - Thêm hằng `DEFAULT_COMMAND_TTL_MS = 30_000L`, `MIN_COMMAND_TTL_MS = 1_000L`, `MAX_COMMAND_TTL_MS = 300_000L`.
   - Thêm `buildCommandPayload(type: CloudCommandType, params: Map<String, Any>, createdByUid: String, timestampValue: Any, ttlMs: Long = DEFAULT_COMMAND_TTL_MS): Map<String, Any>`:
     - Validate `ttlMs in 1_000L..300_000L`, `params.isNotEmpty()`, chỉ chấp nhận khóa `on` (Boolean) / `mode` (String 1..16, không chứa `deviceKey`) / `value` (Number), khớp chặt theo `type` (`MODE_SET` yêu cầu `mode` trong `"HOME" | "AWAY"`; 6 lệnh còn lại yêu cầu `on: Boolean`).
     - Trả map: `type`, `params`, `createdBy`, `status = "pending"`, `createdAt = timestampValue`, `ttlMs`.
4. **`CloudDeviceRepository.kt` & `RtdbDeviceRepository.kt`:**
   - Thêm vào `CloudDeviceRepository`:
     ```kotlin
     fun observeDeviceState(expectedUid: String, homeId: String, deviceId: String): Flow<CloudResult<GatewayStateSnapshot?>>
     suspend fun sendCommand(expectedUid: String, homeId: String, deviceId: String, cmdId: String, payload: Map<String, Any>): CloudResult<CreateOnlyWriteOutcome>
     fun observeAck(expectedUid: String, homeId: String, deviceId: String, cmdId: String): Flow<CloudResult<CloudCommandAck?>>
     ```
   - `RtdbDeviceRepository`:
     - `observeDeviceState`: tái sử dụng `observeDeviceQuery` + `parseGatewayStateValues`.
     - `sendCommand`: tái sử dụng `writeCreateOnly` + `containsForbiddenSecretKey` + thay `CloudMapper.SERVER_TIMESTAMP_PLACEHOLDER` bằng `ServerValue.TIMESTAMP`.
     - `observeAck`: tái sử dụng `observeDeviceQuery` + thêm companion helper `parseAckValues(...)` thuần Kotlin để unit test được trực tiếp.
5. **`CloudCommandCoordinator.kt` (mới, thuần Kotlin — KHÔNG import Firebase SDK):**
   - Nhận `CloudDeviceRepository`, `idGenerator: () -> String`, `timeoutMs: Long = 15_000L`.
   - `sealed class CloudCommandOutcome`: `Accepted(ack)`, `Rejected(ack, message)`, `Failed(ack, message)`, `Expired(ack, message)`, `Timeout(message)`, `Error(error, message)`.
   - Hàm `suspend fun execute(uid: String, homeId: String, deviceId: String, type: CloudCommandType, params: Map<String, Any>, ttlMs: Long = CloudMapper.DEFAULT_COMMAND_TTL_MS): CloudCommandOutcome`.

---

## 10. Luồng dữ liệu

```text
[HomeScreen Button Click]
         │
         ▼
[SmartHomeViewModel.setDevice / setMode / setWindow / setFan / setClothesline]
         │
         ├──► state.esp32Online == true ──► [NHÁNH LAN CŨ: network.withLock { Esp32Client... } — GIỮ NGUYÊN 100%]
         │
         └──► state.esp32Online == false && activeCloudControlTarget() != null
                   │
                   ▼
             [cloudCommandMutex.withLock]
                   │
                   ├─► CloudCommandCoordinator.execute(...)
                   │       ├─► RtdbDeviceRepository.sendCommand(.../commands/$cmdId)
                   │       └─► withTimeoutOrNull(15_000L) { observeAck(.../acks/$cmdId).first { it != null } }
                   │
                   ├─► Cập nhật trạng thái phản hồi (commands[type] / modeMessage / ventilationMessage / clothesMessage)
                   │
                   └─► CloudFallbackObserver nhận state/device mới đẩy về real-time → HomeScreen tự cập nhật UI!
```

---

## 11. Logic nghiệp vụ

1. **`DataSourceResolver.resolve(...)` (tương thích ngược toàn bộ test cũ + hỗ trợ `deviceState`):**
   - `esp32Online == true` → giữ nguyên 100%: `DataSource.LAN`, `isStale = false`, `canRemoteControl = false`.
   - `esp32Online == false`:
     - Đặt `val deviceFresh = snapshot?.deviceState?.let { it.online && (nowMs - it.receivedAt) in Long.MIN_VALUE..DEVICE_CONTROL_FRESH_MS } == true` (với `DEVICE_CONTROL_FRESH_MS = 60_000L`).
     - Nếu `deviceFresh` → trả ngay `DataSource.CLOUD`, `updatedAt = deviceState.receivedAt`, `deviceTs = deviceState.deviceTs`, `isStale = false`, `gatewayOnline = snapshot.gatewayState?.online`, `deviceOnline = true`, `canRemoteControl = true` *(kể cả khi `localLastSeen` lớn hơn vài giây do lệch đồng hồ ngay lúc vừa tắt Wi-Fi)*.
     - Ngược lại, nếu `snapshot != null && cloudReceivedAt > 0L && cloudReceivedAt > safeLocalLastSeen` → trả `DataSource.CLOUD`, `canRemoteControl = false`, `deviceOnline = snapshot.deviceState?.online`, `isStale = ((nowMs - cloudReceivedAt) > STALE_THRESHOLD_MS) || (snapshot.effectiveState?.online == false)` *(giữ nguyên hoàn toàn hành vi test cũ khi chỉ có `gatewayState`)*.
     - Các nhánh `LOCAL_CACHE` và `NONE` giữ nguyên 100%.
2. **`CloudFallbackObserver.kt`:**
   - Thêm `StreamBranch.DEVICE_STATE` lắng nghe `observeDeviceState(uid, homeId, deviceId)`.
   - Cập nhật `DEFAULT_FALLBACK_DEBOUNCE_MS = 2_500L` (vẫn nhận `debounceMs` qua constructor để các test cũ truyền `0L` hoặc giá trị tùy chỉnh không bị ảnh hưởng).
3. **`SmartHomeViewModel.kt`:**
   - Bổ sung `cloudControlReady: StateFlow<Boolean>` (hoặc helper đọc từ `cloudSnapshot` + `state.esp32Online` + `cloudState`).
   - Tại `setDevice`, `setMode`, `setWindow`, `setFan`, `updateClothesline`:
     - **Bắt buộc kiểm tra `if (s.esp32Online)` trước** → giữ nguyên nguyên vẹn khối lệnh LAN cũ!
     - Chỉ khi `!s.esp32Online`, kiểm tra `val target = activeCloudControlTarget() ?: return` rồi chạy nhánh Cloud:
       - `setDevice(type, on)`: chặn nếu `target.effectiveMode == HomeMode.AWAY` hoặc đang `SENDING`/`modeBusy`; gửi `LIGHT_SET` / `DOOR_SET` / `ALARM_SET` với `mapOf("on" to on)`.
       - `setMode(mode)`: chỉ chấp nhận `HOME` hoặc `AWAY` qua Cloud; gửi `MODE_SET` với `mapOf("mode" to mode.name)`.
       - `setWindow(open)` / `setFan(on)`: chặn đóng nếu `target.smokeAlert == true && s.smokeAutoVentilation`; chặn nếu `target.effectiveMode == HomeMode.AWAY && target.smokeAlert != true`; gửi `WINDOW_SET` / `FAN_SET` với `mapOf("on" to ...)`.
       - `setClothesline(retracted)`: gửi `CLOTHES_SET` với `mapOf("on" to retracted)` *(nhớ quy ước thống nhất với ESP32 Bước 1: `on = true` là thu vào, `on = false` là phơi ra; `setRainRetraction` vẫn giữ LAN-only vì chưa có command type riêng)*.
     - Thông báo tiếng Việt rõ ràng cho từng outcome:
       - `Accepted`: `"ESP32 đã xác nhận qua Cloud"`
       - `Rejected`: `"ESP32 từ chối lệnh (kiểm tra chế độ bảo vệ / vật cản / mưa / khói)."`
       - `Expired`: `"Lệnh Cloud đã hết hạn trước khi ESP32 nhận được."`
       - `Timeout`: `"ESP32 không phản hồi qua Cloud. Kiểm tra Wi-Fi thiết bị."`
       - `Failed`/`Error`: hiển thị message lỗi Cloud thân thiện từ `CloudErrorMapper`.
4. **`HomeScreen.kt` & các Card:**
   - Khi `resolvedSource.source == DataSource.CLOUD` và `cloudFallbackSnapshot?.effectiveState != null`:
     - Chiếu `displayState` cho UI từ `effectiveState` (`light`, `doorOpen`, `alarm`, `mode`, `monitoring`, `temperature`, `humidity`, và bản chiếu `hardware` có `hasMq2`/`smokePpm`/`smokeAlert`/`hasWindow`/`windowOpen`/`hasFan`/`fanOn`/`hasClothesline = true` khi `canRemoteControl`).
     - Truyền `canControl = state.esp32Online || resolvedSource.canRemoteControl` vào `DoorControlCard`, `DeviceControlRow`, `AlarmControlCard`, `SecurityCard`, `SmokeVentilationCard`, `ClotheslineCard`.
     - Trong `ClotheslineCard`: khi `!state.esp32Online && canControl`, mở nút `Thu vào` / `Phơi ra` (hiển thị chú thích `"Điều khiển qua Cloud · trạng thái chi tiết giàn phơi sẽ bổ sung ở Bước 3"` nếu `clothesRetracted == null`), còn công tắc `Tự thu khi mưa` giữ khóa khi không ở LAN (`enabled = state.esp32Online && ...`).
   - Trong `MainActivity.kt:53`: tính `cloudControlReady` từ `vm.cloudSnapshot` & `state.esp32Online` (hoặc `vm.cloudControlReady.collectAsState()`), truyền `(state.esp32Online && state.hardware?.authRequired == false) || (!state.esp32Online && cloudControlReady)` vào `rememberOwnerConfirmation(...)` để không bị khóa chết nút Xác nhận trên máy không có khóa màn hình!

---

## 12. Xử lý lỗi và concurrency

1. **Tách biệt Mutex hoàn toàn:** Luồng Cloud dùng `private val cloudCommandMutex = Mutex()` riêng; **tuyệt đối không dùng `network` Mutex của LAN** để tránh lệnh Cloud đang chờ 15s làm block vòng lặp LAN 1s khi người dùng vừa bước về nhà.
2. **Hủy sạch khi đổi trạng thái Auth / Sign-out / LAN Online trở lại:**
   - Nếu `logout()` được gọi: hủy mọi job gửi lệnh Cloud đang chạy và reset cờ `commands` / `modeBusy` / `ventilationBusy` / `clothesBusy`.
   - Trong `CloudCommandCoordinator`: luôn bọc `observeAck` trong `withTimeoutOrNull(timeoutMs)` để đảm bảo Flow lắng nghe RTDB được đóng ngay khi nhận ack hoặc quá hạn (không leak listener!).
3. **Không treo trạng thái `busy`:** Mọi nhánh Cloud trong `SmartHomeViewModel` phải dùng `try { ... } finally { /* reset busy */ }`.

---

## 13. Bất biến cần bảo toàn

1. **100% LAN-First & Zero LAN Regression:** Khi `state.esp32Online == true`, mọi nút trên `HomeScreen` và mọi lệnh trong `SmartHomeViewModel` đi qua đúng code LAN cũ; `SmartHomeState.esp32Online` KHÔNG BAO GIỜ bị set thành `true` bởi dữ liệu Cloud.
2. **Pure Kotlin Cloud Layer:** `RtdbPaths.kt`, `CloudDeviceModels.kt`, `CloudMapper.kt`, `CloudDeviceRepository.kt`, `DataSourceResolver.kt`, `CloudCommandCoordinator.kt` **TUYỆT ĐỐI KHÔNG** import `com.google.firebase.*`. (Kiểm tra bằng `CloudIsolationTest`!)
3. **Backward Compatibility của toàn bộ Unit Tests hiện có:** Không làm vỡ bất kỳ test nào trong `DataSourceResolverTest`, `CloudFallbackObserverTest`, `CloudMapperTest`, `RtdbDevicePathTest`, `RtdbSnapshotParsingTest`, `CloudIsolationTest`, `CloudSmokeSyncTest`.
4. **Không lộ bí mật:** `buildCommandPayload` và `sendCommand` phải chặn mọi khóa/giá trị chứa `deviceKey`.

---

## 14. Tiêu chí hoàn thành

### Tiêu chí thiết kế (Nhánh A)
- [ ] `RtdbPaths`, `CloudDeviceModels`, `CloudMapper`, `CloudDeviceRepository`, `RtdbDeviceRepository`, `CloudFallbackObserver`, `DataSourceResolver`, `CloudCommandCoordinator` triển khai đầy đủ theo Mục 9–12.
- [ ] `SmartHomeViewModel` hỗ trợ điều khiển qua Cloud tách biệt hoàn toàn với LAN.
- [ ] `HomeScreen`, `Components`, `SecurityCard`, `SmokeVentilationCard`, `CloudSyncStatus`, `MainActivity` mở khóa nút Cloud mượt mà và sửa bẫy `OwnerConfirmation`.
- [ ] Đã viết `CloudDirectControlTest.kt` phủ tối thiểu:
  - Validate đường dẫn `state/device`, `commands/$cmdId`, `acks/$cmdId` và từ chối `cmdId` sai regex.
  - `CloudMapper.buildCommandPayload` cho đủ 7 loại lệnh + từ chối `ttlMs` ngoài `1000..300000`, từ chối `params` sai kiểu/thiếu khóa/chứa `deviceKey`.
  - `RtdbDeviceRepository.parseAckValues` hợp lệ & malformed.
  - `DataSourceResolver`: ưu tiên `LAN` khi `esp32Online=true`; trả `canRemoteControl=true` khi `deviceState` online & tươi `<= 60s` (kể cả lệch đồng hồ nhẹ với `localLastSeen`); hạ về `canRemoteControl=false` khi `deviceState` quá 60s hoặc `online=false`; giữ nguyên hành vi fallback `gatewayState` chỉ đọc.
  - `CloudFallbackObserver`: nhận đồng thời `deviceState` và `gatewayState`, ưu tiên `effectiveState` mới hơn, hủy sạch khi `esp32Online=true` hoặc sign-out.
  - `CloudCommandCoordinator`: đủ 5 trường hợp `ok`, `rejected`, `expired`, `failed`, `timeout` + lỗi `PermissionDenied`/`Offline`.

### Lệnh & Kịch bản kiểm thử bắt buộc (Nhánh B)
1. **Chạy toàn bộ JVM Unit Tests (bắt buộc PASS 100%, không skip/xóa test cũ):**
   ```powershell
   .\gradlew.bat :app:testDebugUnitTest
   ```
2. **Build APK Debug (bắt buộc thành công):**
   ```powershell
   .\gradlew.bat :app:assembleDebug
   ```
3. **Kịch bản kiểm thử thực tế End-to-End (LAN & 4G):**
   - **TC1 (LAN):** Điện thoại cùng Wi-Fi ESP32 → `"Nguồn: LAN trực tiếp"` → điều khiển tất cả thiết bị hoạt động y hệt trước đây.
   - **TC2 (4G / Cloud):** Tắt Wi-Fi bật 4G → sau ~3s đổi sang `"ESP32 trực tuyến (Cloud)"` / `"Nguồn: Cloud (điều khiển từ xa)"` → bật Đèn, mở Cửa (test cả máy không có khóa màn hình không bị kẹt dialog!), thử Còi, đổi `AWAY`/`HOME`, mở/đóng Cửa sổ, bật/tắt Quạt, Thu/Phơi giàn phơi → ESP32 phản hồi thật & UI cập nhật trạng thái từ `state/device`.
   - **TC3 (ESP32 mất nguồn khi đang 4G):** Rút nguồn ESP32 → thử bấm nút báo timeout gọn (không kẹt loading); sau > 60s UI tự chuyển `"Nguồn: Cloud (chỉ đọc)"` và khóa nút.
   - **TC4 (Chuyển mạng 4G → LAN):** Bật lại Wi-Fi nhà → App tự quay về `"Nguồn: LAN trực tiếp"` không crash, không treo nút.

---

## 15. Static verification (CHỈ dành cho Nhánh A)

```powershell
git diff --stat
Select-String -Path "app/src/main/java/com/example/smarthomeai/cloud/RtdbPaths.kt","app/src/main/java/com/example/smarthomeai/cloud/CloudDeviceModels.kt","app/src/main/java/com/example/smarthomeai/cloud/CloudMapper.kt","app/src/main/java/com/example/smarthomeai/cloud/CloudDeviceRepository.kt","app/src/main/java/com/example/smarthomeai/cloud/DataSourceResolver.kt","app/src/main/java/com/example/smarthomeai/cloud/CloudCommandCoordinator.kt" -Pattern "com\.google\.firebase"
Select-String -Path "app/src/main/java/com/example/smarthomeai/data/SmartHomeViewModel.kt" -Pattern "cloudCommandMutex|activeCloudControlTarget|CloudCommandType"
Select-String -Path "app/src/main/java/com/example/smarthomeai/ui/screens/HomeScreen.kt","app/src/main/java/com/example/smarthomeai/MainActivity.kt" -Pattern "canRemoteControl|cloudControlReady"
```

- Xác nhận: lệnh `Select-String` tìm `com.google.firebase` trên 6 file thuần Kotlin phải trả về **rỗng**!

---

## 16. Handoff report (Mẫu bắt buộc cuối Nhánh A)

```text
TASK RESULT: PASS (CODE IMPLEMENTED — STATIC CHECKS ONLY)
BRANCH / COMMIT: <branch> / <short_hash>
CHANGES:
- <liệt kê ngắn từng file Mục 6 và thay đổi chính>
STATIC CHECKS: <tóm tắt kết quả lệnh Mục 15 — xác nhận 0 vi phạm Firebase isolation>
VERIFICATION: NOT RUN BY BRANCH A
REAL-WORLD TEST: PENDING INDEPENDENT TEST (BRANCH B)
RISKS / NOTES: <nếu có>

>>> ĐÃ HOÀN TẤT NHÁNH A (MODEL TRIỂN KHAI). Vui lòng chuyển sang NHÁNH B (Model Kiểm thử độc lập) ngay trong cuộc hội thoại này để chạy Gradle test/build và xác minh Prompt 02.
```

---

## 17. Rollback

```powershell
git revert <commit_hash_prompt_02>
```
- Hoàn tác sạch tầng Android Cloud Control, quay về trạng thái App LAN + Cloud Read-Only ban đầu mà không làm mất firmware Bước 1.

---

## 18. Git commit (BẮT BUỘC cho Nhánh A)

```powershell
git status --short
git add app/src/main/java/com/example/smarthomeai/cloud/RtdbPaths.kt app/src/main/java/com/example/smarthomeai/cloud/CloudDeviceModels.kt app/src/main/java/com/example/smarthomeai/cloud/CloudMapper.kt app/src/main/java/com/example/smarthomeai/cloud/CloudDeviceRepository.kt app/src/main/java/com/example/smarthomeai/cloud/RtdbDeviceRepository.kt app/src/main/java/com/example/smarthomeai/cloud/CloudFallbackObserver.kt app/src/main/java/com/example/smarthomeai/cloud/DataSourceResolver.kt app/src/main/java/com/example/smarthomeai/cloud/CloudCommandCoordinator.kt app/src/main/java/com/example/smarthomeai/data/SmartHomeViewModel.kt app/src/main/java/com/example/smarthomeai/ui/screens/HomeScreen.kt app/src/main/java/com/example/smarthomeai/ui/components/Components.kt app/src/main/java/com/example/smarthomeai/ui/components/SecurityCard.kt app/src/main/java/com/example/smarthomeai/ui/components/SmokeVentilationCard.kt app/src/main/java/com/example/smarthomeai/ui/components/CloudSyncStatus.kt app/src/main/java/com/example/smarthomeai/MainActivity.kt app/src/test/java/com/example/smarthomeai/cloud/FakeCloudDeviceRepository.kt app/src/test/java/com/example/smarthomeai/cloud/CloudDirectControlTest.kt
git diff --cached --stat
git commit -m "Bổ sung điều khiển từ xa qua Firebase RTDB và mở khóa điều khiển Cloud trên HomeScreen"
```

> **TUYỆT ĐỐI KHÔNG chạy `git push`.** Không `git add` các file ngoài Mục 6.

---

## 19. Điều kiện dừng

- **Nhánh A phải DỪNG NGAY** nếu:
  - Phát hiện cần sửa `cloud-rules/database.rules.src.json` hoặc `esp32/**` để hoàn thành Bước 2 (sai ranh giới — báo người dùng).
  - Phát hiện thay đổi chữ ký bắt buộc phải sửa các file test cũ ngoài `FakeCloudDeviceRepository.kt`.
- **Nhánh B phải DỪNG NGAY** nếu:
  - `testDebugUnitTest` hoặc `assembleDebug` có bất kỳ lỗi biên dịch / test fail nào (kể cả test cũ) — phân loại `CRITICAL`/`HIGH`, báo rõ bằng chứng, **không tự sửa implementation**.
