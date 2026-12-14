package com.callroute.redirector.service

import android.net.Uri
import android.telecom.CallRedirectionService
import android.telecom.PhoneAccountHandle
import android.util.Log
import com.callroute.redirector.data.RuleStore
import com.callroute.redirector.domain.RedirectionDecision
import com.callroute.redirector.domain.RuleEngine

class CallRouteRedirectionService : CallRedirectionService() {

    private val store by lazy { RuleStore(applicationContext) }

    override fun onPlaceCall(
        handle: Uri,
        initialPhoneAccount: PhoneAccountHandle,
        allowInteractiveResponse: Boolean
    ) {
        val dialedNumber = handle.schemeSpecificPart.orEmpty()
        val rules = store.loadRules()
        val decision = RuleEngine.evaluate(
            dialedNumber = dialedNumber,
            rules = rules,
            allowInteractiveResponse = allowInteractiveResponse,
            bypassEmergencyNumbers = true
        )

        when (decision) {
            is RedirectionDecision.Redirect -> {
                val targetUri = Uri.fromParts("tel", decision.targetNumber, null)
                Log.i(TAG, "Redirecting $dialedNumber -> ${decision.targetNumber} (confirmFirst=${decision.confirmFirst})")
                store.appendLog(
                    dialed = dialedNumber,
                    outcome = "REDIRECT -> ${decision.targetNumber}",
                    ruleName = decision.ruleName
                )
                redirectCall(targetUri, initialPhoneAccount, decision.confirmFirst)
            }

            is RedirectionDecision.Cancel -> {
                Log.i(TAG, "Cancelling outgoing call to $dialedNumber via rule ${decision.ruleName}")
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
                    ruleName = decision.ruleName ?: "Default fallback"
                )
                placeCallUnmodified()
            }
        }
    }

    override fun onRedirectionTimeout() {
        super.onRedirectionTimeout()
        Log.w(TAG, "CallRedirectionService timed out before responding to Telecom framework.")
        store.appendLog(
            dialed = "(unknown)",
            outcome = "TIMEOUT",
            ruleName = "System timeout"
        )
    }

    companion object {
        private const val TAG = "CallRouteService"
    }
}
