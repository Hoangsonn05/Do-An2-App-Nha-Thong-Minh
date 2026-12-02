# KẾ HOẠCH TỔNG THỂ — ĐIỀU KHIỂN & GIÁM SÁT CLOUD TRỰC TIẾP (APP ↔ FIREBASE RTDB ↔ ESP32)

> **Mục tiêu cốt lõi:** Bổ sung khả năng sử dụng tính năng **Cloud trực tiếp** (điều khiển từ xa và xem dữ liệu qua 4G/Wi-Fi ngoài mà không cần ở cùng mạng LAN với ESP32), thông suốt luồng `App Android ↔ Firebase RTDB ↔ Firmware ESP32`.
>
> **Cam kết sống còn (LAN-First, Zero-Regression):** Ở **mọi thời điểm đang xây dở** (kể cả khi mới xong Bước 1 hoặc một phần Bước 2), toàn bộ tính năng **LAN nội bộ** (`Esp32Client` ↔ `ESP32 WebServer`) phải tiếp tục hoạt động 100% bình thường, không trễ, không hỏng, không vỡ hợp đồng HTTP cũ.

---

## 1. Quyết định thiết kế đã chốt cho đồ án

| Hạng mục | Phương án đã chốt | Lý do gọn nhất cho đồ án |
|---|---|---|
| **Cấu hình Firebase trên ESP32 (Bước 1)** | File cục bộ `esp32/SmartHomeESP32/firebase_config.h` (**gitignored**, có mẫu `firebase_config.example.h`, y hệt `wifi_config.h`) | Không phải sửa cổng captive portal `SmartHome-Setup`, không có nguy cơ lộ API key/mật khẩu lên Git, thiếu file thì firmware tự chạy bản LAN thuần. |
| **Giao tiếp ESP32 ↔ Firebase** | **1 kết nối TLS tuần tự** (`WiFiClientSecure` + `HTTPClient` + `ArduinoJson` v7) trong **FreeRTOS Task riêng trên Core 0** (short-poll `commands` 1.5–2s + PUT `state/device` 5–10s hoặc ngay khi đổi trạng thái) | Tránh OOM trên ESP32 không có PSRAM (không mở 2 socket TLS song song) và **tuyệt đối không chặn `loop()` / `WebServer(80)` / servo / cảm biến an toàn trên Core 1**. |
| **Cảnh báo cháy / trộm qua 4G (Bước 3.3)** | **Mức A:** Lắng nghe `recentEvents` trên Firebase RTDB và bắn thông báo cục bộ qua `Notifier.notify()` khi có sự kiện `severity == "critical"` mới lúc app chạy | **0 đồng, không cần nâng cấp Firebase Blaze plan / Cloud Functions**, tái sử dụng 100% `Notifier.kt` sẵn có. *(Ghi chú tham khảo mở rộng FCM Mức B ở cuối tài liệu nếu sau này cần đẩy khi tắt hẳn app).* |
| **Luồng dữ liệu & nguồn sự thật** | **LAN-First, Cloud-Fallback:** Khi `esp32Online == true` luôn ưu tiên LAN (100% code cũ); chỉ chuyển sang Cloud khi `!esp32Online && cloudControlReady` | Không bao giờ phá hỏng demo LAN và tự động phục hồi mượt khi điện thoại về lại Wi-Fi nhà. |

---

## 2. Hiện trạng đã xác minh trong Repository

Qua kiểm tra source code thực tế tại `HEAD b8df5a7` (nhánh `master`):

