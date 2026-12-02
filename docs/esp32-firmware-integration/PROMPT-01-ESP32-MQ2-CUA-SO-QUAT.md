# PROMPT 01 — FIRMWARE ESP32: MQ-2 + SERVO CỬA SỔ + QUẠT (KHỚP APP & FIREBASE)

> Chuẩn 2 nhánh. Chạy **NHÁNH A** (model triển khai) → dừng → chạy **NHÁNH B** (model kiểm thử độc lập, hội thoại/model khác).
> Báo cáo nền: [`AUDIT-REPORT-ESP32-GAP.md`](AUDIT-REPORT-ESP32-GAP.md)

---

# NHÁNH A — MODEL TRIỂN KHAI

## 1. Vai trò & nhiệm vụ
Bạn là kỹ sư firmware ESP32 (Arduino). Thêm **chỉ** phần MQ-2 / cửa sổ / quạt vào `esp32/SmartHomeESP32/SmartHomeESP32.ino` sao cho app Android hiện có và Firebase hoạt động end-to-end **mà không sửa app**. Tuyệt đối không thay đổi hành vi code cũ đã chạy ổn định.

## 2. Checkpoint đầu vào
- `git status` sạch; ghi lại HEAD (kỳ vọng `c6b3c30` hoặc con của nó).
- SHA-256 của `.ino` trước khi sửa (ghi vào handoff để Nhánh B so diff).
- Đọc: `esp32/.../SmartHomeESP32.ino`, `app/.../data/Esp32Client.kt`, `HardwareStatus.kt`, `SmokeVentilationCoordinator.kt`, `docs/esp32-firmware-integration/AUDIT-REPORT-ESP32-GAP.md`.

## 3. Trạng thái hiện tại đã xác minh
- Firmware 3.5: `/sensor`, `/events`, `/relay`, `/mode`, `/clothesline`, `/clothesline/auto`, `/rules`, `/clock`, `/wifi`. Profile `demo-two-modes` (HOME/AWAY), `hardware_profile:"dht11-leds"`.
- Chân đã dùng: 4, 14, 16, 17, 18, 19, 25, 26, 27, 32, 33.
- **Chưa có:** MQ-2, `/window`, `/fan`, `/smoke/config`, event khói/cửa sổ/quạt.
- Firebase: do điện thoại đồng bộ; **ESP32 không cần code Firebase**.

## 4. Mục tiêu cụ thể
1. Đọc MQ-2 → `smoke_ppm`, ngưỡng mặc định 300, tự mở cửa sổ + bật quạt.
2. 3 endpoint mới đúng hợp đồng. 3. 9 trường `/sensor` mới. 4. 8 event mới.
5. Cấu hình `auto`/`threshold` lưu NVS, giữ sau reset.

## 5. Phạm vi chức năng
| Chân | Chức năng | Ghi chú |
|---|---|---|
| GPIO34 | MQ-2 AO | ADC1, input-only; cầu phân áp 10k (trên) / 20k (dưới) nếu AO 5 V |
| GPIO21 | Servo cửa sổ | `CLOSED=0°`, `OPEN=90°` (hằng số chỉnh được), nguồn 5 V ngoài, GND chung |
| GPIO22 | Relay/MOSFET quạt | hằng `FAN_ACTIVE_HIGH`; trạng thái mặc định **TẮT** ngay đầu `setup()` |

Hằng số mới (đặt trong 1 khối): `MQ2_PIN=34, WINDOW_SERVO_PIN=21, FAN_PIN=22, MQ2_PREHEAT_MS=60000, MQ2_SAMPLE_MS=200, MQ2_VCC=5.0f, MQ2_RL_KOHM=5.0f, MQ2_R0_KOHM=10.0f` *(R0 phải hiệu chuẩn ngoài trời sạch)*, `MQ2_CURVE_A=3616.1f, MQ2_CURVE_B=-2.675f` *(ước lượng — ghi rõ trong comment)*, `SMOKE_DEFAULT_PPM=300, SMOKE_HYST_PPM=50, SMOKE_CONFIRM_SAMPLES=3, SMOKE_CLEAR_MS=5000`.

