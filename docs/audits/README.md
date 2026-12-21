# SmartFlow MVP Hardening Audit Archive

This directory preserves the historical audit findings, remediation plans, and implementation reports from the SmartFlow MVP hardening work packages (**WP-01 through WP-10**).

> **Note:** The WP-01–WP-10 documents below are historical point-in-time records. For current authoritative behavior, always refer to [`docs/specs/README.md`](../specs/README.md) and [`docs/specs/system_contract.md`](../specs/system_contract.md).

## Active Backlogs
- [`ui_ux_backlog.md`](./ui_ux_backlog.md) — Live-testing UI/UX, error-feedback, and interaction issues tracked for future fixes.

## Work Package Index

### WP-01 — MVP Safety Audit
- [`01-mvp-safety-audit.md`](./archive/01-mvp-safety-audit.md) — End-to-end safety and fail-safe audit across firmware, cloud, and Android.

### WP-03 / WP-04 — Documentation Audit & Update Plan
- [`03-documentation-audit.md`](./archive/03-documentation-audit.md) — Repository documentation gap analysis against the system contract.
- [`04-documentation-update-plan.md`](./archive/04-documentation-update-plan.md) — Phased plan for aligning specs and documentation.

### WP-05 — Firmware MVP Corrections
- [`05-firmware-mvp-correction-report.md`](./archive/05-firmware-mvp-correction-report.md) — Firmware MVP safety, countdown, and fault-code remediation report.

### WP-06 — Firebase Backend Hardening
- [`06-firebase-backend-audit.md`](./archive/06-firebase-backend-audit.md) — RTDB rules, Cloud Functions, and telemetry/event schema audit.
- [`06-firebase-backend-implementation-report.md`](./archive/06-firebase-backend-implementation-report.md) — Backend contract enforcement and validation implementation.
- [`06-firebase-backend-cleanup-report.md`](./archive/06-firebase-backend-cleanup-report.md) — Cleanup of legacy paths and backend alignment.

### WP-07 — Android Architecture & Contract Alignment
- [`07-android-architecture-audit.md`](./archive/07-android-architecture-audit.md) — Android domain model, command lifecycle, and RTDB consumption audit.
- [`07a-android-model-schema-implementation-report.md`](./archive/07a-android-model-schema-implementation-report.md) — Domain model and safe default alignment.
- [`07b-android-command-state-implementation-report.md`](./archive/07b-android-command-state-implementation-report.md) — Observable command lifecycle implementation.
- [`07c-android-client-validation-report.md`](./archive/07c-android-client-validation-report.md) — Client-side input validation alignment.
- [`07d-fcm-token-authority-cleanup-report.md`](./archive/07d-fcm-token-authority-cleanup-report.md) — Migration to canonical user-level FCM token authority.
- [`07e-android-test-contract-verification-report.md`](./archive/07e-android-test-contract-verification-report.md) — Android unit test and contract verification.

### WP-08 — Android UI/UX & Accessibility
- [`08-android-ui-ux-audit.md`](./archive/08-android-ui-ux-audit.md) — Dashboard hierarchy, safety state presentation, and accessibility audit.
- [`08a-safety-state-implementation-report.md`](./archive/08a-safety-state-implementation-report.md) — Safety state precedence and interlock UI.
- [`08b-responsive-dashboard-implementation-report.md`](./archive/08b-responsive-dashboard-implementation-report.md) — Portrait/landscape responsive dashboard layout.
- [`08c-accessibility-implementation-report.md`](./archive/08c-accessibility-implementation-report.md) — Content descriptions, contrast, and touch-target improvements.

### WP-09 / WP-10 — Android Notification System Hardening
- [`09-android-notification-audit.md`](./archive/09-android-notification-audit.md) — Notification delivery, identity, deduplication, and permission UX audit.
- [`10-android-notification-fix-plan.md`](./archive/10-android-notification-fix-plan.md) — Master remediation plan for notification UX.
- [`10a-notification-foundation-implementation-report.md`](./archive/10a-notification-foundation-implementation-report.md) — Core notification infrastructure.
- [`10b-notification-dedup-throttle-implementation-report.md`](./archive/10b-notification-dedup-throttle-implementation-report.md) — Event deduplication and throttling.
- [`10c-notification-channel-implementation-report.md`](./archive/10c-notification-channel-implementation-report.md) — Android notification channels and importance levels.
- [`10d-foreground-fcm-implementation-report.md`](./archive/10d-foreground-fcm-implementation-report.md) — Foreground FCM handling.
- [`10e-notification-tap-routing-implementation-report.md`](./archive/10e-notification-tap-routing-implementation-report.md) — Notification tap deep-link routing.
- [`10f-notification-device-identity-implementation-report.md`](./archive/10f-notification-device-identity-implementation-report.md) — Canonical `metadata.displayName` fallback identity.
- [`10g-notification-policy-separation-report.md`](./archive/10g-notification-policy-separation-report.md) — Separation of `EventRegistry` presentation from Cloud Functions push policy.
- [`10h-notification-permission-ux-implementation-report.md`](./archive/10h-notification-permission-ux-implementation-report.md) — Runtime notification permission UX.
- [`10i-notification-settings-ux-implementation-report.md`](./archive/10i-notification-settings-ux-implementation-report.md) — Notification preferences and settings UX.
