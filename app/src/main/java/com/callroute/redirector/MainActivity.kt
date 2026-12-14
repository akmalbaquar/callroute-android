package com.callroute.redirector

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.callroute.redirector.compat.DeviceCompatibility
import com.callroute.redirector.data.RuleStore
import com.callroute.redirector.domain.RedirectionDecision
import com.callroute.redirector.domain.RuleEngine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var store: RuleStore
    private lateinit var defaultStatusHeadline: TextView
    private lateinit var defaultStatusDetail: TextView
    private lateinit var setDefaultButton: Button
    private lateinit var openDefaultAppsButton: Button
    private lateinit var deviceSummaryText: TextView
    private lateinit var oemAdvisoryText: TextView
    private lateinit var autoToggleSwitch: Switch
    private lateinit var targetNumberInput: EditText
    private lateinit var advancedRulesCheckbox: CheckBox
    private lateinit var logsContainer: LinearLayout
    private lateinit var testResultText: TextView

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        refreshCompatibilityAndRole()
        val report = DeviceCompatibility.inspect(this)
        if (report.isDefaultCallRedirector) {
            Toast.makeText(
                this,
                "CallRoute Redirector is now your default call redirector.",
                Toast.LENGTH_SHORT
            ).show()
        } else if (result.resultCode == Activity.RESULT_CANCELED) {
            Toast.makeText(
                this,
                "Role approval was cancelled. Grant it once to enable automatic redirection.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = RuleStore(this)
        setContentView(buildRootView())
        refreshAll()
    }

    override fun onResume() {
        super.onResume()
        refreshAll()
    }

    private fun buildRootView(): ScrollView {
        val density = resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()

        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(36))
        }

        val title = TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
        }
        root.addView(title)

        val subtitle = TextView(this).apply {
            text = "Native CallRedirectionService · Keeps system Phone app · confirmFirst = false"
            textSize = 13f
            setPadding(0, dp(4), 0, dp(16))
        }
        root.addView(subtitle)

        // 1. Default Call Redirector Status & One-Time Native Role Approval
        defaultStatusHeadline = TextView(this).apply {
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(4))
        }
        root.addView(defaultStatusHeadline)

        defaultStatusDetail = TextView(this).apply {
            textSize = 13f
            setPadding(0, 0, 0, dp(10))
        }
        root.addView(defaultStatusDetail)

        setDefaultButton = Button(this).apply {
            text = "Set as Default Call Redirector"
            setOnClickListener { launchNativeRoleApproval() }
        }
        root.addView(setDefaultButton)

        openDefaultAppsButton = Button(this).apply {
            text = "Open Android Default Apps Settings"
            visibility = View.GONE
            setOnClickListener { openDefaultAppsFallback() }
        }
        root.addView(openDefaultAppsButton)

        // 2. Device & Manufacturer Compatibility Diagnostics
        val compatHeading = TextView(this).apply {
            text = "Device & OS Compatibility"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(20), 0, dp(4))
        }
        root.addView(compatHeading)

        deviceSummaryText = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setPadding(0, 0, 0, dp(6))
        }
        root.addView(deviceSummaryText)

        oemAdvisoryText = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#B45309"))
            visibility = View.GONE
            setPadding(0, 0, 0, dp(8))
        }
        root.addView(oemAdvisoryText)

        // 3. Automatic Redirection ON/OFF Toggle & Test Number Configuration
        val configHeading = TextView(this).apply {
            text = "Automatic Redirection"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(20), 0, dp(8))
        }
        root.addView(configHeading)

        autoToggleSwitch = Switch(this).apply {
            text = "Enable automatic redirection (confirmFirst = false)"
            textSize = 15f
            isChecked = store.isAutoRedirectEnabled()
            setPadding(0, dp(6), 0, dp(12))
            setOnCheckedChangeListener { _, isChecked ->
                store.setAutoRedirectEnabled(isChecked)
                val status = if (isChecked) "ON" else "OFF"
                Toast.makeText(this@MainActivity, "Automatic redirection: $status", Toast.LENGTH_SHORT).show()
            }
        }
        root.addView(autoToggleSwitch)

        val targetLabel = TextView(this).apply {
            text = "Configured test phone number (persisted across restarts)"
            textSize = 13f
            setPadding(0, dp(4), 0, dp(4))
        }
        root.addView(targetLabel)

        val targetRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        targetNumberInput = EditText(this).apply {
            hint = "+18005550199"
            inputType = InputType.TYPE_CLASS_PHONE
            setText(store.getAutoRedirectNumber())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val saveTargetButton = Button(this).apply {
            text = "Save"
            setOnClickListener {
                val value = RuleEngine.normalize(targetNumberInput.text.toString())
                if (value.isEmpty()) {
                    Toast.makeText(this@MainActivity, "Enter a phone number first.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (RuleEngine.isEmergency(value)) {
                    Toast.makeText(this@MainActivity, "Emergency numbers cannot be used as a redirect target.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                store.setAutoRedirectNumber(value)
                targetNumberInput.setText(value)
                Toast.makeText(this@MainActivity, "Saved redirect target: $value", Toast.LENGTH_SHORT).show()
            }
        }
        targetRow.addView(targetNumberInput)
        targetRow.addView(saveTargetButton)
        root.addView(targetRow)

        advancedRulesCheckbox = CheckBox(this).apply {
            text = "Evaluate custom pattern rules before default target"
            isChecked = store.isUseAdvancedRulesFirst()
            setPadding(0, dp(8), 0, dp(8))
            setOnCheckedChangeListener { _, isChecked ->
                store.setUseAdvancedRulesFirst(isChecked)
            }
        }
        root.addView(advancedRulesCheckbox)

        val safetyNote = TextView(this).apply {
            text = "Safety: Original SIM/PhoneAccount is preserved. Emergency numbers and recursive target calls always pass unmodified. Your system Phone app remains unchanged."
            textSize = 12f
            setPadding(0, dp(4), 0, dp(12))
        }
        root.addView(safetyNote)

        // 4. Dry-run tester
        val testerHeading = TextView(this).apply {
            text = "Dry-Run Number Test"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(16), 0, dp(8))
        }
        root.addView(testerHeading)

        val testRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val testInput = EditText(this).apply {
            hint = "Enter any number (e.g. +14155550100 or 911)"
            inputType = InputType.TYPE_CLASS_PHONE
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val testButton = Button(this).apply {
            text = "Test"
            setOnClickListener {
                val input = testInput.text.toString()
                val decision = RuleEngine.evaluate(
                    dialedNumber = input,
                    autoRedirectEnabled = store.isAutoRedirectEnabled(),
                    autoRedirectNumber = store.getAutoRedirectNumber(),
                    useAdvancedRulesFirst = store.isUseAdvancedRulesFirst(),
                    rules = store.loadRules()
                )
                testResultText.text = when (decision) {
                    is RedirectionDecision.Redirect ->
                        "redirectCall(tel:${decision.targetNumber}, initialPhoneAccount, confirmFirst = false) [${decision.ruleName}]"
                    is RedirectionDecision.Cancel ->
                        "cancelCall() [${decision.ruleName}]"
                    is RedirectionDecision.Unmodified ->
                        "placeCallUnmodified() [${decision.ruleName ?: "Default"}]"
                }
            }
        }
        testRow.addView(testInput)
        testRow.addView(testButton)
        root.addView(testRow)

        testResultText = TextView(this).apply {
            text = "Enter a number above to verify routing before placing a live call."
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(8), 0, dp(16))
        }
        root.addView(testResultText)

        // 5. Recent Telecom events
        val logsHeaderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(8))
        }
        val logsHeading = TextView(this).apply {
            text = "Recent Redirection Log"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val clearLogsButton = Button(this).apply {
            text = "Clear"
            setOnClickListener {
                store.clearLogs()
                refreshLogs()
            }
        }
        logsHeaderRow.addView(logsHeading)
        logsHeaderRow.addView(clearLogsButton)
        root.addView(logsHeaderRow)

        logsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(logsContainer)

        scroll.addView(root)
        return scroll
    }

    private fun refreshAll() {
        refreshCompatibilityAndRole()
        autoToggleSwitch.isChecked = store.isAutoRedirectEnabled()
        targetNumberInput.setText(store.getAutoRedirectNumber())
        advancedRulesCheckbox.isChecked = store.isUseAdvancedRulesFirst()
        refreshLogs()
    }

    private fun refreshCompatibilityAndRole() {
        val report = DeviceCompatibility.inspect(this)

        defaultStatusHeadline.text = report.statusHeadline
        defaultStatusHeadline.setTextColor(
            when {
                !report.isSupported -> Color.parseColor("#B91C1C")
                report.isDefaultCallRedirector -> Color.parseColor("#15803D")
                else -> Color.parseColor("#B45309")
            }
        )
        defaultStatusDetail.text = report.statusDetail
        deviceSummaryText.text = report.deviceSummary

        if (report.manufacturerAdvisory != null) {
            oemAdvisoryText.text = report.manufacturerAdvisory
            oemAdvisoryText.visibility = View.VISIBLE
        } else {
            oemAdvisoryText.visibility = View.GONE
        }

        setDefaultButton.isEnabled = report.isSupported && !report.isDefaultCallRedirector
        setDefaultButton.text = if (report.isDefaultCallRedirector) {
            "Default Call Redirector Active"
        } else {
            "Set as Default Call Redirector"
        }

        val showFallback = !report.isDefaultCallRedirector && (
            (report.isSupported && !report.canOpenNativeRoleDialog) ||
            report.manufacturerAdvisory != null
        )
        openDefaultAppsButton.visibility = if (showFallback) View.VISIBLE else View.GONE
    }

    private fun launchNativeRoleApproval() {
        val report = DeviceCompatibility.inspect(this)
        if (!report.isSupported) {
            Toast.makeText(this, report.statusDetail, Toast.LENGTH_LONG).show()
            return
        }

        val roleIntent = DeviceCompatibility.createRoleIntent(this)
        if (roleIntent != null && report.canOpenNativeRoleDialog) {
            runCatching {
                roleLauncher.launch(roleIntent)
            }.onFailure {
                openDefaultAppsFallback()
            }
        } else {
            openDefaultAppsFallback()
        }
    }

    private fun openDefaultAppsFallback() {
        runCatching {
            startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        }.onFailure {
            Toast.makeText(
                this,
                "Open Android Settings > Apps > Default apps > Call redirecting app.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun refreshLogs() {
        val density = resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()

        logsContainer.removeAllViews()
        val logs = store.loadLogs()
        if (logs.isEmpty()) {
            logsContainer.addView(
                TextView(this).apply {
                    text = "No calls intercepted yet. Place a call from your normal Phone app after granting the role."
                    textSize = 13f
                    setPadding(0, dp(8), 0, dp(8))
                }
            )
            return
        }

        val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        logs.forEach { entry ->
            logsContainer.addView(
                TextView(this).apply {
                    val time = fmt.format(Date(entry.timestamp))
                    text = "$time  ${entry.dialedNumber}  ->  ${entry.outcome}  (${entry.ruleName})"
                    textSize = 12f
                    typeface = Typeface.MONOSPACE
                    setPadding(0, dp(4), 0, dp(4))
                }
            )
        }
    }
}
