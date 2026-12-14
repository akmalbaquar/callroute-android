package com.callroute.redirector.domain

import com.callroute.redirector.model.MatchType
import com.callroute.redirector.model.RedirectionRule
import com.callroute.redirector.model.RuleAction

sealed class RedirectionDecision {
    data class Redirect(
        val targetNumber: String,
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

    fun numbersMatch(a: String, b: String): Boolean {
        val normA = normalize(a)
        val normB = normalize(b)
        if (normA.isEmpty() || normB.isEmpty()) return false
        if (normA == normB) return true
        val digitsA = normA.filter { it.isDigit() || it == '*' || it == '#' }
        val digitsB = normB.filter { it.isDigit() || it == '*' || it == '#' }
        return digitsA.isNotEmpty() && digitsA == digitsB
    }

    fun evaluate(
        dialedNumber: String,
        autoRedirectEnabled: Boolean,
        autoRedirectNumber: String,
        useAdvancedRulesFirst: Boolean,
        rules: List<RedirectionRule>
    ): RedirectionDecision {
        val normalized = normalize(dialedNumber)

        // Never redirect emergency calls.
        if (isEmergency(normalized)) {
            return RedirectionDecision.Unmodified(ruleName = "Emergency Safety Guard")
        }

        // Respect master ON/OFF toggle.
        if (!autoRedirectEnabled) {
            return RedirectionDecision.Unmodified(ruleName = "Automatic Redirection OFF")
        }

        // Optional custom rule overrides before automatic target redirect.
        if (useAdvancedRulesFirst) {
            for (rule in rules) {
                if (!rule.enabled) continue
                val target = matchAndTransform(normalized, rule) ?: continue

                return when (rule.action) {
                    RuleAction.CANCEL -> RedirectionDecision.Cancel(ruleName = rule.name)
                    RuleAction.UNMODIFIED -> RedirectionDecision.Unmodified(ruleName = rule.name)
                    RuleAction.REDIRECT -> {
                        val normalizedTarget = normalize(target)
                        if (numbersMatch(normalized, normalizedTarget)) {
                            RedirectionDecision.Unmodified(ruleName = "Recursive Redirection Guard")
                        } else {
                            RedirectionDecision.Redirect(
                                targetNumber = normalizedTarget,
                                ruleName = rule.name
                            )
                        }
                    }
                }
            }
        }

        val normalizedAutoTarget = normalize(autoRedirectNumber)
        if (normalizedAutoTarget.isEmpty()) {
            return RedirectionDecision.Unmodified(ruleName = "No Target Number Configured")
        }

        if (isEmergency(normalizedAutoTarget)) {
            return RedirectionDecision.Unmodified(ruleName = "Emergency Target Guard")
        }

        // Prevent recursive redirection if the user is already dialing the target number.
        if (numbersMatch(normalized, normalizedAutoTarget)) {
            return RedirectionDecision.Unmodified(ruleName = "Recursive Redirection Guard")
        }

        return RedirectionDecision.Redirect(
            targetNumber = normalizedAutoTarget,
            ruleName = "Automatic Redirect"
        )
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