1. **Firebase RTDB Security Rules đã có sẵn phần lớn hợp đồng** (`cloud-rules/database.rules.src.json` & `cloud-rules/build-rules.mjs`):
   - Macro `@DEVICE`: `homes/$homeId/devices/$deviceId/deviceAuthUid === auth.uid && status === 'active'`.
   - `homes/$homeId/devices/$deviceId/deviceAuthUid` (dòng 96–99): write-once bởi `@OWNER`, **cấm trùng `ownerUid` hoặc bất kỳ `members/$uid` nào**.
   - `homes/$homeId/deviceData/$deviceId/state/device` (dòng 160–195): `@DEVICE` ghi, `@MEMBER` đọc; `values` hiện cho phép đúng **12 trường**: `light`, `door`, `alarm`, `motion`, `monitoring`, `temp`, `hum`, `mode`, `smokePpm`, `smokeAlert`, `window`, `fan` (`$other: false`).
   - `homes/$homeId/deviceData/$deviceId/commands/$cmdId` (dòng 234–259): `@MEMBER` ghi create-only, `@DEVICE` đọc; hỗ trợ sẵn **7 loại lệnh**: `light.set`, `door.set`, `alarm.set`, `mode.set`, `clothes.set`, `window.set`, `fan.set`.
   - `homes/$homeId/deviceData/$deviceId/acks/$cmdId` (dòng 261–273): `@DEVICE` ghi create-only, `@MEMBER` đọc; `result` thuộc `ok | failed | rejected | expired`.
   - `telemetry/{yyyyMMddHHmm}_d` (dòng 214–232) và `events/d_{stream}_{seq}` (dòng 275–292): đã mở quyền cho `@DEVICE` ghi trực tiếp.
   - ⇒ **Bước 1 & Bước 2 KHÔNG CẦN sửa hay deploy lại Rules**; chỉ Bước 3 mới mở rộng `state/device/values` cho `clothesRetracted`, `raining`, `rainRetractEnabled`, `doorBlocked`, `longSensors`.
2. **Android App đã có khung Cloud Read-Only hoàn chỉnh:**
   - `RtdbDeviceRepository.kt`, `CloudFallbackObserver.kt`, `DataSourceResolver.kt`, `CloudGatewaySync.kt`, `CloudMapper.kt`, `RtdbPaths.kt`, `CloudDeviceModels.kt`.
   - Hiện tại chỉ đọc `state/gateway`, chưa có `observeDeviceState`, `sendCommand`, `observeAck`; `SmartHomeViewModel` và `HomeScreen`/`SecurityCard`/`SmokeVentilationCard`/`Components` đang khóa toàn bộ nút khi `!state.esp32Online`.
3. **4 điểm bẫy kỹ thuật đã khoanh vùng sẵn để xử lý dứt điểm:**
   - **Bẫy 1 (`$other: false` ở `state/device/values`):** Bước 1 chỉ được đẩy đúng 12 trường hợp lệ; không gửi `clothesRetracted`/`raining` trước Bước 3 kẻo bị Firebase từ chối `401 Permission Denied`.
   - **Bẫy 2 (`OwnerConfirmation.kt:40-49` + `MainActivity.kt:53`):** Khi `esp32Online == false`, nếu điện thoại test không có khóa màn hình và `deviceKey` để trống, nút **Xác nhận** mở cửa / tắt bảo vệ bị vô hiệu hóa vĩnh viễn → xử lý triệt để ở Bước 2.
   - **Bẫy 3 (`DataSourceResolver.kt:50` lệch đồng hồ):** Khi vừa rời Wi-Fi nhà sang 4G, đồng hồ điện thoại có thể chạy nhanh hơn server vài giây khiến `localLastSeen >= cloudReceivedAt` làm kẹt ở `LOCAL_CACHE` → xử lý ưu tiên `deviceState` tươi (`<= 60s`) ở Bước 2.
   - **Bẫy 4 (`streamId` của ESP32 có dấu `-`):** `database.rules.src.json:283` yêu cầu `stream` khớp `^[A-Za-z0-9]{1,16}$` → ở Bước 3 ESP32 phải tạo `cloudStream16` 16 ký tự hex sạch cho node `events/d_{stream}_{seq}`.

---

## 3. Kiến trúc song song LAN-First + Cloud-Direct

