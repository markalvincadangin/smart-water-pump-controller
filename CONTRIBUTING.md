# SmartFlow Contributing & Development Guide

Thank you for your interest in SmartFlow! SmartFlow is an automated deep-well pump controller and overhead water tank monitoring system designed for real-world residential reliability and safety.

The project is licensed under the [Apache License 2.0](LICENSE). Because SmartFlow directly switches high-voltage inductive mains electricity (220V AC, 1.5 HP motor), all contributions must prioritize electrical and mechanical safety above all else.

---

## 1. Specifications & Architecture Documentation

Before proposing architectural changes or adding features, familiarize yourself with the formal specifications:

- **[Specification Index](docs/specs/README.md)**: Master architectural map.
- **[System Contract](docs/specs/system_contract.md)**: Authoritative cross-system contract (v1.1) and MVP safety boundary.
- **[Safety Constitution](.specify/memory/constitution.md)**: Core non-negotiable safety principles.
- **[Firmware Operational Rules](docs/specs/firmware_operational_rules.md)**: State machine logic, dry-run cutoffs, and fail-safe transitions.
- **[Android Application Behavior](docs/specs/app.md)**: Reactive state synchronization, BLE ownership claim, and UI rules.
- **[RS-485 Framing Protocol](docs/specs/rs485_protocol.md)**: Half-duplex packet framing, CRC16 error detection, and register maps.
- **[Pre-Energization Verification](DEPLOYMENT_SAFETY.md)**: Physical safety checklist and emergency procedures.
- **[Security Policy](SECURITY.md)**: Vulnerability disclosure and responsible research boundaries.

---

## 2. Components & Tech Stack

| Component | Path | Technology Stack |
|-----------|------|------------------|
| **Android App** | `app/` | Kotlin, Jetpack Compose (Material 3), RxAndroidBle3, Firebase SDK |
| **Master Controller** | `firmware/master_node/` | ESP32 DevKit V1, C++, PlatformIO, FreeRTOS, NimBLE |
| **Tank Sensor Node** | `firmware/sensor_node/` | NodeMCU V2 (ESP8266), C++, PlatformIO, UART/RS-485 |
| **Cloud Functions** | `functions/` | Node.js 22, TypeScript, Firebase Admin & Functions SDK |

---

## 3. Branching Strategy & Git Workflow

We follow a standardized Git workflow:

```text
feature/xyz  ──┐
fix/abc      ──┼──► develop (Active Integration) ──► PR / Release ──► main (Stable Production)
docs/update  ──┘
```

- **`main`**: Protected, production-ready branch. Receives pull requests exclusively from `develop` when an integration milestone has been validated.
- **`develop`**: Active integration branch. All feature branches, bug fixes, and maintenance branches branch off and target `develop`.
- **Branch Naming**:
  - `feature/<short-description>`: New capabilities or enhancements.
  - `fix/<issue-description>`: Bug fixes or error resolution.
  - `docs/<topic>`: Documentation updates and specifications.
  - `refactor/<subsystem>`: Code cleanups with no behavior change.

---

## 4. Local Build & Test Validation

All automated tests must pass before submitting a pull request.

### Android Application
Requires JDK 17 or 21 and Android SDK 34:
```powershell
./gradlew.bat test
./gradlew.bat assembleDebug
```

### Cloud Functions
Requires Node.js 22:
```bash
cd functions
npm ci
npm run build
npm test
```

### Microcontroller Firmware
Requires PlatformIO Core:
```bash
# Sensor Node (ESP8266)
pio run -d firmware/sensor_node

# Master Node (ESP32)
pio run -d firmware/master_node
```

> **SAFETY WARNING:** Firmware can be compiled and unit-tested without physical hardware. **Never energize 220V mains wiring solely to validate software changes.**

---

## 5. Non-Negotiable Safety Rules

Every contribution touching firmware, Android control intent, or database rules must strictly uphold these safety invariants:

1. **Bias Towards OFF**: Any hardware fault, watchdog timeout, invalid sensor packet, or ambiguous state must immediately de-energize the pump relay.
2. **Independent Hardware Protection**: Software logic must never be treated as a replacement for the mechanical miniature circuit breaker (MCB) and thermal overload relay (TOR).
3. **Persistent Lockouts**: Dry-run and overflow fault states must be written to non-volatile storage (NVS) and require explicit user intervention to reset.
4. **Sensor Freshness Gating**: The pump cannot start or remain running without fresh, CRC16-validated telemetry from the tank sensor node within the timeout window.
5. **Emergency Stop Reachability**: Physical emergency-stop inputs and digital application e-stops must be processed with highest priority across all operating modes (AUTO, MANUAL, COUNTDOWN).
6. **No Committed Credentials**: Never commit `secrets.h`, `google-services.json`, Firebase service account keys, or local environment files (`.env`).

---

## 6. Firmware Architecture & Coding Standards

The ESP32 master firmware (`firmware/master_node/src/`) follows a strict layered embedded architecture where **dependencies point downward only** — higher layers may call lower layers, but lower layers must never call upward into higher layers.

### Architectural Layers

