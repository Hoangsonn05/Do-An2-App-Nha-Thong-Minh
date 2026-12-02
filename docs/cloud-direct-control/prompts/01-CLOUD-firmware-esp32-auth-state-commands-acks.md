# PROMPT 01 — CLOUD-B1: FIRMWARE ESP32 ĐĂNG NHẬP FIREBASE AUTH (`@DEVICE`), ĐẨY `state/device`, LẮNG NGHE `commands` VÀ GHI `acks`

> **Quy trình bắt buộc trong cùng cuộc hội thoại:** Chạy tuần tự **NHÁNH A — MODEL TRIỂN KHAI** → dừng sau commit và báo người dùng chuyển sang **NHÁNH B — MODEL KIỂM THỬ ĐỘC LẬP**. Không gộp hai nhánh, không bắt người dùng gửi lại prompt.

---

## 1. Vai trò và nhiệm vụ

- **NHÁNH A (Model Triển Khai):** Là Senior Embedded ESP32 & IoT Firmware Engineer bổ sung khả năng kết nối trực tiếp Firebase Auth (`@DEVICE`) và Firebase Realtime Database (`state/device`, `commands`, `acks`) cho `esp32/SmartHomeESP32/` bằng một **FreeRTOS Task riêng chạy trên Core 0** với **1 socket TLS duy nhất**, dùng file cấu hình cục bộ `firebase_config.h` (gitignored). Giữ nguyên **100%** hành vi LAN HTTP (`WebServer(80)`), cảm biến, servo và luật an toàn trên Core 1.
- **NHÁNH B (Model Kiểm Thử Độc Lập):** Là Independent Embedded QA Engineer đọc Handoff + `git diff` của Nhánh A, đối chiếu từng bất biến an toàn/LAN/Rules JSON, rà soát heap/concurrency/anti-replay và thực hiện biên dịch/nạp/kiểm thử thực tế (hoặc xác minh kịch bản Firebase Console & LAN regression theo Mục 14).

### Quy trình bắt buộc theo từng nhánh

#### NHÁNH A — MODEL TRIỂN KHAI (15 bước)
1. Kiểm tra `git rev-parse HEAD` và `git status --porcelain -- .gitignore esp32` theo Mục 2.
2. Đọc lại các phần liên quan trong `esp32/SmartHomeESP32/SmartHomeESP32.ino`, `esp32/SmartHomeESP32/wifi_config.example.h`, `.gitignore`, và `cloud-rules/database.rules.src.json` (dòng 160–195, 234–273).
3. Đối chiếu từng yêu cầu ở Mục 4–13 với source thực tế.
4. Chốt phương án kỹ thuật chi tiết theo Mục 9–12.
5. Triển khai toàn bộ các file thuộc Mục 6 (`firebase_config.example.h`, `firebase_cloud.h`, cập nhật `.gitignore` và `SmartHomeESP32.ino`).
6. Không mở rộng phạm vi ra ngoài danh sách file ở Mục 6. **TUYỆT ĐỐI KHÔNG** tạo hoặc commit `firebase_config.h` chứa bí mật thật.
7. Chỉ chạy **static checks** quy định tại Mục 15.
8. **KHÔNG chạy unit tests.**
9. **KHÔNG chạy Android instrumented tests.**
10. **KHÔNG chạy emulator / dev server / Firebase emulator.**
11. **KHÔNG chạy Arduino compile/flash hoặc Gradle build.**
12. **KHÔNG chạy benchmark hoặc workload xác minh.**
13. Xuất **Handoff Report** đúng mẫu Mục 16.
14. Tạo **01 Git commit tiếng Việt** theo Mục 18 (`git add` tường minh chỉ các file Mục 6, **TUYỆT ĐỐI KHÔNG `git push`**).
15. **DỪNG** hoàn toàn và thông báo rõ để người dùng chuyển sang **Model Kiểm thử độc lập (Nhánh B)** ngay trong cuộc hội thoại.

