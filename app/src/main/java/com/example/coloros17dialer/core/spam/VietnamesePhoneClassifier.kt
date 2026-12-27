package com.example.coloros17dialer.core.spam

import com.example.coloros17dialer.core.model.CallerAssessment
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.model.ShieldProfile

/**
 * Pure-Kotlin 4-Layer Caller ID & Spam Detection Engine (<5ms offline execution).
 * v2.3.0:
 * - Expanded built-in Vietnamese Verified Utilities (45+ Shipper, Bank, E-wallet, Airline, EVN, Telco)
 * - Expanded Vietnam Auto-Dialer / Telesales / Financial spam blocks & International Wangiri prefixes
 * - Seamless integration with Community GitHub JSON Spam DB (`spam_db_vn.json`)
 * - Seamless integration with Android System Blocked Numbers (2-way synced into `blockedNumbers`)
 */
object VietnamesePhoneClassifier {

    data class ConfigSnapshot(
        val shieldEnabled: Boolean = true,
        val profile: ShieldProfile = ShieldProfile.STANDARD,
        val blockInternationalWangiri: Boolean = true,
        val blockAnonymous: Boolean = true,
        val blockedNumbers: Set<String> = emptySet(),
        val blockedPrefixes: Set<String> = setOf("024888", "028999"),
        val userTagLabel: String? = null,
        val userTagTrust: CallerTrustLevel? = null,
        val isSavedContact: Boolean = false,
        val contactName: String? = null,
        val isEmergencyRepeatCall: Boolean = false,
        val vipWhitelistNumbers: Set<String> = emptySet(),
        val recentShortRingsCount: Int = 0,
        val hourOfDay24: Int = 10,
        val verifiedUtilityIdEnabled: Boolean = true,
        val communityDb: CommunitySpamDbManager.CommunitySpamDb? = null
    )

    // Expanded Built-in Verified Logistics, E-commerce Delivery, Banking, E-wallet & Public Utilities
    private val verifiedUtilityPrefixes: List<Pair<String, String>> = listOf(
        // Logistics & E-Commerce Delivery
        "19001221" to "Shopee Express · Giao hàng",
        "1900636677" to "Giao Hàng Nhanh (GHN)",
        "19006092" to "Giao Hàng Tiết Kiệm (GHTK)",
        "18006092" to "Giao Hàng Tiết Kiệm (GHTK)",
        "19001088" to "J&T Express · Giao hàng",
        "19008095" to "Viettel Post · Giao hàng",
        "1900545481" to "VNPost · Bưu điện Việt Nam",
        "1900886877" to "Ninja Van · Giao hàng",
        "19001031" to "BEST Express · Giao hàng",
        "19006509" to "Lazada Express (LEX)",
        "1900545411" to "Ahamove · Giao hàng siêu tốc",
        "02871087108" to "Grab Việt Nam · Hỗ trợ",
        "02471087108" to "Grab Hà Nội · Hỗ trợ",
        "1900232345" to "Be Group · Hỗ trợ",
        // Major Vietnamese Banks & E-Wallets
        "1900545413" to "Vietcombank · CSKH",
        "1800588822" to "Techcombank · CSKH",
        "1900545426" to "MB Bank · CSKH",
        "19009247" to "BIDV · CSKH",
        "1900558868" to "VietinBank · CSKH",
        "1900558818" to "Agribank · CSKH",
        "1900545486" to "ACB · CSKH",
        "02838247247" to "ACB · Hỗ trợ thẻ 24/7",
        "1900545415" to "VPBank · CSKH",
        "1900585885" to "TPBank · CSKH",
        "1800585888" to "Sacombank · CSKH",
        "18008180" to "VIB · CSKH",
        "19006060" to "HDBank · CSKH",
        "1800588856" to "SHB · CSKH",
        "18006678" to "OCB · CSKH",
        "19006083" to "MSB · CSKH",
        "1900555587" to "SeABank · CSKH",
        "1900545441" to "Ví MoMo · CSKH",
        "1900545436" to "ZaloPay · CSKH",
        "1900555577" to "VNPAY · CSKH",
        // Telcos, Internet, Airlines & Power Utilities
        "18008098" to "Viettel · Tổng đài",
        "18001091" to "VinaPhone · Tổng đài",
        "18001090" to "MobiFone · Tổng đài",
        "19006600" to "FPT Telecom · Hỗ trợ",
        "18001166" to "VNPT Internet · Hỗ trợ",
        "19001100" to "Vietnam Airlines · Tổng đài",
        "19001886" to "Vietjet Air · Tổng đài",
        "19001166" to "Bamboo Airways · Tổng đài",
        "19001288" to "EVN Hà Nội · Điện lực",
        "1900545454" to "EVN TP.HCM · Điện lực",
        "19006769" to "EVN Miền Bắc · Điện lực",
        "19001006" to "EVN Miền Nam · Điện lực"
    ).sortedByDescending { it.first.length }

