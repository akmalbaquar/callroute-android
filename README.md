# CallRoute Redirector

Android `CallRedirectionService` app configured for **automatic silent call redirection** (`confirmFirst = false`) without replacing the default Phone/Dialer app.

- **Package**: `com.callroute.redirector`
- **Min SDK / Target SDK**: API 29 (Android 10) – API 35
- **Default Redirect Target**: `+18005550199`
- **Automatic Redirection Default**: ON
- **Confirmation Popup**: Suppressed (`confirmFirst = false`)
- **SIM / PhoneAccount**: Preserved via `initialPhoneAccount`
- **Safety Guards**: Emergency calls (`TelephonyManager.isEmergencyNumber` + fallback) and recursive loop targets always call `placeCallUnmodified()`
- **Persistence**: ON/OFF toggle and target number saved in `SharedPreferences` across device restarts (no root or ADB required)

## Option 1: Build APK in the Cloud (No Android Studio Required)

1. Create a new GitHub repository and upload all extracted files from this ZIP (keeping `.github/workflows/build-apk.yml`).
2. Open the **Actions** tab in GitHub.
3. Click the **Build Android APK** workflow run (or click **Run workflow**).
4. Once finished (~2 minutes), download the **callroute-redirector-debug-apk** artifact containing `app-debug.apk`.

## Option 2: Build APK Locally with Android Studio

1. Open this extracted folder in **Android Studio** (Ladybug or newer).
2. Wait for Gradle sync to finish.
3. Select **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
4. Grab the output APK at `app/build/outputs/apk/debug/app-debug.apk`.

## Activating on Your Android 10–15 Device

1. Install and launch **CallRoute Redirector** (no root or ADB needed).
2. Tap **Set as Default Call Redirector** once and approve Android's native `RoleManager.ROLE_CALL_REDIRECTION` dialog.
3. Confirm the status reads **Default Call Redirector: YES (Active)** and review any manufacturer compatibility notices shown in the app.
4. Place a call from your existing system Phone app — eligible outgoing calls redirect automatically to your configured test number (`confirmFirst = false`) while preserving SIM selection and excluding emergency calls.
