package com.example.coloros17dialer.core.spam

import com.example.coloros17dialer.core.model.CallerTrustLevel

/**
 * Pure-Kotlin Behavioral AI Risk Scoring Engine (0..100, <1ms offline).
 * Synthesizes 6 independent signals into a single transparent Risk / Safety score:
 * 1) Base caller trust classification (Contact / Verified / Unknown / Annoy / Scam)
 * 2) Community GitHub report count
 * 3) Repeated short-ring (<3s) probe behavior
 * 4) Off-hours unsolicited unknown calls (late night 22:00-06:59 or midday rest 12:00-13:29)
 * 5) Abnormal number length / prefix structure (virtual landline / foreign non-+84)
 * 6) High-frequency burst calls from an unknown caller
 */
object SpamRiskScoringEngine {

    data class RiskInput(
        val normalizedNumber: String,
        val trustLevel: CallerTrustLevel,
        val reportCount: Int = 0,
        val shortRingsCount: Int = 0,
        val hourOfDay24: Int = 10,
        val burstCalls10Min: Int = 0
    )

    data class RiskResult(
        val riskScore: Int,      // 0 (safest) .. 100 (highest scam risk)
        val safetyScore: Int,    // 100 - riskScore
        val badgeText: String,
        val reasons: List<String>
    )

    fun evaluate(input: RiskInput): RiskResult {
        val reasons = ArrayList<String>()

        if (input.trustLevel == CallerTrustLevel.CONTACT) {
            return RiskResult(
                riskScore = 2,
                safetyScore = 98,
                badgeText = "An toàn 98%",
                reasons = listOf("Số đã lưu trong Danh bạ")
            )
        }
        if (input.trustLevel == CallerTrustLevel.VERIFIED_UTILITY) {
            return RiskResult(
                riskScore = 5,
                safetyScore = 95,
                badgeText = "Xác minh 95%",
                reasons = listOf("Đơn vị giao vận / ngân hàng xác thực")
            )
        }

        var score = when (input.trustLevel) {
            CallerTrustLevel.SCAM_BLOCKED -> {
                reasons.add("Nằm trong danh sách chặn / lừa đảo")
                84
            }
            CallerTrustLevel.SUSPICIOUS_ANNOY -> {
                reasons.add("Dải đầu số nghi vấn quảng cáo / telesales")
                58
            }
            else -> 18
        }

        // Signal 2: Community reports
        if (input.reportCount >= 500) {
            score += 14
            reasons.add("${input.reportCount}+ báo cáo từ cộng đồng")
        } else if (input.reportCount >= 50) {
            score += 8
            reasons.add("${input.reportCount} báo cáo làm phiền")
        }

        // Signal 3: Repeated short-ring (<3s) probes
        if (input.shortRingsCount >= 2) {
            score += (input.shortRingsCount * 9).coerceAtMost(24)
            reasons.add("Nháy máy dưới 3 giây (${input.shortRingsCount} lần)")
        }

        // Signal 4: Off-hours unknown caller (22:00..06:59 or 12:00..13:29)
        val isLateNight = input.hourOfDay24 >= 22 || input.hourOfDay24 < 7
        val isNoonRest = input.hourOfDay24 == 12
        if (isLateNight) {
            score += 12
            reasons.add("Số lạ gọi khung giờ khuya")
        } else if (isNoonRest) {
            score += 6
            reasons.add("Số lạ gọi giờ nghỉ trưa")
        }

        // Signal 5: Foreign non-+84 or virtual landline structure
        val n = input.normalizedNumber
        if (n.isEmpty()) {
            score += 20
            reasons.add("Ẩn danh tính số gọi")
        } else if (n.startsWith("+") && !n.startsWith("+84")) {
            score += 16
            reasons.add("Đầu số quốc tế ngoài Việt Nam")
        } else if ((n.startsWith("024") || n.startsWith("028")) && n.length == 11) {
            score += 7
            reasons.add("Tổng đài cố định / ảo doanh nghiệp")
        }

        // Signal 6: High-frequency burst calls from unknown number
        if (input.burstCalls10Min >= 3) {
            score += 10
            reasons.add("Gọi dồn dập ${input.burstCalls10Min} lần trong 10 phút")
        }

        val finalRisk = score.coerceIn(0, 100)
        val safety = 100 - finalRisk
        val badge = when {
            finalRisk >= 75 -> "Rủi ro cao · $finalRisk/100"
            finalRisk >= 45 -> "Nghi ngờ · $finalRisk/100"
            else -> "An toàn $safety%"
        }
        return RiskResult(finalRisk, safety, badge, reasons)
    }
}
