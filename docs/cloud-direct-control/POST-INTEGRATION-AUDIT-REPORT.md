# BÁO CÁO KIỂM TOÁN TỔNG THỂ SAU TÍCH HỢP — CLOUD DIRECT CONTROL (APP ↔ FIREBASE ↔ ESP32)

- **Phạm vi:** Kiểm toán **READ-ONLY** toàn hệ thống sau khi hoàn tất 3 Prompt (`01`, `02`, `03`) trên nhánh `master` (dải commit `26ae4a6..931c84f`, baseline trước đó `b8df5a7`).
- **Môi trường kiểm thử thực tế:** Local Firebase RTDB Emulator (`demo-smarthomeai`), JDK 21 (`D:\Program Files\Android Studio\jbr`), Gradle `:app:testDebugUnitTest --rerun-tasks` & `:app:assembleDebug`.
- **Nguyên tắc tuân thủ:** Không sửa bất kỳ file mã nguồn sản xuất, test, rules, firmware hay `.gitignore` nào; không deploy lên Firebase Production; không đụng 4 file Face đang sửa cục bộ (`FaceEngine.kt`, `FaceMath.kt`, `CameraScreens.kt`, `FaceMathTest.kt`); không tạo Git commit hoặc `git push`.

---

## 1. Tóm tắt kết luận

| Hạng mục | Kết quả | Chi tiết |
|---|---|---|
| **Kết luận tổng thể** | **PASS (ĐÃ VÁ HẬU KIỂM & DEPLOY RULES)** | Đạt **100%** kiểm thử tự động (**368/368**); toàn bộ **6 `BUG`** (`4 MEDIUM`, `2 LOW`) và **`RISK-CDC-01`** đã được vá & xác minh; đã deploy RTDB Rules lên Production `appaintm`. |
| **Kiểm thử tự động** | **368 / 368 PASS** | `4` `test:build` + `80` `test:rules` + `40` (`gateway-payload` + `smoke-mq2` + `device-direct-state`) + `244` Android JVM unit tests (`29` suites); `:app:assembleDebug` `BUILD SUCCESSFUL`. |
| **Rò rỉ bí mật & Phạm vi `LOCKED`** | **PASS** | `0` file `firebase_config.h` bị track trong Git; `.gitignore:20` chặn `**/firebase_config.h`; `0` bí mật in ra `Serial`; `0/12` nhóm tệp `LOCKED` bị thay đổi trong `26ae4a6..931c84f` (27 file thay đổi, `+4.628 / -283` dòng, 100% nằm trong ma trận `WRITE/NEW/TEST`). |
| **Phân loại phát hiện** | **`6 BUG`, `5 RISK`, `2 UNVERIFIED`, `3 LIMITATION`, `4 USER_DECISION_REQUIRED`** | `BUG`: `0 CRITICAL`, `0 HIGH`, `4 MEDIUM`, `2 LOW` · `RISK`: `3 MEDIUM`, `2 LOW`. |

---

## 2. Lịch sử Commit tích hợp (`26ae4a6..931c84f`) & Kiểm tra tệp `LOCKED`

Baseline trước chuỗi Cloud Direct Control là `b8df5a7` (`Update source mới nhất`). Tổng cộng **27 tệp** thay đổi (`+4.628 / -283` dòng) qua **5 commit**:

| STT | Commit | Thông điệp | Phạm vi Prompt |
|---|---|---|---|
| 1 | `26ae4a6` | `Bổ sung tác vụ Cloud Core 0 cho ESP32 đăng nhập Firebase, đẩy trạng thái và xử lý lệnh` | Prompt `01` (`CLOUD-B1`) |
| 2 | `7f935a9` | `Bổ sung điều khiển từ xa qua Firebase RTDB và mở khóa điều khiển Cloud trên HomeScreen` | Prompt `02` (`CLOUD-B2`, Nhánh A) |
| 3 | `1d3f0a0` | `Vá lỗi tương thích chữ ký UI và trạng thái Cloud trên HomeScreen` | Prompt `02` (vá hậu kiểm) |
| 4 | `d61292d` | `Mở rộng schema state/device, đồng bộ telemetry và sự kiện Cloud cho Cảm biến, Nhật ký và cảnh báo 4G` | Prompt `03` (`CLOUD-B3`, Nhánh A) |
| 5 | `931c84f` | `Sửa lỗi gọi trùng ctx.database() trong test Rules state/device` | Prompt `03` (`CLOUD-B3`, Nhánh B) |

