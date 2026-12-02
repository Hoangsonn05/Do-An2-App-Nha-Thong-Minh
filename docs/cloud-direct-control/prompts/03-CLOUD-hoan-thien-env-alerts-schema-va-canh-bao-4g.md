# PROMPT 03 — CLOUD-B3: HOÀN THIỆN TRẢI NGHIỆM CLOUD — MỞ RỘNG `state/device`, ĐỒNG BỘ `telemetry`/`events` TỪ ESP32, NỐI `EnvironmentScreen` & `AlertsScreen` VÀ CẢNH BÁO 4G (MỨC A)

> **Quy trình bắt buộc trong cùng cuộc hội thoại:** Chạy tuần tự **NHÁNH A — MODEL TRIỂN KHAI** → dừng sau commit và báo người dùng chuyển sang **NHÁNH B — MODEL KIỂM THỬ ĐỘC LẬP**. Không gộp hai nhánh, không bắt người dùng gửi lại prompt.

---

## 1. Vai trò và nhiệm vụ

- **NHÁNH A (Model Triển Khai):** Là Full-Stack IoT Engineer (Firebase Rules + ESP32 Firmware + Android Compose) thực hiện trọn gói Bước 3:
  1. Mở rộng `state/device/values` trong `database.rules.src.json` (và sinh `database.rules.json` tương ứng) thêm `clothesRetracted`, `raining`, `rainRetractEnabled`, `doorBlocked`, `longSensors` — **GIỮ NGUYÊN 100% `state/gateway/values`** để không phá vỡ test Rules CD-2 cũ.
  2. Cập nhật `firebase_cloud.h` / `SmartHomeESP32.ino` đẩy đủ 4 trường mới trong `state/device/values`, đồng thời đẩy định kỳ `telemetry/{yyyyMMddHHmm}_d` và thời gian thực `events/d_{cloudStream16}_{seq}` trên Core 0.
  3. Mở rộng `RtdbDeviceRepository` (`observeRecentTelemetry`), `CloudFallbackObserver`, `HomeScreen` (hiển thị đủ Mưa/Giàn phơi/Vật cản cửa trên Cloud), nối `EnvironmentScreen` (số đo trực tiếp + biểu đồ lịch sử Cloud) và `AlertsScreen` (Hoạt động + Cảnh báo Cloud).
  4. Bổ sung **Cảnh báo cháy / trộm qua 4G (Mức A — 0đ, không cần Blaze plan):** trong `SmartHomeViewModel`, khi nhận được `CloudEventRecord` mới (`receivedAt > sessionStartMs`, dedup theo `event.id`) có `severity == "critical"` (hoặc cảnh báo khói/chuyển động đột nhập) khi đang ở chế độ Cloud, tự kích hoạt `Notifier.notify()` sẵn có.
  5. Viết test mới: `cloud-rules/test/device-direct-state-rules.test.mjs` và `CloudTelemetryEventsAlertTest.kt` (**không chạy ở Nhánh A**).
- **NHÁNH B (Model Kiểm Thử Độc Lập):** Là Independent QA Engineer đọc Handoff + `git diff` Nhánh A, chạy toàn bộ Firebase Rules Emulator tests (`demo-smarthomeai`), toàn bộ JVM unit tests + `assembleDebug`, kiểm tra biên dịch ESP32 (nếu có `arduino-cli`) và xác minh kịch bản thực tế 4G/LAN tại Mục 14.

### Quy trình bắt buộc theo từng nhánh

#### NHÁNH A — MODEL TRIỂN KHAI (15 bước)
1. Kiểm tra `git rev-parse HEAD` và `git status --porcelain` theo Mục 2.
2. Đọc lại các file liên quan thuộc Mục 6 và kiểm tra nhanh `cloud-rules/test/gateway-payload.test.mjs` để chắc chắn không động vào ràng buộc CD-2 của `state/gateway`.
3. Đối chiếu từng yêu cầu ở Mục 4–13 với source thực tế.
4. Chốt phương án kỹ thuật chi tiết theo Mục 9–12.
5. Triển khai toàn bộ các file thuộc Mục 6, kèm viết 2 file test mới (`device-direct-state-rules.test.mjs` và `CloudTelemetryEventsAlertTest.kt`) (**không chạy**).
6. Không mở rộng phạm vi ra ngoài danh sách file ở Mục 6.
7. Chỉ chạy **static checks** quy định tại Mục 15.
8. **KHÔNG chạy unit tests.**
9. **KHÔNG chạy Android instrumented tests.**
10. **KHÔNG chạy Firebase Emulator / Android Emulator.**
11. **KHÔNG chạy Gradle build / Arduino compile.**
12. **KHÔNG chạy benchmark hoặc workload xác minh.**
13. Xuất **Handoff Report** đúng mẫu Mục 16.
14. Tạo **01 Git commit tiếng Việt** theo Mục 18 (`git add` tường minh chỉ các file Mục 6, **TUYỆT ĐỐI KHÔNG `git push`**).
15. **DỪNG** hoàn toàn và thông báo rõ để người dùng chuyển sang **Model Kiểm thử độc lập (Nhánh B)** ngay trong cuộc hội thoại.

