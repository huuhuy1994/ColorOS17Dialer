package com.example.coloros17dialer.service

import android.telecom.Call
import android.telecom.CallScreeningService
import com.example.coloros17dialer.core.data.TelecomRepository
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import com.example.coloros17dialer.core.storage.DialerPrefs

/**
 * System-level CallScreeningService (ROLE_CALL_SCREENING).
 * Intercepts incoming calls in <10ms BEFORE the phone rings and decides whether to:
 * - Disallow & reject known scam / spam / unwanted numbers silently
 * - Silence ringing for suspected telemarketing
 * - Allow verified delivery/banking & contacts with rich Liquid Glass Caller ID
 */
class SpamCallScreeningService : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        val rawNumber = callDetails.handle?.schemeSpecificPart
        val prefs = DialerPrefs(this)
        val repo = TelecomRepository(this)
        val norm = VietnamesePhoneClassifier.normalizeNumber(rawNumber)

        val isRepeat = if (prefs.emergencyRepeatBypass && norm.isNotEmpty()) {
            prefs.recordAndCheckRepeatCall(norm)
        } else {
            false
        }

        val assessment = repo.evaluateNumber(rawNumber, isRepeatEmergency = isRepeat)
        CallSessionBus.lastScreenedAssessment = assessment

        val responseBuilder = CallResponse.Builder()
        if (assessment.shouldDisallow) {
            prefs.blockedSpamCount = prefs.blockedSpamCount + 1
            if (assessment.trustLevel == CallerTrustLevel.SCAM_BLOCKED) {
                prefs.blockedScamCount = prefs.blockedScamCount + 1
            }
            responseBuilder
                .setDisallowCall(true)
                .setRejectCall(true)
                .setSkipCallLog(false)
                .setSkipNotification(true)
        } else if (assessment.shouldSilence) {
            responseBuilder
                .setDisallowCall(false)
                .setSilenceCall(true)
        } else {
            responseBuilder
                .setDisallowCall(false)
                .setSilenceCall(false)
        }

        respondToCall(callDetails, responseBuilder.build())
    }
}