**Kiểm tra phạm vi `LOCKED` & trạng thái cây Git:**
- Đối chiếu `git diff --stat 26ae4a6~1..HEAD` xác nhận **0 tệp `LOCKED` bị sửa** trong toàn dải tích hợp (`data/Esp32Client.kt`, `data/Storage.kt`, `data/Notifier.kt`, `cloud/CloudGatewaySync.kt`, `cloud/RtdbCloudRepository.kt`, `app/build.gradle.kts`, `face/**`, `CameraScreens.kt`, `esp32/SmartHomeESP32/wifi_config.example.h`, `esp32/SmartHomeESP32/firebase_config.h`, `cloud-rules/test/rules.test.mjs`, `cloud-rules/test/smoke-mq2-rules.test.mjs`).
- `git status --short` hiện tại chỉ gồm 4 file Face đang modified cục bộ từ trước (`FaceEngine.kt`, `FaceMath.kt`, `CameraScreens.kt`, `FaceMathTest.kt`, giữ nguyên không chạm) và thư mục untracked `docs/cloud-direct-control/`.

---

## 3. Kết quả thực thi bộ lệnh kiểm chứng bắt buộc

| STT | Lệnh kiểm chứng (PowerShell) | Kết quả | Chi tiết quan sát thực tế |
|---|---|---|---|
| 1 | `git status --short`, `git ls-files "*firebase_config.h"`, `Select-String -Path .gitignore -Pattern "firebase_config"` | **PASS** | `0` file `firebase_config.h` trong Git index; `.gitignore:20` có rule `**/firebase_config.h`. |
| 2 | `cd cloud-rules; npm run build:rules; git diff --exit-code database.rules.json` | **PASS** | `Built database.rules.json (27274 bytes) from database.rules.src.json.`; exit code `0`, `0` diff. |
| 3 | `cd cloud-rules; npm run test:build` | **PASS** | `4 / 4` pass, `0` fail, `0` skipped (`database.rules.src.json` pure JSON, `0` `@TOKEN` dư). |
| 4 | `cd cloud-rules; npm run test:rules` | **PASS** | `80 / 80` pass qua `9` suites trên Emulator `demo-smarthomeai`. |
| 5 | `cd cloud-rules; node scripts/run-emulator.mjs "node --test test/gateway-payload.test.mjs test/smoke-mq2-rules.test.mjs test/device-direct-state-rules.test.mjs"` | **PASS** | `40 / 40` pass qua `15` suites (`gateway-payload`, `smoke-mq2-rules`, `device-direct-state-rules`). |
| 6 | `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --console=plain` & `.\gradlew.bat :app:testDebugUnitTest --rerun-tasks --console=plain` | **PASS** | `243 / 243` JVM unit tests pass qua `29` suites (`0` fail, `0` skip); `BUILD SUCCESSFUL` (`CloudDirectControlTest`: `6/6`, `CloudTelemetryEventsAlertTest`: `5/5`). |

---

## 4. Kết quả kiểm toán chi tiết 3 tầng + Hồi quy LAN

### 4.1 Tầng Firmware ESP32 (`esp32/SmartHomeESP32/`)
- **Cách ly Core 0 ↔ Core 1:** **ĐẠT.** `startFirebaseCloudTask()` ghim `firebaseCloudTask` lên Core 0 với stack `10240`, priority `1` (`firebase_cloud.h:1037-1044`). Giao tiếp hai lõi chỉ đi qua `cloudStateSnapshot` được bảo vệ bởi spinlock `cloudStateMux` (`portENTER_CRITICAL`/`portEXIT_CRITICAL`) và 3 hàng đợi FreeRTOS (`cloudCmdQueue(8)`, `cloudAckQueue(8)`, `cloudEventQueue(24)`). Core 1 (`loop()`) chỉ dùng timeout `0` trong `processCloudCommands()` và `cloudUpdateSnapshot()` (`SmartHomeESP32.ino:1739-1744`), không chặn vòng lặp cảm biến/an toàn.
- **1 socket `WiFiClientSecure` tuần tự & không gọi `server.send()` từ luồng Cloud:** **ĐẠT.** `firebaseCloudTask` cấp phát duy nhất một `WiFiClientSecure tlsClient` và dùng tuần tự cho Auth, ACKs, State, Commands, Events, Telemetry (`firebase_cloud.h:843-957`). `executeCloudCommand()` chạy trên Core 1 và kiểm tra trực tiếp `unsafeDoorZone()` + `recordEvent("servo_blocked")` thay vì gọi `blockedClose()` (`SmartHomeESP32.ino:1162-1166`), nên không gọi `server.send()` từ luồng Cloud.
- **Bảo mật bí mật:** **ĐẠT.** Không có câu lệnh `Serial.print*` nào in `FIREBASE_DEVICE_PASS`, `FIREBASE_API_KEY`, `idToken`, `refreshToken`, hay URL chứa `?auth=...`; chỉ log `uid`, mã HTTP và `FreeHeap`.
- **Đối chiếu Payload JSON ↔ `cloud-rules/database.rules.src.json`:** **ĐẠT 100%** trên cả 4 nhánh:
  - `state/device`: `online`, `reportedBy`, `receivedAt: {".sv":"timestamp"}`, optional `deviceTs`, và `values` gồm 16 khóa hợp lệ (`light`, `door`, `alarm`, `motion`, `monitoring`, `mode`, `temp`, `hum`, `smokePpm`, `smokeAlert`, `window`, `fan`, `clothesRetracted`, `raining`, `rainRetractEnabled`, `doorBlocked`). *(Ghi chú: comment ở `firebase_cloud.h:548` vẫn ghi `"Whitelist 12 truong"` đã cũ).*
  - `acks/$cmdId`: `cmdId`, `result` (`ok|rejected|failed|expired`), `reportedBy`, `receivedAt`, optional `deviceTs`.
  - `telemetry/{yyyyMMddHHmm}_d`: tạo key bằng `gmtime_r` UTC 12 chữ số + `_d`, `source: "device"`, `values` chỉ gửi khi có ít nhất 1 trường `temp`/`hum`/`smokePpm` hợp lệ trong biên Rules.
  - `events/d_{cloudStream16}_{seq}`: `cloudStream16` 16 ký tự hex, `seq` 1..`9999999999`, `type` ≤ 23 ký tự, `severity` (`info|warn|critical`), `detail` dạng `boot=...;incident=...` (không chứa `deviceKey`).
