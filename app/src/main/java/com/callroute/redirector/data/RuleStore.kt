package com.callroute.redirector.data

import android.content.Context
import com.callroute.redirector.model.CallLogEntry
import com.callroute.redirector.model.ConfirmMode
import com.callroute.redirector.model.MatchType
import com.callroute.redirector.model.RedirectionRule
import com.callroute.redirector.model.RuleAction
import org.json.JSONArray
import org.json.JSONObject

class RuleStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isAutoRedirectEnabled(): Boolean {
        return prefs.getBoolean(KEY_AUTO_REDIRECT_ENABLED, DEFAULT_AUTO_REDIRECT_ENABLED)
    }

    fun setAutoRedirectEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_REDIRECT_ENABLED, enabled).commit()
    }

    fun getAutoRedirectNumber(): String {
        return prefs.getString(KEY_AUTO_REDIRECT_NUMBER, DEFAULT_AUTO_REDIRECT_NUMBER)
            ?: DEFAULT_AUTO_REDIRECT_NUMBER
    }

    fun setAutoRedirectNumber(number: String) {
        prefs.edit().putString(KEY_AUTO_REDIRECT_NUMBER, number.trim()).commit()
    }

    fun isUseAdvancedRulesFirst(): Boolean {
        return prefs.getBoolean(KEY_USE_ADVANCED_RULES_FIRST, DEFAULT_USE_ADVANCED_RULES_FIRST)
    }

    fun setUseAdvancedRulesFirst(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_USE_ADVANCED_RULES_FIRST, enabled).commit()
    }

    fun loadRules(): List<RedirectionRule> {
        val raw = prefs.getString(KEY_RULES, null) ?: return defaultSeedRules().also { saveRules(it) }
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        RedirectionRule(
                            id = obj.optString("id", "rule-$i"),
                            name = obj.optString("name", "Rule ${i + 1}"),
                            enabled = obj.optBoolean("enabled", true),
                            matchType = MatchType.valueOf(obj.optString("matchType", "PREFIX")),
                            pattern = obj.optString("pattern", ""),
                            action = RuleAction.valueOf(obj.optString("action", "REDIRECT")),
                            replacement = obj.optString("replacement", ""),
                            stripMatchedPrefix = obj.optBoolean("stripMatchedPrefix", false),
                            confirmMode = ConfirmMode.valueOf(obj.optString("confirmMode", "NEVER")),
                            notes = obj.optString("notes", "")
                        )
                    )
                }
            }
        }.getOrElse { defaultSeedRules() }
    }

    fun saveRules(rules: List<RedirectionRule>) {
        val array = JSONArray()
        rules.forEach { rule ->
            array.put(
                JSONObject().apply {
                    put("id", rule.id)
                    put("name", rule.name)
                    put("enabled", rule.enabled)
                    put("matchType", rule.matchType.name)
                    put("pattern", rule.pattern)
                    put("action", rule.action.name)
                    put("replacement", rule.replacement)
                    put("stripMatchedPrefix", rule.stripMatchedPrefix)
                    put("confirmMode", rule.confirmMode.name)
                    put("notes", rule.notes)
                }
            )
        }
        prefs.edit().putString(KEY_RULES, array.toString()).commit()
    }

    fun appendLog(dialed: String, outcome: String, ruleName: String) {
        val existing = loadLogs().toMutableList()
        existing.add(0, CallLogEntry(System.currentTimeMillis(), dialed, outcome, ruleName))
        val trimmed = existing.take(MAX_LOGS)
        val array = JSONArray()
        trimmed.forEach { entry ->
            array.put(
                JSONObject().apply {
                    put("timestamp", entry.timestamp)
                    put("dialedNumber", entry.dialedNumber)
                    put("outcome", entry.outcome)
                    put("ruleName", entry.ruleName)
                }
            )
        }
        prefs.edit().putString(KEY_LOGS, array.toString()).apply()
    }

    fun loadLogs(): List<CallLogEntry> {
        val raw = prefs.getString(KEY_LOGS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        CallLogEntry(
                            timestamp = obj.optLong("timestamp", 0L),
                            dialedNumber = obj.optString("dialedNumber", ""),
                            outcome = obj.optString("outcome", ""),
                            ruleName = obj.optString("ruleName", "")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun clearLogs() {
        prefs.edit().remove(KEY_LOGS).apply()
    }

    private fun defaultSeedRules(): List<RedirectionRule> = listOf(
        RedirectionRule(
            id = "rule-intl-gateway",
            name = "International Prefix Gateway",
            enabled = true,
            matchType = MatchType.PREFIX,
            pattern = "00",
            action = RuleAction.REDIRECT,
            replacement = "+18005550199,",
            stripMatchedPrefix = true,
            confirmMode = ConfirmMode.INTERACTIVE,
            notes = "Routes 00-prefixed international dials through a calling gateway with DTMF pause."
        ),
        RedirectionRule(
            id = "rule-shortcode-voip",
            name = "Carrier Support Shortcode",
            enabled = true,
            matchType = MatchType.EXACT,
            pattern = "*611",
            action = RuleAction.REDIRECT,
            replacement = "+18005550142",
            stripMatchedPrefix = false,
            confirmMode = ConfirmMode.ALWAYS,
            notes = "Redirects carrier *611 dials to the internal IT helpdesk line with confirmation."
        ),
        RedirectionRule(
            id = "rule-premium-block",
            name = "Block 1-900 Premium Lines",
            enabled = true,
            matchType = MatchType.PREFIX,
            pattern = "+1900",
            action = RuleAction.CANCEL,
            replacement = "",
            stripMatchedPrefix = false,
            confirmMode = ConfirmMode.NEVER,
            notes = "Cancels outgoing calls to premium-rate +1900 numbers via cancelCall()."
        ),
        RedirectionRule(
            id = "rule-office-direct",
            name = "Allow Direct Internal Extension",
            enabled = true,
            matchType = MatchType.REGEX,
            pattern = "^\\+155501[0-9]{2}\$",
            action = RuleAction.UNMODIFIED,
            replacement = "",
            stripMatchedPrefix = false,
            confirmMode = ConfirmMode.NEVER,
            notes = "Lets internal office test lines pass through unmodified."
        )
    )

    companion object {
        private const val PREFS_NAME = "callroute_prefs"
        private const val KEY_AUTO_REDIRECT_ENABLED = "auto_redirect_enabled"
        private const val KEY_AUTO_REDIRECT_NUMBER = "auto_redirect_number"
        private const val KEY_USE_ADVANCED_RULES_FIRST = "use_advanced_rules_first"
        private const val KEY_RULES = "redirection_rules_json"
        private const val KEY_LOGS = "redirection_logs_json"
        private const val MAX_LOGS = 40

        private const val DEFAULT_AUTO_REDIRECT_ENABLED = true
        private const val DEFAULT_AUTO_REDIRECT_NUMBER = "+18005550199"
        private const val DEFAULT_USE_ADVANCED_RULES_FIRST = false
    }
}
