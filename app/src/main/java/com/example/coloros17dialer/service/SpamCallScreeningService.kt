package com.example.coloros17dialer.service

import android.telecom.Call
import android.telecom.CallScreeningService
import com.example.coloros17dialer.core.data.TelecomRepository
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.spam.SpamRiskScoringEngine
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import com.example.coloros17dialer.core.storage.DialerPrefs
import com.example.coloros17dialer.widget.SlateGlassDialerWidgetProvider
import java.util.Calendar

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

        val riskDetails = SpamRiskScoringEngine.evaluate(
            SpamRiskScoringEngine.RiskInput(
                normalizedNumber = assessment.normalizedNumber,
                trustLevel = assessment.trustLevel,
                reportCount = assessment.reportCount,
                hourOfDay24 = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            )
        )

        val responseBuilder = CallResponse.Builder()
        if (assessment.shouldDisallow) {
            prefs.blockedSpamCount = prefs.blockedSpamCount + 1
            prefs.recordDailyBlockedEvent()
            if (assessment.trustLevel == CallerTrustLevel.SCAM_BLOCKED) {
                prefs.blockedScamCount = prefs.blockedScamCount + 1
            }
            prefs.recordShieldAudit(
                DialerPrefs.ShieldAuditEntry(
                    normalizedNumber = assessment.normalizedNumber,
                    displayNumber = assessment.displayNumber,
                    timestampMs = System.currentTimeMillis(),
                    riskScore = assessment.riskScore,
                    actionTaken = "Đã chặn",
                    categoryLabel = assessment.categoryLabel,
                    reasonsSummary = riskDetails.reasons.joinToString(" · ")
                )
            )
            SlateGlassDialerWidgetProvider.refreshAllWidgets(this)
            responseBuilder
                .setDisallowCall(true)
                .setRejectCall(true)
                .setSkipCallLog(false)
                .setSkipNotification(true)
        } else if (assessment.shouldSilence) {
            prefs.recordShieldAudit(
                DialerPrefs.ShieldAuditEntry(
                    normalizedNumber = assessment.normalizedNumber,
                    displayNumber = assessment.displayNumber,
                    timestampMs = System.currentTimeMillis(),
                    riskScore = assessment.riskScore,
                    actionTaken = "Tắt chuông",
                    categoryLabel = assessment.categoryLabel,
                    reasonsSummary = riskDetails.reasons.joinToString(" · ")
                )
            )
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
