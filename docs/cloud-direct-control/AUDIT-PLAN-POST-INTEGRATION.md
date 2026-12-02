# KẾ HOẠCH KIỂM TOÁN TỔNG THỂ SAU TÍCH HỢP — CLOUD DIRECT CONTROL (APP ↔ FIREBASE ↔ ESP32)

> **Điều kiện kích hoạt:** Chỉ thực hiện khi cả 3 Prompt (`01`, `02`, `03`) trong [`FEATURE-PROMPT-INDEX.md`](FEATURE-PROMPT-INDEX.md) đã hoàn tất đầy đủ **Nhánh A + Nhánh B (`PASS`)**.
>
> **Chế độ thực thi:** **READ-ONLY** toàn hệ thống (KHÔNG tự sửa code sản xuất, KHÔNG tự vá lỗi, KHÔNG deploy). Đầu ra là báo cáo kiểm toán (`POST-INTEGRATION-AUDIT-REPORT.md`); nếu có lỗi thì gom theo nguyên nhân gốc thành tối đa 1–3 prompt sửa lỗi theo cụm.

---

## 1. Phạm vi kiểm toán (3 tầng + hồi quy LAN)

1. **Tầng Firmware ESP32 (`esp32/SmartHomeESP32/`):**
   - Kiểm tra cách ly Core 0 (Cloud Task) ↔ Core 1 (`loop()`, `WebServer(80)`, servo, cảm biến, an toàn).
   - Kiểm tra sử dụng đúng 1 socket `WiFiClientSecure` tuần tự, không gọi `server.send()` từ luồng Cloud, không rò rỉ bí mật (`FIREBASE_DEVICE_PASS`, `FIREBASE_API_KEY`, `idToken`, `refreshToken`) ra `Serial` hoặc Git.
   - Đối chiếu payload JSON của `state/device`, `acks/$cmdId`, `telemetry/{yyyyMMddHHmm}_d`, `events/d_{cloudStream16}_{seq}` với từng dòng validate trong `cloud-rules/database.rules.src.json`.
   - Kiểm tra cơ chế chống replay lệnh cũ sau reboot (`acks?shallow=true` + ring buffer + kiểm tra TTL).
2. **Tầng Firebase RTDB Security Rules (`cloud-rules/`):**
   - Kiểm tra `database.rules.json` khớp tuyệt đối `database.rules.src.json` (`0` `@TOKEN` dư).
   - Kiểm tra `state/gateway/values` vẫn giữ nguyên ràng buộc CD-2 (không mở nhầm `raining`/`clothesRetracted`), trong khi `state/device/values` mở đúng 5 khóa mới và vẫn giữ `$other: false`.
   - Kiểm tra `deviceAuthUid` vẫn bị khóa không cho trùng `ownerUid`/`members`.
3. **Tầng Android (`app/src/main/java/com/example/smarthomeai/`):**
   - Kiểm tra cách ly thuần Kotlin (0 import `com.google.firebase.*` trong các file pure Kotlin của `cloud/`).
   - Kiểm tra tính toàn vẹn **LAN-First**: khi `esp32Online == true`, `SmartHomeViewModel` không chạm `cloudCommandMutex`, `esp32Online` không bao giờ bị ghi đè bởi dữ liệu Cloud, và `HomeScreen` / `EnvironmentScreen` / `AlertsScreen` giữ nguyên hành vi LAN 100%.
   - Kiểm tra `OwnerConfirmation` trên máy không đặt khóa màn hình khi điều khiển Cửa / Chế độ qua Cloud.
   - Kiểm tra chống spam và dedup của cảnh báo cháy/trộm 4G Mức A.

---

## 2. Bộ lệnh kiểm chứng bắt buộc (PowerShell)

