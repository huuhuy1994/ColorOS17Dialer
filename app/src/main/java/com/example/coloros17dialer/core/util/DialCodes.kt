package com.example.coloros17dialer.core.util

/** Nhận dạng các mã gõ trên bàn phím (không phải số điện thoại). */
object DialCodes {
    private val SECRET_LONG = Regex("""\*#\*#(\d+)#\*#\*""")
    private val SECRET_SHORT = Regex("""\*#(\d+)#""")

    /** Phần số chính, bỏ các số gửi thêm sau dấu nghỉ hoặc dấu chờ ("19001234,5" thành "19001234"). */
    fun withoutPostDial(raw: String): String = raw.substringBefore(',').substringBefore(';')

    /** Mã đã gõ đủ (kết thúc bằng #) và có thể bấm Gọi để gửi lên nhà mạng. */
    fun isCompleteCarrierCode(raw: String): Boolean =
        raw.length >= 3 && raw.endsWith("#") && (raw.startsWith("*") || raw.startsWith("#")) &&
            raw.any { it.isDigit() }

    /** Phần số trong mã *#*#số#*#*, gửi cho hệ thống. */
    fun secretCode(code: String): String? = SECRET_LONG.matchEntire(code)?.groupValues?.get(1)

    /** Phần số trong mã kiểu *#800# của hãng; chỉ dùng khi có ứng dụng đăng ký nhận. */
    fun shortSecretCode(code: String): String? = SECRET_SHORT.matchEntire(code)?.groupValues?.get(1)
}