#### NHÁNH B — MODEL KIỂM THỬ ĐỘC LẬP (10 bước)
1. Đọc báo cáo Handoff của Nhánh A.
2. Đọc toàn bộ `git show --stat HEAD` và `git diff HEAD~1..HEAD`.
3. Kiểm tra code thực tế đối chiếu tiêu chí hoàn thành (Mục 14) và các bất biến bảo toàn (Mục 13).
4. Bổ sung test độc lập nếu thiếu độ phủ và trực tiếp chạy toàn bộ lệnh kiểm thử tại Mục 14 (Rules build + Rules Emulator + Gradle JVM tests + `assembleDebug`).
5. **KHÔNG** tự ý sửa code sản xuất.
6. **KHÔNG** tự vá lỗi phát hiện được trong code của Nhánh A.
7. Phân loại mọi lỗi phát hiện theo `CRITICAL` / `HIGH` / `MEDIUM` / `LOW`.
8. Cung cấp bằng chứng tái hiện cụ thể (`file:dòng`, tên test, assertion/log).
9. Xuất báo cáo kiểm thử độc lập (ghi rõ tổng số test pass/fail/skip cho cả Rules Emulator và Android JVM).
10. Nếu phát hiện lỗi cần sửa: **DỪNG** và yêu cầu người dùng phê duyệt prompt sửa lỗi riêng. Nếu `PASS` hoàn toàn: xác nhận đủ điều kiện chuyển sang **Kiểm toán tổng thể (`AUDIT-PLAN-POST-INTEGRATION.md`)**.

---

## 2. Checkpoint đầu vào

- **Điều kiện tiên quyết:** **Prompt 01 (CLOUD-B1)** và **Prompt 02 (CLOUD-B2)** đều đã hoàn tất Nhánh A + Nhánh B (`PASS`).
- **Branch:** `feat/cloud-direct-control` (nằm ngay sau commit của Prompt 02).
- **Working tree bắt buộc:** Không có thay đổi chưa commit trong `cloud-rules/`, `esp32/`, `app/.../cloud/`, `app/.../data/`, `app/.../ui/screens/{HomeScreen,EnvironmentScreen,AlertsScreen}.kt`.
- **Lệnh kiểm tra đầu phiên:**
  ```powershell
  git rev-parse --short HEAD; git status --porcelain -- cloud-rules esp32 app/src/main/java/com/example/smarthomeai/cloud app/src/main/java/com/example/smarthomeai/data app/src/main/java/com/example/smarthomeai/ui/screens/HomeScreen.kt app/src/main/java/com/example/smarthomeai/ui/screens/EnvironmentScreen.kt app/src/main/java/com/example/smarthomeai/ui/screens/AlertsScreen.kt
  ```

---

## 3. Trạng thái hiện tại đã xác minh

1. `cloud-rules/database.rules.src.json:160-195`: `state/device/values` mới chỉ có 12 khóa cơ bản (`light`, `door`, `alarm`, `motion`, `monitoring`, `temp`, `hum`, `mode`, `smokePpm`, `smokeAlert`, `window`, `fan`) và `$other: false`. Chưa có `clothesRetracted`, `raining`, `rainRetractEnabled`, `doorBlocked`, `longSensors`.
2. `cloud-rules/database.rules.src.json:131-155`: `state/gateway/values` đã có `longSensors`, nhưng cố ý chặn `raining` / `clothesRetracted` theo quyết định CD-2 (được khóa bởi `cloud-rules/test/gateway-payload.test.mjs`) ⇒ **CHỈ mở rộng `state/device/values`, KHÔNG sửa `state/gateway/values`**.
3. `cloud-rules/database.rules.src.json:214-232, 275-292`:
   - `telemetry/$recordId`: đã cho phép `@DEVICE` ghi create-only `$recordId` khớp `^[0-9]{12}_d$` (`yyyyMMddHHmm_d`) với `source: "device"`, `values: { temp, hum, smokePpm }`.
   - `events/$eventId`: đã cho phép `@DEVICE` ghi create-only `$eventId` khớp `^d_[A-Za-z0-9]{1,16}_[0-9]{1,10}$` với `source: "device"`, `stream` khớp `^[A-Za-z0-9]{1,16}$`, `severity` thuộc `info | warn | critical`.
