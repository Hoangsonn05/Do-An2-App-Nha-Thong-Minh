# SmartHomeAI Long_BoSung — Đấu nối và chuẩn hóa firmware

Mở KiCad/Long.kicad_pro bằng KiCad 10. Sơ đồ và PCB là bản sao của thiết kế Long_BoSung 100 × 150 mm. PDF sơ đồ ghi đúng net của thiết kế. Hai PDF trong Mau-in-PCB dùng để ép toner ở 100%. Mặt F.Cu đã in gương sẵn.

Đối chiếu theo netlist KiCad và thứ tự hàng chân ESP32 DevKitC V4 loại 38 chân. Số sau dấu chấm là số pad của đầu cắm trên PCB. Với RC522, dùng bo có GPIO16 và GPIO17 khả dụng, ví dụ ESP32-WROOM. Bản ESP32-WROVER dành riêng hai chân này cho phần cứng nội bộ. [Sơ đồ chân DevKitC V4](https://docs.espressif.com/projects/esp-dev-kits/en/latest/esp32/esp32-devkitc/user_guide.html)

## Chân cấp nguồn và đầu cắm

- J1 là đầu vào nguồn DC của bo. J1.1 là dương đi qua cầu chì, J1.2 là GND. J2.1 là đường 12 V sau cầu chì, J2.2 là GND, J2.3 là 5 V và J2.4 là GND. Dùng nguồn DC đúng điện áp ở mỗi đường. J2 không tự hạ áp từ 12 V xuống 5 V.
- J5 DHT22: 1 = 3V3, 2 = DATA, 3 = GND.
- J6 mưa: 1 = 3V3, 2 = AO, 3 = GND. Firmware dùng ADC, không dùng DO.
- J7 PIR: 1 = 3V3, 2 = OUT, 3 = GND. Nếu module HC-SR505 cần 5 V, cấp 5 V riêng vào VCC của module, giữ OUT ở J7.2 và GND ở J7.3. Để J7.1 không nối vào VCC module. Pad J7.1 vẫn thuộc đường 3V3 cho jumper của D2.
- J8 SRF05: 1 = 5 V, 2 = TRIG, 3 = ECHO, 4 = GND. PCB có R1/R2 chia áp ECHO về GPIO25.
- J9/J10/J11 servo cửa chính/cửa sổ/giàn phơi: 1 = SERVO_5V, 2 = PWM, 3 = GND. SERVO_5V là net riêng. Cấp 5 V riêng cho servo và nối GND chung. Thử không tải trước, vì servo có thể về vị trí mặc định lúc bật nguồn và nhả lực giữ sau khi hết PWM.
- J13 điều khiển module relay: 1 = DC+ 5 V, 2 = DC− GND, 3 = IN. Firmware mặc định kích LOW. J14.1/.2/.3 tương ứng COM/NO/NC và có net riêng. Nếu dùng quạt 12 V, đấu nguồn DC 12 V vào COM, NO tới dương quạt hoặc J12.1, âm quạt về GND/J12.2. Khi chỉ kiểm tra relay, để COM/NO/NC trống.
- J15 RC522: 1 = 3V3, 2 = GND, 3 = RST, 4 = MISO, 5 = MOSI, 6 = SCK, 7 = SDA/SS, 8 = để hở. IRQ của module để hở.
- J16 BH1750: 1 = 3V3, 2 = GND, 3 = SDA, 4 = SCL.
- J17 MQ-2: 1 = 5 V, 2 = GND, 3 = tín hiệu sau chia áp, 4 = để hở. Theo công thức trong firmware, nối AO qua 12 kΩ vào J17.3 và 20 kΩ từ J17.3 xuống GND. Đo mức tại J17.3 trước khi nối vào ESP32.
- J18 reed: vẫn có trong KiCad. Firmware hiện không đọc GPIO36, có thể để trống.
- J19 LCD: 1 = 3V3/LV, 2 = GND, 3 = SDA phía LV, 4 = SCL phía LV, 5 = 5 V/HV. LCD 5 V dùng bộ chuyển mức I²C hai chiều. VCC LCD nối 5 V và GND nối chung. SDA/SCL LCD nối phía HV.
- J20 buzzer chủ động 5 V tối đa 15 mA: 1 = cực dương, 2 = cực âm đóng cắt qua Q1. Có thể để trống. Giữ R6 kéo xuống cho mạch GPIO12 nếu lắp còi.
- J23 FC-51: 1 = 3V3, 2 = GND, 3 = OUT. Dùng module tương thích mức 3,3 V. OUT kích LOW.
- D1 và D2: pad 1 là cathode, pad 2 là anode. R3 và R4 mỗi vị trí 680 Ω. D1 bật HIGH trên IO2, D2 bật LOW trên IO15.

## Đối chiếu GPIO với pad, đã kiểm tra trên netlist

- IO4 (DHT_PIN): J4.13 ↔ J5.2.
- IO27 (PIR_PIN): J3.11 ↔ J7.2.
- IO14 (OBSTACLE_PIN): J3.12 ↔ J23.3.
- IO26 (TRIG_PIN): J3.10 ↔ J8.2.
- IO25 (ECHO_PIN): J3.9 ↔ R1.1.
- IO34 (RAIN_PIN): J3.5 ↔ J6.2.
- IO18 (SERVO_PIN): J4.9 ↔ J9.2.
- IO19 (WINDOW_SERVO_PIN): J4.8 ↔ J10.2.
- IO21 (CLOTHES_SERVO_PIN): J4.6 ↔ J11.2.
- IO23 (FAN_PIN): J4.2 ↔ J13.3.
- IO2 (LIGHT_PIN): J4.15 ↔ R3.1.
- IO15 (ALARM_PIN): J4.16 ↔ D2.1.
- IO12 (BUZZER_PIN): J3.13 ↔ R5.1.
- IO35 (MQ2_PIN): J3.6 ↔ J17.3.
- IO32 (I2C_SDA_PIN): J3.7 ↔ J16.3, J19.3.
- IO33 (I2C_SCL_PIN): J3.8 ↔ J16.4, J19.4.
- IO22 (RFID_SCK_PIN): J4.3 ↔ J15.6.
- IO16 (RFID_MISO_PIN): J4.12 ↔ J15.4.
- IO13 (RFID_MOSI_PIN): J3.15 ↔ J15.5.
- IO5 (RFID_CS_PIN): J4.10 ↔ J15.7.
- IO17 (RFID_RST_PIN): J4.11 ↔ J15.3.

Ở SRF05, J8.3 tới R1.2. R1.1 là đầu đã chia áp về IO25.

## 18 dây câu nếu chỉ gia công F.Cu

- R6.2 ↔ J8.4 (GND)
- J23.2 ↔ J7.3 (GND)
- R4.1 ↔ J7.1 (3V3)
- J23.3 ↔ J3.12 (GPIO14)
- R5.1 ↔ J3.13 (GPIO12)
- R3.1 ↔ J4.15 (GPIO2)
- D2.1 ↔ J4.16 (GPIO15)
- J19.1 ↔ J16.1 (3V3)
- J19.2 ↔ J16.2 (GND)
- J19.3 ↔ J16.3 (SDA)
- J19.4 ↔ J16.4 (SCL)
- J15.7 ↔ J22.10 (Net 5)
- J15.3 ↔ J22.11 (Net 17)
- J18.1 ↔ J21.3 (SP)
- J15.2 ↔ C3.2 (GND)
- J7.3 ↔ J16.2 (GND)
- J10.3 ↔ J11.3 (GND)
- J4.7 ↔ J4.1 (GND)

Nếu xưởng gia công cả hai lớp đồng và mạ xuyên lỗ, các đường B.Cu thay cho các jumper. Nếu phôi tự làm hai mặt không có lỗ mạ, phải kiểm tra nối xuyên lớp. Ngắt nguồn trước khi hàn hoặc đo thông mạch.

## Firmware

- Mở `esp32/SmartHomeESP32/SmartHomeESP32.ino` và giữ các file `.h` cùng thư mục. Chọn ESP32 Dev Module. Thư viện gồm DHT sensor library by Adafruit, Adafruit Unified Sensor, ESP32Servo, MFRC522 và ArduinoJson.
- BoardPins.h là nguồn khai báo chân cho sketch và driver cảm biến. Mã nguồn ZIP đầu vào dùng sơ đồ GPIO cũ, gồm FC-51 IO27 và quạt IO22. Bản này dùng IO14 và IO23 theo PCB.
- Wi-Fi đổi qua SmartHome-Setup và http://192.168.4.1 khi bo không vào được Wi-Fi cũ. Sau đó lấy IP ở Serial Monitor 115200 và nhập vào app. Nếu dùng cấu hình riêng, sao chép file .example.h thành tên .h tương ứng và nhập cấu hình của bạn tại chỗ.
- Tác vụ Firebase trực tiếp từ ZIP được giữ lại. Gói bàn giao dùng cấu hình mẫu; cấu hình Firebase thật và quy tắc cho luồng ESP32 ghi trực tiếp cần kiểm thử riêng. App vẫn dùng API LAN hiện có. Có thể tắt tác vụ trực tiếp bằng ENABLE_FIREBASE_CLOUD = 0 qua tùy chọn biên dịch hoặc khai báo trước phần cấu hình.
- App LAN hiển thị riêng trạng thái đầu đọc và số lượt đọc UID thành công từ khi ESP32 khởi động. Dùng thẻ ISO/IEC 14443A 13,56 MHz, đưa sát đầu đọc rồi nhấc thẻ ra giữa các lượt. Nếu số lượt vẫn là 0, xem Serial Monitor 115200 và kiểm tra nguồn 3,3 V, GND, SPI cùng các đường B.Cu ở J15. Để mở cửa mô hình ở chế độ HOME, điền UID đã đọc ở Serial vào `allowedUid` trong `LongSensors.h` và biên dịch lại. [Thư viện RC522](https://github.com/miguelbalboa/rfid)
- Với MQ-2, gửi `MQ2 STATUS` ở Serial Monitor 115200, chế độ New Line, để xem mV ở GPIO35, ppm ước lượng và trạng thái cảnh báo. Kiểm tra cầu chia áp ngoài J17 và dây GND chung nếu mV dao động mạnh. `MQ2_R0_KOHM` cần hiệu chuẩn theo module. 60 giây là thời gian chờ của firmware. Thông số thử chuẩn của Winsen yêu cầu làm nóng tối thiểu 48 giờ. Chỉ số của mô hình dùng để theo dõi thử nghiệm. Dùng báo khói đạt chuẩn cho an toàn trong nhà. [Tài liệu MQ-2](https://www.winsen-sensor.com/d/files/manual/mq-2.pdf)
- Thử quạt ở chế độ HOME khi app đã hết cảnh báo khói. `fan_on` phản ánh mức điều khiển mà ESP32 đặt. Nếu app chuyển bật/tắt mà quạt vẫn chạy, kiểm tra đầu vào relay tương thích 3,3 V và tải DC đi qua COM/NO. Net `NO` và `FAN_12v` ở J12.1 tách rời trên PCB, nên cần dây nối nếu lấy đầu ra quạt qua J12. Chỉ đổi `FAN_ACTIVE_HIGH` nếu module thực tế xác nhận kích HIGH.
- Hiệu chuẩn mưa qua Serial Monitor 115200, New Line. Gửi RAIN DRY khi khô và RAIN WET khi ướt. Chỉ bật tự thu sau khi thấy SAVED và xác nhận trạng thái khô/ướt đổi đúng.
- Bo thật có thể khác bản KiCad nếu đã đi dây tay hoặc sửa đường đồng. Bộ tài liệu xác nhận kết nối theo thiết kế; đối chiếu lại bằng đồng hồ đo thông mạch trước khi cấp điện.
