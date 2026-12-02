#pragma once

#include <Arduino.h>
#include <WiFi.h>
#include <WiFiClientSecure.h>
#include <HTTPClient.h>
#include <ArduinoJson.h>
#include <freertos/FreeRTOS.h>
#include <freertos/task.h>
#include <freertos/queue.h>
#include <time.h>
#include <stdio.h>
#include <string.h>
#include <stdlib.h>

// Root CAs cua Google Trust Services (GTS Root R1 RSA + GTS Root R4 ECDSA, han 2036-06-22)
// Dung chung cho identitytoolkit.googleapis.com, securetoken.googleapis.com va *.firebasedatabase.app.
static const char FIREBASE_ROOT_CA[] =
    "-----BEGIN CERTIFICATE-----\n"
    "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\n"
    "bP6MvPJwNQzcmRk13NfIRmPVNnGuV/u3gm3c\n"
    "-----END CERTIFICATE-----\n"
    "-----BEGIN CERTIFICATE-----\n"
    "MIICCTCCAY6gAwIBAgINAgPlwGjvYxqccpBQUjAKBggqhkjOPQQDAzBHMQswCQYD\n"
    "VQQGEwJVUzEiMCAGA1UEChMZR29vZ2xlIFRydXN0IFNlcnZpY2VzIExMQzEUMBIG\n"
    "A1UEAxMLR1RTIFJvb3QgUjQwHhcNMTYwNjIyMDAwMDAwWhcNMzYwNjIyMDAwMDAw\n"
    "WjBHMQswCQYDVQQGEwJVUzEiMCAGA1UEChMZR29vZ2xlIFRydXN0IFNlcnZpY2Vz\n"
    "IExMQzEUMBIGA1UEAxMLR1RTIFJvb3QgUjQwdjAQBgcqhkjOPQIBBgUrgQQAIgNi\n"
    "AATzdHOnaItgrkO4NcWBMHtLSZ37wWHO5t5GvWvVYRg1rkDdc/eJkTBa6zzuhXyi\n"
    "QHY7qca4R9gq55KRanPpsXI5nymfopjTX15YhmUPoYRlBtHci8nHc8iMai/lxKvR\n"
    "HYqjQjBAMA4GA1UdDwEB/wQEAwIBhjAPBgNVHRMBAf8EBTADAQH/MB0GA1UdDgQW\n"
    "BBSATNbrdP9JNqPV2Py1PsVq8JQdjDAKBggqhkjOPQQDAwNpADBmAjEA6ED/g94D\n"
    "9J+uHXqnLrmvT/aDHQ4thQEd0dlq7A/Cr8deVl5c1RxYIigL9zC2L7F8AjEA8GE8\n"
    "p/SgguMh1YQdc4acLa/KNJvxn7kjNuK8YAOdgLOaVsjh4rsUecrNIdSUtUlD\n"
    "-----END CERTIFICATE-----\n";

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
  bool clothesRetracted;
  bool raining;
  bool rainRetractEnabled;
  bool doorBlocked;
  int64_t epochMs; // 0 neu !clockReady()
};

struct CloudEventItem {
  uint64_t seq;
  int64_t epochMs;
  uint32_t boot;
  uint32_t incident;
  char kind[24];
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
  uint8_t retries;
};

portMUX_TYPE cloudStateMux = portMUX_INITIALIZER_UNLOCKED;
CloudStateSnapshot cloudStateSnapshot{};
volatile bool cloudStateDirty = false;
volatile bool cloudForceStatePush = false;

QueueHandle_t cloudCmdQueue = nullptr;
QueueHandle_t cloudAckQueue = nullptr;
QueueHandle_t cloudEventQueue = nullptr;
TaskHandle_t firebaseCloudTaskHandle = nullptr;