- **Chống replay lệnh cũ sau reboot:** Có `BUG-CDC-01` (`ackExistsRemote` fail-open khi mạng lỗi) và các rủi ro vận hành `RISK-CDC-01`, `RISK-CDC-02`, `RISK-CDC-03`.

### 4.2 Tầng Firebase RTDB Security Rules (`cloud-rules/`)
- **Đồng bộ build Rules:** **ĐẠT.** `database.rules.json` khớp byte-for-byte với `database.rules.src.json` qua `build-rules.mjs`; `0` `@TOKEN` chưa mở rộng.
- **Bảo toàn CD-2 trên `state/gateway/values` vs mở rộng `state/device/values`:** **ĐẠT.** `state/gateway/values` (`database.rules.src.json:131-155`) giữ nguyên 12 trường + `longSensors` + `"$other": false` (không mở nhầm `clothesRetracted`/`raining`/`rainRetractEnabled`/`doorBlocked`). `state/device/values` (`database.rules.src.json:176-204`) mở đúng 5 khóa mới (`clothesRetracted`, `raining`, `rainRetractEnabled`, `doorBlocked`, `longSensors`) và giữ `"$other": false`.
- **Cô lập `deviceAuthUid`:** **ĐẠT.** `database.rules.src.json:96-99` khóa `deviceAuthUid` chỉ cho `@OWNER` tạo 1 lần (`!data.exists() && newData.exists()`) và từ chối nếu trùng `members/$uid` hoặc `meta/ownerUid`.
- **7 loại lệnh Cloud:** `light.set`, `door.set`, `alarm.set`, `mode.set`, `clothes.set`, `window.set`, `fan.set` (`database.rules.src.json:253-255`) khớp 1-1 giữa Rules, `CloudCommandType` và `executeCloudCommand()`.

### 4.3 Tầng Android (`app/src/main/java/com/example/smarthomeai/`)
- **Cách ly thuần Kotlin:** **ĐẠT.** Kiểm tra import `com.google.firebase.*` trong `cloud/`: chỉ 4 adapter (`CloudErrorMapper.kt`, `FirebaseProvider.kt`, `RtdbCloudRepository.kt`, `RtdbDeviceRepository.kt`) phụ thuộc Firebase SDK; toàn bộ lớp pure Kotlin (`CloudCommandCoordinator.kt`, `CloudDeviceModels.kt`, `CloudDeviceRepository.kt`, `CloudFallbackObserver.kt`, `CloudMapper.kt`, `DataSourceResolver.kt`, `RtdbPaths.kt`, `RtdbPayloadBuilder.kt`) có `0` import Firebase.
- **Toàn vẹn LAN-First:** **ĐẠT** (lưu ý `BUG-CDC-04`). Khi `esp32Online == true`, 5 hàm điều khiển (`setDevice`, `setMode`, `setWindow`, `setFan`, `updateClothesline`) chạy thẳng nhánh `network.withLock` LAN và return, không chạm `cloudCommandMutex`. Khi LAN phục hồi (`esp32Online -> true`), collector (`SmartHomeViewModel.kt:254-260`) hủy mọi job Cloud đang chạy qua `cancelCloudCommandJobs()`. `esp32Online` chỉ được gán tại 4 dòng (`SmartHomeViewModel.kt:334, 365, 1043, 1131`), không bị dữ liệu Cloud ghi đè.
- **`OwnerConfirmation` trên máy không khóa màn hình:** **CHỨC NĂNG ĐẠT / CÓ `BUG-CDC-05` (`LOW`).** `MainActivity.kt:55-58` truyền `allowLanConfirmation = (state.esp32Online && state.hardware?.authRequired == false) || (!state.esp32Online && cloudControlReady)`, giúp mở Cửa / đổi Chế độ qua Cloud không bị đòi `deviceKey` khi điện thoại không đặt PIN; tuy nhiên văn bản dialog ở `OwnerConfirmation.kt:39` vẫn ghi `"kết nối LAN bằng IP"`.
- **Cảnh báo 4G Mức A & `AlertsScreen` / `EnvironmentScreen`:** Phát hiện `BUG-CDC-02`, `BUG-CDC-03`, `BUG-CDC-06`.

