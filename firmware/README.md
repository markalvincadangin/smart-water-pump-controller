# SmartFlow Firmware

**Platforms:** ESP32 DevKit V1 (`master_node/`) + NodeMCU V2 / ESP8266 (`sensor_node/`)  
**Toolchain:** [PlatformIO](https://platformio.org/) (C++, Arduino framework)

For authoritative behavioral rules, RTDB contracts, and wire-level framing, see:
- [System Contract](../docs/specs/system_contract.md)
- [Firmware Specification](../docs/specs/firmware.md)
- [Firmware Operational Rules](../docs/specs/firmware_operational_rules.md)
- [RS-485 Protocol Specification](../docs/specs/rs485_protocol.md)
- [Firmware Architecture & Coding Standards](../CONTRIBUTING.md#6-firmware-architecture--coding-standards)

---

## Directory Structure

```text
firmware/
├── common/
│   └── smartflow_protocol/   # Shared RS-485 wire constants & CRC-16/Modbus library
├── master_node/              # ESP32 master controller (PlatformIO)
│   ├── platformio.ini        # Build & OTA environments, pinned libraries
│   ├── smartflow_ota.csv     # Dual-slot OTA partition table
│   └── src/
│       ├── main.cpp          # setup() wiring and non-blocking loop()
│       ├── config/           # hardware.h, config.h, secrets.h.example
│       ├── hal/              # GPIO & peripheral abstraction (Active-LOW relay)
│       ├── drivers/          # Pump logical driver
│       ├── rs485/            # Half-duplex RS-485 master & CRC16 validation
│       ├── safety/           # E-Stop, dry-run, max-runtime evaluators
│       ├── core/             # PumpApp state machine & bootloader lifecycle
│       ├── cloud/            # Firebase RTDB shadow & telemetry sync
│       ├── network/          # Wi-Fi reconnection & BLE provisioning
│       ├── persistence/      # NVS configuration, state, crash-loop counter
│       └── utils/            # AppLogger sinks, CRC16, wrap-safe timing
│   ├── scripts/
│   │   └── hil_smoke_test.py # CLI Hardware-in-the-Loop smoke test (RTDB + Telnet)
│   └── test/                 # Native Unity unit tests (`pio test -e native`)
├── sensor_node/              # NodeMCU V2 (ESP8266) tank sensor node (PlatformIO)
│   ├── platformio.ini        # Production, USB debug, and OTA environments
│   ├── README.md             # Sensor node flashing & OTA details
│   └── src/                  # Ultrasonic, YF-G1 flow ISR, RS-485 slave
├── test_master_node/         # Standalone ESP32 hardware bench test sketch
├── test_sensor_node/         # Standalone ESP8266 hardware bench test sketch
├── test_rs485_link_master/   # Standalone RS-485 link master bench test
├── test_rs485_link_node/     # Standalone RS-485 link node bench test
└── README.md                 # This file
```

---

## Hardware Pinout

### ESP32 Master (`master_node/src/config/hardware.h`)

| Constant | GPIO | Direction | Function |
|----------|------|-----------|----------|
| `PIN_RELAY` | GPIO 4 | OUT | Pump relay coil (**Active-LOW**: `HIGH` = OFF / de-energized, `LOW` = ON) |
| `PIN_RS485_TX` | GPIO 17 (UART2 TX) | OUT | RS-485 TX → MAX485 DI |
| `PIN_RS485_RX` | GPIO 25 (UART2 RX) | IN | RS-485 RX ← MAX485 RO |
| `PIN_RS485_DE_RE` | GPIO 5 | OUT | RS-485 direction (`LOW` = RX, `HIGH` = TX) |
| `PIN_RESET_BUTTON` | GPIO 32 | IN (PULLUP) | Smart Reset Button (3–10s = Soft Reboot, >10s = Factory Reset) |

### NodeMCU V2 Sensor Node (`sensor_node/src/config/hardware.h`)

| Constant | GPIO | NodeMCU | Direction | Function |
|----------|------|---------|-----------|----------|
| `PIN_RS485_DE_RE` | GPIO 14 | D5 | OUT | RS-485 direction (`LOW` = RX, `HIGH` = TX) |
| `PIN_FLOW_INPUT` | GPIO 12 | D6 | IN (PULLUP) | YF-G1 flow sensor pulse input |
| `PIN_US_TRIG` | GPIO 5 | D1 | OUT | JSN-SR04T ultrasonic trigger |
| `PIN_US_ECHO` | GPIO 16 | D0 | IN | JSN-SR04T ultrasonic echo (must be level-shifted to 3.3V) |

UART0 (GPIO1 TX / GPIO3 RX) is dedicated to RS-485 at **115200 baud (8N1)** in production mode; debug logs emit on `Serial1` (GPIO2 TX-only).

---

## Building & Flashing (PlatformIO)

### 1. Configure Credentials

Never commit secrets to version control.

```bash
cd firmware/master_node
cp src/config/secrets.h.example src/config/secrets.h
```

Edit `src/config/secrets.h` with your Firebase Database URL, Web API Key, regional `bootstrapDevice` endpoint/secret, and OTA password. Wi-Fi credentials are provisioned at runtime via BLE from the Android app.

### 2. Master Node (`firmware/master_node/`)

| Environment | Purpose |
|---|---|
| `esp32dev` | Standard USB build (`esptool`), dual-slot OTA partition table |
| `esp32dev_usb_ota` | Initial USB flash with ArduinoOTA + dev TCP log enabled |
| `esp32dev_ota` | Wireless OTA upload (`espota`, requires `SMARTFLOW_OTA_PASSWORD`) |
| `esp32dev_ota_production` | Production OTA target (no dev TCP log sink compiled in) |

```bash
# Compile only
pio run -d firmware/master_node

# Flash over USB
pio run -d firmware/master_node -e esp32dev -t upload

# Run host native unit tests (no hardware required)
pio test -d firmware/master_node -e native
pio test -d firmware/sensor_node -e native

# Serial monitor with ESP32 crash backtrace decoding (115200 baud)
pio device monitor -d firmware/master_node --baud 115200 --filter esp32_exception_decoder

# Wireless Telnet log console (port 2323, requires esp32dev_ota / esp32dev_usb_ota)
python3 read_telnet.py <ESP32_IP>

# CLI Hardware-in-the-Loop smoke test (isolates ESP32 + Firebase from Android app; MCB OFF)
python3 firmware/master_node/scripts/hil_smoke_test.py --device <DEVICE_ID> --ip <ESP32_IP>
```

### 3. Sensor Node (`firmware/sensor_node/`)

> **Note:** On NodeMCU V2, disconnect MAX485 from UART0 TX/RX while flashing over USB, then reconnect.

```bash
# Compile & flash production build (RS-485 active, debug on GPIO2)
pio run -d firmware/sensor_node -e nodemcuv2 -t upload

# Bench debug over USB (RS-485 disabled)
pio run -d firmware/sensor_node -e nodemcuv2_debug_usb -t upload
```

For wireless sensor-node OTA setup (`nodemcuv2_ota` / `nodemcuv2_ota_usb`), see [`sensor_node/README.md`](./sensor_node/README.md).

---

## Default Calibration & Safety Thresholds

Authoritative compile-time defaults live in [`master_node/src/config/config.h`](./master_node/src/config/config.h):

| Parameter | Constant | Default |
|---|---|---|
| Tank empty distance | `TANK_EMPTY_CM` | `122 cm` (Bestank WT660, 660 L) |
| Tank full distance | `TANK_FULL_CM` | `8 cm` |
| Flow calibration | `FLOW_CALIBRATION_FACTOR` | `7.5` pulses/L/min (YF-G1) |
| Dry-run threshold | `DRY_RUN_THRESHOLD_LPM` | `1.0 L/min` |
| Dry-run timeout | `DRY_RUN_TIMEOUT_MS` | `30,000 ms` (30 s) |
| Max continuous runtime | `MAX_PUMP_RUNTIME_MIN` | `120 min` |
| Minimum pump OFF time | `MIN_PUMP_OFF_TIME_MS` | `30,000 ms` (30 s) |
| Level freshness timeout | `LEVEL_STALE_TIMEOUT_MS` | `2,500 ms` |
| RS-485 frame timeout | `RS485_FRAME_TIMEOUT_MS` | `350 ms` (max 3 retries) |
| RS-485 RX buffer | `RS485_RX_LINE_MAX` | `160 bytes` |

- **MVP Operating Modes:** `MANUAL` and `COUNTDOWN` (1–120 min). `AUTO` mode is retained as a post-MVP foundation.
- **Safety Priority:** Emergency stop, `DRY_RUN` lockout, `MAX_RUNTIME` lockout, RS-485 freshness/stability gates, and minimum OFF-time always override operator intent and fail toward pump OFF (`PIN_RELAY = HIGH`).
- **Pre-Energization Safety:** Complete [DEPLOYMENT_SAFETY.md](../DEPLOYMENT_SAFETY.md) before energizing 220V AC mains wiring.

---

## Testing & Commissioning Workflow (Inside-Out)

Validate one layer at a time before moving to live 220V pump operation:

1. **Host Native Unit Tests (no hardware):** Run `pio test -d firmware/master_node -e native` to verify pure C++ utilities and safety logic deterministically.
2. **Low-Voltage Bench Check (220V OFF):** Verify wiring continuity against [hardware/wiring_notes.md](../hardware/wiring_notes.md), confirm Active-LOW relay click/LED on `MANUAL ON/OFF` with zero boot glitch, and verify RS-485 sensor readings when connected.
3. **CLI Hardware-in-the-Loop (no Android app):** Run `python3 firmware/master_node/scripts/hil_smoke_test.py` while tailing Telnet (`read_telnet.py`) to verify Wi-Fi, NTP, Firebase auth, `MANUAL`, `COUNTDOWN`, `E-STOP`, and UTC `/events` timestamps. Decode any `Exception/panic` over USB with `--filter esp32_exception_decoder`.
4. **Dry Panel Commissioning (pump motor disconnected):** Follow [DEPLOYMENT_SAFETY.md](../DEPLOYMENT_SAFETY.md) to verify contactor switching does not brownout the ESP32 and that physical E-Stop and TOR cut power independently of software.
5. **Live Wet Run & Soak:** Verify flow > `1.0 L/min` when pumping and monitor `/diagnostics` (`freeHeap`, `wifiRSSI`, `restartReason`) over 24–48h.
