# SmartFlow UI/UX Backlog (Post-MVP Polish)

Lightweight tracker for observed UI/UX, error-feedback, and interaction issues discovered during live device testing and audits. Keep entries concrete with file paths, observed behavior, and expected behavior.

---

## Active Issues

### 1. Silent Google Sign-In Failures (No User Feedback)
- **Where**: `app/src/main/java/com/smartflow/presentation/LoginScreen.kt` (lines 34–48, 130–141)
- **Observed**: When `SignInHubActivity` returns `RESULT_CANCELED` on errors such as `ApiException` code `10` (`DEVELOPER_ERROR` / unregistered SHA-1) or `7` (`NETWORK_ERROR`), line 35 (`if (result.resultCode != Activity.RESULT_OK) return@...`) exits silently with no error message and no log entry. Also does not clear previous `error` or show a loading indicator while the Google Sign-In sheet opens.
- **Expected**: Inspect `GoogleSignIn.getSignedInAccountFromIntent(result.data)` even on non-`RESULT_OK` results, distinguish explicit user cancellation (`SIGN_IN_CANCELLED` / `12501`) from real failures (`DEVELOPER_ERROR`, `NETWORK_ERROR`, etc.), log the status code, and surface a clear, actionable message to the user. (Long-term: migrate from deprecated `GoogleSignIn` to Android Credential Manager.)

### 2. Success Message Styled as Error on Account Creation
- **Where**: `app/src/main/java/com/smartflow/presentation/LoginScreen.kt` (lines 84–87, 123)
- **Observed**: `"Account created. Verify your email, then sign in."` is stored in `error` and rendered in red (`MaterialTheme.colorScheme.error`).
- **Expected**: Separate `infoMessage` / `successMessage` state styled with primary/neutral surface styling so positive confirmation isn't displayed as an error.

### 3. Bottom-Nav Tabs Showing Top-Bar Back Arrows
- **Where**: `app/src/main/java/com/smartflow/presentation/NotificationsScreen.kt`, `app/src/main/java/com/smartflow/presentation/SettingsScreen.kt`
- **Observed**: Top-level bottom navigation destinations render back arrows in their top app bar, which conflicts with standard Material 3 bottom-navigation hierarchy.
- **Expected**: Omit the back arrow on top-level bottom-nav tabs; keep back navigation only for child routes (`dashboard/{deviceId}`, `notification_settings`, `account`, `device_ownership/{deviceId}`, `provisioning`).

### 4. Notification List Category Icon Mapping Mismatch
- **Where**: `app/src/main/java/com/smartflow/presentation/NotificationsScreen.kt` vs `app/src/main/java/com/smartflow/domain/EventRegistry.kt`
- **Observed**: `NotificationsScreen` switches icon selection on `"PUMP"` / `"SYSTEM"` / `"NETWORK"`, while `EventRegistry` produces human-readable categories (`"Pump Controller"`, `"Sensors"`, `"Safety System"`, `"System"`), causing most notifications to fall back to the default icon.
- **Expected**: Match on canonical category constants/enums shared between `EventRegistry` and `NotificationsScreen`.

### 5. Misleading Provisioning Error Copy When BLE Token/Device ID Missing
- **Where**: `app/src/main/java/com/smartflow/viewmodel/ProvisioningViewModel.kt`
- **Observed**: When BLE `get_token` hasn't returned a pairing proof or `device_id`, the UI can surface a generic `"Sign in..."` error message instead of explaining that the device pairing token wasn't received over BLE.
- **Expected**: Separate auth-state errors from BLE pairing-token errors with specific recovery instructions ("Reconnect to device over Bluetooth and retry").

### 6. ConfigBottomSheet Corner Clipping & Repeated "BYPASS" Label
- **Where**: `app/src/main/java/com/smartflow/presentation/components/ConfigBottomSheet.kt`
- **Observed**: Top rounded sheet corners slightly clip the leading `"M"` of `"Maintenance Overrides"` on scrolled content, and maintenance card headers read `"BYPASS LEVEL SENSOR BYPASSED"` / `"BYPASS FLOW SENSOR BYPASSED"`.
- **Expected**: Add top content padding inside the modal sheet so headers never clip against the sheet radius, and simplify card titles to `"Level sensor bypassed"` / `"Flow sensor bypassed"`.