#### NHÁNH B — MODEL KIỂM THỬ ĐỘC LẬP (10 bước)
1. Đọc báo cáo Handoff của Nhánh A.
2. Đọc toàn bộ `git show --stat HEAD` và `git diff HEAD~1..HEAD`.
3. Kiểm tra code thực tế đối chiếu tiêu chí hoàn thành (Mục 14) và các bất biến bảo toàn (Mục 13), đặc biệt kiểm tra payload JSON khớp 100% với `cloud-rules/database.rules.src.json` (`$other: false`).
4. Chạy kiểm tra biên dịch firmware (nếu máy có `arduino-cli`) và thực hiện/hướng dẫn kiểm thử thực tế trên phần cứng ESP32 + Firebase Console + LAN regression theo Mục 14.
5. **KHÔNG** tự ý sửa code sản xuất trong `esp32/` hay `.gitignore`.
6. **KHÔNG** tự vá lỗi phát hiện được trong code của Nhánh A.
7. Phân loại mọi lỗi phát hiện theo `CRITICAL` / `HIGH` / `MEDIUM` / `LOW`.
8. Cung cấp bằng chứng tái hiện cụ thể (`file:dòng`, payload JSON, log Serial hoặc phản hồi HTTP Firebase).
9. Xuất báo cáo kiểm thử độc lập (tách bạch phần đã xác minh tĩnh/biên dịch và phần `PENDING USER VERIFICATION` trên mạch thật nếu không có ESP32 cắm vào máy).
10. Nếu phát hiện lỗi cần sửa: **DỪNG** và yêu cầu người dùng phê duyệt prompt sửa lỗi riêng. Nếu `PASS` hoàn toàn: xác nhận đủ điều kiện chuyển sang **Prompt 02**.

---

## 2. Checkpoint đầu vào

- **Điều kiện tiên quyết:** Đã hiểu rõ thiết kế tại `docs/cloud-direct-control/MASTER-PLAN-CLOUD-DIRECT-CONTROL.md`. *(Bước 1.0 trên Firebase Console cần làm xong trước khi test mạch thật ở Nhánh B.)*
- **Branch khuyến nghị:** `feat/cloud-direct-control` (tạo từ `master` tại `b8df5a7` trở lên).
- **Working tree bắt buộc:** Không có thay đổi nào chưa commit trong `.gitignore` và `esp32/`. *(Nếu có các file Face đang sửa dở trong `app/src/.../face/`, giữ nguyên và tuyệt đối không chạm vào.)*
- **Lệnh kiểm tra đầu phiên:**
  ```powershell
  git rev-parse --short HEAD; git branch --show-current; git status --porcelain -- .gitignore esp32
  ```

---

## 3. Trạng thái hiện tại đã xác minh

1. `.gitignore:18-20`: Đã ignore `**/wifi_config.h`, `app/google-services*.json`, `.env*`, **chưa có** `**/firebase_config.h`.
2. `esp32/SmartHomeESP32/SmartHomeESP32.ino:29-34`: Nạp Wi-Fi bằng `#if __has_include("wifi_config.h")` với fallback chuỗi rỗng.
3. `esp32/SmartHomeESP32/SmartHomeESP32.ino:500-517`: Hàm `blockedClose()` gọi trực tiếp `server.send(423, ...)` — **KHÔNG được gọi `blockedClose()` từ luồng Cloud** vì không có HTTP client đang chờ; phải kiểm tra điều kiện vật cản riêng và ghi `recordEvent("servo_blocked")` mà không gọi `server.send`.
4. `esp32/SmartHomeESP32/SmartHomeESP32.ino:664-666`: Đã có sẵn `clockReady()` (`time(nullptr) > 1700000000`) và `configTime(7 * 3600, 0, "pool.ntp.org", "time.google.com")` ở dòng 1235–1240.
5. `esp32/SmartHomeESP32/SmartHomeESP32.ino:914-940, 1294-1420`: Các endpoint LAN xử lý điều khiển gồm `/relay`, `/mode`, `/clothesline`, `/window`, `/fan`.
6. `esp32/SmartHomeESP32/SmartHomeESP32.ino:1496-1570`: `loop()` chạy `server.handleClient()`, cảm biến DHT22/PIR/SRF05/FC51/rain/MQ-2, `home.tick()`, `autoCloseDoor()`, `smokeVentTick()`, `outputs()`, `ventOutputs()`, `delay(5)`.
7. `cloud-rules/database.rules.src.json:160-195`:
   - `state/device` yêu cầu: `online` (bool), `reportedBy === auth.uid`, `receivedAt === now` (`{".sv":"timestamp"}`), `values` (có ít nhất 1 con), optional `deviceTs` (number).
   - `state/device/values` **CHỈ CHO PHÉP ĐÚNG 12 TRƯỜNG**: `light`, `door`, `alarm`, `motion`, `monitoring`, `temp` (`-50 < v < 150`), `hum` (`0..100`), `mode` (string 1..16), `smokePpm` (`0..10000`), `smokeAlert` (bool), `window` (bool), `fan` (bool); `$other: false`.
