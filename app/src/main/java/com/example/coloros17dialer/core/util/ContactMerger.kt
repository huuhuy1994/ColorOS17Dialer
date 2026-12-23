package com.example.coloros17dialer.core.util

import com.example.coloros17dialer.core.model.ContactItem

/** Gộp các liên hệ trùng tên thành một dòng, các số còn lại nằm trong [ContactItem.extraNumbers]. */
object ContactMerger {
    fun merge(list: List<ContactItem>): List<ContactItem> {
        val groups = LinkedHashMap<String, MutableList<ContactItem>>()
        for ((index, c) in list.withIndex()) {
            val name = c.name.trim().lowercase()
            val key = if (name.isEmpty()) "\u0000#$index" else name
            groups.getOrPut(key) { ArrayList() }.add(c)
        }
        return groups.values.map { g ->
            val primary = g.first()
            if (g.size == 1) {
                primary
            } else {
                val seen = HashSet<String>()
                seen.add(primary.normalizedNumber)
                val extras = g.drop(1).filter { seen.add(it.normalizedNumber) }
                primary.copy(
                    isStarred = g.any { it.isStarred },
                    extraNumbers = extras,
                    photoUri = g.firstNotNullOfOrNull { it.photoUri }
                )
            }
        }
    }

    /** Mọi id liên hệ nằm trong một dòng đã gộp (để ghim sao cho cả nhóm). */
    fun allIds(c: ContactItem): List<Long> = (listOf(c.id) + c.extraNumbers.map { it.id }).distinct()
}