4. `EnvironmentScreen.kt:29-220`: Đang chỉ đọc `state` cục bộ (LAN + SQLite local), chưa nối `deviceBridge.cloudSnapshot` nên khi dùng 4G chỉ hiện số đo lần cuối LAN.
5. `AlertsScreen.kt:22-111`: Đang chỉ hiển thị `state.alerts` và `state.deviceEvents` cục bộ, chưa hợp nhất `cloudSnapshot.recentEvents`.
6. `CloudSyncStatus.kt:81-128`: Đã có sẵn hàm dịch tiếng Việt đầy đủ `cloudEventTitle(type: String)` cho mọi sự kiện ESP32!
7. `Notifier.kt:16-34`: Đã có sẵn kênh thông báo `smart_home_alerts` (`IMPORTANCE_HIGH`) và `notify(title, text, alertId)` mở thẳng `AlertsScreen`.

---

## 4. Mục tiêu cụ thể

1. Mở rộng `state/device/values` trong `database.rules.src.json` (và đồng bộ `database.rules.json`) thêm 5 khóa tùy chọn: `clothesRetracted`, `raining`, `rainRetractEnabled`, `doorBlocked`, `longSensors` — giữ nguyên `$other: false` và giữ nguyên 100% `state/gateway/values`.
2. Cập nhật ESP32 (`firebase_cloud.h` + `SmartHomeESP32.ino`) để:
   - Bổ sung `clothesRetracted`, `raining`, `rainRetractEnabled`, `doorBlocked` vào `state/device/values`.
   - Đẩy `telemetry/{yyyyMMddHHmm}_d` định kỳ mỗi 2–5 phút khi `clockReady()`.
   - Đẩy `events/d_{cloudStream16}_{seq}` cho các sự kiện mới trong `journal` với `cloudStream16` 16 ký tự hex sạch.
3. Mở rộng tầng Cloud Android (`observeRecentTelemetry`, `GatewayStateSnapshot` thêm 4 trường boolean mới) để `HomeScreen` hiển thị đủ **Mưa / Giàn phơi / Vật cản cửa** trên Cloud; nối `EnvironmentScreen` (số đo trực tiếp + biểu đồ lịch sử từ Cloud telemetry) và `AlertsScreen` (tab Hoạt động + Cảnh báo từ Cloud events).
4. Triển khai **Cảnh báo cháy / trộm qua 4G (Mức A)** trong `SmartHomeViewModel` bằng `Notifier.notify()` sẵn có (0đ, không cần Firebase Blaze plan / FCM).

---

## 5. Phạm vi chức năng

### Trong phạm vi
- Rules: `cloud-rules/database.rules.src.json`, `cloud-rules/database.rules.json`, thêm `cloud-rules/test/device-direct-state-rules.test.mjs`.
- ESP32: `esp32/SmartHomeESP32/firebase_cloud.h`, `esp32/SmartHomeESP32/SmartHomeESP32.ino`.
- Android Cloud & ViewModel: `CloudDeviceModels.kt`, `CloudDeviceRepository.kt`, `RtdbDeviceRepository.kt`, `CloudFallbackObserver.kt`, `SmartHomeViewModel.kt`.
- Android UI: `HomeScreen.kt` (cập nhật hiển thị mưa/giàn phơi/vật cản từ `deviceState`), `EnvironmentScreen.kt`, `AlertsScreen.kt`.
- Android Test: `FakeCloudDeviceRepository.kt` + thêm `CloudTelemetryEventsAlertTest.kt`.

### Ngoài phạm vi
- **Không** sửa `state/gateway/values` trong Rules hay `CloudGatewaySync.kt` (giữ nguyên CD-2).
- **Không** thêm `firebase-messaging` (FCM) hay Cloud Functions vào `app/build.gradle.kts` (đã chốt dùng Mức A 0đ).
- **Không** sửa `Esp32Client.kt`, `Storage.kt`, `Notifier.kt`, `CloudCommandCoordinator.kt`, `face/**`, `CameraScreens.kt`.
- **Không** tự chạy `firebase deploy --only database` trong Nhánh A hay Nhánh B — việc deploy Rules lên Production Firebase do người dùng xác nhận và chạy sau khi Nhánh B `PASS` trên Emulator!

---

## 6. File được phép sửa