## 6. File được phép sửa
- `esp32/SmartHomeESP32/SmartHomeESP32.ino` (**chỉ chèn thêm**, theo mục 9).
- `esp32/SmartHomeESP32/` có thể thêm tài liệu pin map `README-MQ2.md` (tùy chọn).
- Test mới nếu có (xem mục 15).

## 7. File bị cấm sửa
Toàn bộ `app/**`, `cloud-rules/**`, `docs/**` (trừ handoff), `wifi_config.example.h`, mọi file Gradle. **Cấm** đổi nội dung các hàm/ lớp cũ: `HomeController`, `ClotheslineController`, `outputs()`, `recordEvent()`, `readExtraSensors()`, `autoCloseDoor()`, các route cũ.

## 8. Dependency
Không thêm thư viện. Dùng `ESP32Servo` (đã có), `Preferences` (đã có), `analogReadMilliVolts()` (core ESP32 ≥ 2.0.x). **Cấm** Firebase/HTTPClient/WiFiClientSecure trên ESP32.

## 9. Kiến trúc triển khai (5 điểm chèn)
1. **Khối `// ===== BEGIN MQ2 VENTILATION =====`** (sau `END CONTROL LOGIC`): hằng số + class thuần logic `SmokeVentController` (không đụng phần cứng, dễ test) gồm: `bool update(int ppm, bool preheatDone, uint32_t now)`; trạng thái `alert`, `thresholdPpm`, `autoEnabled`; hysteresis & xác nhận 3 mẫu; cờ cạnh `justDetected`, `justCleared`.
2. Biến toàn cục: `Servo windowServo; bool windowOpen=false, fanOn=false; int smokePpm=-1; SmokeVentController smoke; Preferences` dùng chung `settings` (namespace `smarthome`), khóa NVS: `smkAuto`, `smkThr`.
3. `void recordVentEvent(const char* kind)`: bản sao của `recordEvent` nhưng `event.incident = 0`. Gọi `settings.putBytes` như cũ. **Không** sửa `recordEvent`.
4. `void ventOutputs()`: ghi `windowServo.write()` / `digitalWrite(FAN_PIN)` chỉ khi đổi giá trị (như `outputs()` cũ); gọi ngay sau `outputs()` ở cuối `loop()` và sau mỗi handler.
5. `void smokeVentTick()` gọi trước `outputs()` trong `loop()`; `handleSensor()` nối chuỗi JSON; `setup()` đăng ký route trước `server.begin()`.

## 10. Luồng dữ liệu
```
loop → smokeVentTick: mỗi 200 ms đọc ADC (TB 16 mẫu) → mV → Vout=mV*1.5/1000 (do cầu 10k/20k)
     → Rs = RL*(Vcc-Vout)/Vout → ratio=Rs/R0 → ppm=A*ratio^B, kẹp 0..10000
     → preheat <60 s ⇒ smokePpm=-1 (JSON null), alert=0
     → smoke.update(...) ⇒ justDetected: [auto ? mở cửa sổ+bật quạt] + events
/sensor ← smokePpm, smoke.alert, windowOpen, fanOn, auto, threshold, has_*
App → POST /window|/fan|/smoke/config → handler → ventOutputs()
```