    // Expanded Known High-Volume Telemarketing / Auto-Dialer Blocks in Vietnam
    private val knownSpamBlocks: List<Pair<String, String>> = listOf(
        "024888" to "Tổng đài tự động · Telesales",
        "028999" to "Tổng đài tự động · Tài chính",
        "024999" to "Auto-dialer · Quảng cáo",
        "028888" to "Tổng đài tự động · Tiếp thị",
        "024777" to "Telesales · Chứng khoán / Forex",
        "028777" to "Telesales · Tài chính / Thẻ tín dụng",
        "024730" to "Tiếp thị · Bất động sản / Bảo hiểm",
        "028730" to "Tiếp thị · Tài chính / Bảo hiểm",
        "024710" to "Tổng đài ảo · Tư vấn đầu tư",
        "028710" to "Tổng đài ảo · Quảng cáo dịch vụ",
        "024567" to "Tổng đài ảo · Tiếp thị đại trà",
        "028567" to "Tổng đài ảo · Tư vấn vay vốn",
        "024445" to "Auto-dialer · Vay tiêu dùng",
        "028445" to "Auto-dialer · Vay tiêu dùng",
        "024666" to "Telesales · Mời mở thẻ / Đầu tư",
        "028666" to "Telesales · Quảng cáo dự án",
        "0236730" to "Tiếp thị · Đà Nẵng",
        "0225730" to "Tiếp thị · Hải Phòng"
    ).sortedByDescending { it.first.length }

    // Expanded High-Risk International Wangiri & Satellite Scam Prefixes
    private val highRiskInternationalPrefixes: List<Pair<String, String>> = listOf(
        "+224" to "Quốc tế (+224 Guinea) · Cảnh báo nháy máy",
        "+225" to "Quốc tế (+225 Bờ Biển Ngà) · Cảnh báo",
        "+231" to "Quốc tế (+231 Liberia) · Cảnh báo",
        "+232" to "Quốc tế (+232 Sierra Leone) · Cảnh báo",
        "+234" to "Quốc tế (+234 Nigeria) · Cảnh báo",
        "+247" to "Quốc tế (+247 Ascension) · Cảnh báo Wangiri",
        "+252" to "Quốc tế (+252 Somalia) · Cảnh báo",
        "+257" to "Quốc tế (+257 Burundi) · Cảnh báo",
        "+263" to "Quốc tế (+263 Zimbabwe) · Cảnh báo",
        "+371" to "Quốc tế (+371 Latvia) · Cảnh báo Wangiri",
        "+375" to "Quốc tế (+375 Belarus) · Cảnh báo Wangiri",
        "+381" to "Quốc tế (+381 Serbia) · Cảnh báo Wangiri",
        "+675" to "Quốc tế (+675 Papua New Guinea) · Cảnh báo",
        "+676" to "Quốc tế (+676 Tonga) · Cảnh báo Wangiri",
        "+685" to "Quốc tế (+685 Samoa) · Cảnh báo Wangiri",
        "+881" to "Vệ tinh toàn cầu (+881) · Cước phí cao",
        "+882" to "Vệ tinh quốc tế (+882) · Cước phí cao",
        "+883" to "Vệ tinh quốc tế (+883) · Cước phí cao"
    )