### Sửa đổi (`WRITE`)
1. `cloud-rules/database.rules.src.json`
2. `cloud-rules/database.rules.json`
3. `esp32/SmartHomeESP32/firebase_cloud.h`
4. `esp32/SmartHomeESP32/SmartHomeESP32.ino`
5. `app/src/main/java/com/example/smarthomeai/cloud/CloudDeviceModels.kt`
6. `app/src/main/java/com/example/smarthomeai/cloud/CloudDeviceRepository.kt`
7. `app/src/main/java/com/example/smarthomeai/cloud/RtdbDeviceRepository.kt`
8. `app/src/main/java/com/example/smarthomeai/cloud/CloudFallbackObserver.kt`
9. `app/src/main/java/com/example/smarthomeai/data/SmartHomeViewModel.kt`
10. `app/src/main/java/com/example/smarthomeai/ui/screens/HomeScreen.kt`
11. `app/src/main/java/com/example/smarthomeai/ui/screens/EnvironmentScreen.kt`
12. `app/src/main/java/com/example/smarthomeai/ui/screens/AlertsScreen.kt`
13. `app/src/test/java/com/example/smarthomeai/cloud/FakeCloudDeviceRepository.kt`

### Thêm mới (`NEW`)
1. `cloud-rules/test/device-direct-state-rules.test.mjs`
2. `app/src/test/java/com/example/smarthomeai/cloud/CloudTelemetryEventsAlertTest.kt`

---

## 7. File bị cấm sửa

- `cloud-rules/database.rules.src.json` nhánh `state/gateway` (không thêm `raining`/`clothesRetracted` vào `state/gateway`).
- `cloud-rules/test/rules.test.mjs`, `cloud-rules/test/gateway-payload.test.mjs`, `cloud-rules/test/smoke-mq2-rules.test.mjs`, `cloud-rules/test/build-rules.test.mjs`.
- `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`.
- `app/src/main/java/com/example/smarthomeai/data/Esp32Client.kt`, `Storage.kt`, `Notifier.kt`.
- `app/src/main/java/com/example/smarthomeai/cloud/CloudGatewaySync.kt`, `CloudCommandCoordinator.kt`, `RtdbCloudRepository.kt`.
- `app/src/main/java/com/example/smarthomeai/face/**`, `ui/screens/CameraScreens.kt`.
- Toàn bộ file test JVM hiện hữu ngoài `FakeCloudDeviceRepository.kt`.

---

## 8. Dependency

- **Phụ thuộc đầu vào:** Commit hoàn tất + Nhánh B `PASS` của **Prompt 01 (CLOUD-B1)** và **Prompt 02 (CLOUD-B2)**.
- **Làm đầu vào cho:** **Kiểm toán tổng thể (`AUDIT-PLAN-POST-INTEGRATION.md`)**.

---

## 9. Kiến trúc triển khai

1. **Mở rộng `cloud-rules/database.rules.src.json` tại `state/device/values` (dòng 176–191):**
   ```json
   "clothesRetracted": { ".validate": "newData.isBoolean()" },
   "raining": { ".validate": "newData.isBoolean()" },
   "rainRetractEnabled": { ".validate": "newData.isBoolean()" },
   "doorBlocked": { ".validate": "newData.isBoolean()" },
   "longSensors": {
     ".validate": "newData.hasChildren()",
     "lightLux": { ".validate": "newData.isNumber() && newData.val() >= 0 && newData.val() <= 60000" },
     "reedClosed": { ".validate": "newData.isBoolean()" },
     "rainRaw": { ".validate": "newData.isNumber() && newData.val() >= 0 && newData.val() <= 4095 && newData.val() % 1 === 0" },
     "rfidReady": { ".validate": "newData.isBoolean()" },
     "lcdReady": { ".validate": "newData.isBoolean()" },
     "$other": { ".validate": false }
   },
   "$other": { ".validate": false }
   ```
   Đồng bộ chính xác sang `cloud-rules/database.rules.json` (mở rộng đầy đủ mọi `@TOKEN`, 0 token thừa).
2. **Mở rộng ESP32 (`firebase_cloud.h` + `SmartHomeESP32.ino`):**
   - Bổ sung vào `CloudStateSnapshot`: `bool clothesRetracted`, `bool raining`, `bool rainRetractEnabled`, `bool doorBlocked` (tính bằng `unsafeDoorZone()` khi `home.door == true` hoặc `obstacleInput.value || ultrasonicObjectDetected(distanceCm)`).
   - **Telemetry (`_d`):** Mỗi `120_000 ms` (2 phút) khi `clockReady() && (hasDht || hasSmokePpm)`, định dạng UTC `yyyyMMddHHmm` → `PUT .../telemetry/{yyyyMMddHHmm}_d.json` với `source: "device"`, `reportedBy: <uid>`, `receivedAt: {".sv": "timestamp"}`, `deviceTs`, `values: { temp, hum, smokePpm }`. Tránh ghi trùng cùng `recordId` trong cùng phút.
   - **Events (`d_`):**
     - Sinh `cloudStream16`: 16 ký tự hex viết thường (`%08lx%08lx` từ `(uint32_t)(ESP.getEfuseMac() & 0xFFFFFFFFULL)` và `journal.generation`) → luôn khớp tuyệt đối `^[A-Za-z0-9]{1,16}$`.
     - Core 1 đẩy `CloudEventItem{seq, epochMs, kind}` vào `cloudEventQueue` (hoặc copy từ `journal` ring buffer những mục có `seq > lastUploadedSeq`).
     - Core 0 phân loại `severity` (`smoke_detected`, `smoke_auto_vent`, `motion_alarm`, `proximity_alarm`, `alarm_started` → `"critical"`; `rain_started`, `servo_overdue`, `servo_blocked`, `exit_waiting`, `clothes_rain_retract`, `motion_waiting` → `"warn"`; còn lại `"info"`) rồi `PUT .../events/d_{cloudStream16}_{seq}.json` (tối đa 5 sự kiện mỗi vòng lặp Core 0 để không làm trễ poll `commands`).