8. `cloud-rules/database.rules.src.json:234-273`:
   - `commands/$cmdId`: `.indexOn: ["createdAt"]`, `type` thuộc 7 giá trị (`light.set`, `door.set`, `alarm.set`, `mode.set`, `clothes.set`, `window.set`, `fan.set`), `params` chứa `on`/`mode`/`value`, `status` (`pending` / `cancelled`), `createdAt`, `ttlMs`.
   - `acks/$cmdId`: create-only (`!data.exists()`), yêu cầu `cmdId === $cmdId`, `result` (`ok | failed | rejected | expired`), `reportedBy === auth.uid`, `receivedAt === now`, optional `deviceTs`.

---

## 4. Mục tiêu cụ thể

1. Bảo vệ thông tin bí mật Firebase bằng file mẫu `firebase_config.example.h` + rule `.gitignore` chặn `**/firebase_config.h` + cờ `#define ENABLE_FIREBASE_CLOUD 1`.
2. Xây dựng module `firebase_cloud.h` chạy **FreeRTOS Task riêng trên Core 0** với **1 kết nối HTTPS/TLS tuần tự**, thực hiện:
   - Đăng nhập Firebase Auth (`signInWithPassword`) và tự động gia hạn `idToken` (`refresh_token`) trước khi hết hạn.
   - Đẩy `state/device` hợp lệ đúng 12 trường whitelist lên RTDB (theo chu kỳ heartbeat 5–10s hoặc ngay lập tức sau khi trạng thái đổi / xử lý lệnh xong).
   - Poll `commands` mỗi 1.5–2s (`orderBy="createdAt"&limitToLast=5`), lọc lệnh `pending` chưa xử lý, kiểm tra TTL, đẩy lệnh qua FreeRTOS Queue sang Core 1.
   - Nhận kết quả từ Ack Queue của Core 1 và ghi `acks/$cmdId` (`ok | rejected | failed | expired`), kèm nạp danh sách `acks` khi boot (`shallow=true`) để chống replay lệnh cũ sau khi mất điện/reboot.
3. Tích hợp `processCloudCommands()` và cập nhật `CloudStateSnapshot` vào `SmartHomeESP32.ino` (Core 1) đảm bảo **đồng nhất 100% luật an toàn với LAN** và **không làm trễ/hỏng `WebServer(80)`**.

---

## 5. Phạm vi chức năng

### Trong phạm vi
- `.gitignore`: thêm `**/firebase_config.h`.
- `esp32/SmartHomeESP32/firebase_config.example.h`: template cấu hình Firebase cục bộ.
- `esp32/SmartHomeESP32/firebase_cloud.h`: tầng giao tiếp Core 0 ↔ Core 1, Auth REST, RTDB REST (`state/device`, `commands`, `acks`), vòng đệm chống replay, exponential backoff.
- `esp32/SmartHomeESP32/SmartHomeESP32.ino`: include `firebase_config.h` / `firebase_cloud.h`, hàm `executeCloudCommand()` (Core 1) dùng chung luật an toàn, cập nhật snapshot cuối `loop()`, khởi chạy task Core 0 cuối `setup()` khi đủ cấu hình.

### Ngoài phạm vi
- **Không** sửa bất kỳ file nào trong `app/**` (thuộc Prompt 02 & 03).
- **Không** sửa `cloud-rules/**` (Bước 1 dùng đúng 12 trường sẵn có; mở rộng schema ở Prompt 03).
- **Không** đẩy `telemetry` (`_d`) hay `events` (`d_`) ở Bước 1 (thuộc Prompt 03).
- **Không** sửa giao diện cổng `SmartHome-Setup` (`/wifi`).
- **Không** thay đổi chữ ký/URL/JSON của bất kỳ endpoint LAN HTTP nào (`/sensor`, `/events`, `/relay`, `/mode`, `/clothesline`, `/clothesline/auto`, `/window`, `/fan`, `/smoke/config`, `/rules`, `/clock`).