namespace firebase_cloud_detail {

constexpr uint32_t HTTP_TIMEOUT_MS = 5000;
constexpr uint32_t CMD_POLL_INTERVAL_MS = 1500;
constexpr uint32_t HEARTBEAT_INTERVAL_MS = 7000;
constexpr uint32_t DIRTY_DEBOUNCE_MS = 1000;
constexpr uint32_t TELEMETRY_INTERVAL_MS = 120000;
constexpr uint32_t HEAP_LOG_INTERVAL_MS = 60000;
constexpr size_t PROCESSED_RING_SIZE = 32;
constexpr size_t MAX_EVENTS_PER_LOOP = 5;
constexpr uint8_t MAX_ACK_RETRIES = 3;
constexpr uint32_t BACKOFF_STEPS_MS[] = {2000, 5000, 15000, 30000};

struct CloudAuthSession {
  String idToken;
  String refreshToken;
  String uid;
  uint32_t issuedAtMs = 0;
  uint32_t refreshAfterMs = 0;
  bool valid() const { return idToken.length() > 0 && uid.length() > 0; }
};

struct PendingCmdCandidate {
  CloudCommand cmd{};
  int64_t createdAt = 0;
  int64_t ttlMs = 0;
};

CloudStateSnapshot lastTrackedSnapshot{};
bool hasLastTrackedSnapshot = false;

char processedCmdIds[PROCESSED_RING_SIZE][65]{};
size_t processedHead = 0;
size_t processedCount = 0;
bool acksLoaded = false;
bool acksTruncated = false;

CloudAuthSession authSession;
String rtdbDeviceBaseUrl;
char cloudStream16[17] = "";
uint8_t backoffIndex = 0;
uint32_t backoffUntilMs = 0;

inline bool cloudClockReady() {
  return time(nullptr) > 1700000000;
}

inline int64_t cloudNowEpochMs() {
  return cloudClockReady() ? (int64_t)time(nullptr) * 1000LL : 0;
}

bool validConfigField(const char* value) {
  if (value == nullptr || value[0] == '\0') return false;
  return strncmp(value, "YOUR_", 5) != 0;
}

bool isValidCmdId(const char* cmdId) {
  if (cmdId == nullptr) return false;
  const size_t len = strlen(cmdId);
  if (len == 0 || len > 64) return false;
  for (size_t i = 0; i < len; i++) {
    const char c = cmdId[i];
    const bool ok = (c >= 'A' && c <= 'Z') ||
                    (c >= 'a' && c <= 'z') ||
                    (c >= '0' && c <= '9') ||
                    c == '_' || c == '-';
    if (!ok) return false;
  }
  return true;
}

bool snapshotsMeaningfullyDifferent(const CloudStateSnapshot& a, const CloudStateSnapshot& b) {
  if (a.light != b.light) return true;
  if (a.door != b.door) return true;
  if (a.alarm != b.alarm) return true;
  if (a.motion != b.motion) return true;
  if (a.monitoring != b.monitoring) return true;
  if (strncmp(a.mode, b.mode, sizeof(a.mode)) != 0) return true;
  if (a.hasDht != b.hasDht) return true;
  if (a.hasDht && (a.temp != b.temp || a.hum != b.hum)) return true;
  if (a.hasSmokePpm != b.hasSmokePpm) return true;
  if (a.hasSmokePpm && abs(a.smokePpm - b.smokePpm) >= 15) return true;
  if (a.smokeAlert != b.smokeAlert) return true;
  if (a.window != b.window) return true;
  if (a.fan != b.fan) return true;
  if (a.clothesRetracted != b.clothesRetracted) return true;
  if (a.raining != b.raining) return true;
  if (a.rainRetractEnabled != b.rainRetractEnabled) return true;
  if (a.doorBlocked != b.doorBlocked) return true;
  return false;
}

bool isCmdProcessed(const char* cmdId) {
  for (size_t i = 0; i < processedCount; i++) {
    if (strncmp(processedCmdIds[i], cmdId, 65) == 0) {
      return true;
    }
  }
  return false;
}

void markCmdProcessed(const char* cmdId) {
  if (!isValidCmdId(cmdId) || isCmdProcessed(cmdId)) return;
  strlcpy(processedCmdIds[processedHead], cmdId, sizeof(processedCmdIds[processedHead]));
  processedHead = (processedHead + 1) % PROCESSED_RING_SIZE;
  if (processedCount < PROCESSED_RING_SIZE) processedCount++;
}

void configureTlsClient(WiFiClientSecure& client) {
#ifdef FIREBASE_ALLOW_INSECURE_TLS
  client.setInsecure();
#else
  client.setCACert(FIREBASE_ROOT_CA);
#endif
  client.setTimeout(HTTP_TIMEOUT_MS / 1000);
}

void resetBackoff() {
  backoffIndex = 0;
  backoffUntilMs = 0;
}

void scheduleBackoff(const char* reason) {
  const uint8_t idx = backoffIndex < 3 ? backoffIndex : 3;
  const uint32_t waitMs = BACKOFF_STEPS_MS[idx];
  if (backoffIndex < 3) backoffIndex++;
  backoffUntilMs = millis() + waitMs;
  Serial.printf("[Cloud] Backoff %lus (%s)\n", (unsigned long)(waitMs / 1000), reason);
}

bool backoffActive() {
  if (backoffUntilMs == 0) return false;
  if ((int32_t)(millis() - backoffUntilMs) < 0) return true;
  backoffUntilMs = 0;
  return false;
}

void buildBaseUrl() {
  String db = FIREBASE_DB_URL;
  db.trim();
  while (db.endsWith("/")) {
    db.remove(db.length() - 1);
  }
  rtdbDeviceBaseUrl = db + "/homes/" + FIREBASE_HOME_ID + "/deviceData/" + FIREBASE_DEVICE_ID;
}

uint32_t parseExpiresInSeconds(JsonVariantConst v) {
  long sec = 3600;
  if (v.is<const char*>()) {
    sec = atol(v.as<const char*>());
  } else if (v.is<long>() || v.is<int>()) {
    sec = v.as<long>();
  }
  if (sec <= 0) sec = 3600;
  return (uint32_t)(sec > 300 ? sec - 300 : 60);
}

bool signInWithPassword(WiFiClientSecure& tlsClient) {
  tlsClient.stop();

  JsonDocument reqDoc;
  reqDoc["email"] = FIREBASE_DEVICE_EMAIL;
  reqDoc["password"] = FIREBASE_DEVICE_PASS;
  reqDoc["returnSecureToken"] = true;

  String reqBody;
  serializeJson(reqDoc, reqBody);

  String url = String("https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=") + FIREBASE_API_KEY;

  HTTPClient http;
  http.setTimeout(HTTP_TIMEOUT_MS);
  if (!http.begin(tlsClient, url)) {
    tlsClient.stop();
    Serial.println("[Cloud] Auth begin() failed");
    return false;
  }
  http.addHeader("Content-Type", "application/json");
  const int code = http.POST(reqBody);
  String respBody = code > 0 ? http.getString() : String();
  http.end();
  tlsClient.stop();

  if (code != 200) {
    Serial.printf("[Cloud] Auth failed, HTTP=%d\n", code);
    return false;
  }

  JsonDocument respDoc;
  if (deserializeJson(respDoc, respBody) != DeserializationError::Ok) {
    Serial.println("[Cloud] Auth JSON parse error");
    return false;
  }

  const char* idTok = respDoc["idToken"] | "";
  const char* refTok = respDoc["refreshToken"] | "";
  const char* uid = respDoc["localId"] | "";
  if (idTok[0] == '\0' || uid[0] == '\0') {
    Serial.println("[Cloud] Auth missing idToken/localId");
    return false;
  }

  authSession.idToken = idTok;
  authSession.refreshToken = refTok;
  authSession.uid = uid;
  authSession.issuedAtMs = millis();
  authSession.refreshAfterMs = parseExpiresInSeconds(respDoc["expiresIn"]) * 1000UL;

  Serial.printf("[Cloud] Auth OK, uid=%s\n", authSession.uid.c_str());
  resetBackoff();
  return true;
}

bool refreshAuthToken(WiFiClientSecure& tlsClient) {
  if (authSession.refreshToken.length() == 0) {
    return signInWithPassword(tlsClient);
  }

  tlsClient.stop();

  JsonDocument reqDoc;
  reqDoc["grant_type"] = "refresh_token";
  reqDoc["refresh_token"] = authSession.refreshToken;

  String reqBody;
  serializeJson(reqDoc, reqBody);

  String url = String("https://securetoken.googleapis.com/v1/token?key=") + FIREBASE_API_KEY;

  HTTPClient http;
  http.setTimeout(HTTP_TIMEOUT_MS);
  if (!http.begin(tlsClient, url)) {
    tlsClient.stop();
    return signInWithPassword(tlsClient);
  }
  http.addHeader("Content-Type", "application/json");
  const int code = http.POST(reqBody);
  String respBody = code > 0 ? http.getString() : String();
  http.end();
  tlsClient.stop();

  if (code != 200) {
    Serial.printf("[Cloud] Refresh token failed, HTTP=%d; fallback sign-in\n", code);
    authSession.idToken = "";
    authSession.refreshToken = "";
    return signInWithPassword(tlsClient);
  }

  JsonDocument respDoc;
  if (deserializeJson(respDoc, respBody) != DeserializationError::Ok) {
    return signInWithPassword(tlsClient);
  }

  const char* idTok = respDoc["id_token"] | "";
  const char* refTok = respDoc["refresh_token"] | "";
  const char* uid = respDoc["user_id"] | "";
  if (idTok[0] == '\0') {
    return signInWithPassword(tlsClient);
  }

  authSession.idToken = idTok;
  if (refTok[0] != '\0') authSession.refreshToken = refTok;
  if (uid[0] != '\0') authSession.uid = uid;
  authSession.issuedAtMs = millis();
  authSession.refreshAfterMs = parseExpiresInSeconds(respDoc["expires_in"]) * 1000UL;

  Serial.printf("[Cloud] Token refreshed, uid=%s\n", authSession.uid.c_str());
  resetBackoff();
  return true;
}

bool ensureAuth(WiFiClientSecure& tlsClient) {
  if (!authSession.valid()) {
    return signInWithPassword(tlsClient);
  }
  if ((uint32_t)(millis() - authSession.issuedAtMs) >= authSession.refreshAfterMs) {
    return refreshAuthToken(tlsClient);
  }
  return true;
}

int rtdbRequest(WiFiClientSecure& tlsClient,
                const char* method,
                const String& pathAndQuery,
                const String* body,
                String& outResponse) {
  if (!ensureAuth(tlsClient)) return -1;

  for (int attempt = 0; attempt < 2; attempt++) {
    const String sep = pathAndQuery.indexOf('?') >= 0 ? "&" : "?";
    const String url = rtdbDeviceBaseUrl + pathAndQuery + sep + "auth=" + authSession.idToken;

    HTTPClient http;
    http.setTimeout(HTTP_TIMEOUT_MS);
    if (!http.begin(tlsClient, url)) {
      tlsClient.stop();
      return -1;
    }

    int code = -1;
    if (strcmp(method, "GET") == 0) {
      code = http.GET();
    } else if (strcmp(method, "PUT") == 0) {
      http.addHeader("Content-Type", "application/json");
      code = http.PUT(body ? *body : String("null"));
    }

    outResponse = code > 0 ? http.getString() : String();
    http.end();

    if (code == 401 && attempt == 0) {
      // Phan biet 401 do Permission denied (rules/create-only) voi 401 het han token
      if (outResponse.indexOf("Permission denied") >= 0) {
        return code;
      }
      authSession.idToken = "";
      if (!refreshAuthToken(tlsClient)) {
        return code;
      }
      continue;
    }

    if (code <= 0 || code >= 500) {
      tlsClient.stop();
    }
    return code;
  }

  return -1;
}

bool loadExistingAcks(WiFiClientSecure& tlsClient) {
  String resp;
  const int code = rtdbRequest(tlsClient, "GET", "/acks.json?shallow=true", nullptr, resp);
  if (code != 200) {
    Serial.printf("[Cloud] Load acks shallow failed, HTTP=%d\n", code);
    return false;
  }

  resp.trim();
  if (resp == "null" || resp.length() == 0) {
    acksLoaded = true;
    acksTruncated = false;
    return true;
  }

  JsonDocument doc;
  if (deserializeJson(doc, resp) != DeserializationError::Ok || !doc.is<JsonObject>()) {
    Serial.println("[Cloud] Parse acks shallow failed");
    return false;
  }

  size_t count = 0;
  for (JsonPair kv : doc.as<JsonObject>()) {
    markCmdProcessed(kv.key().c_str());
    count++;
  }
  acksLoaded = true;
  acksTruncated = count > PROCESSED_RING_SIZE;
  Serial.printf("[Cloud] Loaded %u existing acks (truncated=%d)\n",
                (unsigned)count, acksTruncated ? 1 : 0);
  resetBackoff();
  return true;
}

enum class RemoteAckStatus {
  NOT_FOUND,
  EXISTS,
  ERROR
};

RemoteAckStatus checkAckExistsRemote(WiFiClientSecure& tlsClient, const char* cmdId) {
  if (!isValidCmdId(cmdId)) return RemoteAckStatus::ERROR;
  String resp;
  const String path = String("/acks/") + cmdId + ".json?shallow=true";
  const int code = rtdbRequest(tlsClient, "GET", path, nullptr, resp);
  if (code != 200) {
    Serial.printf("[Cloud] Ack check %s failed, HTTP=%d (skipping poll)\n", cmdId, code);
    scheduleBackoff("ack check");
    return RemoteAckStatus::ERROR;
  }
  resp.trim();
  return (resp != "null" && resp.length() > 0)
      ? RemoteAckStatus::EXISTS
      : RemoteAckStatus::NOT_FOUND;
}

bool sendAck(WiFiClientSecure& tlsClient, const CloudAck& ack) {
  if (!isValidCmdId(ack.cmdId)) return true;

  JsonDocument doc;
  doc["cmdId"] = ack.cmdId;
  doc["result"] = ack.result;
  doc["reportedBy"] = authSession.uid;
  JsonObject ts = doc["receivedAt"].to<JsonObject>();
  ts[".sv"] = "timestamp";
  if (ack.epochMs > 0) {
    doc["deviceTs"] = ack.epochMs;
  }

  String body;
  serializeJson(doc, body);

  String resp;
  const String path = String("/acks/") + ack.cmdId + ".json";
  const int code = rtdbRequest(tlsClient, "PUT", path, &body, resp);

  if (code == 200) {
    markCmdProcessed(ack.cmdId);
    resetBackoff();
    return true;
  }

  // acks/$cmdId la create-only (!data.exists()), neu da co tu truoc se tra 401 Permission denied -> bo qua
  if (code == 401) {
    Serial.printf("[Cloud] Ack %s rejected (401, likely duplicate), marking processed\n", ack.cmdId);
    markCmdProcessed(ack.cmdId);
    return true;
  }

  if (code == 400) {
    Serial.printf("[Cloud] Ack %s rejected (400), dropping\n", ack.cmdId);
    markCmdProcessed(ack.cmdId);
    return true;
  }

  Serial.printf("[Cloud] Ack %s failed, HTTP=%d\n", ack.cmdId, code);
  scheduleBackoff("ack PUT");
  return false;
}

bool pushDeviceState(WiFiClientSecure& tlsClient, const CloudStateSnapshot& snap) {
  JsonDocument doc;
  doc["online"] = true;
  doc["reportedBy"] = authSession.uid;
  JsonObject ts = doc["receivedAt"].to<JsonObject>();
  ts[".sv"] = "timestamp";
  if (snap.epochMs > 0) {
    doc["deviceTs"] = snap.epochMs;
  }

  // Whitelist 16 truong chinh xac trong state/device/values theo database.rules.src.json ($other: false)
  JsonObject values = doc["values"].to<JsonObject>();
  values["light"] = snap.light;
  values["door"] = snap.door;
  values["alarm"] = snap.alarm;
  values["motion"] = snap.motion;
  values["monitoring"] = snap.monitoring;
  if (snap.hasDht && snap.temp > -50 && snap.temp < 150) {
    values["temp"] = snap.temp;
  }
  if (snap.hasDht && snap.hum >= 0 && snap.hum <= 100) {
    values["hum"] = snap.hum;
  }
  values["mode"] = snap.mode[0] != '\0' ? snap.mode : "HOME";
  if (snap.hasSmokePpm && snap.smokePpm >= 0 && snap.smokePpm <= 10000) {
    values["smokePpm"] = snap.smokePpm;
  }
  values["smokeAlert"] = snap.smokeAlert;
  values["window"] = snap.window;
  values["fan"] = snap.fan;
  values["clothesRetracted"] = snap.clothesRetracted;
  values["raining"] = snap.raining;
  values["rainRetractEnabled"] = snap.rainRetractEnabled;
  values["doorBlocked"] = snap.doorBlocked;

  String body;
  serializeJson(doc, body);

  String resp;
  const int code = rtdbRequest(tlsClient, "PUT", "/state/device.json", &body, resp);
  if (code == 200) {
    resetBackoff();
    return true;
  }

  Serial.printf("[Cloud] State PUT failed, HTTP=%d\n", code);
  scheduleBackoff("state PUT");
  return false;
}

void ensureCloudStreamId() {
  if (cloudStream16[0] != '\0') return;
  const uint32_t macLow32 = (uint32_t)(ESP.getEfuseMac() & 0xFFFFFFFFULL);
  snprintf(cloudStream16, sizeof(cloudStream16), "%08lx%08lx", (unsigned long)macLow32, 0UL);
}

const char* classifyEventSeverity(const char* kind) {
  if (kind == nullptr) return "info";
  if (strcmp(kind, "smoke_detected") == 0 ||
      strcmp(kind, "smoke_auto_vent") == 0 ||
      strcmp(kind, "motion_alarm") == 0 ||
      strcmp(kind, "proximity_alarm") == 0 ||
      strcmp(kind, "alarm_started") == 0) {
    return "critical";
  }
  if (strcmp(kind, "rain_started") == 0 ||
      strcmp(kind, "servo_overdue") == 0 ||
      strcmp(kind, "servo_blocked") == 0 ||
      strcmp(kind, "exit_waiting") == 0 ||
      strcmp(kind, "clothes_rain_retract") == 0 ||
      strcmp(kind, "motion_waiting") == 0 ||
      strcmp(kind, "motion_entry") == 0 ||
      strcmp(kind, "alarm_silent") == 0 ||
      strcmp(kind, "proximity_detected") == 0 ||
      strcmp(kind, "motion_detected") == 0) {
    return "warn";
  }
  return "info";
}

bool pushCloudEvent(WiFiClientSecure& tlsClient, const CloudEventItem& item) {
  if (item.kind[0] == '\0' || item.seq > 9999999999ULL) return true;
  ensureCloudStreamId();

  char detailBuf[48];
  snprintf(detailBuf, sizeof(detailBuf), "boot=%lu;incident=%lu",
           (unsigned long)item.boot, (unsigned long)item.incident);

  JsonDocument doc;
  doc["type"] = item.kind;
  doc["severity"] = classifyEventSeverity(item.kind);
  doc["stream"] = cloudStream16;
  doc["seq"] = (unsigned long long)item.seq;
  doc["source"] = "device";
  doc["reportedBy"] = authSession.uid;
  JsonObject ts = doc["receivedAt"].to<JsonObject>();
  ts[".sv"] = "timestamp";
  if (item.epochMs > 0) {
    doc["deviceTs"] = item.epochMs;
  }
  doc["detail"] = detailBuf;

  String body;
  serializeJson(doc, body);

  String resp;
  const String path = String("/events/d_") + cloudStream16 + "_" + String((unsigned long long)item.seq) + ".json";
  const int code = rtdbRequest(tlsClient, "PUT", path, &body, resp);

  if (code == 200) {
    resetBackoff();
    return true;
  }

  // events/$eventId la create-only (!data.exists()): 401/400 danh dau da xu ly de tranh retry vo han
  if (code == 401 || code == 400) {
    Serial.printf("[Cloud] Event %s rejected (HTTP=%d), dropping\n", path.c_str(), code);
    return true;
  }

  Serial.printf("[Cloud] Event PUT failed, HTTP=%d\n", code);
  scheduleBackoff("event PUT");
  return false;
}

bool pushDeviceTelemetry(WiFiClientSecure& tlsClient,
                         const CloudStateSnapshot& snap,
                         char* lastRecordId,
                         size_t lastRecordIdSize) {
  if (!cloudClockReady()) return false;

  const bool validTemp = snap.hasDht && snap.temp > -50 && snap.temp < 150;
  const bool validHum = snap.hasDht && snap.hum >= 0 && snap.hum <= 100;
  const bool validSmoke = snap.hasSmokePpm && snap.smokePpm >= 0 && snap.smokePpm <= 10000;
  if (!validTemp && !validHum && !validSmoke) return false;

  const time_t nowSec = time(nullptr);
  struct tm utcTm{};
  if (gmtime_r(&nowSec, &utcTm) == nullptr) return false;

  char recordId[16];
  snprintf(recordId, sizeof(recordId), "%04d%02d%02d%02d%02d_d",
           utcTm.tm_year + 1900,
           utcTm.tm_mon + 1,
           utcTm.tm_mday,
           utcTm.tm_hour,
           utcTm.tm_min);

  if (lastRecordId[0] != '\0' && strncmp(recordId, lastRecordId, lastRecordIdSize) == 0) {
    return true;
  }

  JsonDocument doc;
  doc["source"] = "device";
  doc["reportedBy"] = authSession.uid;
  JsonObject ts = doc["receivedAt"].to<JsonObject>();
  ts[".sv"] = "timestamp";
  doc["deviceTs"] = (int64_t)nowSec * 1000LL;

  JsonObject values = doc["values"].to<JsonObject>();
  if (validTemp) values["temp"] = snap.temp;
  if (validHum) values["hum"] = snap.hum;
  if (validSmoke) values["smokePpm"] = snap.smokePpm;

  String body;
  serializeJson(doc, body);

  String resp;
  const String path = String("/telemetry/") + recordId + ".json";
  const int code = rtdbRequest(tlsClient, "PUT", path, &body, resp);

  if (code == 200) {
    strlcpy(lastRecordId, recordId, lastRecordIdSize);
    resetBackoff();
    return true;
  }

  // telemetry/$recordId la create-only: 401/400 danh dau da ghi trong phut nay de tranh retry vo han
  if (code == 401 || code == 400) {
    strlcpy(lastRecordId, recordId, lastRecordIdSize);
    Serial.printf("[Cloud] Telemetry %s rejected (HTTP=%d), skipping minute\n", recordId, code);
    return true;
  }

  Serial.printf("[Cloud] Telemetry PUT failed, HTTP=%d\n", code);
  scheduleBackoff("telemetry PUT");
  return false;
}

void pollCommands(WiFiClientSecure& tlsClient) {
  String resp;
  const int code = rtdbRequest(
      tlsClient,
      "GET",
      "/commands.json?orderBy=%22createdAt%22&limitToLast=5",
      nullptr,
      resp);

  if (code != 200) {
    Serial.printf("[Cloud] Commands GET failed, HTTP=%d\n", code);
    scheduleBackoff("commands GET");
    return;
  }

  resetBackoff();
  resp.trim();
  if (resp == "null" || resp.length() == 0) return;

  JsonDocument doc;
  if (deserializeJson(doc, resp) != DeserializationError::Ok || !doc.is<JsonObject>()) {
    return;
  }

  PendingCmdCandidate candidates[5]{};
  size_t candCount = 0;

  for (JsonPair kv : doc.as<JsonObject>()) {
    if (candCount >= 5) break;
    const char* cmdId = kv.key().c_str();
    if (!isValidCmdId(cmdId) || isCmdProcessed(cmdId)) continue;

    JsonObject obj = kv.value().as<JsonObject>();
    if (obj.isNull()) continue;

    const char* status = obj["status"] | "";
    if (strcmp(status, "pending") != 0) continue;

    if (acksTruncated) {
      const RemoteAckStatus ackStatus = checkAckExistsRemote(tlsClient, cmdId);
      if (ackStatus == RemoteAckStatus::EXISTS) {
        markCmdProcessed(cmdId);
        continue;
      }
      if (ackStatus == RemoteAckStatus::ERROR) {
        return;
      }
    }

    PendingCmdCandidate& c = candidates[candCount];
    strlcpy(c.cmd.cmdId, cmdId, sizeof(c.cmd.cmdId));
    strlcpy(c.cmd.type, obj["type"] | "", sizeof(c.cmd.type));

    JsonObject params = obj["params"].as<JsonObject>();
    c.cmd.hasOn = !params.isNull() && params["on"].is<bool>();
    c.cmd.on = c.cmd.hasOn ? params["on"].as<bool>() : false;

    const char* modeStr = !params.isNull() ? (params["mode"] | "") : "";
    strlcpy(c.cmd.mode, modeStr, sizeof(c.cmd.mode));

    c.cmd.hasValue = !params.isNull() && params["value"].is<double>();
    c.cmd.value = c.cmd.hasValue ? params["value"].as<double>() : 0.0;

    c.createdAt = obj["createdAt"] | (int64_t)0;
    c.ttlMs = obj["ttlMs"] | (int64_t)0;
    candCount++;
  }

  // Sap xep tang dan theo createdAt de giu dung thu tu thuc thi lenh
  for (size_t i = 0; i < candCount; i++) {
    for (size_t j = i + 1; j < candCount; j++) {
      if (candidates[j].createdAt < candidates[i].createdAt) {
        PendingCmdCandidate tmp = candidates[i];
        candidates[i] = candidates[j];
        candidates[j] = tmp;
      }
    }
  }

  const int64_t nowMs = cloudNowEpochMs();
  const bool hasClock = nowMs > 0;

  for (size_t i = 0; i < candCount; i++) {
    const PendingCmdCandidate& c = candidates[i];
    if (hasClock && c.createdAt > 0 && c.ttlMs > 0 && (nowMs - c.createdAt) > c.ttlMs) {
      CloudAck expiredAck{};
      strlcpy(expiredAck.cmdId, c.cmd.cmdId, sizeof(expiredAck.cmdId));
      strlcpy(expiredAck.result, "expired", sizeof(expiredAck.result));
      expiredAck.epochMs = nowMs;
      sendAck(tlsClient, expiredAck);
      continue;
    }

    if (xQueueSend(cloudCmdQueue, &c.cmd, pdMS_TO_TICKS(50)) == pdTRUE) {
      markCmdProcessed(c.cmd.cmdId);
    }
  }
}

void takeSnapshotForPush(CloudStateSnapshot& out, bool& wasForce) {
  portENTER_CRITICAL(&cloudStateMux);
  out = cloudStateSnapshot;
  wasForce = cloudForceStatePush;
  cloudStateDirty = false;
  cloudForceStatePush = false;
  portEXIT_CRITICAL(&cloudStateMux);
}

void restoreDirtyFlags(bool wasForce) {
  portENTER_CRITICAL(&cloudStateMux);
  cloudStateDirty = true;
  if (wasForce) cloudForceStatePush = true;
  portEXIT_CRITICAL(&cloudStateMux);
}

void readSnapshotCopy(CloudStateSnapshot& out) {
  portENTER_CRITICAL(&cloudStateMux);
  out = cloudStateSnapshot;
  portEXIT_CRITICAL(&cloudStateMux);
}

void firebaseCloudTask(void*) {
  WiFiClientSecure tlsClient;
  configureTlsClient(tlsClient);
  buildBaseUrl();

  uint32_t lastStatePushMs = 0;
  uint32_t lastCmdPollMs = 0;
  uint32_t lastHeapLogMs = 0;
  uint32_t lastTelemetryPushMs = 0;
  bool initialStatePushed = false;
  bool initialTelemetryPushed = false;
  char lastTelemetryRecordId[16] = "";

  for (;;) {
    if (WiFi.status() != WL_CONNECTED) {
      tlsClient.stop();
      vTaskDelay(pdMS_TO_TICKS(500));
      continue;
    }

    const uint32_t now = millis();
    if (now - lastHeapLogMs >= HEAP_LOG_INTERVAL_MS) {
      lastHeapLogMs = now;
      Serial.printf("[Cloud] FreeHeap=%u\n", (unsigned)ESP.getFreeHeap());
    }

    if (backoffActive()) {
      vTaskDelay(pdMS_TO_TICKS(100));
      continue;
    }

    if (!ensureAuth(tlsClient)) {
      scheduleBackoff("auth");
      vTaskDelay(pdMS_TO_TICKS(100));
      continue;
    }

    if (!acksLoaded) {
      if (!loadExistingAcks(tlsClient)) {
        scheduleBackoff("load acks");
        vTaskDelay(pdMS_TO_TICKS(100));
        continue;
      }
    }

    // 1. Xu ly acks tu Core 1 truoc tien
    CloudAck ack{};
    bool ackProcessed = false;
    while (xQueueReceive(cloudAckQueue, &ack, 0) == pdTRUE) {
      if (sendAck(tlsClient, ack)) {
        ackProcessed = true;
      } else {
        if (ack.retries < MAX_ACK_RETRIES) {
          ack.retries++;
          xQueueSendToFront(cloudAckQueue, &ack, 0);
        } else {
          Serial.printf("[Cloud] Ack %s dropped after %u retries\n",
                        ack.cmdId, (unsigned)MAX_ACK_RETRIES);
        }
        break;
      }
    }

    // 2. Day state/device khi co yeu cau gap, dirty sau debounce, hoac heartbeat
    bool isDirty = false;
    bool isForce = false;
    portENTER_CRITICAL(&cloudStateMux);
    isDirty = cloudStateDirty;
    isForce = cloudForceStatePush;
    portEXIT_CRITICAL(&cloudStateMux);

    const bool dueHeartbeat = !initialStatePushed || (now - lastStatePushMs >= HEARTBEAT_INTERVAL_MS);
    const bool dueDirty = isDirty && (now - lastStatePushMs >= DIRTY_DEBOUNCE_MS);
    if (isForce || ackProcessed || dueDirty || dueHeartbeat) {
      CloudStateSnapshot snap{};
      bool tookForce = false;
      takeSnapshotForPush(snap, tookForce);
      if (pushDeviceState(tlsClient, snap)) {
        lastStatePushMs = millis();
        initialStatePushed = true;
      } else {
        restoreDirtyFlags(tookForce);
        vTaskDelay(pdMS_TO_TICKS(100));
        continue;
      }
    }

    // 3. Poll commands theo chu ky
    if ((uint32_t)(millis() - lastCmdPollMs) >= CMD_POLL_INTERVAL_MS) {
      lastCmdPollMs = millis();
      pollCommands(tlsClient);
    }

    // 4. Day events/d_{stream}_{seq} (toi da MAX_EVENTS_PER_LOOP moi vong de khong tre poll commands)
    if (!backoffActive() && cloudEventQueue != nullptr) {
      CloudEventItem ev{};
      size_t pushedEvents = 0;
      while (pushedEvents < MAX_EVENTS_PER_LOOP &&
             xQueueReceive(cloudEventQueue, &ev, 0) == pdTRUE) {
        if (!pushCloudEvent(tlsClient, ev)) {
          xQueueSendToFront(cloudEventQueue, &ev, 0);
          break;
        }
        pushedEvents++;
      }
    }

    // 5. Day telemetry/{yyyyMMddHHmm}_d dinh ky khi clockReady()
    const uint32_t telNow = millis();
    if (!backoffActive() &&
        cloudClockReady() &&
        (!initialTelemetryPushed || (uint32_t)(telNow - lastTelemetryPushMs) >= TELEMETRY_INTERVAL_MS)) {
      CloudStateSnapshot telSnap{};
      readSnapshotCopy(telSnap);
      if ((telSnap.hasDht || telSnap.hasSmokePpm) &&
          pushDeviceTelemetry(tlsClient, telSnap, lastTelemetryRecordId, sizeof(lastTelemetryRecordId))) {
        lastTelemetryPushMs = millis();
        initialTelemetryPushed = true;
      }
    }

    vTaskDelay(pdMS_TO_TICKS(100));
  }
}

} // namespace firebase_cloud_detail

