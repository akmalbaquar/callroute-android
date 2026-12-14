package com.callroute.redirector

import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.Context
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.callroute.redirector.data.RuleStore
import com.callroute.redirector.domain.RedirectionDecision
import com.callroute.redirector.domain.RuleEngine
import com.callroute.redirector.model.ConfirmMode
import com.callroute.redirector.model.MatchType
import com.callroute.redirector.model.RedirectionRule
import com.callroute.redirector.model.RuleAction
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class MainActivity : AppCompatActivity() {

    private lateinit var store: RuleStore
    private lateinit var roleStatusText: TextView
    private lateinit var requestRoleButton: Button
    private lateinit var rulesContainer: LinearLayout
    private lateinit var logsContainer: LinearLayout
    private lateinit var testResultText: TextView

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshRoleStatus()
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
            setPadding(dp(20), dp(24), dp(20), dp(32))
        }

        val title = TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
        }
        root.addView(title)

        val subtitle = TextView(this).apply {
            text = "Android CallRedirectionService (API 29+)"
            textSize = 13f
            setPadding(0, dp(4), 0, dp(16))
        }
        root.addView(subtitle)

        // Role status section
        roleStatusText = TextView(this).apply {
            textSize = 14f
            setPadding(0, dp(4), 0, dp(8))
        }
        root.addView(roleStatusText)

        requestRoleButton = Button(this).apply {
            text = "Set as Default Call Redirection App"
            setOnClickListener { requestCallRedirectionRole() }
        }
        root.addView(requestRoleButton)

        // Dry-run tester section
        val testerHeading = TextView(this).apply {
            text = "Test a Dialed Number"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(24), 0, dp(8))
        }
        root.addView(testerHeading)

        val testRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val testInput = EditText(this).apply {
            hint = "e.g. 00442079460123 or *611"
            inputType = InputType.TYPE_CLASS_PHONE
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val testButton = Button(this).apply {
            text = "Test"
            setOnClickListener {
                val input = testInput.text.toString()
                val decision = RuleEngine.evaluate(
                    dialedNumber = input,
                    rules = store.loadRules(),
                    allowInteractiveResponse = true,
                    bypassEmergencyNumbers = true
                )
                testResultText.text = when (decision) {
                    is RedirectionDecision.Redirect ->
                        "redirectCall -> ${decision.targetNumber} (confirmFirst=${decision.confirmFirst}) via ${decision.ruleName}"
                    is RedirectionDecision.Cancel ->
                        "cancelCall() via ${decision.ruleName}"
                    is RedirectionDecision.Unmodified ->
                        "placeCallUnmodified() (${decision.ruleName ?: "No rule matched"})"
                }
            }
        }
        testRow.addView(testInput)
        testRow.addView(testButton)
        root.addView(testRow)

        testResultText = TextView(this).apply {
            text = "Enter a number above to preview CallRedirectionService routing."
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setPadding(0, dp(8), 0, dp(16))
        }
        root.addView(testResultText)

        // Rules section
        val rulesHeaderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(8))
        }
        val rulesHeading = TextView(this).apply {
            text = "Redirection Rules"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val addRuleButton = Button(this).apply {
            text = "Add Rule"
            setOnClickListener { showAddRuleDialog() }
        }
        rulesHeaderRow.addView(rulesHeading)
        rulesHeaderRow.addView(addRuleButton)
        root.addView(rulesHeaderRow)

        rulesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(rulesContainer)

        // Recent call logs section
        val logsHeaderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(24), 0, dp(8))
        }
        val logsHeading = TextView(this).apply {
            text = "Recent Telecom Events"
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
        refreshRoleStatus()
        refreshRules()
        refreshLogs()
    }

    private fun refreshRoleStatus() {
        val roleManager = getSystemService(Context.ROLE_SERVICE) as RoleManager
        val available = roleManager.isRoleAvailable(RoleManager.ROLE_CALL_REDIRECTION)
        val held = roleManager.isRoleHeld(RoleManager.ROLE_CALL_REDIRECTION)

        roleStatusText.text = when {
            !available -> "Status: ROLE_CALL_REDIRECTION is not available on this device."
            held -> "Status: Active — this app holds ROLE_CALL_REDIRECTION."
            else -> "Status: Inactive — grant ROLE_CALL_REDIRECTION so Android binds this service."
        }
        requestRoleButton.isEnabled = available && !held
    }

    private fun requestCallRedirectionRole() {
        val roleManager = getSystemService(Context.ROLE_SERVICE) as RoleManager
        if (roleManager.isRoleAvailable(RoleManager.ROLE_CALL_REDIRECTION)) {
            val intent = roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_REDIRECTION)
            roleLauncher.launch(intent)
        } else {
            Toast.makeText(this, "Call Redirection role unavailable on this device.", Toast.LENGTH_LONG).show()
        }
    }

    private fun refreshRules() {
        val density = resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()

        rulesContainer.removeAllViews()
        val rules = store.loadRules()

        if (rules.isEmpty()) {
            rulesContainer.addView(
                TextView(this).apply {
                    text = "No rules configured. All outgoing calls will place unmodified."
                    setPadding(0, dp(8), 0, dp(8))
                }
            )
            return
        }

        rules.forEachIndexed { index, rule ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(10), 0, dp(10))
            }

            val details = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            details.addView(
                TextView(this).apply {
                    text = rule.name
                    textSize = 14f
                    setTypeface(null, Typeface.BOLD)
                }
            )
            val summary = when (rule.action) {
                RuleAction.REDIRECT -> "${rule.matchType.name} '${rule.pattern}' -> ${rule.replacement}"
                RuleAction.CANCEL -> "${rule.matchType.name} '${rule.pattern}' -> cancelCall()"
                RuleAction.UNMODIFIED -> "${rule.matchType.name} '${rule.pattern}' -> placeCallUnmodified()"
            }
            details.addView(
                TextView(this).apply {
                    text = summary
                    textSize = 12f
                    typeface = Typeface.MONOSPACE
                }
            )

            val toggle = Switch(this).apply {
                isChecked = rule.enabled
                setOnCheckedChangeListener { _, isChecked ->
                    val updated = store.loadRules().toMutableList()
                    updated[index] = updated[index].copy(enabled = isChecked)
                    store.saveRules(updated)
                }
            }

            row.addView(details)
            row.addView(toggle)
            row.setOnLongClickListener {
                AlertDialog.Builder(this)
                    .setTitle("Delete rule?")
                    .setMessage("Remove '${rule.name}' from redirection rules?")
                    .setPositiveButton("Delete") { _, _ ->
                        val updated = store.loadRules().filterNot { it.id == rule.id }
                        store.saveRules(updated)
                        refreshRules()
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
                true
            }
            rulesContainer.addView(row)
        }
    }

    private fun showAddRuleDialog() {
        val density = resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()

        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
        }

        val nameInput = EditText(this).apply { hint = "Rule name (e.g. UK Gateway)" }
        val matchSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                MatchType.values().map { it.name }
            )
        }
        val patternInput = EditText(this).apply { hint = "Pattern (e.g. 0044 or *611)" }
        val actionSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                RuleAction.values().map { it.name }
            )
        }
        val targetInput = EditText(this).apply { hint = "Replacement number or prefix" }
        val stripPrefix = CheckBox(this).apply { text = "Strip matched prefix before prepending" }

        form.addView(nameInput)
        form.addView(matchSpinner)
        form.addView(patternInput)
        form.addView(actionSpinner)
        form.addView(targetInput)
        form.addView(stripPrefix)

        AlertDialog.Builder(this)
            .setTitle("Add Redirection Rule")
            .setView(form)
            .setPositiveButton("Save") { _, _ ->
                val newRule = RedirectionRule(
                    id = UUID.randomUUID().toString(),
                    name = nameInput.text.toString().ifBlank { "Custom Rule" },
                    enabled = true,
                    matchType = MatchType.valueOf(matchSpinner.selectedItem.toString()),
                    pattern = patternInput.text.toString().trim(),
                    action = RuleAction.valueOf(actionSpinner.selectedItem.toString()),
                    replacement = targetInput.text.toString().trim(),
                    stripMatchedPrefix = stripPrefix.isChecked,
                    confirmMode = ConfirmMode.INTERACTIVE
                )
                val updated = store.loadRules() + newRule
                store.saveRules(updated)
                refreshRules()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun refreshLogs() {
        val density = resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()

        logsContainer.removeAllViews()
        val logs = store.loadLogs()
        if (logs.isEmpty()) {
            logsContainer.addView(
                TextView(this).apply {
                    text = "No calls intercepted yet. Place a call from the default Phone app after granting the role."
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
