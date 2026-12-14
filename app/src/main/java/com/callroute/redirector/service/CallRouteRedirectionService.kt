package com.callroute.redirector.service

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.telecom.CallRedirectionService
import android.telecom.PhoneAccountHandle
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import android.util.Log
import com.callroute.redirector.data.RuleStore
import com.callroute.redirector.domain.RedirectionDecision
import com.callroute.redirector.domain.RuleEngine
import java.util.concurrent.atomic.AtomicReference

class CallRouteRedirectionService : CallRedirectionService() {

    private val store by lazy { RuleStore(applicationContext) }

    override fun onPlaceCall(
        handle: Uri,
        initialPhoneAccount: PhoneAccountHandle,
        allowInteractiveResponse: Boolean
    ) {
        // Leave non-tel schemes (e.g. voicemail:, sip:) untouched.
        if (!"tel".equals(handle.scheme, ignoreCase = true)) {
            placeCallUnmodified()
            return
        }

        val dialedNumber = handle.schemeSpecificPart.orEmpty().trim()
        if (dialedNumber.isEmpty()) {
            placeCallUnmodified()
            return
        }

        // 1. Emergency Guard: NEVER redirect emergency numbers (OS TelephonyManager + built-in fallback).
        if (isSystemEmergencyNumber(dialedNumber) || RuleEngine.isEmergency(RuleEngine.normalize(dialedNumber))) {
            Log.i(TAG, "Emergency number detected; calling placeCallUnmodified().")
            store.appendLog(
                dialed = dialedNumber,
                outcome = "UNMODIFIED (Emergency)",
                ruleName = "Emergency Safety Guard"
            )
            placeCallUnmodified()
            return
        }

        // 2. Master ON/OFF toggle persisted across device restarts.
        if (!store.isAutoRedirectEnabled()) {
            Log.d(TAG, "Automatic redirection is OFF; placing call unmodified.")
            store.appendLog(
                dialed = dialedNumber,
                outcome = "UNMODIFIED (Toggle OFF)",
                ruleName = "Automatic Redirection Disabled"
            )
            placeCallUnmodified()
            return
        }

        // 3. Evaluate automatic redirect target (plus optional custom rules if enabled).
        val targetNumberSetting = store.getAutoRedirectNumber()
        val decision = RuleEngine.evaluate(
            dialedNumber = dialedNumber,
            autoRedirectEnabled = true,
            autoRedirectNumber = targetNumberSetting,
            useAdvancedRulesFirst = store.isUseAdvancedRulesFirst(),
            rules = store.loadRules()
        )

        when (decision) {
            is RedirectionDecision.Redirect -> {
                val target = decision.targetNumber

                // Never redirect to an emergency number.
                if (isSystemEmergencyNumber(target) || RuleEngine.isEmergency(target)) {
                    Log.w(TAG, "Refused redirect to emergency target; calling placeCallUnmodified().")
                    placeCallUnmodified()
                    return
                }

                // 4. Recursive Redirection Prevention:
                //    a) Exact/carrier-equivalent match between dialed number and target number.
                //    b) Short-window re-entry guard in case Telecom re-binds with the redirected handle.
                if (isSameNumber(dialedNumber, target) || isRecentRedirectReentry(dialedNumber)) {
                    Log.i(TAG, "Prevented recursive redirection for $dialedNumber -> $target")
                    store.appendLog(
                        dialed = dialedNumber,
                        outcome = "UNMODIFIED (Loop Guard)",
                        ruleName = "Recursive Redirection Guard"
                    )
                    placeCallUnmodified()
                    return
                }

                recordRedirectAttempt(target)
                val targetUri = Uri.fromParts("tel", target, null)
                Log.i(TAG, "Silently redirecting $dialedNumber -> $target (confirmFirst=false, preserving SIM)")
                store.appendLog(
                    dialed = dialedNumber,
                    outcome = "REDIRECT -> $target",
                    ruleName = decision.ruleName
                )

                // Seamless automatic redirection:
                // - Preserves original SIM/PhoneAccount via initialPhoneAccount
                // - confirmFirst = false suppresses the "Choose how to place this call" popup
                redirectCall(targetUri, initialPhoneAccount, false)
            }

            is RedirectionDecision.Cancel -> {
                Log.i(TAG, "Cancelling outgoing call to $dialedNumber via ${decision.ruleName}")
                store.appendLog(
                    dialed = dialedNumber,
                    outcome = "CANCELLED",
                    ruleName = decision.ruleName
                )
                cancelCall()
            }

            is RedirectionDecision.Unmodified -> {
                Log.d(TAG, "Placing call unmodified to $dialedNumber (${decision.ruleName ?: "Default"})")
                store.appendLog(
                    dialed = dialedNumber,
                    outcome = "UNMODIFIED",
                    ruleName = decision.ruleName ?: "Default"
                )
                placeCallUnmodified()
            }
        }
    }

    override fun onRedirectionTimeout() {
        super.onRedirectionTimeout()
        Log.w(TAG, "CallRedirectionService timed out before responding to Telecom framework.")
        store.appendLog(
            dialed = "(timeout)",
            outcome = "TIMEOUT",
            ruleName = "System timeout"
        )
    }

    private fun isSystemEmergencyNumber(number: String): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val tm = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            if (tm != null) {
                val detected = runCatching { tm.isEmergencyNumber(number) }.getOrDefault(false)
                if (detected) return true
            }
        }
        return false
    }

    private fun isSameNumber(dialed: String, target: String): Boolean {
        if (RuleEngine.numbersMatch(dialed, target)) return true
        return runCatching {
            @Suppress("DEPRECATION")
            PhoneNumberUtils.compare(dialed, target)
        }.getOrDefault(false)
    }

    private fun isRecentRedirectReentry(dialed: String): Boolean {
        val last = lastRedirect.get() ?: return false
        val elapsedMs = SystemClock.elapsedRealtime() - last.elapsedMs
        return elapsedMs in 0..REENTRY_GUARD_WINDOW_MS && isSameNumber(dialed, last.targetNumber)
    }

    private fun recordRedirectAttempt(target: String) {
        lastRedirect.set(RecentRedirect(targetNumber = target, elapsedMs = SystemClock.elapsedRealtime()))
    }

    private data class RecentRedirect(
        val targetNumber: String,
        val elapsedMs: Long
    )

    companion object {
        private const val TAG = "CallRouteService"
        private const val REENTRY_GUARD_WINDOW_MS = 4_000L
        private val lastRedirect = AtomicReference<RecentRedirect?>(null)
    }
}
