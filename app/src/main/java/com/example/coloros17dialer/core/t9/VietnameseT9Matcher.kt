package com.example.coloros17dialer.core.t9

import java.text.Normalizer

/**
 * Converts accented/unaccented Vietnamese contact names into T9 keypad digits (2..9)
 * for instant <5ms keypad search.
 */
object VietnameseT9Matcher {

    private val diacriticRegex = Regex("""\p{InCombiningDiacriticalMarks}+""")

    fun stripVietnameseAccents(input: String): String {
        val replaced = input
            .replace('đ', 'd')
            .replace('Đ', 'D')
        val normalized = Normalizer.normalize(replaced, Normalizer.Form.NFD)
        return diacriticRegex.replace(normalized, "").lowercase()
    }

    /** Phím chứa chữ cái (đã bỏ dấu, viết thường); khoảng trắng nếu không nằm trên phím nào. */
    fun charToT9(ch: Char): Char = when (ch) {
        in 'a'..'c' -> '2'
        in 'd'..'f' -> '3'
        in 'g'..'i' -> '4'
        in 'j'..'l' -> '5'
        in 'm'..'o' -> '6'
        in 'p'..'s' -> '7'
        in 't'..'v' -> '8'
        in 'w'..'z' -> '9'
        in '0'..'9' -> ch
        else -> ' '
    }

    fun nameToT9Digits(name: String): String {
        val clean = stripVietnameseAccents(name)
        val sb = StringBuilder(clean.length)
        for (ch in clean) {
            val digit = charToT9(ch)
            if (digit != ' ') sb.append(digit)
        }
        return sb.toString()
    }

    fun matches(queryDigits: String, normalizedPhone: String, contactT9Digits: String): Boolean {
        val q = queryDigits.filter { it.isDigit() }
        if (q.isEmpty()) return false
        return normalizedPhone.contains(q) || contactT9Digits.contains(q)
    }
}