```text
                        ┌────────────────────────────────────┐
                        │            ANDROID APP             │
                        │  Home / Environment / Alerts UI    │
                        └──────────────────┬─────────────────┘
                                           │
                                           ▼
                        ┌────────────────────────────────────┐
                        │        SmartHomeViewModel          │
                        └───────┬────────────────────┬───────┘
          esp32Online == true   │                    │  !esp32Online && cloudControlReady
          (Ưu tiên 1 — LAN cũ)  │                    │  (Fallback — Cloud mới)
                                ▼                    ▼
                  ┌───────────────────────┐   ┌─────────────────────────────────┐
                  │ network Mutex         │   │ cloudCommandMutex               │
                  │ Esp32Client (HTTP)    │   │ CloudCommandCoordinator         │
                  │ (GIỮ NGUYÊN 100%)     │   │ RtdbDeviceRepository            │
                  └───────────┬───────────┘   └────────────────┬────────────────┘
                              │                                │
                              │ LAN HTTP :80                   │ HTTPS / RTDB
                              │                                ▼
                              │               ┌─────────────────────────────────┐
                              │               │    FIREBASE AUTH + RTDB         │
                              │               │  - state/device (@DEVICE write) │
                              │               │  - commands/$cmdId (@MEMBER)    │
                              │               │  - acks/$cmdId (@DEVICE)        │
                              │               │  - telemetry/* & events/*       │
                              │               └────────────────┬────────────────┘
                              │                                │ 1 TLS Socket
                              ▼                                ▼
          ┌───────────────────────────────────────┐  ┌──────────────────────────┐
          │         ESP32 — CORE 1                │  │     ESP32 — CORE 0       │
          │ loop(), WebServer(80), DHT22, PIR,    │◄─┤ FreeRTOS Cloud Task      │
          │ SRF05, MQ-2, Rain, Servos, Buzzer,    │─►│ Auth REST + Poll Cmds    │
          │ HomeController, SmokeVentController   │  │ + Push State + Write Ack │
          │ (Spinlock Snapshot + Cmd/Ack Queues)  │  │ (Backoff khi mất mạng)   │
          └───────────────────────────────────────┘  └──────────────────────────┘
```

---

## 4. Hướng dẫn chuẩn bị 1 lần trên Firebase Console (Bước 1.0 — Làm trước Prompt 01)

> Thực hiện một lần duy nhất (~5 phút), không cần sửa code:

1. **Tạo tài khoản riêng cho ESP32 (`@DEVICE`):**
   - Mở Firebase Console → **Authentication → Users → Add user**.
   - Nhập Email/Password riêng cho thiết bị (ví dụ: `esp32-home1@smarthome.local`, mật khẩu ≥ 12 ký tự).
   - Copy **User UID** vừa tạo (gọi là `DEVICE_AUTH_UID`).
   - **Lưu ý:** Tài khoản này **TUYỆT ĐỐI KHÔNG** dùng để đăng nhập App Android và không được nằm trong `homes/$homeId/members`.
2. **Lấy `Web API Key` và `Database URL`:**
   - Firebase Console → **Project Settings → General** → copy **Web API Key**.
   - Firebase Console → **Realtime Database** → copy **Database URL** (dạng `https://<project-id>-default-rtdb.<region>.firebasedatabase.app`, không có dấu `/` cuối).
3. **Lấy `homeId`, `deviceId` và gắn `deviceAuthUid`:**
   - Mở App Android (đã đăng nhập tài khoản Owner, đã có nhà Cloud và đã từng kết nối ESP32 trên LAN để App đăng ký thiết bị vào `homes/<homeId>/devices/<deviceId>`).
   - Trong Firebase Console → **Realtime Database → Data**, tìm node `homes/<homeId>/devices/<deviceId>` có `status: "active"`.
   - Thêm trường con: `deviceAuthUid` = `"<DEVICE_AUTH_UID>"` (kiểu String).