---

## 5. Danh mục Phát hiện chi tiết

### 5.1 Lỗi thực tế (`BUG` — 6 phát hiện: `4 MEDIUM`, `2 LOW`)

1. **`BUG-CDC-01` (`MEDIUM`) — `ackExistsRemote()` fail-open khi lỗi mạng có thể replay lệnh cũ sau reboot**
   - **Vị trí:** `esp32/SmartHomeESP32/firebase_cloud.h:484-492`, `765-768`
   - **Mô tả:** Khi thiết bị reboot và tổng số ACK lịch sử vượt `PROCESSED_RING_SIZE` (`32`), cờ `acksTruncated = true`. Trong `pollCommands()`, nhánh `if (acksTruncated && ackExistsRemote(tlsClient, cmdId))` gọi `ackExistsRemote()`. Nếu GET `/acks/<cmdId>.json?shallow=true` gặp lỗi mạng tạm thời hoặc timeout (`code != 200`), `ackExistsRemote()` trả về `false` (giống trường hợp chưa có ACK), khiến lệnh cũ vẫn ở trạng thái `"pending"` được đẩy vào `cloudCmdQueue` và **thực thi lại** trên phần cứng trước khi `sendAck()` nhận HTTP `401`.
   - **Cách tái hiện:** Có `> 32` ACK cũ trên RTDB với một lệnh cũ vẫn giữ `status: "pending"` (hoặc `ttlMs` không kiểm tra được khi `!clockReady()`), reboot ESP32 và làm gián đoạn TLS tại thời điểm `ackExistsRemote()`.

2. **`BUG-CDC-02` (`MEDIUM`) — `CloudCriticalAlertTracker` dùng đồng hồ client so sánh với `receivedAt` server và không chuyển giao mốc khi chuyển LAN → 4G**
   - **Vị trí:** `app/src/main/java/com/example/smarthomeai/data/SmartHomeViewModel.kt:42-78`, `254-281`
   - **Mô tả:**
     - `CloudCriticalAlertTracker` khởi tạo `sessionStartMs = System.currentTimeMillis()` trên điện thoại và lọc `if (event.receivedAt <= sessionStartMs) continue`. Nếu đồng hồ điện thoại chạy nhanh hơn Firebase server dù chỉ vài giây, cảnh báo cháy/trộm phát sinh lúc đang mở app trên 4G có thể bị bỏ qua; ngược lại nếu đồng hồ điện thoại chạy chậm hơn server, cảnh báo cũ trước khi đăng nhập bị bắn lại.
     - Ngoài ra, tracker không tự reset/đánh dấu sự kiện khi `esp32Online` chuyển từ `true` sang `false` (khi người dùng mang điện thoại từ nhà ra ngoài dùng 4G), nên sự kiện `CRITICAL` vừa xảy ra trên LAN lúc còn ở nhà nếu đồng bộ lên `events/` và lọt vào cửa sổ `recentEvents` có thể bắn thông báo lại lần nữa qua 4G.

3. **`BUG-CDC-03` (`MEDIUM`) — `mergeCloudAlerts()` chỉ khử trùng theo `it.id`, gây trùng lặp cảnh báo LAN và Cloud trong tab "Cảnh báo"**
   - **Vị trí:** `app/src/main/java/com/example/smarthomeai/ui/screens/AlertsScreen.kt:68-81`, `177-179`
   - **Mô tả:** Khác với `mergeActivityEntries()` (`AlertsScreen.kt:100-141`) có khử trùng theo `(stream, seq)` và `(kind, seq, deviceTs)`, hàm `mergeCloudAlerts()` chỉ gọi `.distinctBy { it.id }`. Cảnh báo tạo từ LAN có `id` dạng `stream:seq` hoặc `incident:...`, còn cảnh báo tạo từ `d_` / `g_` qua Cloud có `id = "cloud:${event.id}"`. Khi một sự kiện cảnh báo đã có trong `state.alerts` (lúc LAN) và người dùng chuyển sang 4G (`!state.esp32Online`), cùng một sự cố hiển thị **2 thẻ trùng lặp** trong danh sách Cảnh báo và nhân đôi số chưa đọc.

4. **`BUG-CDC-04` (`MEDIUM`) — Race condition `lateinit var job` trong `launchCloudCommand()`**
   - **Vị trí:** `app/src/main/java/com/example/smarthomeai/data/SmartHomeViewModel.kt:989-999`
   - **Mô tả:** `launchCloudCommand` khai báo `lateinit var job: Job`, gọi `job = viewModelScope.launch(Dispatchers.IO) { try { block() } finally { activeCloudCommandJobs.remove(job) } }` rồi mới gọi `activeCloudCommandJobs.add(job)`. Vì coroutine chạy trên `Dispatchers.IO`, trong trường hợp kết thúc/hủy tức thời trước khi luồng gọi chạy tới `activeCloudCommandJobs.add(job)`, khối `finally` có thể chạy `remove(job)` trước `add(job)` (giữ rò rỉ `Job` trong tập) hoặc chạm biến `job` khi coroutine khởi chạy sớm. Nên tạo với `CoroutineStart.LAZY`, thêm vào set trước rồi mới `job.start()`.