---

## 6. File được phép sửa

### Sửa đổi (`WRITE`)
1. `.gitignore`
2. `esp32/SmartHomeESP32/SmartHomeESP32.ino`

### Thêm mới (`NEW`)
1. `esp32/SmartHomeESP32/firebase_config.example.h`
2. `esp32/SmartHomeESP32/firebase_cloud.h`

---

## 7. File bị cấm sửa

- Toàn bộ `app/**` (kể cả các file Face đang sửa dở nếu có).
- Toàn bộ `cloud-rules/**`.
- `esp32/SmartHomeESP32/wifi_config.example.h`.
- **CẤM tạo hoặc commit** `esp32/SmartHomeESP32/firebase_config.h` chứa mật khẩu/API key thật.

---

## 8. Dependency

- **Thư viện Arduino IDE cần có:** `ArduinoJson` (v7.x) + thư viện có sẵn trong ESP32 Arduino Core (`WiFiClientSecure.h`, `HTTPClient.h`, `freertos/FreeRTOS.h`, `freertos/task.h`, `freertos/queue.h`). Ghi chú rõ trong comment đầu file `SmartHomeESP32.ino`.
- **Làm đầu vào bắt buộc cho:** **Prompt 02 (CLOUD-B2)** và **Prompt 03 (CLOUD-B3)**.

---

## 9. Kiến trúc triển khai

1. **`firebase_config.example.h`:**
   ```cpp
   #pragma once
   // Copy file nay thanh firebase_config.h (da duoc .gitignore chan commit).
   // De trong bat ky truong nao se tat Cloud task va giu nguyen che do LAN thuan.
   const char* FIREBASE_API_KEY      = "YOUR_FIREBASE_WEB_API_KEY";
   const char* FIREBASE_DB_URL       = "https://YOUR_PROJECT-default-rtdb.asia-southeast1.firebasedatabase.app";
   const char* FIREBASE_DEVICE_EMAIL = "esp32-home1@smarthome.local";
   const char* FIREBASE_DEVICE_PASS  = "YOUR_STRONG_DEVICE_PASSWORD";
   const char* FIREBASE_HOME_ID      = "YOUR_HOME_ID";
   const char* FIREBASE_DEVICE_ID    = "YOUR_DEVICE_ID";
   ```
2. **Cấu trúc trao đổi dữ liệu Core 1 ↔ Core 0 trong `firebase_cloud.h`:**
   ```cpp
   struct CloudStateSnapshot {
     bool light;
     bool door;
     bool alarm;
     bool motion;
     bool monitoring;
     char mode[16];
     bool hasDht;
     int temp;
     int hum;
     bool hasSmokePpm;
     int smokePpm;
     bool smokeAlert;
     bool window;
     bool fan;
     int64_t epochMs; // 0 neu !clockReady()
   };

   struct CloudCommand {
     char cmdId[65];
     char type[20];
     bool hasOn;
     bool on;
     char mode[17];
     bool hasValue;
     double value;
   };

   struct CloudAck {
     char cmdId[65];
     char result[16]; // "ok" | "rejected" | "failed" | "expired"
     int64_t epochMs;
   };
   ```
3. **Đồng bộ hóa:**
   - `portMUX_TYPE cloudStateMux = portMUX_INITIALIZER_UNLOCKED;` bảo vệ sao chép nhanh `CloudStateSnapshot` + cờ `volatile bool cloudStateDirty`.
   - `QueueHandle_t cloudCmdQueue = xQueueCreate(8, sizeof(CloudCommand));`
   - `QueueHandle_t cloudAckQueue = xQueueCreate(8, sizeof(CloudAck));`
   - Task Cloud tạo bằng `xTaskCreatePinnedToCore(firebaseCloudTask, "fb_cloud", 10240, nullptr, 1, nullptr, 0);` (Core 0, priority thấp hơn Wi-Fi/TCP stack và tách hoàn toàn khỏi Core 1 của Arduino `loop()`).
