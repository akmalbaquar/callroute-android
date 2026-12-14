# CallRoute Redirector

Android `CallRedirectionService` implementation based on the official Android Telecom guide:
https://developer.android.com/develop/connectivity/telecom/dialer-app/redirect-a-call

- **Package**: `com.callroute.redirector`
- **Min SDK**: API 29 (Android 10+)
- **Target SDK**: API 35
- **Emergency Number Bypass**: Enabled

## Option 1: Build APK in the Cloud (No Android Studio Required)

1. Create a new GitHub repository and upload all extracted files from this ZIP (keeping `.github/workflows/build-apk.yml`).
2. Open the **Actions** tab in GitHub.
3. Click the **Build Android APK** workflow run (or click **Run workflow**).
4. Once finished (~2 minutes), download the **callroute-redirector-debug-apk** artifact containing `app-debug.apk`.

## Option 2: Build APK Locally with Android Studio

1. Open this extracted folder in **Android Studio** (Ladybug or newer).
2. Wait for Gradle sync to finish.
3. Select **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
4. Grab the output APK at `app/build/outputs/apk/debug/app-debug.apk`, or install via ADB:
   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

## Activating Call Redirection on Your Android Device

1. Install and launch **CallRoute Redirector**.
2. Tap **Set as Default Call Redirection App** and confirm the system `RoleManager.ROLE_CALL_REDIRECTION` prompt.
3. Place a call from the stock Phone app — Telecom will bind `CallRouteRedirectionService.onPlaceCall()` automatically.
