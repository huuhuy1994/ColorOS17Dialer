package com.example.coloros17dialer.core.t9

import com.example.coloros17dialer.core.model.ContactItem

/** Tên đã đổi sang số phím, kèm vị trí đầu mỗi từ để tìm "26" ra "An Nguyễn". */
class T9Name(name: String) {
    private val digits: String
    private val starts: IntArray
    /** Vị trí từng chữ số trong tên gốc; rỗng nếu tên có ký tự ghép nên không tô đậm được chính xác. */
    private val origin: IntArray

    init {
        val clean = VietnameseT9Matcher.stripVietnameseAccents(name)
        val sb = StringBuilder(clean.length)
        val begin = ArrayList<Int>()
        val from = ArrayList<Int>()
        var inWord = false
        for (i in clean.indices) {
            val one = VietnameseT9Matcher.charToT9(clean[i])
            if (one == ' ') {
                inWord = false
                continue
            }
            if (!inWord) begin += sb.length
            inWord = true
            sb.append(one)
            from += i
        }
        digits = sb.toString()
        starts = begin.toIntArray()
        origin = if (clean.length == name.length) from.toIntArray() else IntArray(0)
    }

    private fun wordStart(q: String): Int = starts.firstOrNull { digits.startsWith(q, it) } ?: -1

    fun startsWord(q: String): Boolean = wordStart(q) >= 0

    /** Đoạn chữ trong tên ứng với các phím đã gõ. */
    fun range(q: String): IntRange? {
        if (q.isEmpty() || origin.isEmpty()) return null
        val at = wordStart(q).takeIf { it >= 0 } ?: digits.indexOf(q)
        if (at < 0 || at + q.length > origin.size) return null
        return origin[at]..origin[at + q.length - 1]
    }
}

/** Xếp hạng người khớp với các phím đã gõ: đầu số và đầu tên đứng trước, khớp ở giữa đứng sau. */
object KeypadMatcher {
    class Hit(val contact: ContactItem, val number: ContactItem, val rank: Int)

    fun search(contacts: List<ContactItem>, raw: String, nameOf: (String) -> T9Name): List<Hit> {
        val q = raw.filter { it.isDigit() }
        if (q.isEmpty()) return emptyList()
        val out = ArrayList<Hit>()
        for (c in contacts) {
            val number = (sequenceOf(c) + c.extraNumbers.asSequence()).firstOrNull { it.normalizedNumber.contains(q) }
            val byName = c.t9Digits.contains(q)
            if (number == null && !byName) continue
            val rank = when {
                number != null && number.normalizedNumber == q -> 0
                number != null && number.normalizedNumber.startsWith(q) -> 1
                byName && nameOf(c.name).startsWord(q) -> 2
                number != null && number.normalizedNumber.endsWith(q) -> 3
                else -> 4
            }
            out += Hit(c, number ?: c, rank)
        }
        out.sortBy { it.rank }
        return out
    }

    /** Ngắt nhóm số ngay trong lúc gõ: 0912 345 678, 024 3825 1234, 1900 1234. */
    fun formatTyping(raw: String): String {
        if (raw.length < 4 || raw.any { !it.isDigit() }) return raw
        val cuts = when {
            raw.startsWith("1800") || raw.startsWith("1900") -> intArrayOf(4)
            raw.startsWith("02") -> intArrayOf(3, 7)
            raw.startsWith("0") -> intArrayOf(4, 7)
            else -> return raw
        }
        val sb = StringBuilder(raw.length + 2)
        raw.forEachIndexed { i, c ->
            if (i in cuts) sb.append(' ')
            sb.append(c)
        }
        return sb.toString()
    }

    /** Đoạn trong [shown] (đã ngắt nhóm) ứng với dãy số [q]. */
    fun numberRange(shown: String, q: String): IntRange? {
        if (q.isEmpty()) return null
        val at = ArrayList<Int>()
        val plain = StringBuilder()
        shown.forEachIndexed { i, c -> if (c.isDigit()) { plain.append(c); at += i } }
        val s = plain.indexOf(q)
        return if (s < 0) null else at[s]..at[s + q.length - 1]
    }
}