4. **TLS Certificate:**
   - Tích hợp Root CA GTS Root R1 (hoặc `#ifndef FIREBASE_ALLOW_INSECURE_TLS` mặc định dùng Root CA Google Trust Services; nếu cần test nhanh chỉ bật thủ công ở `firebase_config.h`, không mặc định bỏ verify trong bản phát hành).

---

## 10. Luồng dữ liệu

```text
[Firebase RTDB]                   [ESP32 Core 0: fb_cloud]                  [ESP32 Core 1: loop()]
      │                                     │                                         │
      │◄── POST signInWithPassword ─────────┤                                         │
      ├─── {idToken, refreshToken, uid} ───►│                                         │
      │◄── GET acks.json?shallow=true ──────┤ (nạp processedCmdIds[32] lúc boot)      │
      │                                     │                                         │
      │                                     │◄── copy CloudStateSnapshot (spinlock) ──┤ (mỗi vòng loop)
      │◄── PUT state/device.json ───────────┤ (5–10s hoặc ngay khi dirty)             │
      │                                     │                                         │
      │◄── GET commands.json?limitToLast=5 ─┤ (mỗi 1.5–2s)                            │
      ├─── pending cmdId ──────────────────►│                                         │
      │                                     ├─── xQueueSend(cloudCmdQueue) ──────────►│
      │                                     │                                         ├─ kiểm tra safety
      │                                     │                                         ├─ outputs() / ventOutputs()
      │                                     │◄── xQueueSend(cloudAckQueue) ───────────┤
      │◄── PUT acks/{cmdId}.json ───────────┤ (result: ok/rejected/failed/expired)    │
      │◄── PUT state/device.json (ngay) ────┤ (phản chiếu trạng thái mới lên App)     │
```

---

## 11. Logic nghiệp vụ

1. **Điều kiện khởi chạy Cloud Task:**
   - Chỉ tạo task khi `ENABLE_FIREBASE_CLOUD == 1` và cả 6 chuỗi `FIREBASE_API_KEY`, `FIREBASE_DB_URL`, `FIREBASE_DEVICE_EMAIL`, `FIREBASE_DEVICE_PASS`, `FIREBASE_HOME_ID`, `FIREBASE_DEVICE_ID` đều khác rỗng và không bắt đầu bằng `"YOUR_"`.
2. **Quy tắc build JSON `state/device` (khớp 100% Rules dòng 160–195):**
   - Root object: `online: true`, `reportedBy: <uid>`, `receivedAt: {".sv": "timestamp"}`, thêm `deviceTs: <epochMs>` nếu `epochMs > 0`.
   - `values`: luôn có `light`, `door`, `alarm`, `motion`, `monitoring`, `mode` (`"HOME"` hoặc `"AWAY"`), `smokeAlert`, `window`, `fan`.
   - Chỉ đưa `temp` nếu `hasDht && temp > -50 && temp < 150`.
   - Chỉ đưa `hum` nếu `hasDht && hum >= 0 && hum <= 100`.
   - Chỉ đưa `smokePpm` nếu `hasSmokePpm && smokePpm >= 0 && smokePpm <= 10000`.
   - **TUYỆT ĐỐI KHÔNG** đưa bất kỳ trường nào khác (như `clothesRetracted`, `raining`, `distance_cm`, `ip`, `deviceKey`) vào `state/device/values` ở Bước 1!
