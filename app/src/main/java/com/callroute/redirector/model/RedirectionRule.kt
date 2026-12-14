package com.callroute.redirector.model

enum class MatchType {
    PREFIX,
    EXACT,
    REGEX,
    ALL
}

enum class RuleAction {
    REDIRECT,
    CANCEL,
    UNMODIFIED
}

enum class ConfirmMode {
    INTERACTIVE,
    ALWAYS,
    NEVER
}

data class RedirectionRule(
    val id: String,
    val name: String,
    val enabled: Boolean,
    val matchType: MatchType,
    val pattern: String,
    val action: RuleAction,
    val replacement: String,
    val stripMatchedPrefix: Boolean,
    val confirmMode: ConfirmMode = ConfirmMode.NEVER,
    val notes: String = ""
)

data class CallLogEntry(
    val timestamp: Long,
    val dialedNumber: String,
    val outcome: String,
    val ruleName: String
)