    fun normalizeNumber(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val trimmed = raw.trim()
        // Mã nhà mạng / mã dịch vụ (ví dụ *101#, *#06#) phải giữ nguyên * và #.
        if (trimmed.any { it == '*' || it == '#' }) {
            return trimmed.filter { it.isDigit() || it == '*' || it == '#' || it == '+' }
        }
        val hasPlus = trimmed.startsWith("+")
        val digits = trimmed.filter { it.isDigit() }
        if (digits.isEmpty()) return ""
        if (hasPlus && digits.startsWith("84") && digits.length >= 11) {
            return "0" + digits.substring(2)
        }
        if (!hasPlus && digits.startsWith("84") && digits.length >= 11) {
            return "0" + digits.substring(2)
        }
        return if (hasPlus) "+$digits" else digits
    }

    fun formatDisplayNumber(raw: String?): String {
        val norm = normalizeNumber(raw)
        if (norm.isEmpty()) return "Số ẩn danh"
        if (norm.any { it == '*' || it == '#' }) return norm
        if (norm.startsWith("+")) return norm
        return when {
            norm.length == 10 && norm.startsWith("0") ->
                "${norm.substring(0, 4)} ${norm.substring(4, 7)} ${norm.substring(7)}"
            norm.length == 11 && norm.startsWith("02") ->
                "${norm.substring(0, 3)} ${norm.substring(3, 7)} ${norm.substring(7)}"
            norm.length == 8 && (norm.startsWith("1800") || norm.startsWith("1900")) ->
                "${norm.substring(0, 4)} ${norm.substring(4)}"
            else -> norm
        }
    }

    fun detectVietnameseCarrier(normalized: String): String {
        if (normalized.startsWith("+")) return "Cuộc gọi quốc tế"
        if (normalized.startsWith("1800")) return "Tổng đài miễn cước"
        if (normalized.startsWith("1900")) return "Tổng đài dịch vụ"
        if (normalized.startsWith("024")) return "Máy bàn · Hà Nội"
        if (normalized.startsWith("028")) return "Máy bàn · TP.HCM"
        if (normalized.startsWith("02")) return "Máy bàn · Tỉnh/TP"

        val p3 = if (normalized.length >= 3) normalized.substring(0, 3) else return "Không xác định"
        return when (p3) {
            "086", "096", "097", "098", "032", "033", "034", "035", "036", "037", "038", "039" -> "Viettel"
            "088", "091", "094", "083", "084", "085", "081", "082" -> "VinaPhone"
            "089", "090", "093", "070", "079", "077", "076", "078" -> "MobiFone"
            "092", "056", "058" -> "Vietnamobile"
            "099", "059" -> "Gmobile"
            "055" -> "Wintel"
            "087" -> "Itelecom"
            else -> "Di động Việt Nam"
        }
    }

    fun classify(rawNumber: String?, cfg: ConfigSnapshot): CallerAssessment {
        val rawResult = classifyCore(rawNumber, cfg)
        val risk = SpamRiskScoringEngine.evaluate(
            SpamRiskScoringEngine.RiskInput(
                normalizedNumber = rawResult.normalizedNumber,
                trustLevel = rawResult.trustLevel,
                reportCount = rawResult.reportCount,
                shortRingsCount = cfg.recentShortRingsCount,
                hourOfDay24 = cfg.hourOfDay24
            )
        )
        return rawResult.copy(
            riskScore = risk.riskScore,
            contactName = cfg.contactName?.trim()?.takeIf { it.isNotEmpty() }
        )
    }