3. **Bảng ánh xạ 7 lệnh trên Core 1 (`executeCloudCommand`):**
   - `light.set` (`hasOn`): gọi `home.manual("light", cmd.on, millis())` → `true` trả `"ok"`, `false` trả `"rejected"`.
   - `door.set` (`hasOn`):
     - Nếu `!cmd.on`: gọi `readExtraSensors(true);` rồi kiểm tra điều kiện vật cản (`unsafeDoorZone()` khi `home.door == true` — **KHÔNG gọi `blockedClose()` vì hàm đó gọi `server.send`**). Nếu bị chặn → ghi `recordEvent("servo_blocked")` và trả `"rejected"`.
     - Gọi `home.manual("door", cmd.on, millis())` → `true` trả `"ok"`, `false` trả `"rejected"`.
   - `alarm.set` (`hasOn`): gọi `home.manual("alarm", cmd.on, millis())` → `true` trả `"ok"`, `false` trả `"rejected"`.
   - `mode.set` (`cmd.mode` là `"HOME"` hoặc `"AWAY"`): gọi `readExtraSensors(true);`, `home.setMode(...)`, `settings.putUChar("mode3", home.mode);` → trả `"ok"`. Giá trị `mode` khác → `"rejected"`.
   - `clothes.set` (`hasOn`): `cmd.on == true` nghĩa là **thu vào** (`retracted = true`), `cmd.on == false` là **phơi ra** (`retracted = false`). Gọi `readExtraSensors(true);`, kiểm tra mưa `bool raining = rainInput.value || digitalRead(RAIN_PIN) == (RAIN_ACTIVE_LOW ? LOW : HIGH);`, gọi `clothesline.setRetracted(cmd.on, raining)` → nếu `false` trả `"rejected"`, nếu `true` ghi `recordEvent(clothesline.retracted ? "clothes_retracted" : "clothes_extended")` và trả `"ok"`.
   - `window.set` (`hasOn`): nếu `!cmd.on && smoke.alert && smoke.autoEnabled` → `"rejected"`; nếu `home.mode == HomeController::AWAY && !smoke.alert` → `"rejected"`; ngược lại gọi `setWindowOpen(cmd.on)` → `"ok"`.
   - `fan.set` (`hasOn`): giống `window.set` nhưng gọi `setFanOn(cmd.on)` → `"ok"`.
   - `type` lạ hoặc thiếu `params` bắt buộc → `"failed"`.
   - Cuối mỗi lệnh thành công: gọi `outputs(); ventOutputs();` và đánh dấu `cloudForceStatePush = true`.
4. **Kiểm tra TTL lệnh & chống replay:**
   - Lưu vòng đệm `processedCmdIds[32][65]` trên Core 0. Khi mới khởi động (lần auth thành công đầu tiên), gọi `GET .../acks.json?auth=<idToken>&shallow=true` để nạp tối đa 32 `cmdId` đã ack.
   - Bỏ qua lệnh nếu `status != "pending"` hoặc `cmdId` đã tồn tại trong `processedCmdIds`.
   - Nếu `clockReady()` và `createdAt > 0` và `ttlMs > 0` và `(nowEpochMs - createdAt) > ttlMs` → ghi trực tiếp ack `result: "expired"`, thêm vào `processedCmdIds`, không đẩy sang Core 1.
   - Nếu `!clockReady()`: chỉ xử lý lệnh có `createdAt` mới hơn hoặc chấp nhận xử lý miễn chưa có trong `acks` (không tự đánh `expired` oan do chưa có NTP).

---

## 12. Xử lý lỗi và concurrency

1. **1 TLS socket duy nhất trên Core 0:** Toàn bộ HTTP Auth + State PUT + Command GET + Ack PUT thực hiện tuần tự trong cùng 1 `WiFiClientSecure` + `HTTPClient` với `setTimeout(5000)`. Không bao giờ mở 2 kết nối HTTPS song song.
2. **Xử lý hết hạn token (`401`):** Gặp HTTP `401` → xóa `idToken`, gọi `refreshAuthToken()` (nếu fail thì gọi lại `signInWithPassword()`).
3. **Exponential backoff khi mất mạng / lỗi Firebase:** Tăng thời gian nghỉ `2s → 5s → 15s → 30s` khi gặp lỗi mạng/DNS/TLS/5xx; reset về bình thường ngay khi 1 request thành công.
4. **Không khóa Core 1:** Core 1 dùng `xQueueReceive(cloudCmdQueue, &cmd, 0)` (timeout = `0`, hoàn toàn non-blocking) và `xQueueSend(cloudAckQueue, &ack, 0)`. Spinlock `cloudStateMux` chỉ giữ trong vài micro giây để `memcpy` struct.
5. **Bỏ qua lỗi `401 Permission Denied` khi ghi trùng `acks/$cmdId`:** Do `acks/$cmdId` là create-only, nếu trùng ack từ trước thì đánh dấu đã xử lý, không lặp vô hạn.

---

## 13. Bất biến cần bảo toàn