3. **Mở rộng Android Cloud Models & Repository:**
   - `GatewayStateSnapshot`: thêm cuối constructor (có default `null` bảo toàn 100% test cũ):
     ```kotlin
     val clothesRetracted: Boolean? = null,
     val raining: Boolean? = null,
     val rainRetractEnabled: Boolean? = null,
     val doorBlocked: Boolean? = null
     ```
   - `CloudDeviceSnapshot`: thêm cuối constructor `val recentTelemetry: List<CloudTelemetrySnapshot> = emptyList()`.
   - `CloudDeviceRepository`: thêm `fun observeRecentTelemetry(expectedUid: String, homeId: String, deviceId: String, limit: Int = 60): Flow<CloudResult<List<CloudTelemetrySnapshot>>>` (có default fallback hoặc triển khai trong `RtdbDeviceRepository` dùng `orderByKey().limitToLast(limit)` và `FakeCloudDeviceRepository`).
   - `CloudFallbackObserver`: thêm nhánh lắng nghe `observeRecentTelemetry` (có thể gộp thay cho hoặc chạy song song `observeLatestTelemetry` — `latestTelemetry = recentTelemetry.lastOrNull()` để tiết kiệm 1 listener RTDB!).

---

## 10. Luồng dữ liệu

```text
[ESP32 Core 0]
  ├─► PUT state/device (12 trường + clothesRetracted/raining/rainRetractEnabled/doorBlocked)
  ├─► PUT telemetry/{yyyyMMddHHmm}_d (mỗi 2 phút khi clockReady)
  └─► PUT events/d_{cloudStream16}_{seq} (mỗi khi có sự kiện mới trong journal)
           │
           ▼
[Firebase RTDB] ──► [CloudFallbackObserver (chỉ chạy khi !esp32Online)]
                          │
                          ├──► HomeScreen: hiển thị Mưa, Giàn phơi, Vật cản cửa & khóa nút Đóng cửa nếu doorBlocked
                          ├──► EnvironmentScreen: LiveSensorsCard + SensorChart (gộp recentTelemetry) + CSV
                          ├──► AlertsScreen: tab Hoạt động (recentEvents) + tab Cảnh báo (warn/critical)
                          └──► SmartHomeViewModel (Cảnh báo 4G Mức A):
                                  event mới (receivedAt > observerStartedAt && severity == "critical")
                                  ──► dedup ID ──► Notifier.notify(cloudEventTitle(type), ..., event.id)
```

---

## 11. Logic nghiệp vụ

1. **`HomeScreen.kt`:**
   - `rainText` khi `cloudFallbackSnapshot != null`: đọc `cloudFallbackSnapshot.effectiveState?.raining` (`true → "Đang mưa"`, `false → "Không mưa"`, `null → "—"`).
   - `ClotheslineCard` khi ở Cloud: hiển thị trạng thái thực `clothesRetracted` (`"Đã thu vào"` / `"Đang phơi ngoài"`), trạng thái `raining`, và khóa nút `"Phơi ra"` khi `raining == true && rainRetractEnabled == true` (đồng nhất 100% với LAN!).
   - `DoorControlCard` khi ở Cloud: nếu `effectiveState?.doorBlocked == true`, hiển thị `StatusPill("Có vật cản")` và khóa nút `"Đóng cửa"`.
