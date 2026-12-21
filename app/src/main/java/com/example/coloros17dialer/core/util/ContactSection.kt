package com.example.coloros17dialer.core.util

import com.example.coloros17dialer.core.model.ContactItem
import java.text.Normalizer

/** Nhãn nhóm trong danh bạ: "Yêu thích", chữ cái đầu (A–Z, Đ) hoặc "#". */
object ContactSection {
    const val FAVORITES = "Yêu thích"

    fun label(c: ContactItem): String {
        if (c.isStarred) return FAVORITES
        val ch = c.name.trim().firstOrNull() ?: return "#"
        if (ch == 'Đ' || ch == 'đ') return "Đ"
        val base = Normalizer.normalize(ch.toString(), Normalizer.Form.NFD).firstOrNull() ?: ch
        return if (base.isLetter()) base.uppercaseChar().toString() else "#"
    }
}
