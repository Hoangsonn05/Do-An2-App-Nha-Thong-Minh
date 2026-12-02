#include <Arduino.h>
#include <Wire.h>
#include <SPI.h>
#include <DHT.h>
#include <ESP32Servo.h>
#include <MFRC522.h>
#include <driver/gpio.h>

namespace Pins {
constexpr int dht = 4, pir = 27, rain = 34, obstacle = 14, gas = 35, reed = 36;
constexpr int trigger = 26, echo = 25;
constexpr int sda = 32, scl = 33;
constexpr int rfidSck = 22, rfidMiso = 16, rfidMosi = 13, rfidSs = 5, rfidReset = 17;
constexpr int door = 18, window = 19, rack = 21;
constexpr int lamp = 2, alarm = 15, buzzer = 12, relay = 23;
}

// Set HIGH here if your relay module is active-high.
constexpr int RelayOnLevel = LOW;
constexpr uint8_t Bh1750Address = 0x23;  // Use 0x5C if ADDR is tied high.
constexpr unsigned long BuzzerMaximumMs = 1000;
constexpr unsigned long RelayMaximumMs = 5000;
constexpr unsigned long ServoMaximumMs = 1000;

DHT dht(Pins::dht, DHT22);
MFRC522 rfid(Pins::rfidSs, Pins::rfidReset);
Servo doorServo, windowServo, rackServo;
Servo* movingServo = nullptr;
unsigned long servoOffAt = 0, buzzerOffAt = 0, relayOffAt = 0;
bool buzzerOn = false, relayOn = false, rfidReady = false;

bool elapsed(unsigned long now, unsigned long deadline) {
  return static_cast<int32_t>(now - deadline) >= 0;
}

void setRelay(bool on) {
  digitalWrite(Pins::relay, on ? RelayOnLevel : !RelayOnLevel);
  relayOn = on;
  if (on) relayOffAt = millis() + RelayMaximumMs;
}

void setBuzzer(bool on) {
  digitalWrite(Pins::buzzer, on ? HIGH : LOW);
  buzzerOn = on;
  if (on) buzzerOffAt = millis() + BuzzerMaximumMs;
}

void detachServo() {
  if (movingServo) movingServo->detach();
  movingServo = nullptr;
}

void serviceOutputs() {
  const unsigned long now = millis();
  if (buzzerOn && elapsed(now, buzzerOffAt)) setBuzzer(false);
  if (relayOn && elapsed(now, relayOffAt)) setRelay(false);
  if (movingServo && elapsed(now, servoOffAt)) detachServo();
}

void stopOutputs() {
  digitalWrite(Pins::lamp, LOW);
  digitalWrite(Pins::alarm, HIGH);
  setBuzzer(false);
  setRelay(false);
  detachServo();
}

void readDht() {
  const float temperature = dht.readTemperature();
  const float humidity = dht.readHumidity();
  if (isnan(temperature) || isnan(humidity)) {
    Serial.println("DHT22: READ FAILED");
    return;
  }
  Serial.printf("DHT22: %.1f C, %.1f %%RH\n", temperature, humidity);
}

void readDistance() {
  digitalWrite(Pins::trigger, LOW);
  delayMicroseconds(3);
  digitalWrite(Pins::trigger, HIGH);
  delayMicroseconds(10);
  digitalWrite(Pins::trigger, LOW);
  const unsigned long duration = pulseIn(Pins::echo, HIGH, 30000);
  if (duration == 0) Serial.println("SRF05: NO ECHO");
  else Serial.printf("SRF05: %.1f cm\n", duration * 0.01715f);
}

bool i2cPresent(uint8_t address) {
  Wire.beginTransmission(address);
  return Wire.endTransmission() == 0;
}

void scanI2c() {
  unsigned int count = 0;
  for (uint8_t addr = 0x08; addr <= 0x77; ++addr) {
    serviceOutputs();
    if (Serial.available()) return;
    if (i2cPresent(addr)) {
      Serial.printf("I2C: 0x%02X\n", addr);
      ++count;
    }
  }
  if (count == 0) Serial.println("I2C: NO DEVICES");
}

void readLight() {
  Wire.beginTransmission(Bh1750Address);
  Wire.write(0x20);  // One-time high-resolution mode.
  if (Wire.endTransmission() != 0) {
    Serial.println("BH1750: NO RESPONSE. Run SCAN I2C.");
    return;
  }
  const unsigned long started = millis();
  while (millis() - started < 180) {
    serviceOutputs();
    delay(1);
  }
  if (Wire.requestFrom(Bh1750Address, static_cast<uint8_t>(2)) != 2) {
    Serial.println("BH1750: READ FAILED");
    return;
  }
  const int highByte = Wire.read();
  const int lowByte = Wire.read();
  const uint16_t raw = (highByte << 8) | lowByte;
  Serial.printf("BH1750: %.1f lx\n", raw / 1.2f);
}