2. **`EnvironmentScreen.kt`:**
   - Nhận thêm `deviceBridge: CloudDeviceUiBridge? = rememberActiveCloudDeviceBridge()` (default param giữ tương thích ngược mọi caller/test cũ!).
   - Tính `resolvedSource = DataSourceResolver.resolve(state.esp32Online, state.lastSeen, cloudSnapshot)`.
   - Khi `resolvedSource.source == DataSource.LAN`: giữ nguyên 100% `LiveSensorsCard`, biểu đồ `samples`/`liveSamples` và xuất CSV cũ.
   - Khi `resolvedSource.source == DataSource.CLOUD`:
     - `LiveSensorsCard` hiển thị giá trị từ `cloudSnapshot.effectiveState` (Nhiệt độ, Độ ẩm, Chuyển động, Mưa, Khói MQ-2, Cửa sổ, Quạt, Báo động) với nhãn phụ `"Nguồn: Cloud · cập nhật lúc HH:mm"`.
     - `samples` cho `HistoryRange.DAY` / `HistoryRange.WEEK`: hợp nhất `state.samples` với `cloudSnapshot.recentTelemetry` (quy đổi sang `SensorSample(timestamp = deviceTs ?: receivedAt, temperature = temp ?: 0, humidity = hum ?: 0, smokePpm = smokePpm)` — chỉ quy đổi bản ghi có đủ `temp != null && hum != null` cho biểu đồ nhiệt/ẩm, và bản ghi có `smokePpm != null` cho biểu đồ khói), dedup theo phút và sắp xếp tăng dần theo `timestamp`.
3. **`AlertsScreen.kt`:**
   - Nhận thêm `deviceBridge: CloudDeviceUiBridge? = rememberActiveCloudDeviceBridge()` (default param giữ tương thích ngược!).
   - Tab **Hoạt động**: hợp nhất `state.deviceEvents` + các `CloudEventRecord` từ `cloudSnapshot.recentEvents` (dedup theo `(stream, seq)` hoặc `id`), sắp xếp mới nhất lên đầu, hiển thị tiêu đề qua `cloudEventTitle(type)` và nhãn thời gian + tag nguồn `"Cloud"` nếu đến từ Cloud.
   - Tab **Cảnh báo**: hợp nhất `state.alerts` + các `CloudEventRecord` có `severity in {"warn", "critical"}` ánh xạ sang `AlertItem` (map `type` sang `AlertType.SMOKE / MOTION / DOOR / ENVIRONMENT`, tiêu đề qua `cloudEventTitle`, `id = "cloud:${event.id}"` để tránh trùng với cảnh báo LAN và vẫn cho phép bấm `"Đã kiểm tra"` bằng tập `reviewedCloudAlertIds` trong màn hình hoặc ViewModel).
4. **Cảnh báo cháy / trộm qua 4G (Mức A — `SmartHomeViewModel.kt`):**
   - Trong `init` của `SmartHomeViewModel`, quan sát `cloudSnapshot.map { it?.recentEvents.orEmpty() }.distinctUntilChanged()`.
   - Lưu mốc `cloudAlertSessionStartMs = System.currentTimeMillis()` (cập nhật khi đăng nhập/bắt đầu phiên Cloud) và tập `notifiedCloudEventIds: MutableSet<String>` (giới hạn 200 phần tử).
   - Khi `!_state.value.esp32Online && _state.value.notifyEnabled`:
     - Với mỗi `event` trong `recentEvents` thỏa:
       - `event.severity == "critical"` (gồm `smoke_detected`, `smoke_auto_vent`, `motion_alarm`, `proximity_alarm`, `alarm_started`)
       - `event.receivedAt > cloudAlertSessionStartMs` (chống bắn bão thông báo cho lịch sử cũ khi mới mở app!)
       - `event.id !in notifiedCloudEventIds`
       - Nếu là sự kiện khói (`event.type.startsWith("smoke_")`) thì kiểm tra thêm `_state.value.smokeAlertsEnabled`.
     - Thêm `event.id` vào `notifiedCloudEventIds` và gọi `notifier.notify(cloudEventTitle(event.type), "Cảnh báo từ xa qua Cloud · Chạm để xem Nhật ký.", "cloud:${event.id}")`.
   - Khi `logout()`: xóa `notifiedCloudEventIds`.

---

## 12. Xử lý lỗi và concurrency

1. **ESP32 Core 0:** Đẩy `telemetry` và `events` chạy sau `acks` và `state/device` trên cùng 1 `WiFiClientSecure` duy nhất — không bao giờ làm đói vòng poll `commands`. Nếu gặp HTTP `401 Permission Denied` khi ghi `telemetry`/`events` trùng khóa create-only (`_d` / `d_`), đánh dấu đã ghi để không retry vô hạn.
2. **Android Cloud Alert Mức A:** Chạy trong `viewModelScope` tách hoàn toàn khỏi `network` Mutex; luôn lọc `event.receivedAt > cloudAlertSessionStartMs` để mở app lên không spam 20 thông báo cũ.
3. **Firebase Rules Emulator:** Chỉ chạy với project giả lập `demo-smarthomeai`, tuyệt đối không trỏ production.

---

## 13. Bất biến cần bảo toàn

