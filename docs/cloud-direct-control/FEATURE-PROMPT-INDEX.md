# MỤC LỤC BỘ PROMPT TRIỂN KHAI — ĐIỀU KHIỂN & GIÁM SÁT CLOUD TRỰC TIẾP (APP ↔ FIREBASE ↔ ESP32)

Tài liệu này điều phối **3 prompt triển khai tuần tự** (mỗi prompt tuân thủ chuẩn **2 Nhánh A / B — 19 mục**) để xây dựng hoàn chỉnh luồng **App Android ↔ Firebase RTDB ↔ Firmware ESP32** mà **bảo toàn 100% luồng LAN hiện hữu** ở mọi bước trung gian.

> **Khuyến nghị nhánh Git an toàn trước khi bắt đầu:**
> Nên tạo nhánh riêng từ trạng thái sạch để triển khai Cloud (ví dụ: `git checkout -b feat/cloud-direct-control`) nhằm luôn giữ nhánh `master` ổn định để demo LAN bất kỳ lúc nào.
> *(Lưu ý: nếu đang có các thay đổi cục bộ chưa commit ở nhóm file Face như `FaceEngine.kt`, `FaceMath.kt`, `CameraScreens.kt`, `FaceMathTest.kt`, tuyệt đối không đụng hoặc `git add` các file đó trong toàn bộ chuỗi prompt này.)*

---

## 1. Bảng tổng hợp thứ tự thực thi các Prompt

| Thứ tự | Mã & Đường dẫn File Prompt | Phân hệ | Phụ thuộc tiên quyết | Trạng thái đầu vào | Thông điệp Git Commit (Nhánh A) |
|---|---|---|---|---|---|
| **0** | *(Thao tác tay 1 lần)* Mục 4 trong [`MASTER-PLAN-CLOUD-DIRECT-CONTROL.md`](MASTER-PLAN-CLOUD-DIRECT-CONTROL.md) | **Setup Firebase Console** — Tạo user `@DEVICE`, gắn `deviceAuthUid` | Dự án Firebase RTDB đã hoạt động | Đã có `homeId` & `deviceId` active | *(Không commit)* |
| **1** | [`prompts/01-CLOUD-firmware-esp32-auth-state-commands-acks.md`](prompts/01-CLOUD-firmware-esp32-auth-state-commands-acks.md) | **CLOUD-B1 (ESP32 Firmware)** — Đăng nhập `@DEVICE`, đẩy `state/device` (12 trường), poll `commands` → ghi `acks` trên Core 0 | Bước 0 (nếu test thật) | Tree sạch trên `esp32/` và `.gitignore` | `Bổ sung tác vụ Cloud Core 0 cho ESP32 đăng nhập Firebase, đẩy trạng thái và xử lý lệnh` |
| **2** | [`prompts/02-CLOUD-android-rtdb-command-ack-va-mo-khoa-home.md`](prompts/02-CLOUD-android-rtdb-command-ack-va-mo-khoa-home.md) | **CLOUD-B2 (App Android)** — `observeDeviceState` / `sendCommand` / `observeAck`, `CloudCommandCoordinator`, nối `SmartHomeViewModel`, mở khóa `HomeScreen` & sửa `OwnerConfirmation` | Prompt `01` (Nhánh B `PASS`) | Commit kết thúc của Prompt `01` | `Bổ sung điều khiển từ xa qua Firebase RTDB và mở khóa điều khiển Cloud trên HomeScreen` |
| **3** | [`prompts/03-CLOUD-hoan-thien-env-alerts-schema-va-canh-bao-4g.md`](prompts/03-CLOUD-hoan-thien-env-alerts-schema-va-canh-bao-4g.md) | **CLOUD-B3 (Hoàn thiện trải nghiệm)** — Mở rộng Rules & `state/device` (`clothesRetracted`/`raining`/`doorBlocked`/`longSensors`), ESP32 đẩy `telemetry`/`events`, nối `EnvironmentScreen` & `AlertsScreen`, cảnh báo cháy/trộm 4G (Mức A) | Prompt `01` + Prompt `02` (Nhánh B `PASS`) | Commit kết thúc của Prompt `02` | `Mở rộng schema state/device, đồng bộ telemetry và sự kiện Cloud cho Cảm biến, Nhật ký và cảnh báo 4G` |