// Common PCF8574 backpack: P0=RS, P1=RW, P2=E, P3=backlight, P4-P7=D4-D7.
void lcdNibble(uint8_t address, uint8_t upperBits, bool data = false) {
  const uint8_t output = (upperBits & 0xF0) | 0x08 | (data ? 0x01 : 0);
  Wire.beginTransmission(address);
  Wire.write(output);
  Wire.write(output | 0x04);
  Wire.write(output);
  Wire.endTransmission();
  delayMicroseconds(50);
}

void lcdByte(uint8_t address, uint8_t value, bool data = false) {
  lcdNibble(address, value, data);
  lcdNibble(address, value << 4, data);
}

void lcdText(uint8_t address, const char* text) {
  while (*text) lcdByte(address, *text++, true);
}

void testLcd(uint8_t address) {
  if (!i2cPresent(address)) {
    Serial.printf("LCD: NO RESPONSE AT 0x%02X. Run SCAN I2C.\n", address);
    return;
  }
  delay(50);
  lcdNibble(address, 0x30);
  delay(5);
  lcdNibble(address, 0x30);
  delayMicroseconds(150);
  lcdNibble(address, 0x30);
  lcdNibble(address, 0x20);
  lcdByte(address, 0x28);
  lcdByte(address, 0x08);
  lcdByte(address, 0x01);
  delay(2);
  lcdByte(address, 0x06);
  lcdByte(address, 0x0C);
  lcdText(address, "SmartHomeAI");
  lcdByte(address, 0xC0);
  lcdText(address, "Breadboard test");
  Serial.printf("LCD: TEST SENT TO 0x%02X\n", address);
}

void readRfid() {
  if (!rfidReady) {
    SPI.begin(Pins::rfidSck, Pins::rfidMiso, Pins::rfidMosi, Pins::rfidSs);
    rfid.PCD_Init();
    const byte version = rfid.PCD_ReadRegister(MFRC522::VersionReg);
    if (version == 0 || version == 0xFF) {
      Serial.println("RFID: NO RESPONSE. Check power and SPI wiring.");
      return;
    }
    rfidReady = true;
  }
  Serial.println("RFID: tap card within 5 seconds.");
  const unsigned long started = millis();
  while (millis() - started < 5000) {
    serviceOutputs();
    if (Serial.available()) {
      Serial.println("RFID: interrupted by serial input.");
      return;
    }
    if (rfid.PICC_IsNewCardPresent() && rfid.PICC_ReadCardSerial()) {
      Serial.print("RFID UID:");
      for (byte i = 0; i < rfid.uid.size; ++i) Serial.printf(" %02X", rfid.uid.uidByte[i]);
      Serial.println();
      rfid.PICC_HaltA();
      rfid.PCD_StopCrypto1();
      return;
    }
    delay(30);
  }
  Serial.println("RFID: NO CARD");
}

void moveServo(Servo& servo, int pin, int degrees) {
  detachServo();
  servo.setPeriodHertz(50);
  servo.attach(pin, 1000, 2000);
  if (!servo.attached()) {
    Serial.println("SERVO: PWM SETUP FAILED");
    return;
  }
  servo.write(degrees);
  movingServo = &servo;
  servoOffAt = millis() + ServoMaximumMs;
  Serial.printf("SERVO GPIO%d: %d deg for 1 s\n", pin, degrees);
}

bool testSensor(const char* name) {
  if (!strcmp(name, "DHT")) readDht();
  else if (!strcmp(name, "PIR"))
    Serial.printf("PIR OUT: %d (1 = motion)\n", digitalRead(Pins::pir));
  else if (!strcmp(name, "RAIN"))
    Serial.printf("RAIN AO: %d / 4095\n", analogRead(Pins::rain));
  else if (!strcmp(name, "IR"))
    Serial.printf("FC-51 OUT: %d (check whether detection gives 0 on your module)\n",
                  digitalRead(Pins::obstacle));
  else if (!strcmp(name, "SRF")) readDistance();
  else if (!strcmp(name, "LIGHT")) readLight();
  else if (!strcmp(name, "GAS"))
    Serial.printf("MQ-2 AO: %d / 4095 (raw ADC)\n", analogRead(Pins::gas));
  else if (!strcmp(name, "REED"))
    Serial.printf("REED: %s\n", digitalRead(Pins::reed) == LOW ? "CONTACT CLOSED" : "CONTACT OPEN");
  else if (!strcmp(name, "RFID")) readRfid();
  else if (!strcmp(name, "ALL")) {
    for (const char* sensor : {"DHT", "PIR", "RAIN", "IR", "SRF", "LIGHT", "GAS", "REED"})
      testSensor(sensor);
  } else return false;
  return true;
}

void printHelp() {
  Serial.println("HELP | PINS | STOP");
  Serial.println("TEST DHT | PIR | RAIN | IR | SRF | LIGHT | GAS | REED | RFID | ALL");
  Serial.println("SCAN I2C | TEST LCD [0x27 or 0x3F]");
  Serial.println("LED ON/OFF | ALARM ON/OFF | BUZZER TEST/OFF | FAN ON/OFF");
  Serial.println("SERVO DOOR/WINDOW/RACK 45..135");
}

