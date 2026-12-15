package com.example.coloros17dialer.core.data

import com.example.coloros17dialer.core.model.GroupedRecentCall
import com.example.coloros17dialer.core.model.RecentCallItem

/**
 * Pure-Kotlin consecutive call log grouper.
 * Collapses adjacent calls from the same normalized number (e.g. 3 consecutive calls from "Vợ"
 * become a single clean card "Vợ (3)") while preserving chronological order.
 */
object CallLogGrouper {

    fun groupConsecutive(items: List<RecentCallItem>, enabled: Boolean = true): List<GroupedRecentCall> {
        if (items.isEmpty()) return emptyList()
        if (!enabled) return items.map { GroupedRecentCall(primary = it, count = 1, items = listOf(it)) }

        val result = ArrayList<GroupedRecentCall>()
        var currentGroup = ArrayList<RecentCallItem>()

        fun keyFor(item: RecentCallItem): String =
            item.assessment.normalizedNumber.ifEmpty { item.number.trim() }

        for (item in items) {
            if (currentGroup.isEmpty()) {
                currentGroup.add(item)
            } else if (keyFor(currentGroup.first()) == keyFor(item)) {
                currentGroup.add(item)
            } else {
                result.add(GroupedRecentCall(currentGroup.first(), currentGroup.size, currentGroup.toList()))
                currentGroup = ArrayList<RecentCallItem>().apply { add(item) }
            }
        }
        if (currentGroup.isNotEmpty()) {
            result.add(GroupedRecentCall(currentGroup.first(), currentGroup.size, currentGroup.toList()))
        }
        return result
    }
}
