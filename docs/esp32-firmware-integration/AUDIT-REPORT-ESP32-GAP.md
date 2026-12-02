# BÁO CÁO AUDIT — KHOẢNG TRỐNG FIRMWARE ESP32 SO VỚI APP & FIREBASE

- **Phạm vi:** READ-ONLY. Không sửa `SmartHomeESP32.ino` hay bất kỳ source nào. Chỉ tạo tài liệu trong `docs/esp32-firmware-integration/`.
- **HEAD khi audit:** `c6b3c30` (master). `git status` sạch.
- **Nguồn đối chiếu:** `SmartHomeESP32.ino` (1255 dòng), `Esp32Client.kt`, `HardwareStatus.kt`, `Security.kt`, `SmokeVentilationCoordinator.kt`, `Insights.kt`, `docs/smarthome-core-integration/*`, `docs/mq2-smoke-ventilation/*`.
- **Prompt triển khai kèm theo:** [`PROMPT-01-ESP32-MQ2-CUA-SO-QUAT.md`](PROMPT-01-ESP32-MQ2-CUA-SO-QUAT.md)

---

## 1. Kết luận ngắn

| Câu hỏi | Kết luận | Bằng chứng |
|---|---|---|
| Firmware cũ có bị app mới phá vỡ không? | **Không.** App parse tương thích ngược; thiếu trường MQ-2 thì hiển thị "chờ phần cứng". | `HardwareStatus.kt:40-73`, `MASTER-PLAN §1.2` |
| Tính năng mới nào **chưa có** code phần cứng? | **Chỉ 1 cụm: MQ-2 + servo cửa sổ + quạt** (3 endpoint + 9 trường `/sensor` + 8 mã event). | `grep` `.ino`: không có `has_mq2`, `/window`, `/fan`, `/smoke/config` |
| Firebase có cần code trên ESP32 không? | **Không.** Toàn bộ đồng bộ Cloud do **điện thoại (owner)** làm qua `CloudGatewaySync`. ESP32 chỉ cần giữ API LAN đúng hợp đồng. | `MASTER-INTEGRATION-PLAN.md` (D2, D4), kiến trúc `LAN-first` + `RTDB-only` |
| Các tính năng cũ app còn gọi mà firmware không có? | Có 3 endpoint (`/alarm/settings`, `/config`, chế độ `SLEEP`) nhưng **UI tự ẩn** vì firmware không báo `auto_alarm_*` / dùng profile `demo-two-modes`. **Không cần làm.** | `SmartHomeViewModel.kt:324,504`, `Security.kt:28-30` |

> [!IMPORTANT]
> Quyết định thiết kế: **không thêm Firebase SDK/HTTPS vào ESP32.** Rules RTDB yêu cầu `auth` của Owner; thêm client Firebase lên ESP32 cần lưu secret, tăng rủi ro bảo mật và phá bất biến `LOCKED`. Thông luồng Cloud đạt được tự động khi ESP32 trả đúng `/sensor` + `/events`.

## 2. Bản đồ thông luồng đầu-cuối

```mermaid
flowchart LR
  MQ2["MQ-2 GPIO34 (ADC1)"] --> FW["ESP32 firmware"]
  WIN["Servo cửa sổ GPIO21"] <--> FW
  FAN["Relay quạt GPIO22"] <--> FW
  FW -- "GET /sensor, /events (LAN)" --> APP["Android app"]
  APP -- "POST /window /fan /smoke/config" --> FW
  APP -- "CloudGatewaySync (owner auth)" --> RTDB[("Firebase RTDB")]
  RTDB -- "CloudFallbackObserver khi mất LAN" --> APP
```

Chuỗi sự kiện khi khói ≥ ngưỡng (kỳ vọng sau khi nạp firmware mới):
1. ESP32 đọc ppm ≥ 300 (ổn định 3 mẫu) → `smoke_alert=1`, mở servo cửa sổ, bật quạt, ghi event `smoke_detected` rồi `smoke_auto_vent` (seq liên tiếp, `incident=0`).
2. App poll `/sensor` → hiện cảnh báo + `Notifier`; thấy `windowOpen==true && fanOn==true` → **không** gửi lệnh thừa (Lớp 1).
3. Nếu firmware chưa kịp mở → app gửi `POST /window?state=1`, `/fan?state=1` (Lớp 2, cooldown 5 s).
4. `CloudGatewaySync` đẩy `smokePpm/smokeAlert/window/fan` lên `state/gateway`, event `critical` lên `events`, `smokePpm` lên `telemetry`.
5. Khi khói < ngưỡng−50: `smoke_alert=0`, ghi `smoke_cleared`. **Firmware không tự đóng cửa sổ/tắt quạt** (người dùng đóng thủ công) — khớp `SmokeVentilationCoordinator` ("hết khói giữ an toàn").

## 3. Hợp đồng bắt buộc firmware phải đáp ứng (trích từ code app, đã xác minh)