```powershell
# 1. Xác nhận không rò rỉ bí mật và cây Git sạch ngoài vùng dự kiến
git status --short
git ls-files "*firebase_config.h"

# 2. Kiểm thử đầy đủ Firebase RTDB Rules trên Local Emulator (demo-smarthomeai)
$env:JAVA_HOME = "D:\Program Files\Android Studio\jbr"
cd cloud-rules; npm run build:rules; git diff --exit-code database.rules.json
cd cloud-rules; npm run test:build; npm run test:rules
cd cloud-rules; node scripts/run-emulator.mjs "node --test test/gateway-payload.test.mjs test/smoke-mq2-rules.test.mjs test/device-direct-state-rules.test.mjs"

# 3. Chạy toàn bộ Android JVM Unit Tests & Build Debug
cd ..
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --console=plain
```

---

## 3. Ma trận kiểm thử thực tế trước khi Demo / Bảo vệ đồ án

| Mã kịch bản | Môi trường mạng | Hành động kiểm tra | Kết quả bắt buộc |
|---|---|---|---|
| **E2E-01** | Wi-Fi LAN (có Internet) | Điều khiển Đèn, Cửa, Còi, `HOME`/`AWAY`, Cửa sổ, Quạt, Giàn phơi, Face mở cửa | Badge `"Nguồn: LAN trực tiếp"`, phản hồi < 300ms, mọi tính năng cũ nguyên vẹn |
| **E2E-02** | Wi-Fi LAN (**rút dây WAN mất Internet**) | Điều khiển Đèn, Cửa, xem `/sensor` trên LAN | LAN hoạt động bình thường không timeout; ESP32 Core 0 chỉ backoff trong nền |
| **E2E-03** | Điện thoại dùng **4G** (ESP32 ở nhà có Wi-Fi) | Mở app → điều khiển lần lượt Đèn, Cửa (cả máy không có PIN), Còi, `AWAY`/`HOME`, Cửa sổ, Quạt, Giàn phơi | Badge `"Nguồn: Cloud (điều khiển từ xa)"`, phần cứng chạy thật, nhận `ack=ok` và trạng thái cập nhật trong ~2–4s |
| **E2E-04** | Điện thoại dùng **4G** | Kiểm tra safety: chuyển `AWAY` rồi bấm mở Cửa; đặt vật cản trước cửa rồi bấm đóng Cửa | ESP32 từ chối (`rejected`), phần cứng không chạy sai an toàn |
| **E2E-05** | Điện thoại dùng **4G** | Mở `EnvironmentScreen` (số đo + biểu đồ 24h) và `AlertsScreen` (Hoạt động + Cảnh báo) | Hiển thị đủ số đo, biểu đồ telemetry `_d` và nhật ký sự kiện `d_` |
| **E2E-06** | Điện thoại dùng **4G** (App mở / nền gần) | Kích cảm biến khói MQ-2 vượt ngưỡng hoặc kích PIR khi đang `AWAY` | Điện thoại bắn thông báo tiếng Việt (Mức A), chạm mở `AlertsScreen`, không spam lặp |
| **E2E-07** | Chuyển mạng **4G ↔ Wi-Fi LAN** liên tục | Đổi qua lại 3 lần trong 2 phút, rút/cắm nguồn ESP32 | Không crash, không treo `busy`, chuyển nguồn dữ liệu mượt mà, reboot ESP32 không replay lệnh cũ |

---

## 4. Phân loại phát hiện & Quy tắc đầu ra

Mọi phát hiện trong báo cáo kiểm toán phải được gắn nhãn chuẩn:
- `BUG` (`CRITICAL` / `HIGH` / `MEDIUM` / `LOW`): kèm `file:dòng`, lệnh tái hiện và log/assertion.
- `RISK`: rủi ro vận hành (ví dụ heap ESP32, độ trễ mạng 4G, lệch đồng hồ NTP).
- `UNVERIFIED`: mục chưa kiểm chứng được do thiếu mạch thật hoặc chưa deploy Rules.
- `LIMITATION`: giới hạn có chủ đích (ví dụ Mức A chỉ bắn thông báo khi app chạy, không đẩy khi vuốt tắt app hoàn toàn).
- `USER_DECISION_REQUIRED`: quyết định cần chủ dự án chốt (ví dụ có chạy `firebase deploy --only database` hay chuyển sang FCM Mức B không).