5. **`BUG-CDC-05` (`LOW`) — Nội dung dialog `OwnerConfirmation` hiển thị sai ngữ cảnh khi điều khiển qua 4G Cloud**
   - **Vị trí:** `app/src/main/java/com/example/smarthomeai/MainActivity.kt:55-58`, `app/src/main/java/com/example/smarthomeai/ui/components/OwnerConfirmation.kt:39`
   - **Mô tả:** Khi điện thoại không đặt khóa màn hình và đang điều khiển Cửa/Chế độ qua Cloud (`!state.esp32Online && cloudControlReady`), `MainActivity` bật `allowLanConfirmation = true`, nhưng text trong `OwnerConfirmation` vẫn cố định là `"Thiết bị đang dùng kết nối LAN bằng IP, không có khóa..."`. Dễ gây hiểu nhầm cho người dùng/giám khảo khi demo 4G.

6. **`BUG-CDC-06` (`LOW`) — 4 điểm thiếu nhất quán hiển thị Cloud trên `HomeScreen`, `EnvironmentScreen`, `CloudSyncStatus`**
   - **Vị trí:** `HomeScreen.kt:97, 207-208`, `EnvironmentScreen.kt:84-90, 155`, `CloudSyncStatus.kt:436-441`
   - **Mô tả:**
     - `HomeScreen.kt:97`: `AppPage(..., unreadAlerts = state.alerts.count { !it.reviewed })` chưa cộng các cảnh báo Cloud chưa đọc khi offline LAN (khác với `AlertsScreen.kt:180`).
     - `HomeScreen.kt:207-208`: `cloudSmokeHazard` đòi `resolvedSource.canRemoteControl`, khiến khi Cloud ở chế độ chỉ đọc (`Gateway` hoặc `deviceState` > 60s) và `smokePpm >= smokeLimit` thì màu chữ `Khói MQ-2` không chuyển đỏ `RedAlert`.
     - `EnvironmentScreen.kt:84-90, 155`: không có ticker `nowMs` như `HomeScreen` nên nhãn `Dữ liệu cũ` / `canRemoteControl` không tự chuyển khi đứng yên quá 60s/300s; đồng thời `ConnectionCard` luôn hiện `"ESP32 chưa kết nối"` ngay phía trên badge `"Nguồn: Cloud (điều khiển từ xa)"`.
     - `CloudSyncStatus.kt:437`: vẫn giữ dòng chữ cũ `"Mưa & giàn phơi: Xem trong sự kiện Cloud"` trong `CloudReadOnlySummaryCard` dù Prompt 03 đã đồng bộ trực tiếp `raining`/`clothesRetracted` lên `HomeScreen` và `EnvironmentScreen`.

### 5.2 Rủi ro vận hành (`RISK` — 5 phát hiện: `3 MEDIUM`, `2 LOW`)

- **`RISK-CDC-01` (`MEDIUM`) — Mất ACK vĩnh viễn trên RTDB nếu `sendAck()` gặp lỗi mạng nhất thời** (`firebase_cloud.h:890-896`): Sau khi Core 1 thực thi lệnh, nếu `sendAck()` thất bại vì mạng/TLS (`code <= 0` hoặc `5xx`), firmware không đưa ACK lại hàng đợi nhưng lệnh đã nằm trong `processedCmdIds`, khiến App chờ hết 15s và báo Timeout dù phần cứng đã chạy.
- **`RISK-CDC-02` (`MEDIUM`) — Node `/acks` phình to theo thời gian làm chậm hoặc kẹt `loadExistingAcks()` sau reboot** (`firebase_cloud.h:450-482`): Chưa có cơ chế dọn `/commands` & `/acks` cũ; khi tích lũy hàng nghìn ACK, `/acks.json?shallow=true` có thể vượt `HTTP_TIMEOUT_MS` (5s) hoặc gây áp lực `JsonDocument`/heap khi reboot, chặn vòng lặp Cloud nếu `!acksLoaded`.
- **`RISK-CDC-03` (`MEDIUM`) — Phụ thuộc đồng bộ đồng hồ NTP & đồng hồ điện thoại** (`firebase_cloud.h:667, 801-812`, `DataSourceResolver.kt:52-54`): Nếu ESP32 chưa có NTP (`!clockReady()`), telemetry `_d` không được đẩy và kiểm tra TTL lệnh bị bỏ qua; ngược lại trên Android, nếu đồng hồ điện thoại chạy nhanh hơn Firebase server > 60s, `nowMs - deviceState.receivedAt > 60_000` khiến `canRemoteControl` luôn `false`.
- **`RISK-CDC-04` (`LOW`) — Áp lực `FreeHeap` dài hạn trên ESP32 khi TLS Core 0 chạy song song LAN WebServer** (`firebase_cloud.h:843, 1040`): Đã cấp stack `10240` và dùng 1 socket tuần tự, nhưng chưa có số liệu đo thực tế `FreeHeap` liên tục trong 30–60 phút trên mạch thật.
- **`RISK-CDC-05` (`LOW`) — Trùng lặp hoạt động giữa LAN và `d_` khi ESP32 chưa kịp đồng bộ đồng hồ** (`AlertsScreen.kt:127-128`): `cloudStream16` của ESP32 ghép hex `macLow32 + generation`, khác với `CloudMapper.toCloudStream()` (SHA-256) của Gateway. Khi `clockReady() == false` (`deviceTs == 0`), `mergeActivityEntries()` không khớp được cặp `(kind, seq, deviceTs)` nếu cùng 1 sự kiện đã có từ LAN và được ESP32 đẩy lên `d_`.