## 11. Logic nghiệp vụ
- **Phát hiện:** `ppm >= threshold` liên tiếp `SMOKE_CONFIRM_SAMPLES` mẫu ⇒ `alert=1`. Xóa khi `ppm < threshold−50` liên tục ≥ 5 s ⇒ `alert=0`.
- **Cạnh phát hiện (`justDetected`):** ghi `smoke_detected`; nếu `autoEnabled`: đặt `windowOpen=true`, `fanOn=true` rồi ghi `smoke_auto_vent` **ngay sau** (seq liên tiếp, cùng boot) — app gộp thành 1 cảnh báo. Đồng thời ghi `window_opened` / `fan_on` chỉ nếu trạng thái thực sự đổi.
- **Cạnh hết khói (`justCleared`):** ghi `smoke_cleared`. **Không tự đóng cửa sổ/tắt quạt.**
- **`POST /window`, `/fan`:** `authorized()` → validate `state∈{0,1}` (400) → nếu `state=0 && alert && autoEnabled` ⇒ **412** → nếu `home.mode==AWAY && !alert` ⇒ **409** → áp dụng, `ventOutputs()`, ghi `window_opened|window_closed` / `fan_on|fan_off` chỉ khi đổi → `200 "OK"`.
- **`POST /smoke/config`:** cần cả `auto∈{0,1}` và `threshold` nguyên `50..5000` (ngược lại 400, không đổi gì) → lưu NVS → ghi `smoke_rule_changed` → `200 "OK"`. Nếu vừa bật auto trong lúc `alert` đang kích hoạt ⇒ mở cửa sổ/quạt ngay.
- **Khởi động:** cửa sổ đóng (`write(0)`), quạt tắt; nạp `smkAuto` (mặc định 1) và `smkThr` (mặc định 300, kẹp 50..5000).
- **JSON `/sensor` (nối vào cuối, giữ `hardware_profile` cũ):** `"has_mq2":1,"smoke_ppm":<int|null>,"smoke_alert":0|1,"has_window":1,"window_open":0|1,"has_fan":1,"fan_on":0|1,"smoke_auto_enabled":0|1,"smoke_threshold_ppm":<int>`.

## 12. Xử lý lỗi & concurrency
- Không `delay()` mới, không `pulseIn` mới; mọi tác vụ dựa `millis()` (so sánh dạng `now - t >= x`).
- ADC lỗi/ngoài dải (mV=0 hoặc ≥ 3300): bỏ mẫu, giữ giá trị cũ ≤ 2 s rồi `smokePpm=null` (không báo giả).
- `WebServer` đơn luồng ⇒ không cần mutex; vẫn chỉ đổi trạng thái trong handler/loop.
- Giới hạn ghi NVS: chỉ ở cạnh sự kiện (FW-02); sự kiện cùng loại không ghi lặp trong 1 giây.
- `kind` ≤ 23 ký tự (kiểm tra `strlen` bằng `static_assert`/comment).

## 13. Bất biến cần bảo toàn
1. Hành vi 100% route/logic cũ (đối chiếu diff: chỉ có dòng `+`, xóa tối đa 0 dòng cũ; ngoại lệ duy nhất: dòng `json` trong `handleSensor` được nối thêm).
2. `hardware_profile` vẫn `"dht11-leds"`; `security_profile` vẫn `demo-two-modes`.
3. `incident=0` cho mọi event khói/cửa sổ/quạt.
4. Không thêm `Serial` spam trong loop.
5. Không đọc/ghi secret; không thêm Firebase.
6. App không đổi: `DeviceType` vẫn `[LIGHT,DOOR,ALARM]`.

## 14. Tiêu chí hoàn thành
- `/sensor` luôn là JSON hợp lệ (có/không `null`), parse được bởi `HardwareStatus.parse` (`hasMq2=hasWindow=hasFan=true`).
- `POST` 3 endpoint trả đúng mã 200/400/409/412 như bảng ở AUDIT §3.2.
- Chuỗi event khi vượt ngưỡng: `smoke_detected` → `smoke_auto_vent` liên tiếp.
- Reset ESP32 giữ `auto`/`threshold`; cửa sổ đóng, quạt tắt sau boot.
- Diff chỉ chèn thêm theo 5 điểm.

## 15. Static verification (NHÁNH A — KHÔNG chạy test/emulator/build/benchmark)
- `git diff --stat` và `git diff -- esp32` — xác nhận 0 dòng xóa (trừ dòng `json` đã nêu).
- `Select-String` kiểm tra các từ khóa: `has_mq2`, `"/window"`, `"/fan"`, `"/smoke/config"`, `recordVentEvent`, 8 `kind`, độ dài `kind` ≤ 23.
- Kiểm tra không có `delay(`, `HTTPClient`, `Firebase`, `analogRead(` trên chân ADC2 trong phần mới.
- Kiểm tra pin không trùng danh sách chân đã dùng.

