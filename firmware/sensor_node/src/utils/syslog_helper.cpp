#include "syslog_helper.h"
#include "../config/config.h"

#if defined(ENABLE_OTA_WIFI) && ENABLE_OTA_WIFI && SENSOR_DEBUG_ENABLED
#include <ESP8266WiFi.h>
#include <WiFiUdp.h>
#if defined(__has_include)
  #if __has_include("../config/secrets_ota.h")
  #include "../config/secrets_ota.h"
  #else
  #include "../config/secrets_ota.h.example"
  #endif
#else
  #include "../config/secrets_ota.h.example"
#endif

#if defined(__has_include)
#if __has_include(<Syslog.h>)
#include <Syslog.h>
#define SMARTFLOW_HAS_SYSLOG 1
#else
#define SMARTFLOW_HAS_SYSLOG 0
#endif
#else
#define SMARTFLOW_HAS_SYSLOG 0
#endif

static WiFiUDP udpClient;
static WiFiServer telnetServer(2323);
static WiFiClient telnetClient;
static bool telnetStarted = false;
#if SMARTFLOW_HAS_SYSLOG
static Syslog syslog(udpClient, SYSLOG_SERVER, SYSLOG_PORT, OTA_HOSTNAME, "sensor_node", LOG_KERN);
#endif

static void write_telnet(const char* msg, bool newline) {
  if (telnetClient && telnetClient.connected()) {
    if (newline) {
      telnetClient.println(msg);
    } else {
      telnetClient.print(msg);
    }
  }
}

void syslog_init() {
  if (WiFi.status() == WL_CONNECTED) {
    if (!telnetStarted) {
      telnetServer.begin();
      telnetServer.setNoDelay(true);
      telnetStarted = true;
    }
    char msg[96];
    snprintf(msg, sizeof(msg), "Syslog %s:%u | Telnet :2323 ready", SYSLOG_SERVER, (unsigned)SYSLOG_PORT);
#if SMARTFLOW_HAS_SYSLOG
    syslog.log(LOG_INFO, msg);
#endif
  }
}

void syslog_loop() {
  if (WiFi.status() != WL_CONNECTED) return;
  if (!telnetStarted) {
    telnetServer.begin();
    telnetServer.setNoDelay(true);
    telnetStarted = true;
  }
  if (telnetServer.hasClient()) {
    if (telnetClient) telnetClient.stop();
    telnetClient = telnetServer.available();
    telnetClient.println("--- Sensor Node Live Logs (:2323) ---");
  }
}

void send_syslog(const char* msg) {
  if (WiFi.status() == WL_CONNECTED) {
    write_telnet(msg, true);
#if SMARTFLOW_HAS_SYSLOG
    syslog.log(LOG_INFO, msg);
#endif
  }
}

void send_syslog_f(const char* format, ...) {
  if (WiFi.status() == WL_CONNECTED) {
    char buf[256];
    va_list args;
    va_start(args, format);
    vsnprintf(buf, sizeof(buf), format, args);
    va_end(args);
    write_telnet(buf, false);
#if SMARTFLOW_HAS_SYSLOG
    syslog.log(LOG_INFO, buf);
#endif
  }
}

#else

void syslog_init() {}
void syslog_loop() {}
void send_syslog(const char* msg) { (void)msg; }
void send_syslog_f(const char* format, ...) { (void)format; }

#endif // ENABLE_OTA_WIFI && SENSOR_DEBUG_ENABLED
