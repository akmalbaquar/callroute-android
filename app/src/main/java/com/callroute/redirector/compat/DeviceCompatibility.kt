package com.callroute.redirector.compat

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.util.Locale

data class CompatibilityReport(
    val isSupported: Boolean,
    val isRoleAvailable: Boolean,
    val isDefaultCallRedirector: Boolean,
    val canOpenNativeRoleDialog: Boolean,
    val statusHeadline: String,
    val statusDetail: String,
    val deviceSummary: String,
    val manufacturerAdvisory: String?
)

object DeviceCompatibility {

    fun inspect(context: Context): CompatibilityReport {
        val manufacturer = Build.MANUFACTURER.orEmpty().trim()
        val brand = Build.BRAND.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        val deviceSummary = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · $manufacturer $model"
        val advisory = detectManufacturerRestriction(manufacturer, brand)

        // 1. Check Android OS version (CallRedirectionService + RoleManager require Android 10 / API 29+).
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return CompatibilityReport(
                isSupported = false,
                isRoleAvailable = false,
                isDefaultCallRedirector = false,
                canOpenNativeRoleDialog = false,
                statusHeadline = "Default Call Redirector: UNSUPPORTED",
                statusDetail = "Android 10 (API 29) or higher is required for CallRedirectionService and RoleManager.ROLE_CALL_REDIRECTION.",
                deviceSummary = deviceSummary,
                manufacturerAdvisory = advisory
            )
        }

        // 2. Check telephony capability (e.g. Wi-Fi only tablets).
        val hasTelephony = context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
        if (!hasTelephony) {
            return CompatibilityReport(
                isSupported = false,
                isRoleAvailable = false,
                isDefaultCallRedirector = false,
                canOpenNativeRoleDialog = false,
                statusHeadline = "Default Call Redirector: UNSUPPORTED",
                statusDetail = "This device does not report cellular telephony support (FEATURE_TELEPHONY).",
                deviceSummary = deviceSummary,
                manufacturerAdvisory = advisory
            )
        }

        // 3. Check RoleManager availability and current default holder state.
        val roleManager = context.getSystemService(Context.ROLE_SERVICE) as? RoleManager
        if (roleManager == null) {
            return CompatibilityReport(
                isSupported = false,
                isRoleAvailable = false,
                isDefaultCallRedirector = false,
                canOpenNativeRoleDialog = false,
                statusHeadline = "Default Call Redirector: UNSUPPORTED",
                statusDetail = "Android RoleManager system service is unavailable on this OS build.",
                deviceSummary = deviceSummary,
                manufacturerAdvisory = advisory
            )
        }

        val roleAvailable = runCatching {
            roleManager.isRoleAvailable(RoleManager.ROLE_CALL_REDIRECTION)
        }.getOrDefault(false)

        if (!roleAvailable) {
            return CompatibilityReport(
                isSupported = false,
                isRoleAvailable = false,
                isDefaultCallRedirector = false,
                canOpenNativeRoleDialog = false,
                statusHeadline = "Default Call Redirector: RESTRICTED",
                statusDetail = "ROLE_CALL_REDIRECTION is unavailable on this device, user profile, or manufacturer ROM (common on Work Profiles, Android Go, or restricted OEM builds).",
                deviceSummary = deviceSummary,
                manufacturerAdvisory = advisory
            )
        }

        val roleHeld = runCatching {
            roleManager.isRoleHeld(RoleManager.ROLE_CALL_REDIRECTION)
        }.getOrDefault(false)

        val roleIntent = createRoleIntent(context)
        val canResolveRoleDialog = roleIntent?.resolveActivity(context.packageManager) != null

        return if (roleHeld) {
            CompatibilityReport(
                isSupported = true,
                isRoleAvailable = true,
                isDefaultCallRedirector = true,
                canOpenNativeRoleDialog = canResolveRoleDialog,
                statusHeadline = "Default Call Redirector: YES (Active)",
                statusDetail = "Granted once via RoleManager. Subsequent eligible outgoing calls from your stock Phone app will redirect automatically with confirmFirst = false.",
                deviceSummary = deviceSummary,
                manufacturerAdvisory = advisory
            )
        } else {
            CompatibilityReport(
                isSupported = true,
                isRoleAvailable = true,
                isDefaultCallRedirector = false,
                canOpenNativeRoleDialog = canResolveRoleDialog,
                statusHeadline = "Default Call Redirector: NO (Not Set)",
                statusDetail = if (canResolveRoleDialog) {
                    "Tap 'Set as Default Call Redirector' once to approve Android's native system dialog."
                } else {
                    "This manufacturer ROM does not resolve the direct role prompt. Open Default Apps settings to select this app as Call redirecting app."
                },
                deviceSummary = deviceSummary,
                manufacturerAdvisory = advisory
            )
        }
    }

    fun createRoleIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val roleManager = context.getSystemService(Context.ROLE_SERVICE) as? RoleManager ?: return null
        if (!roleManager.isRoleAvailable(RoleManager.ROLE_CALL_REDIRECTION)) return null
        return runCatching {
            roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_REDIRECTION)
        }.getOrNull()
    }

    private fun detectManufacturerRestriction(manufacturer: String, brand: String): String? {
        val key = "$manufacturer $brand".lowercase(Locale.US)
        return when {
            key.contains("xiaomi") || key.contains("redmi") || key.contains("poco") ->
                "OEM notice (Xiaomi / MIUI / HyperOS): Disable battery restrictions and allow background autostart so Android Telecom binds within its 5-second timeout. Some MIUI/HyperOS builds may still enforce an OEM call confirmation prompt."
            key.contains("samsung") ->
                "OEM notice (Samsung One UI): Keep this app excluded from Sleeping Apps in Battery settings so CallRedirectionService binds reliably. One UI preserves stock Phone calling and SIM selection."
            key.contains("oppo") || key.contains("realme") || key.contains("oneplus") ->
                "OEM notice (ColorOS / OxygenOS): Some builds restrict background service binding or still show a confirmation prompt despite confirmFirst = false. Set battery usage to Unrestricted if redirects time out."
            key.contains("huawei") || key.contains("honor") ->
                "OEM notice (EMUI / MagicOS): Certain Huawei/Honor ROMs restrict third-party CallRedirectionService roles or hide the default call redirecting app selector."
            key.contains("vivo") || key.contains("iqoo") ->
                "OEM notice (Funtouch / OriginOS): Some Vivo builds require enabling background app launch and may override confirmFirst = false on carrier calls."
            else -> null
        }
    }
}