4. **Điền file `esp32/SmartHomeESP32/firebase_config.h` (sau khi hoàn thành Prompt 01):**
   - Copy từ `esp32/SmartHomeESP32/firebase_config.example.h` sang `esp32/SmartHomeESP32/firebase_config.h` (file này đã được `.gitignore` chặn commit).

---

## 5. Lộ trình 3 Bước & Quy trình bảo toàn LAN

| Bước | Prompt tương ứng | Kết quả đạt được & Điểm dừng an toàn |
|---|---|---|
| **Bước 1 (Firmware ESP32)** | [`prompts/01-CLOUD-firmware-esp32-auth-state-commands-acks.md`](prompts/01-CLOUD-firmware-esp32-auth-state-commands-acks.md) | ESP32 đăng nhập `@DEVICE`, đẩy 12 trường `state/device`, lắng nghe `commands` → thực thi an toàn trên Core 1 → ghi `acks`. **Test được ngay trên Firebase Console** mà chưa chạm Android; LAN chạy y nguyên 100%. |
| **Bước 2 (App Android)** | [`prompts/02-CLOUD-android-rtdb-command-ack-va-mo-khoa-home.md`](prompts/02-CLOUD-android-rtdb-command-ack-va-mo-khoa-home.md) | Viết `observeDeviceState` / `sendCommand` / `observeAck` trong `RtdbDeviceRepository`, tạo `CloudCommandCoordinator`, nối vào `SmartHomeViewModel`, mở khóa nút ở `HomeScreen` và sửa bẫy `OwnerConfirmation`. **Thông luồng hoàn chỉnh App ↔ Firebase ↔ ESP32 qua 4G**, LAN ưu tiên số 1 không đổi. |
| **Bước 3 (Hoàn thiện trải nghiệm)** | [`prompts/03-CLOUD-hoan-thien-env-alerts-schema-va-canh-bao-4g.md`](prompts/03-CLOUD-hoan-thien-env-alerts-schema-va-canh-bao-4g.md) | Mở rộng Rules + ESP32 + Android cho `clothesRetracted`/`raining`/`rainRetractEnabled`/`doorBlocked`/`longSensors`; ESP32 đẩy `telemetry` (`_d`) & `events` (`d_`); nối `EnvironmentScreen` & `AlertsScreen` với Cloud; bật **cảnh báo cháy/trộm 4G Mức A** qua `Notifier`. |
| **Kiểm toán sau tích hợp** | [`AUDIT-PLAN-POST-INTEGRATION.md`](AUDIT-PLAN-POST-INTEGRATION.md) | Rà soát read-only toàn bộ 3 tầng (ESP32 + Rules + Android), chạy full test suite & kịch bản demo LAN/4G trước khi bảo vệ đồ án. |

---

## 6. Ghi chú tham khảo mở rộng (Ngoài phạm vi code hiện tại)

- **Nếu sau này hội đồng yêu cầu nhận push notification khi app đã vuốt tắt hẳn (Mức B — FCM):**
  1. Bật gói Firebase Blaze (có hạn mức miễn phí 2 triệu lời gọi Cloud Functions/tháng).
  2. Thêm `com.google.firebase:firebase-messaging` vào `app/build.gradle.kts` và tạo `FirebaseMessagingService` gọi lại `Notifier.notify()`.
  3. Mở thêm nhánh `users/$uid/fcmTokens/$tokenId` trong `database.rules.src.json`.
  4. Triển khai 1 Cloud Function trigger `onValueCreated("homes/{homeId}/deviceData/{deviceId}/events/{eventId}")` lọc `severity == "critical"` để gửi FCM tới các thành viên trong `homes/$homeId/members`.
  - *Kiến trúc `events/d_{stream}_{seq}` từ Bước 3 đã sẵn sàng 100% cho trigger này mà không cần sửa lại Firmware ESP32.*
