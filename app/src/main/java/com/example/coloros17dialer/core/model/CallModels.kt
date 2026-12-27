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
    val riskScore: Int = 0,
    /** Tên trong danh bạ; null nếu số chưa lưu. Nhãn (categoryLabel) có thể là "Số an toàn", "VIP ưu tiên"… */
    val contactName: String? = null
) {
    /** Dòng tên lớn trên màn hình gọi: tên danh bạ, đơn vị đã xác minh, hoặc chính số điện thoại. */
    val titleText: String
        get() = when {
            !contactName.isNullOrBlank() -> contactName
            trustLevel == CallerTrustLevel.VERIFIED_UTILITY -> categoryLabel.removePrefix("Đã xác minh · ")
            else -> displayNumber
        }
}

data class ContactItem(
    val id: Long,
    val name: String,
    val phoneNumber: String,
    val normalizedNumber: String,
    val t9Digits: String,
    val isStarred: Boolean = false,
    /** Các số khác của cùng một tên (sau khi gộp liên hệ trùng tên). */
    val extraNumbers: List<ContactItem> = emptyList(),
    val photoUri: String? = null,
    /** Số đúng như lưu trong danh bạ (chưa định dạng lại), dùng khi sửa hoặc đổi số. */
    val rawNumber: String = phoneNumber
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


enum class SwipeActionOption(
    val id: String,
    val title: String,
    val swipeLabel: String,
    val description: String
) {
    CALL(
        id = "call",
        title = "Gọi điện",
        swipeLabel = "Gọi ngay",
        description = "Gọi ngay lập tức (tự dùng SIM đã nhớ)"
    ),
    SMS(
        id = "sms",
        title = "Nhắn tin SMS",
        swipeLabel = "Nhắn tin",
        description = "Mở trình nhắn tin SMS tới số này"
    ),
    ZALO(
        id = "zalo",
        title = "Mở Zalo 1 chạm",
        swipeLabel = "Mở Zalo",
        description = "Mở thẳng Zalo (tự chuyển SMS nếu là tổng đài)"
    ),
    MULTI_CHAT(
        id = "multi_chat",
        title = "Chat đa nền tảng",
        swipeLabel = "Mở Chat",
        description = "Chọn nhanh Zalo · Telegram · WhatsApp · SMS"
    ),
    DELETE_OPTIONS(
        id = "delete_options",
        title = "Tùy chọn Xóa",
        swipeLabel = "Xóa",
        description = "Mở thẻ Xóa cuộc gọi hoặc Chặn & Xóa"
    ),
    BLOCK_NOW(
        id = "block_now",
        title = "Chặn số ngay",
        swipeLabel = "Chặn số",
        description = "Chặn ngay và đồng bộ Danh sách chặn máy"
    ),
    CALLBACK_REMINDER(
        id = "callback_reminder",
        title = "Nhắc gọi lại",
        swipeLabel = "Nhắc gọi",
        description = "Hẹn thông báo gọi lại sau 15p · 30p · 1h · 2h"
    ),
    NOTE_OR_TAG(
        id = "note_or_tag",
        title = "Ghi chú / Gắn nhãn",
        swipeLabel = "Ghi chú",
        description = "Lưu ghi chú hoặc gắn nhãn phân loại số"
    ),
    COPY_NUMBER(
        id = "copy_number",
        title = "Sao chép số",
        swipeLabel = "Sao chép",
        description = "Chép nhanh số điện thoại vào khay nhớ tạm"
    ),
    NONE(
        id = "none",
        title = "Tắt (Không hành động)",
        swipeLabel = "",
        description = "Khóa vuốt chiều này để chống chạm nhầm"
    );

    companion object {
        fun fromId(id: String?, fallback: SwipeActionOption): SwipeActionOption =
            entries.firstOrNull { it.id == id } ?: fallback
    }
}