- **Application / Core (`core/app/`, `core/lifecycle/`, `state/`)**: Pure decision logic, state machines, bootloader lifecycle, and command handling (`pump_app.cpp`, `bootloader.cpp`, `state.cpp`). Knows *when* to operate the pump, but delegates hardware manipulation to lower layers.
- **Safety (`safety/`)**: Independent safety evaluators (`safety_pump.cpp`) enforcing hard invariants (E-Stop, Dry-Run, Maximum Runtime). Safety logic strictly overrides application intent.
- **Services (`services/`)**: Domain services (`water_level_service.cpp`) aggregating sensor readings and maintaining metric calculations.
- **Cloud & Network Middleware (`cloud/`, `network/`, `persistence/`, `ota/`)**: Cloud sync (`cloud_manager.cpp`, `device_shadow.cpp`), Wi-Fi and BLE provisioning (`wifi_manager.cpp`, `ble_provisioning.cpp`), OTA updates (`ota_manager.cpp`), and NVS persistence (`persistence.cpp`).
- **Drivers (`drivers/`, `rs485/`)**: Logical drivers managing peripheral orchestration and the RS-485 bus (`pump_driver.cpp`, `sensor_driver.cpp`, `rs485_comm.cpp`).
- **HAL — Hardware Abstraction Layer (`hal/`)**: Direct GPIO and peripheral interface abstraction (`pump_hal.cpp`, `flow_meter_hal.cpp`, `ultrasonic_hal.cpp`).
- **Configuration & Utilities (`config/`, `utils/`)**: Pinout (`hardware.h`), compile-time defaults (`config.h`), logging (`app_logger.cpp`, `logging/`), CRC16 (`crc16_modbus.cpp`), and wrap-safe timing (`time_utils.h`).

### Naming & Style Conventions (BARR-C:2018 Baseline)

- **Files & Directories**: `snake_case` (e.g., `pump_hal.cpp`, `water_level_service.cpp`).
- **Variables & Functions**: `camelCase` (e.g., `waterLevelPct`, `executeLogic()`).
- **Types & Structs**: `PascalCase` (e.g., `PumpState`, `OperatingMode`).
- **Constants & Macros**: `UPPER_SNAKE_CASE` (e.g., `MIN_PUMP_OFF_TIME_MS`, `PIN_RELAY`).
- **Canonical Fault Codes**: `UPPER_SNAKE_CASE` string literals matching `docs/specs/system_contract.md` (e.g., `"MAX_RUNTIME"`, `"DRY_RUN"`).
- **Scoping & Braces**: Declare variables in the narrowest possible scope; minimize globals. Use K&R braces and mandatory braces for all `if`/`else`/`while` blocks, even single-line statements.
- **File Organization**: Single responsibility per `.cpp`/`.h` pair (target < 300–400 lines). All headers must use `#pragma once` and include only direct dependencies. Keep `main.cpp` limited to `setup()` wiring and `loop()` orchestration.

### Where New Firmware Code Belongs

| Change type | Location in `firmware/master_node/src/` |
|---|---|
| Control mode or policy logic | `core/app/pump_app.cpp` or `state/state.cpp` |
| Safety constraint or fault rule | `safety/safety_pump.cpp` |
| Domain calculation / telemetry aggregation | `services/` |
| Sensor or pump logical driver | `drivers/` or `rs485/` |
| Direct GPIO / peripheral I/O | `hal/` |
| Cloud sync / RTDB shadow field | `cloud/device_shadow.cpp` and `cloud/cloud_manager.cpp` |
| Hardware pins or compile-time constants | `config/hardware.h` or `config/config.h` |

---

## 7. Commit Message Guidelines

We follow the [Conventional Commits](https://www.conventionalcommits.org/) specification:

```text
<type>(<scope>): <short description>
```

- **`feat`**: A new feature (e.g., `feat(app): add countdown timer presets`).
- **`fix`**: A bug fix (e.g., `fix(firmware): preserve e-stop polling during dry-run lockout`).
- **`docs`**: Documentation only (e.g., `docs(readme): add RS-485 wiring notes`).
- **`test`**: Adding or updating tests (e.g., `test(functions): add RTDB authorization test`).
- **`refactor`**: Code change that neither fixes a bug nor adds a feature.

---

## 8. Submitting a Pull Request

1. Fork the repository and create your branch from `develop`:
   ```bash
   git checkout -b feature/my-new-feature origin/develop
   ```
2. Implement your changes following existing code formatting and documentation standards.
3. Verify that all test suites pass (`./gradlew.bat test`, `npm test`, `pio run`).
4. If modifying control logic, complete the verification checklist in [DEPLOYMENT_SAFETY.md](DEPLOYMENT_SAFETY.md).
5. Push to your fork and submit a Pull Request targeting the **`develop`** branch.
6. Provide a concise summary of the problem, proposed solution, and validation commands executed.

---

## 9. Code of Conduct

We are committed to providing a welcoming, inclusive, and professional environment. Treat all contributors and reviewers with respect, critique code rather than individuals, and maintain constructive, empathetic discussions.
