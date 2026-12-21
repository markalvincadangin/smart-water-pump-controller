---
status: current
last-reviewed: 2026-10-04
source: hand-authored
---

# SmartFlow Specifications (Current)

This folder is the single source of truth for SmartFlow technical specifications.
The overarching cross-system contract governing interactions between ESP32 Firmware, Firebase RTDB, Cloud Functions, and the Android client is defined in [`system_contract.md`](./system_contract.md) (v1.1).
Each file in this folder owns its domain. Do not duplicate content across files — cross-reference instead.

## Specification Set

| File | Domain | Source of truth for |
|------|--------|---------------------|
| [`system_contract.md`](./system_contract.md) | Cross-system contract | Authoritative system-wide contract (v1.1), MVP boundary (`MANUAL` + `COUNTDOWN`), canonical event vocabulary, state lifecycle, RTDB `.validate` rules, and safety boundaries |
| [`firmware.md`](./firmware.md) | Firmware architecture | System architecture, build targets, GPIO assignments, RS-485 overview, control modes, RTDB schema (status + control fields) |
| [`firmware_operational_rules.md`](./firmware_operational_rules.md) | Firmware behavior | Mode model, decision priority, emergency stop lifecycle, safety rules, one-shot command semantics, Wi-Fi/restart/safe-mode behavior |
| [`rs485_protocol.md`](./rs485_protocol.md) | Wire protocol | RS-485 frame format, CRC16-Modbus, timing, buffer sizes, field semantics, master acceptance rules |
| [`app.md`](./app.md) | Android app / UX | App navigation, provisioning, ownership, RTDB consumption, command lifecycle, and safety-critical UX rules |

## Content Ownership Map

The following content types have exactly one home. Do not add them elsewhere:

| Content type | Owner |
|---|---|
| Master cross-boundary contract & MVP safety boundary | [`docs/specs/system_contract.md`](./system_contract.md) |
| RTDB field definitions (names, types, valid values) | [`docs/specs/firmware.md`](./firmware.md) |
| GPIO / pin assignments | [`docs/specs/firmware.md`](./firmware.md) → Hardware Interface section |
| Firmware state machine and behavioral rules | [`docs/specs/firmware_operational_rules.md`](./firmware_operational_rules.md) |
| RS-485 framing, CRC, timing, and buffer sizes | [`docs/specs/rs485_protocol.md`](./rs485_protocol.md) |
| Android app RTDB reads, command model, and UX rules | [`docs/specs/app.md`](./app.md) |
| Firmware directory structure, layering, and coding standards | [`CONTRIBUTING.md`](../../CONTRIBUTING.md) |
| Pre-energization safety checklist & field runbooks | [`DEPLOYMENT_SAFETY.md`](../../DEPLOYMENT_SAFETY.md) |
| Safety non-negotiables (fail-toward-OFF, lockout semantics) | [`.specify/memory/constitution.md`](../../.specify/memory/constitution.md) — not duplicated into specs |
| Historical MVP hardening audits & implementation reports | [`docs/audits/README.md`](../audits/README.md) |

## Document Governance

- **Source of truth:** `docs/specs/` is canonical for current implementation behavior across firmware, cloud, and Android.
- **Edits:** All changes are in-place edits to existing files. Do not create new spec files for topics that fit an existing owner — add a section or subsection instead.
- **When code changes behavior:** Update the owning spec file here in the same PR/change set.
- **MVP vs. Post-MVP discipline:** Active MVP scope is `MANUAL` and `COUNTDOWN` modes with full safety interlocks. Post-MVP capabilities (`AUTO` autonomous tank-level control, ownership transfer) must remain clearly labeled as planned/post-MVP until separately validated.