### 3.1 `GET /sensor` — thêm 9 khóa (tùy chọn, giữ nguyên mọi khóa cũ)
`has_mq2`, `smoke_ppm` (int 0..10000 hoặc `null` khi preheat/lỗi), `smoke_alert` (0|1), `has_window`, `window_open` (0|1), `has_fan`, `fan_on` (0|1), `smoke_auto_enabled` (0|1), `smoke_threshold_ppm` (50..5000, mặc định 300).
Giữ `"hardware_profile":"dht11-leds"` — nếu đổi, `usesDoorRules` hỏng và logic cửa cũ lỗi (`HardwareStatus.kt:26`).

### 3.2 Endpoint (đều `POST`, qua `authorized()`; app dùng `POST` — `Esp32Client.kt:50-56`)
| Endpoint | Hợp lệ | Lỗi |
|---|---|---|
| `/window?state=0\|1` | `200 "OK"` | `400` state sai; `412` nếu `state=0` khi `smoke_alert && auto`; `409` nếu `mode==AWAY` và không có khói |
| `/fan?state=0\|1` | `200 "OK"` | như trên |
| `/smoke/config?auto=0\|1&threshold=50..5000` | `200 "OK"` | `400` ngoài biên/thiếu tham số |

Body phản hồi phải đúng `OK` (app so sánh `trim()=="OK"`).

### 3.3 Event `kind` (≤ 23 ký tự, buffer firmware `kind[24]`)
`smoke_detected`, `smoke_auto_vent`, `smoke_cleared`, `window_opened`, `window_closed`, `fan_on`, `fan_off`, `smoke_rule_changed`.

## 4. Rủi ro / bẫy đã phát hiện trong firmware hiện tại (cần xử lý khi viết)

| ID | Mức | Vấn đề | Bằng chứng | Cách xử lý trong prompt |
|---|---|---|---|---|
| FW-01 | HIGH | `recordEvent()` gán `event.incident = home.incident` → sự kiện khói bị gộp nhầm vào sự cố chuyển động khi đang AWAY (RISK-MQ2-02). | `.ino:621` | Viết hàm riêng `recordVentEvent()` ghi `incident=0`, **không sửa** `recordEvent`. |
| FW-02 | HIGH | Mỗi `recordEvent` ghi cả `journal` (~3,6 KB) vào NVS → ghi liên tục sẽ mòn flash và chặn loop. | `.ino:627` | Chỉ ghi event ở **cạnh chuyển trạng thái**; không ghi theo chu kỳ đọc. |
| FW-03 | MED | MQ-2 cần làm nóng 20–60 s; đọc sớm sẽ báo giả. | RISK-MQ2-01 | `smoke_ppm=null`, `smoke_alert=0` trong 60 s đầu. |
| FW-04 | MED | ADC2 bị tắt khi bật Wi-Fi. | `MASTER-PLAN §2.4` | Dùng GPIO34 (ADC1), cầu phân áp 10k/20k nếu AO tới 5 V. |
| FW-05 | MED | Loop dùng `delay(5)` + `pulseIn` (tới 25 ms) → ADC phải non-blocking, đọc mỗi 200 ms. | `.ino:364,1254` | Lấy mẫu theo `millis()`, trung bình 16 mẫu. |
| FW-06 | MED | Servo thứ 3 + quạt dùng chung nguồn 5 V → sụt áp reset ESP32. | phần cứng | Nguồn 5 V ngoài ≥2 A, tụ 470–1000 µF, GND chung. |
| FW-07 | LOW | Công thức ppm của MQ-2 chỉ là ước lượng, phụ thuộc R0/RL từng module. | datasheet | Hằng số `MQ2_R0`, `MQ2_RL`, `MQ2_CURVE_A/B` hiệu chỉnh được; ghi rõ trong handoff. |

## 5. Phạm vi sửa file cũ (nguyên tắc "không đụng code ổn định")
Chỉ **chèn thêm** tại 5 điểm; không đổi dòng nào của logic cũ:
1. Khối hằng số + class `SmokeVentController` (đặt sau `END CONTROL LOGIC`, trước `WIFI, CAM BIEN`).
2. `handleSensor()`: nối thêm chuỗi JSON vào cuối `json` (trước `}`).
3. `setup()`: pinMode/servo attach/tải NVS + đăng ký 3 route (trước `server.begin()`).
4. `loop()`: gọi `smokeVentTick()` ngay trước `outputs()` cuối loop.
5. Hàm `ventOutputs()` mới (thay vì sửa `outputs()`).

## 6. Hạng mục chưa thể xác minh tại chỗ
- Hiệu chuẩn MQ-2 và độ trễ servo/relay trên mạch thật (`UNV-MQ2-01`).
- Deploy `database.rules.json` lên Firebase production `appaintm` (`UDR-MQ2-02`, gate `B1-D` còn khóa) — **cần bạn quyết định**; không thực hiện trong prompt này.
- Không có Arduino CLI được dùng trong audit này; biên dịch sẽ do Nhánh A/B xác minh nếu môi trường có.