1. **Zero LAN Regression:** Khi `state.esp32Online == true`, `HomeScreen`, `EnvironmentScreen`, `AlertsScreen` và `SmartHomeViewModel` hoạt động 100% như trước khi thêm Bước 3; không bắn trùng thông báo LAN + Cloud vì luồng cảnh báo Cloud chỉ kích hoạt khi `!_state.value.esp32Online`.
2. **CD-2 Gateway Rules Intact:** Toàn bộ test Rules cũ (`rules.test.mjs`, `gateway-payload.test.mjs`, `smoke-mq2-rules.test.mjs`, `build-rules.test.mjs`) phải giữ nguyên file không sửa và **PASS 100%** (tức là `state/gateway` vẫn từ chối `raining` / `clothesRetracted`).
3. **Pure Kotlin Cloud Layer:** Không có import `com.google.firebase.*` trong `CloudDeviceModels.kt`, `CloudDeviceRepository.kt`, `CloudFallbackObserver.kt`.
4. **No Production Deploy Without Approval:** Không tự chạy `firebase deploy`.

---

## 14. Tiêu chí hoàn thành

### Tiêu chí thiết kế (Nhánh A)
- [ ] `cloud-rules/database.rules.src.json` & `database.rules.json` mở đúng 5 khóa mới chỉ trong `state/device/values`, giữ `$other: false` và giữ nguyên `state/gateway/values`.
- [ ] `cloud-rules/test/device-direct-state-rules.test.mjs` kiểm chứng ALLOW ghi 5 khóa mới trên `state/device` bằng `@DEVICE`, DENY kiểu sai / khóa lạ trên `state/device`, và xác nhận `state/gateway` vẫn DENY `raining`/`clothesRetracted`.
- [ ] ESP32 đẩy 4 trường mới trong `state/device`, đẩy `telemetry/{yyyyMMddHHmm}_d` định kỳ, và đẩy `events/d_{cloudStream16}_{seq}` đúng regex Rules.
- [ ] `HomeScreen` hiển thị Mưa/Giàn phơi/Vật cản từ Cloud; `EnvironmentScreen` hiển thị số đo & biểu đồ Cloud; `AlertsScreen` hiển thị Hoạt động & Cảnh báo Cloud.
- [ ] `SmartHomeViewModel` bắn `Notifier` cho sự kiện `critical` mới khi đang 4G (`!esp32Online`), có chống spam lịch sử cũ và chống trùng ID.
- [ ] `CloudTelemetryEventsAlertTest.kt` kiểm chứng parse 4 trường mới trong `GatewayStateSnapshot`, hợp nhất telemetry Cloud → `SensorSample`, map `CloudEventRecord` → `AlertItem`, và bộ lọc chống spam/dedup cảnh báo 4G Mức A.

### Lệnh & Kịch bản kiểm thử bắt buộc (Nhánh B)
1. **Kiểm thử Firebase RTDB Rules trên Local Emulator (`demo-smarthomeai`):**
   ```powershell
   $env:JAVA_HOME = "D:\Program Files\Android Studio\jbr"
   cd cloud-rules; npm run build:rules; git diff --exit-code database.rules.json
   cd cloud-rules; npm run test:build; npm run test:rules
   cd cloud-rules; node scripts/run-emulator.mjs "node --test test/gateway-payload.test.mjs test/smoke-mq2-rules.test.mjs test/device-direct-state-rules.test.mjs"
   ```
2. **Kiểm thử toàn bộ Android JVM Unit Tests & Build Debug:**
   ```powershell
   .\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --console=plain
   ```
3. **Biên dịch ESP32 (nếu máy có `arduino-cli`):**
   ```powershell
   arduino-cli compile --fqbn esp32:esp32:esp32 esp32/SmartHomeESP32
   ```
4. **Kịch bản kiểm thử thực tế (sau khi người dùng tự chạy `firebase deploy --only database` và nạp ESP32):**
   - **TC1 (HomeScreen 4G):** Kiểm tra trạng thái Mưa, Giàn phơi và Vật cản cửa cập nhật thật từ ESP32 qua 4G.
   - **TC2 (EnvironmentScreen 4G):** Đợi 2–4 phút cho ESP32 đẩy telemetry `_d`, mở `EnvironmentScreen` trên 4G thấy số đo mới và biểu đồ vẽ được đường nhiệt độ/độ ẩm/khói, xuất CSV không lỗi.
   - **TC3 (AlertsScreen & Cảnh báo 4G Mức A):** Giữ app mở (hoặc nền gần) trên 4G, tạo khói MQ-2 hoặc kích chuyển động ở chế độ `AWAY` → trong vài giây điện thoại nhận thông báo hệ thống tiếng Việt, chạm vào mở đúng `AlertsScreen` thấy sự kiện mới.
   - **TC4 (LAN Regression):** Quay lại cùng Wi-Fi LAN → mọi chức năng LAN hoạt động y nguyên, không bắn trùng 2 thông báo cho cùng 1 sự kiện.

---

