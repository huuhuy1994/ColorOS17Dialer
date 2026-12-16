package com.example.coloros17dialer.core.model

enum class CallerTrustLevel {
    CONTACT,          // Saved in user's phonebook
    VERIFIED_UTILITY, // Verified Shipper (GHN, GHTK, SPX...) or Bank CSKH
    NEUTRAL_UNKNOWN,  // Unknown regular mobile/landline number
    SUSPICIOUS_ANNOY, // Suspected telemarketing / short ring / auto-dialer
    SCAM_BLOCKED      // Known scam / international Wangiri / user blocked
}

enum class ShieldProfile(val id: String, val title: String, val subtitle: String) {
    STANDARD(
        id = "standard",
        title = "Tiêu chuẩn",
        subtitle = "Tự chặn spam xác định, hiện thẻ cảnh báo số nghi vấn"
    ),
    FOCUS_NIGHT(
        id = "focus",
        title = "Tập trung / Giờ ngủ",
        subtitle = "Chỉ cho phép Danh bạ, VIP & Gọi lặp 2 lần trong 3 phút"
    ),
    STRICT_BLOCK(
        id = "strict",
        title = "Chặn tối đa",
        subtitle = "Từ chối toàn bộ số ngoài danh bạ ngay lập tức"
    );

    companion object {
        fun fromId(id: String?): ShieldProfile =
            entries.firstOrNull { it.id == id } ?: STANDARD
    }
}

enum class GlassThemeMode(val id: String, val label: String) {
    SMOKED_SLATE("smoked_slate", "Smoked Slate"),
    PORCELAIN_LIGHT("light", "Kính Sáng"),
    AUTO_SYSTEM("auto", "Tự động");

    companion object {
        fun fromId(id: String?): GlassThemeMode =
            entries.firstOrNull { it.id == id } ?: SMOKED_SLATE
    }
}

data class CallerAssessment(
    val normalizedNumber: String,
    val displayNumber: String,
    val trustLevel: CallerTrustLevel,
    val categoryLabel: String,
    val detailSubtitle: String,
    val carrierName: String,
    val shouldDisallow: Boolean,
    val shouldSilence: Boolean,
    val reportCount: Int = 0,
    val riskScore: Int = 0
)

data class ContactItem(
    val id: Long,
    val name: String,
    val phoneNumber: String,
    val normalizedNumber: String,
    val t9Digits: String,
    val isStarred: Boolean = false
)

data class RecentCallItem(
    val id: Long,
    val number: String,
    val cachedName: String?,
    val callType: Int,
    val timestampMs: Long,
    val durationSec: Long,
    val simSlotLabel: String,
    val assessment: CallerAssessment
)

data class GroupedRecentCall(
    val primary: RecentCallItem,
    val count: Int,
    val items: List<RecentCallItem>
)

data class SpeedDialEntry(
    val digit: Int,
    val name: String,
    val normalizedNumber: String
)