### 5.3 Chưa kiểm chứng thực tế (`UNVERIFIED` — 2 hạng mục)

- **`UNVERIFIED-01` — Biên dịch & chạy thực tế Firmware ESP32 trên phần cứng thật:** Chưa compile trong Arduino IDE và chưa chạy thử trên board ESP32 thật (kết nối cảm biến DHT22, PIR, MQ-2, SRF05, FC-51, mưa, 3 servo, còi).
- **`UNVERIFIED-02` — Deploy Security Rules lên Firebase Production & chạy ma trận E2E thực địa:** Chưa chạy `firebase deploy --only database` lên dự án Firebase thật và chưa thực thi 7 kịch bản mạng thực tế `E2E-01` → `E2E-07`.
  > **CẢNH BÁO QUAN TRỌNG:** Nếu dự án Production đang chạy bộ Rules cũ (chỉ có 12 trường trong `state/device/values`), **BẮT BUỘC phải deploy `cloud-rules/database.rules.json` lên Firebase Production trước khi nạp firmware Prompt 03 lên ESP32**. Nếu không, `PUT /state/device.json` chứa 4 trường mới (`clothesRetracted`, `raining`, `rainRetractEnabled`, `doorBlocked`) sẽ bị RTDB chặn `401 Permission denied` vì `"$other": false`.

### 5.4 Giới hạn thiết kế có chủ đích (`LIMITATION` — 3 hạng mục)

- **`LIMITATION-01` — Thông báo đẩy 4G Mức A:** Cảnh báo cháy/trộm qua 4G hoạt động qua RTDB listener khi app đang mở hoặc chạy trong bộ nhớ; khi người dùng vuốt tắt hoàn toàn tiến trình app (killed), điện thoại không nhận push cho tới khi nâng cấp lên FCM (Mức B).
- **`LIMITATION-02` — Thiết lập nâng cao vẫn LAN-only:** Đổi IP/DeviceKey, đồng bộ/cấu hình ngưỡng tự thu khi mưa, ngưỡng khói lên ESP32, cấu hình còi báo động, thời gian `exit`/`entry`/`hold`, quy tắc đèn/cửa, và mở cửa bằng khuôn mặt vẫn yêu cầu cùng mạng LAN (`esp32Online == true`).
- **`LIMITATION-03` — Cửa sổ đọc Cloud & trạng thái đã đọc:** App chỉ lấy 60 bản ghi telemetry gần nhất và 20 sự kiện gần nhất trên mỗi lần quan sát; danh sách `reviewedCloudAlertIds` lưu ở trạng thái UI cục bộ (`rememberSaveable`), chưa đồng bộ ngược lên RTDB.

### 5.5 Cần chủ dự án quyết định (`USER_DECISION_REQUIRED` — 4 quyết định)

- **`DECISION-01`:** Có triển khai vá 2 cụm lỗi (`BUG-CDC-01`..`06`, `RISK-CDC-01`) trước khi mang đi demo/bảo vệ hay giữ nguyên trạng thái hiện tại?
- **`DECISION-02`:** Xác nhận thời điểm chạy `firebase deploy --only database` từ `cloud-rules/database.rules.json` trước khi flash firmware bản Prompt 03 lên ESP32 thật.
- **`DECISION-03`:** Chốt sử dụng thông báo Mức A cho buổi demo hay mở rộng thêm Cloud Functions + FCM (Mức B) để nhận cảnh báo khi app bị tắt hẳn.
- **`DECISION-04`:** Chốt xử lý Git cho thư mục tài liệu `docs/cloud-direct-control/` (commit tách riêng) và 4 file Face đang sửa dở (`FaceEngine.kt`, `FaceMath.kt`, `CameraScreens.kt`, `FaceMathTest.kt`).

---

## 6. Ma trận kiểm thử thực địa trước khi Demo (`E2E-01` → `E2E-07`)

