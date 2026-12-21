# SmartFlow UI/UX Backlog (Post-MVP Polish)

Lightweight tracker for observed UI/UX, error-feedback, and interaction issues discovered during live device testing and audits.

---

## Resolved (Track 1)

1. **Silent Google Sign-In failures** (`LoginScreen.kt`) — Fixed: now inspects `ApiException` on non-`RESULT_OK` results, ignores explicit user cancel (`12501`), surfaces clear status-code errors, and shows loading state.
2. **Account creation confirmation styled as red error** (`LoginScreen.kt`) — Fixed: separated `infoMessage` (primary color) from `error` (error color).
3. **Bottom-nav tabs showing top-bar back arrows** (`NotificationsScreen.kt`, `SettingsScreen.kt`) — Fixed: `showBackButton = false` on top-level bottom-nav tabs.
4. **Notification list category icon mapping mismatch** (`NotificationsScreen.kt`) — Fixed: maps both `EventRegistry` display categories (`Pump Controller`, `Safety System`, `Sensors`, `System`) and raw firmware codes.
5. **Misleading provisioning error when BLE token missing** (`ProvisioningViewModel.kt`) — Fixed: surfaces a specific Bluetooth pairing-token recovery message.
6. **Repeated `"BYPASS ... BYPASSED"` label in `ConfigBottomSheet`** (`ConfigBottomSheet.kt`) — Fixed: simplified override titles to `"Level sensor"` / `"Flow sensor"`.

---

## Future Polish
- Migrate deprecated `GoogleSignIn` API (`LoginScreen.kt`) to Android Credential Manager.