1. **Zero LAN Regression:** Khi `firebase_config.h` không tồn tại (hoặc rỗng) hoặc khi router mất Internet ngoài (còn LAN), toàn bộ endpoint LAN trên `WebServer(80)` giữ nguyên tốc độ, HTTP status code và JSON schema 100%.
2. **Hardware Safety Parity:** Không lệnh Cloud nào có thể vượt qua khóa `AWAY`, khóa chống kẹt cửa vật cản/siêu âm, khóa đóng cửa sổ/quạt khi báo khói, hoặc khóa phơi đồ khi đang mưa.
3. **No Secret Leakage:** `firebase_config.h` không tồn tại trong git index; không in `FIREBASE_DEVICE_PASS`, `FIREBASE_API_KEY`, `idToken` hay `refreshToken` ra `Serial` (chỉ in trạng thái `auth OK, uid=...` hoặc HTTP code).
4. **Strict RTDB Schema Compliance:** Payload `state/device` và `acks/$cmdId` khớp 100% quy tắc `database.rules.src.json` hiện hữu mà không cần chỉnh sửa Rules.

---

## 14. Tiêu chí hoàn thành

### Tiêu chí thiết kế (Nhánh A)
- [ ] `.gitignore` đã thêm `**/firebase_config.h`.
- [ ] `esp32/SmartHomeESP32/firebase_config.example.h` đã tạo với đủ 6 trường placeholder.
- [ ] `esp32/SmartHomeESP32/firebase_cloud.h` triển khai đầy đủ Auth REST, refresh token, `state/device` PUT (đúng 12 trường whitelist), `commands` GET poll, TTL check, anti-replay (`acks?shallow=true` + ring buffer 32), `acks` PUT, backoff, 1 TLS socket trên Core 0.
- [ ] `esp32/SmartHomeESP32/SmartHomeESP32.ino` tích hợp `executeCloudCommand()` trên Core 1 (không gọi `blockedClose()` có `server.send()`), cập nhật snapshot và chạy task Core 0 có điều kiện; toàn bộ endpoint LAN không bị sửa đổi.

### Lệnh & Kịch bản kiểm thử bắt buộc (Nhánh B)
1. **Kiểm tra biên dịch (nếu môi trường có `arduino-cli`):**
   ```powershell
   arduino-cli compile --fqbn esp32:esp32:esp32 esp32/SmartHomeESP32
   ```
   *(Nếu máy không cài `arduino-cli`, báo rõ trạng thái biên dịch trên Arduino IDE là `PENDING USER VERIFICATION`.)*
2. **Kịch bản kiểm thử thực tế trên mạch ESP32 + Firebase Console:**
   - **TC1 (LAN Regression):** Chưa tạo `firebase_config.h` → nạp code → test App Android qua LAN (`/sensor`, đèn, cửa, cửa sổ, quạt, giàn phơi) hoạt động 100% bình thường.
   - **TC2 (Firebase Auth & State Push):** Điền `firebase_config.h` → nạp code → Serial báo Auth OK + FreeHeap ổn định (> 60KB sau 10 phút) → trên Firebase Console thấy `homes/<homeId>/deviceData/<deviceId>/state/device` cập nhật `online: true`, `receivedAt`, `values`.
   - **TC3 (Điều khiển tay qua Firebase Console):** Tạo tay `commands/test_light_001` (`type: "light.set"`, `params: {"on": true}`, `createdBy: "<ownerUid>"`, `status: "pending"`, `createdAt: <epochMs>`, `ttlMs: 60000`) → LED xanh bật thật, `acks/test_light_001` ghi `result: "ok"`, `state/device/values/light` đổi sang `true`. Lặp lại với `door.set`, `window.set`, `fan.set`, `clothes.set`, `mode.set`.
   - **TC4 (Safety Rejection):** Đưa về `AWAY` rồi tạo lệnh `door.set` (`on: true`) → cửa không mở, `acks/...` ghi `result: "rejected"`.
   - **TC5 (Anti-Replay sau Reboot):** Nhấn nút RESET trên ESP32 → lệnh `test_light_001` cũ **không bị thực thi lại**.
   - **TC6 (Mất Internet ngoài còn LAN):** Rút dây WAN router / chặn Internet → Serial thấy backoff, còn App Android trên cùng Wi-Fi LAN vẫn điều khiển bình thường không timeout.

---

## 15. Static verification (CHỈ dành cho Nhánh A)

Chạy đúng các lệnh kiểm tra tĩnh sau trong PowerShell và dán kết quả vào Handoff Report:

```powershell
git diff --stat
Select-String -Path ".gitignore" -Pattern "firebase_config\.h"
Select-String -Path "esp32/SmartHomeESP32/firebase_cloud.h","esp32/SmartHomeESP32/SmartHomeESP32.ino" -Pattern "xTaskCreatePinnedToCore|signInWithPassword|securetoken|state/device|commands\.json|acks/|blockedClose|FIREBASE_DEVICE_PASS|idToken"
git status --porcelain -- esp32 .gitignore
```

- Xác nhận:
  - Không có `firebase_config.h` trong `git status`.
  - Không có lệnh `Serial.print` nào in `FIREBASE_DEVICE_PASS`, `FIREBASE_API_KEY`, `idToken`, `refreshToken`.
  - `executeCloudCommand()` không gọi `blockedClose()` hay `server.send()`.
  - `state/device` JSON không chứa trường nào ngoài 12 trường whitelist.

---

## 16. Handoff report (Mẫu bắt buộc cuối Nhánh A)

```text
TASK RESULT: PASS (CODE IMPLEMENTED — STATIC CHECKS ONLY)
BRANCH / COMMIT: <branch> / <short_hash>
CHANGES:
- .gitignore: ...
- esp32/SmartHomeESP32/firebase_config.example.h: ...
- esp32/SmartHomeESP32/firebase_cloud.h: ...
- esp32/SmartHomeESP32/SmartHomeESP32.ino: ...
STATIC CHECKS: <tóm tắt kết quả lệnh Mục 15>
VERIFICATION: NOT RUN BY BRANCH A
REAL-WORLD TEST: PENDING INDEPENDENT TEST (BRANCH B) & ESP32 HARDWARE VERIFICATION
RISKS / NOTES: <nếu có>

>>> ĐÃ HOÀN TẤT NHÁNH A (MODEL TRIỂN KHAI). Vui lòng chuyển sang NHÁNH B (Model Kiểm thử độc lập) ngay trong cuộc hội thoại này để kiểm tra diff và xác minh Prompt 01.
```

---

## 17. Rollback

- Để hoàn tác sạch toàn bộ Prompt 01 mà không ảnh hưởng lịch sử hay file LAN khác:
  ```powershell
  git revert <commit_hash_prompt_01>
  ```
- Không dùng `git reset --hard`. Nếu đang test trên mạch thật và muốn tắt Cloud tức thời mà không revert code: chỉ cần đổi `#define ENABLE_FIREBASE_CLOUD 0` hoặc xóa/đổi tên `firebase_config.h` rồi nạp lại.

---

## 18. Git commit (BẮT BUỘC cho Nhánh A)

```powershell
git status --short -- .gitignore esp32
git add .gitignore esp32/SmartHomeESP32/firebase_config.example.h esp32/SmartHomeESP32/firebase_cloud.h esp32/SmartHomeESP32/SmartHomeESP32.ino
git diff --cached --stat
git commit -m "Bổ sung tác vụ Cloud Core 0 cho ESP32 đăng nhập Firebase, đẩy trạng thái và xử lý lệnh"
```

> **TUYỆT ĐỐI KHÔNG chạy `git push`.** Tuyệt đối không `git add` file `firebase_config.h` hoặc các file ngoài Mục 6.

---

## 19. Điều kiện dừng

- **Nhánh A phải DỪNG NGAY** nếu:
  - Phát hiện `esp32/SmartHomeESP32/SmartHomeESP32.ino` đã bị chỉnh sửa trước đó làm sai lệch cấu trúc `loop()` / `home` / `smoke` so với Mục 3.
  - Phát hiện yêu cầu nào đòi hỏi thay đổi `cloud-rules/database.rules.src.json` ở Bước 1 (sai ranh giới — phải báo người dùng).
- **Nhánh B phải DỪNG NGAY** nếu:
  - Phát hiện lỗi `CRITICAL` hoặc `HIGH` (ví dụ: rò rỉ bí mật, payload vi phạm `$other: false` của Rules, gọi `server.send` từ luồng Cloud, race condition trên `home`/`servo`, hoặc gây gián đoạn LAN HTTP) — xuất báo cáo lỗi và yêu cầu prompt vá lỗi riêng, **không tự sửa source**.