## 16. Handoff report (bắt buộc)
```
TASK RESULT / HYPOTHESIS / ROOT CAUSE: n/a (tính năng mới)
HEAD trước/sau, SHA-256 .ino trước/sau
CHANGES: danh sách 5 điểm chèn + số dòng
STATIC CHECKS: kết quả mục 15
HẰNG SỐ CẦN HIỆU CHỈNH THỰC TẾ: R0, RL, A/B, góc servo, FAN_ACTIVE_HIGH
RISKS: ...
UNVERIFIED: chạy thực tế (chờ Nhánh B + người dùng)
```

## 17. Rollback
`git revert <commit nhánh A>` hoặc `git checkout <HEAD cũ> -- esp32/SmartHomeESP32/SmartHomeESP32.ino`. Không có dữ liệu cần backup; NVS khóa mới `smkAuto/smkThr` vô hại với firmware cũ.

## 18. Git commit
Một commit tiếng Việt, **không push**:
`Bổ sung firmware ESP32 cho cảm biến khói MQ-2, cửa sổ và quạt thông gió`

## 19. Điều kiện dừng
Dừng ngay sau commit + handoff, báo người dùng chuyển sang Nhánh B. Dừng và hỏi nếu: phải sửa code cũ ngoài 5 điểm chèn, cần đổi hợp đồng app/Rules, hoặc `kind` > 23 ký tự.

---

# NHÁNH B — MODEL KIỂM THỬ ĐỘC LẬP (10 bước)

1. Đọc handoff Nhánh A + `git diff` `.ino`; xác nhận 0 dòng cũ bị xóa.
2. Đối chiếu từng mục AUDIT §3 với code (trường JSON, mã lỗi, kind).
3. Biên dịch: `arduino-cli compile --fqbn esp32:esp32:esp32 esp32/SmartHomeESP32` (nếu có CLI; nếu không → báo `BLOCKED` mục này, không bịa kết quả).
4. Viết bổ sung test logic thuần cho `SmokeVentController` (host test C++ hoặc bảng kịch bản) nếu thiếu: hysteresis, 3 mẫu xác nhận, preheat, clear 5 s.
5. Chạy `GET /sensor` (curl) trên mạch thật: kiểm JSON hợp lệ, `null` trong 60 s đầu.
6. `POST /window`, `/fan`, `/smoke/config` — đủ 200/400/409/412 (AWAY và khói).
7. Mô phỏng khói (bật lửa gas không cháy gần đầu dò ở nơi thoáng): xác nhận mở cửa sổ + bật quạt, 2 event liên tiếp qua `/events`.
8. Với app thật: cảnh báo 300 ppm, thẻ SmokeVentilation, nút đóng bị khóa khi còn khói; sau khi hết khói đóng thủ công được.
9. Chuyển điện thoại sang 4G: thẻ Cloud chỉ đọc hiện ppm/cửa sổ/quạt (yêu cầu đã deploy Rules — `UDR-MQ2-02`, **không tự deploy**).
10. Phân loại lỗi `CRITICAL/HIGH/MEDIUM/LOW` kèm bằng chứng; **không tự sửa code implementation**; nếu có lỗi → dừng và yêu cầu prompt sửa lỗi riêng.

**Ma trận kiểm thử thực tế tối thiểu**

| # | Kịch bản | Kỳ vọng |
|---|---|---|
| T1 | Boot, <60 s | `smoke_ppm:null`, không cảnh báo |
| T2 | ppm < 250 | không đổi cửa sổ/quạt |
| T3 | ppm ≥ 300 (auto=1) | alert=1, cửa sổ mở, quạt bật, 2 event |
| T4 | Đang khói, `POST /window?state=0` | 412 |
| T5 | auto=0 + khói | chỉ cảnh báo, không tự mở; đóng/mở thủ công được |
| T6 | AWAY, không khói, `POST /fan` | 409 |
| T7 | AWAY + khói | vẫn tự mở/bật; PIR/còi cũ không đổi |
| T8 | `/smoke/config?auto=1&threshold=49` | 400 |
| T9 | Reset khi đã đặt threshold=500 | giữ 500 |
| T10 | Hồi quy: `/relay`, `/mode`, `/clothesline`, DHT, PIR | như trước |
