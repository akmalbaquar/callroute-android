package com.callroute.redirector.domain

import com.callroute.redirector.model.ConfirmMode
import com.callroute.redirector.model.MatchType
import com.callroute.redirector.model.RedirectionRule
import com.callroute.redirector.model.RuleAction

sealed class RedirectionDecision {
    data class Redirect(
        val targetNumber: String,
        val confirmFirst: Boolean,
        val ruleName: String
    ) : RedirectionDecision()

    data class Cancel(val ruleName: String) : RedirectionDecision()

    data class Unmodified(val ruleName: String? = null) : RedirectionDecision()
}

object RuleEngine {

    private val emergencyNumbers = setOf(
        "911", "112", "999", "000", "110", "119", "100", "101", "102", "108", "995"
    )

    fun normalize(input: String): String {
        return input.trim().replace(Regex("[\\s()-]"), "")
    }

    fun isEmergency(normalizedNumber: String): Boolean {
        return emergencyNumbers.contains(normalizedNumber.removePrefix("+"))
    }

    fun evaluate(
        dialedNumber: String,
        rules: List<RedirectionRule>,
        allowInteractiveResponse: Boolean,
        bypassEmergencyNumbers: Boolean = true
    ): RedirectionDecision {
        val normalized = normalize(dialedNumber)

        if (bypassEmergencyNumbers && isEmergency(normalized)) {
            return RedirectionDecision.Unmodified(ruleName = "Emergency Safety Guard")
        }

        for (rule in rules) {
            if (!rule.enabled) continue

            val target = matchAndTransform(normalized, rule) ?: continue

            return when (rule.action) {
                RuleAction.CANCEL -> RedirectionDecision.Cancel(ruleName = rule.name)
                RuleAction.UNMODIFIED -> RedirectionDecision.Unmodified(ruleName = rule.name)
                RuleAction.REDIRECT -> {
                    val confirmFirst = when (rule.confirmMode) {
                        ConfirmMode.ALWAYS -> true
                        ConfirmMode.NEVER -> false
                        ConfirmMode.INTERACTIVE -> allowInteractiveResponse
                    }
                    RedirectionDecision.Redirect(
                        targetNumber = target,
                        confirmFirst = confirmFirst,
                        ruleName = rule.name
                    )
                }
            }
        }

        return RedirectionDecision.Unmodified()
    }

    private fun matchAndTransform(normalized: String, rule: RedirectionRule): String? {
        return when (rule.matchType) {
            MatchType.PREFIX -> {
                val prefix = normalize(rule.pattern)
                if (prefix.isNotEmpty() && normalized.startsWith(prefix)) {
                    val remainder = if (rule.stripMatchedPrefix) {
                        normalized.removePrefix(prefix)
                    } else {
                        normalized
                    }
                    rule.replacement + remainder
                } else {
                    null
                }
            }

            MatchType.EXACT -> {
                val exact = normalize(rule.pattern)
                if (exact.isNotEmpty() && normalized == exact) {
                    rule.replacement.ifEmpty { normalized }
                } else {
                    null
                }
            }

            MatchType.REGEX -> {
                if (rule.pattern.isBlank()) return null
                runCatching {
                    val regex = Regex(rule.pattern)
                    if (regex.containsMatchIn(normalized)) {
                        if (rule.action == RuleAction.REDIRECT) {
                            regex.replace(normalized, rule.replacement)
                        } else {
                            normalized
                        }
                    } else {
                        null
                    }
                }.getOrNull()
            }

            MatchType.ALL -> {
                if (rule.action == RuleAction.REDIRECT) {
                    rule.replacement + normalized
                } else {
                    normalized
                }
            }
        }
    }
}