inline bool cloudConfigReady() {
  using namespace firebase_cloud_detail;
  if (!validConfigField(FIREBASE_API_KEY) ||
      !validConfigField(FIREBASE_DB_URL) ||
      !validConfigField(FIREBASE_DEVICE_EMAIL) ||
      !validConfigField(FIREBASE_DEVICE_PASS) ||
      !validConfigField(FIREBASE_HOME_ID) ||
      !validConfigField(FIREBASE_DEVICE_ID)) {
    return false;
  }
  return strncmp(FIREBASE_DB_URL, "https://", 8) == 0;
}

inline bool firebaseCloudRunning() {
  return firebaseCloudTaskHandle != nullptr;
}

inline void cloudUpdateSnapshot(const CloudStateSnapshot& next, bool forcePush = false) {
  using namespace firebase_cloud_detail;
  const bool changed = !hasLastTrackedSnapshot || snapshotsMeaningfullyDifferent(lastTrackedSnapshot, next);
  if (changed) {
    lastTrackedSnapshot = next;
    hasLastTrackedSnapshot = true;
  }

  portENTER_CRITICAL(&cloudStateMux);
  cloudStateSnapshot = next;
  if (changed || forcePush) cloudStateDirty = true;
  if (forcePush) cloudForceStatePush = true;
  portEXIT_CRITICAL(&cloudStateMux);
}