---

## 2. Ma trận Phạm vi File (`WRITE` / `NEW` / `TEST` / `LOCKED`)

| Prompt | File ĐƯỢC PHÉP SỬA (`WRITE`) | File ĐƯỢC TẠO MỚI (`NEW`) | File TEST MỚI (Nhánh A / Nhánh B) | File ĐẶC BIỆT BỊ CẤM SỬA (`LOCKED`) |
|---|---|---|---|---|
| **01 (CLOUD-B1)** | `.gitignore`<br>`esp32/SmartHomeESP32/SmartHomeESP32.ino` | `esp32/SmartHomeESP32/firebase_config.example.h`<br>`esp32/SmartHomeESP32/firebase_cloud.h` | *(Test phần cứng & Firebase Console theo kịch bản Mục 14)* | Toàn bộ `app/**`, `cloud-rules/**`, `esp32/SmartHomeESP32/wifi_config.example.h`, `esp32/SmartHomeESP32/firebase_config.h` (cấm commit file thật!) |
| **02 (CLOUD-B2)** | `cloud/RtdbPaths.kt`<br>`cloud/CloudDeviceModels.kt`<br>`cloud/CloudMapper.kt`<br>`cloud/CloudDeviceRepository.kt`<br>`cloud/RtdbDeviceRepository.kt`<br>`cloud/CloudFallbackObserver.kt`<br>`cloud/DataSourceResolver.kt`<br>`data/SmartHomeViewModel.kt`<br>`ui/screens/HomeScreen.kt`<br>`ui/components/Components.kt`<br>`ui/components/SecurityCard.kt`<br>`ui/components/SmokeVentilationCard.kt`<br>`ui/components/CloudSyncStatus.kt`<br>`MainActivity.kt`<br>`test/.../cloud/FakeCloudDeviceRepository.kt` | `cloud/CloudCommandCoordinator.kt` | JVM: `app/src/test/java/com/example/smarthomeai/cloud/CloudDirectControlTest.kt` | `cloud-rules/**`, `esp32/**`, `data/Esp32Client.kt`, `data/Storage.kt`, `data/Notifier.kt`, `cloud/CloudGatewaySync.kt`, `cloud/RtdbCloudRepository.kt`, `ui/screens/EnvironmentScreen.kt`, `ui/screens/AlertsScreen.kt`, `face/**`, `CameraScreens.kt`, tất cả file test cũ (trừ bổ sung override ở `FakeCloudDeviceRepository.kt`) |
| **03 (CLOUD-B3)** | `cloud-rules/database.rules.src.json`<br>`cloud-rules/database.rules.json`<br>`esp32/SmartHomeESP32/firebase_cloud.h`<br>`esp32/SmartHomeESP32/SmartHomeESP32.ino`<br>`cloud/CloudDeviceModels.kt`<br>`cloud/CloudDeviceRepository.kt`<br>`cloud/RtdbDeviceRepository.kt`<br>`cloud/CloudFallbackObserver.kt`<br>`data/SmartHomeViewModel.kt`<br>`ui/screens/HomeScreen.kt`<br>`ui/screens/EnvironmentScreen.kt`<br>`ui/screens/AlertsScreen.kt`<br>`test/.../cloud/FakeCloudDeviceRepository.kt` | *(Không bắt buộc)* | Rules: `cloud-rules/test/device-direct-state-rules.test.mjs`<br>JVM: `app/src/test/java/com/example/smarthomeai/cloud/CloudTelemetryEventsAlertTest.kt` | `data/Esp32Client.kt`, `data/Storage.kt`, `data/Notifier.kt`, `cloud/CloudGatewaySync.kt`, `cloud/RtdbCloudRepository.kt`, `cloud/CloudCommandCoordinator.kt`, `app/build.gradle.kts`, `face/**`, `CameraScreens.kt`, `cloud-rules/test/rules.test.mjs`, `cloud-rules/test/smoke-mq2-rules.test.mjs` |