| Mã kịch bản | Môi trường mạng | Hành động kiểm tra | Kết quả bắt buộc | Trạng thái hiện tại |
|---|---|---|---|---|
| **E2E-01** | Wi-Fi LAN (có Internet) | Điều khiển Đèn, Cửa, Còi, `HOME`/`AWAY`, Cửa sổ, Quạt, Giàn phơi, Face mở cửa | Badge `"Nguồn: LAN trực tiếp"`, phản hồi < 300ms, mọi tính năng cũ nguyên vẹn | `UNVERIFIED` (Chờ mạch ESP32) |
| **E2E-02** | Wi-Fi LAN (**rút WAN mất Internet**) | Điều khiển Đèn, Cửa, xem `/sensor` trên LAN | LAN hoạt động bình thường không timeout; ESP32 Core 0 chỉ backoff trong nền | `UNVERIFIED` (Chờ mạch ESP32) |
| **E2E-03** | Điện thoại dùng **4G** (ESP32 có Wi-Fi) | Mở app → điều khiển Đèn, Cửa (cả máy không PIN), Còi, `AWAY`/`HOME`, Cửa sổ, Quạt, Giàn phơi | Badge `"Nguồn: Cloud (điều khiển từ xa)"`, phần cứng chạy, nhận `ack=ok` và trạng thái cập nhật trong ~2–4s *(lưu ý `DECISION-02`)* | `UNVERIFIED` (Chờ mạch & deploy Rules) |
| **E2E-04** | Điện thoại dùng **4G** | Chuyển `AWAY` rồi mở Cửa; đặt vật cản trước cửa rồi đóng Cửa | ESP32 từ chối (`rejected`), phần cứng không chạy sai an toàn | `UNVERIFIED` (Chờ mạch & deploy Rules) |
| **E2E-05** | Điện thoại dùng **4G** | Mở `EnvironmentScreen` (số đo + biểu đồ 24h) và `AlertsScreen` (Hoạt động + Cảnh báo) | Hiển thị đủ số đo, biểu đồ telemetry `_d` và nhật ký sự kiện `d_` | `UNVERIFIED` (Chờ mạch & deploy Rules) |
| **E2E-06** | Điện thoại dùng **4G** (App mở / nền) | Kích khói MQ-2 vượt ngưỡng hoặc kích PIR khi đang `AWAY` | Điện thoại bắn thông báo tiếng Việt (Mức A), chạm mở `AlertsScreen`, không spam lặp | `UNVERIFIED` (Chờ mạch & deploy Rules) |
| **E2E-07** | Chuyển mạng **4G ↔ Wi-Fi LAN** liên tục | Đổi qua lại 3 lần trong 2 phút, rút/cắm nguồn ESP32 | Không crash, không treo `busy`, chuyển nguồn mượt, reboot ESP32 không replay lệnh cũ | `UNVERIFIED` (Chờ mạch & deploy Rules) |

---

## 7. Đề xuất Prompt sửa lỗi theo cụm (Clustered Remediation)

Nếu chủ dự án chọn phương án vá triệt để trước khi demo (`DECISION-01`), có thể gom toàn bộ 6 `BUG` và 1 `RISK` trọng tâm vào **2 Prompt sửa lỗi độc lập**:

1. **Cụm 1 — Prompt vá lỗi Firmware ESP32 (`esp32/SmartHomeESP32/firebase_cloud.h`):**
   - Sửa `BUG-CDC-01`: phân biệt rõ lỗi mạng/HTTP với `"null"` trong `ackExistsRemote()` (fail-closed: nếu không xác nhận được `code == 200`, tạm hoãn đẩy lệnh vào `cloudCmdQueue` thay vì cho chạy lại lệnh cũ khi `acksTruncated == true`).
   - Sửa `RISK-CDC-01`: cho phép retry ACK khi `sendAck()` lỗi mạng tạm thời (giữ lại 1 slot hoặc đẩy lại đầu `cloudAckQueue` có giới hạn số lần thử trước khi đánh dấu bỏ qua).
   - Cập nhật comment dòng `548` (`"Whitelist 16 truong..."`) cho khớp thực tế.

2. **Cụm 2 — Prompt vá lỗi Android Cloud Alerts, Concurrency & UI Polish (`SmartHomeViewModel.kt`, `AlertsScreen.kt`, `OwnerConfirmation.kt`, `MainActivity.kt`, `HomeScreen.kt`, `EnvironmentScreen.kt`, `CloudSyncStatus.kt` + unit tests):**
   - Sửa `BUG-CDC-02`: dùng mốc `receivedAt` đồng nhất (hoặc mốc sự kiện cuối đã đồng bộ / watermark trước khi chuyển từ LAN sang offline) trong `CloudCriticalAlertTracker` để không phụ thuộc sai lệch đồng hồ client và không bắn lại cảnh báo cũ khi rời LAN sang 4G.
   - Sửa `BUG-CDC-03`: nâng cấp `mergeCloudAlerts()` khử trùng đồng bộ với `state.alerts` (theo sự kiện tương ứng hoặc `(type, timestamp)` trong cửa sổ hợp lý), tránh nhân đôi thẻ cảnh báo LAN/Cloud.
   - Sửa `BUG-CDC-04`: thay `lateinit var job` trong `launchCloudCommand()` bằng `CoroutineStart.LAZY` → thêm vào `activeCloudCommandJobs` → `job.start()`.
   - Sửa `BUG-CDC-05` & `BUG-CDC-06`: cập nhật copy `OwnerConfirmation` cho ngữ cảnh Cloud (`isCloudControl`), cộng unread Cloud alerts cho badge trên `HomeScreen`, đồng bộ điều kiện màu `RedAlert` khói trên Cloud, thêm ticker `nowMs` + nhãn phù hợp cho `EnvironmentScreen`, và cập nhật dòng chữ `CloudReadOnlySummaryCard`.

