#pragma once

// Long_BoSung PCB, ESP32 DevKitC V4 38-pin header layout.
constexpr int DHT_PIN = 4;
constexpr int PIR_PIN = 27;
constexpr int OBSTACLE_PIN = 14;
constexpr int TRIG_PIN = 26;
constexpr int ECHO_PIN = 25;
constexpr int RAIN_PIN = 34;
constexpr int SERVO_PIN = 18;
constexpr int LIGHT_PIN = 2;
constexpr int ALARM_PIN = 15;
constexpr int BUZZER_PIN = 12;  // Active 5 V buzzer via Q1 on Long_BoSung.
constexpr int CLOTHES_SERVO_PIN = 21;
constexpr bool OBSTACLE_ACTIVE_LOW = true;
constexpr int MQ2_PIN = 35;
constexpr int WINDOW_SERVO_PIN = 19;
constexpr int FAN_PIN = 23;
constexpr bool FAN_ACTIVE_HIGH = false;
constexpr int I2C_SDA_PIN = 32;
constexpr int I2C_SCL_PIN = 33;
constexpr int RFID_SCK_PIN = 22;
constexpr int RFID_MISO_PIN = 16;
constexpr int RFID_MOSI_PIN = 13;
constexpr int RFID_CS_PIN = 5;
constexpr int RFID_RST_PIN = 17;