---

## 3. Phân định ranh giới & Ràng buộc tuần tự

1. **Prompt 01 ↔ Prompt 02:** Không chồng lấn file 100% (`esp32/` vs `app/`). Tuy nhiên **phải hoàn tất và test xong Prompt 01 (Checkpoint 1 trên Firebase Console)** trước khi sang Prompt 02 để đảm bảo hợp đồng JSON thực tế giữa ESP32 và RTDB Rules đã chạy thông 100%.
2. **Prompt 02 ↔ Prompt 03:** Có các file giao nhau theo hướng mở rộng (`CloudDeviceModels.kt`, `RtdbDeviceRepository.kt`, `CloudFallbackObserver.kt`, `SmartHomeViewModel.kt`, `HomeScreen.kt`, `firebase_cloud.h`). **Bắt buộc chờ Nhánh B của Prompt 02 xác nhận `PASS` rồi mới chạy Nhánh A của Prompt 03.**
3. **Đảm bảo không hỏng LAN khi dừng giữa chừng:**
   - Sau Prompt 01: App chưa đổi gì → LAN chạy 100%, Firebase Console đã điều khiển được ESP32.
   - Sau Prompt 02: Cả LAN và điều khiển 4G trên `HomeScreen` đều chạy đầy đủ; có thể dừng và mang đi demo ngay nếu sát hạn!
   - Sau Prompt 03: Hoàn thiện trọn vẹn `EnvironmentScreen`, `AlertsScreen`, giàn phơi/mưa/vật cản trên Cloud và cảnh báo 4G Mức A.

---

## 4. Quy tắc vận hành 2 Nhánh trong từng Prompt

1. **Nhánh A — Model Triển Khai (15 bước):**
   - Kiểm tra `HEAD` và trạng thái cây thư mục (chỉ trong phạm vi Mục 6).
   - Đọc source thực tế, triển khai code + viết unit test mới (**không chạy**).
   - Chỉ chạy **Static Verification** (Mục 15). **TUYỆT ĐỐI KHÔNG** chạy Gradle test/build, Arduino compile/flash, Android emulator hay Firebase Emulator.
   - Xuất **Handoff Report** (Mục 16), tạo **01 Git commit tiếng Việt** (Mục 18, `git add` tường minh từng file thuộc Mục 6, **KHÔNG `git push`**), rồi **DỪNG** báo người dùng chuyển sang Nhánh B.
2. **Nhánh B — Model Kiểm Thử Độc Lập (10 bước):**
   - Đọc Handoff Report + `git show --stat HEAD` + `git diff HEAD~1..HEAD` của Nhánh A.
   - Bổ sung test độc lập nếu thiếu độ phủ, trực tiếp chạy toàn bộ lệnh kiểm thử/build/emulator tại Mục 14.
   - **KHÔNG** tự sửa code sản xuất, **KHÔNG** tự vá lỗi. Phân loại mọi lỗi theo `CRITICAL / HIGH / MEDIUM / LOW` kèm bằng chứng.
   - Nếu `PASS`, xác nhận đủ điều kiện chuyển sang prompt tiếp theo; nếu có lỗi, dừng và yêu cầu prompt vá lỗi riêng.
3. **Sau khi hoàn tất Prompt 03:** Thực hiện kiểm toán tổng thể tại [`AUDIT-PLAN-POST-INTEGRATION.md`](AUDIT-PLAN-POST-INTEGRATION.md).