## 15. Static verification (CHỈ dành cho Nhánh A)

```powershell
git diff --stat
Select-String -Path "cloud-rules/database.rules.json" -Pattern "@[A-Z]+"
Select-String -Path "cloud-rules/database.rules.src.json" -Pattern "clothesRetracted|rainRetractEnabled|doorBlocked"
Select-String -Path "app/src/main/java/com/example/smarthomeai/cloud/CloudDeviceModels.kt","app/src/main/java/com/example/smarthomeai/cloud/CloudDeviceRepository.kt","app/src/main/java/com/example/smarthomeai/cloud/CloudFallbackObserver.kt" -Pattern "com\.google\.firebase"
git diff -- cloud-rules/test/rules.test.mjs cloud-rules/test/gateway-payload.test.mjs cloud-rules/test/smoke-mq2-rules.test.mjs
```

- Xác nhận: `0` `@TOKEN` chưa mở rộng trong `database.rules.json`, `0` import `com.google.firebase` trong 3 file thuần Kotlin, `0` diff trong các file test Rules cũ.

---

## 16. Handoff report (Mẫu bắt buộc cuối Nhánh A)

```text
TASK RESULT: PASS (CODE IMPLEMENTED — STATIC CHECKS ONLY)
BRANCH / COMMIT: <branch> / <short_hash>
CHANGES:
- <liệt kê ngắn từng file Mục 6 và thay đổi chính>
STATIC CHECKS: <tóm tắt kết quả lệnh Mục 15>
VERIFICATION: NOT RUN BY BRANCH A
REAL-WORLD TEST: PENDING INDEPENDENT TEST (BRANCH B) & USER RULES DEPLOY
RISKS / NOTES: Người dùng cần chạy `firebase deploy --only database` (sau khi Nhánh B PASS Emulator) trước khi nạp ESP32 bản Bước 3.

>>> ĐÃ HOÀN TẤT NHÁNH A (MODEL TRIỂN KHAI). Vui lòng chuyển sang NHÁNH B (Model Kiểm thử độc lập) ngay trong cuộc hội thoại này để chạy Rules Emulator, Gradle test/build và xác minh Prompt 03.
```

---

## 17. Rollback

```powershell
git revert <commit_hash_prompt_03>
```
- Hoàn tác sạch Bước 3 về trạng thái Bước 2 đã ổn định (App điều khiển 4G qua `HomeScreen` + LAN đầy đủ).

---

## 18. Git commit (BẮT BUỘC cho Nhánh A)

```powershell
git status --short
git add cloud-rules/database.rules.src.json cloud-rules/database.rules.json cloud-rules/test/device-direct-state-rules.test.mjs esp32/SmartHomeESP32/firebase_cloud.h esp32/SmartHomeESP32/SmartHomeESP32.ino app/src/main/java/com/example/smarthomeai/cloud/CloudDeviceModels.kt app/src/main/java/com/example/smarthomeai/cloud/CloudDeviceRepository.kt app/src/main/java/com/example/smarthomeai/cloud/RtdbDeviceRepository.kt app/src/main/java/com/example/smarthomeai/cloud/CloudFallbackObserver.kt app/src/main/java/com/example/smarthomeai/data/SmartHomeViewModel.kt app/src/main/java/com/example/smarthomeai/ui/screens/HomeScreen.kt app/src/main/java/com/example/smarthomeai/ui/screens/EnvironmentScreen.kt app/src/main/java/com/example/smarthomeai/ui/screens/AlertsScreen.kt app/src/test/java/com/example/smarthomeai/cloud/FakeCloudDeviceRepository.kt app/src/test/java/com/example/smarthomeai/cloud/CloudTelemetryEventsAlertTest.kt
git diff --cached --stat
git commit -m "Mở rộng schema state/device, đồng bộ telemetry và sự kiện Cloud cho Cảm biến, Nhật ký và cảnh báo 4G"
```

> **TUYỆT ĐỐI KHÔNG chạy `git push`.** Không `git add` `firebase_config.h` hoặc các file ngoài Mục 6.

---

## 19. Điều kiện dừng

- **Nhánh A phải DỪNG NGAY** nếu:
  - Phát hiện sửa đổi vô tình chạm vào `state/gateway` hoặc phá quy ước CD-2.
  - Phát hiện yêu cầu nào đòi hỏi thêm dependency `firebase-messaging` (FCM Mức B — ngoài phạm vi đã chốt).
- **Nhánh B phải DỪNG NGAY** nếu:
  - Bất kỳ bộ test nào (Rules Emulator hoặc Android JVM `testDebugUnitTest` hoặc `assembleDebug`) bị `FAIL` — phân loại `CRITICAL`/`HIGH` kèm bằng chứng và yêu cầu prompt vá lỗi riêng, **không tự sửa implementation**.