inline void cloudSetStreamId(uint32_t macLow32, uint32_t generation) {
  snprintf(firebase_cloud_detail::cloudStream16,
           sizeof(firebase_cloud_detail::cloudStream16),
           "%08lx%08lx",
           (unsigned long)macLow32,
           (unsigned long)generation);
}

inline void cloudEnqueueEvent(uint64_t seq,
                              int64_t epochMs,
                              uint32_t boot,
                              uint32_t incident,
                              const char* kind) {
  if (cloudEventQueue == nullptr || kind == nullptr || kind[0] == '\0') return;
  CloudEventItem item{};
  item.seq = seq;
  item.epochMs = epochMs;
  item.boot = boot;
  item.incident = incident;
  strlcpy(item.kind, kind, sizeof(item.kind));
  if (xQueueSend(cloudEventQueue, &item, 0) != pdTRUE) {
    CloudEventItem dropped{};
    if (xQueueReceive(cloudEventQueue, &dropped, 0) == pdTRUE) {
      xQueueSend(cloudEventQueue, &item, 0);
    }
  }
}

inline bool startFirebaseCloudTask() {
  if (!cloudConfigReady()) {
    Serial.println("[Cloud] Disabled (missing or placeholder firebase_config.h). Running LAN-only mode.");
    return false;
  }
  if (firebaseCloudTaskHandle != nullptr) return true;

  cloudCmdQueue = xQueueCreate(8, sizeof(CloudCommand));
  cloudAckQueue = xQueueCreate(8, sizeof(CloudAck));
  cloudEventQueue = xQueueCreate(24, sizeof(CloudEventItem));
  if (cloudCmdQueue == nullptr || cloudAckQueue == nullptr || cloudEventQueue == nullptr) {
    Serial.println("[Cloud] Failed to allocate FreeRTOS queues.");
    return false;
  }

  const BaseType_t created = xTaskCreatePinnedToCore(
      firebase_cloud_detail::firebaseCloudTask,
      "fb_cloud",
      10240,
      nullptr,
      1,
      &firebaseCloudTaskHandle,
      0);

  if (created != pdPASS) {
    firebaseCloudTaskHandle = nullptr;
    Serial.println("[Cloud] Failed to create Core 0 task.");
    return false;
  }

  Serial.println("[Cloud] Task started on Core 0.");
  return true;
}