    private fun classifyCore(rawNumber: String?, cfg: ConfigSnapshot): CallerAssessment {
        val norm = normalizeNumber(rawNumber)
        val display = formatDisplayNumber(rawNumber)
        val carrier = detectVietnameseCarrier(norm)

        // 0. Anonymous / Private Caller
        if (norm.isEmpty()) {
            val block = cfg.shieldEnabled && cfg.blockAnonymous
            return CallerAssessment(
                normalizedNumber = "",
                displayNumber = "Số ẩn danh",
                trustLevel = CallerTrustLevel.SCAM_BLOCKED,
                categoryLabel = "Số giấu danh tính",
                detailSubtitle = "Không hiển thị số gọi đến",
                carrierName = "Ẩn danh",
                shouldDisallow = block,
                shouldSilence = false
            )
        }

        // 0B. VIP Whitelist ALWAYS bypasses Focus / Strict / Schedule / Blacklist barriers!
        if (norm.isNotEmpty() && cfg.vipWhitelistNumbers.contains(norm)) {
            val name = cfg.contactName?.takeIf { it.isNotBlank() }
            return CallerAssessment(
                normalizedNumber = norm,
                displayNumber = display,
                trustLevel = CallerTrustLevel.CONTACT,
                categoryLabel = name ?: "VIP ưu tiên",
                detailSubtitle = "Danh sách VIP vượt rào · $carrier",
                carrierName = carrier,
                shouldDisallow = false,
                shouldSilence = false
            )
        }

        // 1. Saved Phonebook Contact (Highest priority unless user explicitly blocked it)
        if (cfg.isSavedContact && !cfg.blockedNumbers.contains(norm)) {
            return CallerAssessment(
                normalizedNumber = norm,
                displayNumber = display,
                trustLevel = CallerTrustLevel.CONTACT,
                categoryLabel = cfg.contactName ?: "Danh bạ",
                detailSubtitle = "Danh bạ · $carrier",
                carrierName = carrier,
                shouldDisallow = false,
                shouldSilence = false
            )
        }

        // 2. User-applied 1-tap tag override
        if (cfg.userTagTrust != null && !cfg.userTagLabel.isNullOrBlank()) {
            val isBlocked = cfg.userTagTrust == CallerTrustLevel.SCAM_BLOCKED
            val isAnnoy = cfg.userTagTrust == CallerTrustLevel.SUSPICIOUS_ANNOY
            return CallerAssessment(
                normalizedNumber = norm,
                displayNumber = display,
                trustLevel = cfg.userTagTrust,
                categoryLabel = cfg.userTagLabel,
                detailSubtitle = "Nhãn bạn đã gắn · $carrier",
                carrierName = carrier,
                shouldDisallow = cfg.shieldEnabled && isBlocked,
                shouldSilence = cfg.shieldEnabled && isAnnoy && cfg.profile != ShieldProfile.STANDARD
            )
        }

        // 3. Explicit User Blacklist (includes Android System Blocked Numbers 2-way synced!)
        if (cfg.blockedNumbers.contains(norm)) {
            return CallerAssessment(
                normalizedNumber = norm,
                displayNumber = display,
                trustLevel = CallerTrustLevel.SCAM_BLOCKED,
                categoryLabel = "Đã chặn · Danh sách đen",
                detailSubtitle = "Số bị chặn (App & Hệ thống) · $carrier",
                carrierName = carrier,
                shouldDisallow = cfg.shieldEnabled,
                shouldSilence = false
            )
        }

        // 4. Verified Logistics / Banking Utility Whitelist (Community JSON + Built-in)
        // Checked BEFORE generic prefix rules so exact verified numbers (e.g. Grab 02871087108) always pass!
        val communityUtil = if (cfg.verifiedUtilityIdEnabled) cfg.communityDb?.verifiedUtilities?.firstOrNull { norm.startsWith(it.prefix) } else null
        if (communityUtil != null) {
            return CallerAssessment(
                normalizedNumber = norm,
                displayNumber = display,
                trustLevel = CallerTrustLevel.VERIFIED_UTILITY,
                categoryLabel = "Đã xác minh · ${communityUtil.label}",
                detailSubtitle = "Kho xác thực GitHub · $carrier",
                carrierName = carrier,
                shouldDisallow = false,
                shouldSilence = false
            )
        }
        val matchedUtility = if (cfg.verifiedUtilityIdEnabled) verifiedUtilityPrefixes.firstOrNull { (pfx, _) -> norm.startsWith(pfx) } else null
        if (matchedUtility != null) {
            return CallerAssessment(
                normalizedNumber = norm,
                displayNumber = display,
                trustLevel = CallerTrustLevel.VERIFIED_UTILITY,
                categoryLabel = "Đã xác minh · ${matchedUtility.second}",
                detailSubtitle = "Đơn vị xác thực · $carrier",
                carrierName = carrier,
                shouldDisallow = false,
                shouldSilence = false
            )
        }

        // 5. Custom User Wildcard Prefix Blacklist
        val matchedCustomPrefix = cfg.blockedPrefixes.firstOrNull { pfx -> pfx.isNotEmpty() && norm.startsWith(pfx) }
        if (matchedCustomPrefix != null) {
            return CallerAssessment(
                normalizedNumber = norm,
                displayNumber = display,
                trustLevel = CallerTrustLevel.SCAM_BLOCKED,
                categoryLabel = "Đã chặn · Đầu số $matchedCustomPrefix*",
                detailSubtitle = "Quy tắc chặn dải số · $carrier",
                carrierName = carrier,
                shouldDisallow = cfg.shieldEnabled,
                shouldSilence = false
            )
        }

        // 6. Community GitHub JSON Exact Spam Numbers & Prefixes
        val commExact = cfg.communityDb?.spamNumbers?.get(norm)
        if (commExact != null) {
            val isHard = commExact.isHardBlock
            return CallerAssessment(
                normalizedNumber = norm,
                displayNumber = display,
                trustLevel = if (isHard) CallerTrustLevel.SCAM_BLOCKED else CallerTrustLevel.SUSPICIOUS_ANNOY,
                categoryLabel = commExact.label,
                detailSubtitle = "Kho Spam GitHub · ${commExact.reports} báo cáo",
                carrierName = carrier,
                shouldDisallow = cfg.shieldEnabled && (isHard || cfg.profile != ShieldProfile.STANDARD),
                shouldSilence = false,
                reportCount = commExact.reports
            )
        }
        val commPrefix = cfg.communityDb?.spamPrefixes?.firstOrNull { norm.startsWith(it.prefix) }
        if (commPrefix != null) {
            val isHard = commPrefix.isHardBlock
            return CallerAssessment(
                normalizedNumber = norm,
                displayNumber = display,
                trustLevel = if (isHard) CallerTrustLevel.SCAM_BLOCKED else CallerTrustLevel.SUSPICIOUS_ANNOY,
                categoryLabel = if (isHard) "Đã chặn · ${commPrefix.label}" else "Nghi ngờ làm phiền · ${commPrefix.label}",
                detailSubtitle = "Kho Spam GitHub (${commPrefix.prefix}*) · $carrier",
                carrierName = carrier,
                shouldDisallow = cfg.shieldEnabled && (isHard || cfg.profile != ShieldProfile.STANDARD),
                shouldSilence = false,
                reportCount = 850
            )
        }

        // 7. High-Risk International Wangiri Scam Prefixes
        if (norm.startsWith("+") && !norm.startsWith("+84")) {
            val matchedIntl = highRiskInternationalPrefixes.firstOrNull { (pfx, _) -> norm.startsWith(pfx) }
            if (matchedIntl != null) {
                return CallerAssessment(
                    normalizedNumber = norm,
                    displayNumber = display,
                    trustLevel = CallerTrustLevel.SCAM_BLOCKED,
                    categoryLabel = "Cảnh báo Lừa đảo Quốc tế",
                    detailSubtitle = matchedIntl.second,
                    carrierName = carrier,
                    shouldDisallow = cfg.shieldEnabled && cfg.blockInternationalWangiri,
                    shouldSilence = false,
                    reportCount = 920
                )
            }
        }

        // 8. Built-in Vietnam Telemarketing / Auto-Dialer Prefixes
        val matchedSpam = knownSpamBlocks.firstOrNull { (pfx, _) -> norm.startsWith(pfx) }
        if (matchedSpam != null) {
            val disallow = cfg.shieldEnabled && cfg.profile != ShieldProfile.STANDARD
            return CallerAssessment(
                normalizedNumber = norm,
                displayNumber = display,
                trustLevel = CallerTrustLevel.SUSPICIOUS_ANNOY,
                categoryLabel = "Nghi ngờ làm phiền · Telesales",
                detailSubtitle = "${matchedSpam.second} · $carrier",
                carrierName = carrier,
                shouldDisallow = disallow,
                shouldSilence = false,
                reportCount = 1428
            )
        }

        // 9. Behavioral Heuristic: Repeated short-ring (<3s) probes
        if (cfg.recentShortRingsCount >= 2) {
            return CallerAssessment(
                normalizedNumber = norm,
                displayNumber = display,
                trustLevel = CallerTrustLevel.SUSPICIOUS_ANNOY,
                categoryLabel = "Nghi ngờ nháy máy · ${cfg.recentShortRingsCount} lần",
                detailSubtitle = "Hành vi gọi nháy dưới 3 giây · $carrier",
                carrierName = carrier,
                shouldDisallow = cfg.shieldEnabled && cfg.profile == ShieldProfile.STRICT_BLOCK,
                shouldSilence = false,
                reportCount = cfg.recentShortRingsCount * 12
            )
        }

        // 10. Profile-based Unknown Caller Handling (Focus/Night & Strict Block + Emergency Repeat Bypass)
        if (cfg.shieldEnabled) {
            when (cfg.profile) {
                ShieldProfile.STRICT_BLOCK -> {
                    return CallerAssessment(
                        normalizedNumber = norm,
                        displayNumber = display,
                        trustLevel = CallerTrustLevel.SCAM_BLOCKED,
                        categoryLabel = "Chặn số ngoài danh bạ",
                        detailSubtitle = "Chế độ Chặn tối đa · $carrier",
                        carrierName = carrier,
                        shouldDisallow = true,
                        shouldSilence = false
                    )
                }
                ShieldProfile.FOCUS_NIGHT -> {
                    if (cfg.isEmergencyRepeatCall) {
                        return CallerAssessment(
                            normalizedNumber = norm,
                            displayNumber = display,
                            trustLevel = CallerTrustLevel.NEUTRAL_UNKNOWN,
                            categoryLabel = "Gọi khẩn cấp lặp lại (Lần 2)",
                            detailSubtitle = "Vượt rào giờ tập trung · $carrier",
                            carrierName = carrier,
                            shouldDisallow = false,
                            shouldSilence = false
                        )
                    }
                    return CallerAssessment(
                        normalizedNumber = norm,
                        displayNumber = display,
                        trustLevel = CallerTrustLevel.SUSPICIOUS_ANNOY,
                        categoryLabel = "Ngoài danh bạ · Giờ tập trung",
                        detailSubtitle = "Đổ chuông nếu gọi lại lần 2 · $carrier",
                        carrierName = carrier,
                        shouldDisallow = true,
                        shouldSilence = false
                    )
                }
                ShieldProfile.STANDARD -> Unit
            }
        }

        return CallerAssessment(
            normalizedNumber = norm,
            displayNumber = display,
            trustLevel = CallerTrustLevel.NEUTRAL_UNKNOWN,
            categoryLabel = "Số lạ · $carrier",
            detailSubtitle = "Chưa có trong danh bạ",
            carrierName = carrier,
            shouldDisallow = false,
            shouldSilence = false
        )
    }
}
