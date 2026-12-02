#pragma once

// Copy file nay thanh firebase_config.h (da duoc .gitignore chan commit).
// De trong bat ky truong nao se tat Cloud task va giu nguyen che do LAN thuan.
const char* FIREBASE_API_KEY      = "YOUR_FIREBASE_WEB_API_KEY";
const char* FIREBASE_DB_URL       = "https://YOUR_PROJECT-default-rtdb.asia-southeast1.firebasedatabase.app";
const char* FIREBASE_DEVICE_EMAIL = "esp32-home1@smarthome.local";
const char* FIREBASE_DEVICE_PASS  = "YOUR_STRONG_DEVICE_PASSWORD";
const char* FIREBASE_HOME_ID      = "YOUR_HOME_ID";
const char* FIREBASE_DEVICE_ID    = "YOUR_DEVICE_ID";

// Chi bo comment dong duoi neu can bo xac thuc chung chi TLS khi test tam thoi:
// #define FIREBASE_ALLOW_INSECURE_TLS 1