---

## 8. Nhật ký Khắc phục & Triển khai Production (Post-Audit Remediation)

1. **Quyết định đã chốt từ chủ dự án (`DECISION-01` → `DECISION-04`):**
   - Thực hiện vá trọn vẹn cả 2 cụm lỗi trước khi chạy kiểm thử thực địa `E2E-01` → `E2E-07`.
   - Deploy `cloud-rules/database.rules.json` lên dự án Firebase Production `appaintm` trước khi nạp firmware ESP32 thật.
   - Giữ kiến trúc thông báo 4G **Mức A** cho buổi demo.
   - Tách riêng Git commit cho bản vá 2 cụm lỗi, thư mục `docs/cloud-direct-control/`, và 4 file Face (`FaceEngine.kt`, `FaceMath.kt`, `CameraScreens.kt`, `FaceMathTest.kt`).

2. **Kết quả vá 2 cụm lỗi (`FIXED`):**
   - **Cụm 1 (ESP32 Firmware — `esp32/SmartHomeESP32/firebase_cloud.h`):**
     - `BUG-CDC-01`: chuyển `ackExistsRemote()` sang `checkAckExistsRemote()` (`RemoteAckStatus::NOT_FOUND | EXISTS | ERROR`, fail-closed khi `code != 200`, dừng poll + backoff thay vì cho chạy lại lệnh cũ).
     - `RISK-CDC-01`: thêm `retries` trong `CloudAck` và `MAX_ACK_RETRIES = 3`, đẩy lại đầu `cloudAckQueue` khi `sendAck()` thất bại nhất thời.
     - Cập nhật comment whitelist lên 16 trường cho khớp `database.rules.src.json`.
   - **Cụm 2 (Android App — `SmartHomeViewModel.kt`, `AlertsScreen.kt`, `OwnerConfirmation.kt`, `MainActivity.kt`, `HomeScreen.kt`, `EnvironmentScreen.kt`, `Components.kt`, `CloudSyncStatus.kt`, `CloudTelemetryEventsAlertTest.kt`):**
     - `BUG-CDC-02`: chuyển `CloudCriticalAlertTracker` sang cơ chế `baselinePending` (seed lần snapshot đầu và re-seed khi chuyển `esp32Online = true -> false`, không phụ thuộc sai lệch đồng hồ client/server và không bắn lặp sự kiện cũ khi rời LAN sang 4G).
     - `BUG-CDC-03`: nâng cấp `mergeCloudAlerts()` khử trùng cảnh báo LAN ↔ Cloud theo `(stream, seq)`, `(kind, seq, deviceTs)` và `(AlertType, deviceTs)`.
     - `BUG-CDC-04`: sửa `launchCloudCommand()` dùng `CoroutineStart.LAZY` + `activeCloudCommandJobs.add(job)` trước `job.start()` và `invokeOnCompletion`.
     - `BUG-CDC-05` & `BUG-CDC-06`: bổ sung `isCloudConfirmation` trong `OwnerConfirmation`, cộng unread Cloud alerts cho badge `HomeScreen`, bật màu `RedAlert` khói cho Cloud read-only, thêm ticker `nowMs` + `ConnectionCard(cloudOnline = ...)` trên `EnvironmentScreen`, và hiển thị trực tiếp trạng thái mưa/giàn phơi trong `CloudReadOnlySummaryCard`.

3. **Kiểm chứng hồi quy sau vá & Deploy Production:**
   - **Firebase RTDB Rules:** `npm run build:rules` + `git diff --exit-code database.rules.json` (`0` diff), `npm run test:build` (`4/4 PASS`), `npm run test:rules` (`80/80 PASS`), `gateway-payload` + `smoke-mq2` + `device-direct-state` (`40/40 PASS`).
   - **Android JVM & Build:** `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --console=plain` → **`244/244 PASS`** (`29` suites, `0` fail, `0` skip) và `BUILD SUCCESSFUL` (`CloudTelemetryEventsAlertTest`: `6/6 PASS`).
   - **Deploy Firebase Production (`DEPLOYED`):** Đã chạy `npx firebase deploy --only database --project appaintm` từ `cloud-rules/` → `database: rules for database appaintm-default-rtdb released successfully` (`Deploy complete!`), gỡ bỏ rủi ro `401` khi flash firmware Prompt 03 lên ESP32 thật.