void printPins() {
  Serial.println("DHT 4 | PIR 27 | RAIN 34 | IR 14 | SRF TRIG/ECHO 26/25");
  Serial.println("GAS 35 | REED 36 | I2C SDA/SCL 32/33");
  Serial.println("RFID SCK/MISO/MOSI/SS/RST 22/16/13/5/17");
  Serial.println("SERVOS DOOR/WINDOW/RACK 18/19/21 | RELAY 23");
  Serial.println("LED 2 active HIGH | ALARM 15 active LOW | BUZZER 12 active HIGH");
  Serial.printf("RELAY active %s\n", RelayOnLevel == LOW ? "LOW" : "HIGH");
}

void runCommand(char* line) {
  char* verb = strtok(line, " \t");
  char* target = strtok(nullptr, " \t");
  char* value = strtok(nullptr, " \t");
  if (!verb) return;
  if (strtok(nullptr, " \t")) {
    printHelp();
    return;
  }
  const auto is = [](const char* token, const char* expected) {
    return token && strcmp(token, expected) == 0;
  };
  const bool on = is(target, "ON");
  const bool off = is(target, "OFF");
  if (is(verb, "HELP") && !target) printHelp();
  else if (is(verb, "PINS") && !target) printPins();
  else if (is(verb, "STOP") && !target) {
    stopOutputs();
    Serial.println("STOPPED");
  } else if (is(verb, "SCAN") && is(target, "I2C") && !value) scanI2c();
  else if (is(verb, "TEST") && is(target, "LCD")) {
    char* end = nullptr;
    const long address = value ? strtol(value, &end, 0) : 0x27;
    if ((end && *end) || (address != 0x27 && address != 0x3F)) {
      Serial.println("Use TEST LCD 0x27 or TEST LCD 0x3F");
      return;
    }
    stopOutputs();
    testLcd(static_cast<uint8_t>(address));
  } else if (is(verb, "TEST") && target && !value && testSensor(target)) {
    return;
  } else if (is(verb, "LED") && (on || off) && !value) digitalWrite(Pins::lamp, on ? HIGH : LOW);
  else if (is(verb, "ALARM") && (on || off) && !value) digitalWrite(Pins::alarm, on ? LOW : HIGH);
  else if (is(verb, "BUZZER") && (off || is(target, "TEST")) && !value) setBuzzer(!off);
  else if (is(verb, "FAN") && (on || off) && !value) setRelay(on);
  else if (is(verb, "SERVO") && value) {
    char* end = nullptr;
    const long angle = strtol(value, &end, 10);
    if (*end || angle < 45 || angle > 135) {
      Serial.println("Choose an angle from 45 to 135. Start with 90.");
      return;
    }
    if (is(target, "DOOR")) moveServo(doorServo, Pins::door, angle);
    else if (is(target, "WINDOW")) moveServo(windowServo, Pins::window, angle);
    else if (is(target, "RACK")) moveServo(rackServo, Pins::rack, angle);
    else printHelp();
  } else printHelp();
}

void setup() {
  // Preload the output levels before enabling the output drivers.
  gpio_set_level(static_cast<gpio_num_t>(Pins::lamp), LOW);
  gpio_set_level(static_cast<gpio_num_t>(Pins::alarm), HIGH);
  gpio_set_level(static_cast<gpio_num_t>(Pins::buzzer), LOW);
  gpio_set_level(static_cast<gpio_num_t>(Pins::relay), !RelayOnLevel);
  pinMode(Pins::lamp, OUTPUT);
  pinMode(Pins::alarm, OUTPUT);
  pinMode(Pins::buzzer, OUTPUT);
  pinMode(Pins::relay, OUTPUT);
  stopOutputs();
  pinMode(Pins::trigger, OUTPUT);
  digitalWrite(Pins::trigger, LOW);
  for (int pin : {Pins::echo, Pins::pir, Pins::obstacle, Pins::reed}) pinMode(pin, INPUT);
  analogReadResolution(12);
  Serial.begin(115200);
  dht.begin();
  Wire.begin(Pins::sda, Pins::scl, 100000);
  printHelp();
}

void loop() {
  serviceOutputs();
  static char command[64];
  static size_t used = 0;
  static bool overflow = false;
  while (Serial.available()) {
    const int ch = Serial.read();
    if (ch == '\r') continue;
    if (ch == '\n') {
      if (overflow) Serial.println("Command too long.");
      else {
        command[used] = '\0';
        runCommand(command);
      }
      used = 0;
      overflow = false;
    } else if (used < sizeof(command) - 1) {
      command[used++] = (ch >= 'a' && ch <= 'z') ? ch - 'a' + 'A' : ch;
    } else overflow = true;
    serviceOutputs();
  }
}
