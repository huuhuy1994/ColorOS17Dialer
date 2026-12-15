package com.example.coloros17dialer.core.data

import android.content.ContentValues
import android.content.Context
import android.provider.BlockedNumberContract
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import com.example.coloros17dialer.core.storage.DialerPrefs

/**
 * 2-Way Synchronizer with Android's system-wide BlockedNumberContract.
 * Works seamlessly when ColorOS17Dialer holds ROLE_DIALER (Default Phone App).
 * Safely degrades to no-op with clear status if ROLE_DIALER has not been granted yet.
 */
object SystemBlockedNumberSync {

    data class SyncReport(
        val canAccessSystemBlocklist: Boolean,
        val systemTotalCount: Int,
        val importedToAppCount: Int,
        val pushedToSystemCount: Int,
        val message: String
    )

    fun canAccess(context: Context): Boolean {
        return try {
            BlockedNumberContract.canCurrentUserBlockNumbers(context)
        } catch (_: Throwable) {
            false
        }
    }

    fun readSystemBlockedNumbers(context: Context): Set<String> {
        val out = LinkedHashSet<String>()
        if (!canAccess(context)) return out
        try {
            val projection = arrayOf(
                BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER,
                BlockedNumberContract.BlockedNumbers.COLUMN_E164_NUMBER
            )
            context.contentResolver.query(
                BlockedNumberContract.BlockedNumbers.CONTENT_URI,
                projection,
                null,
                null,
                null
            )?.use { c ->
                val origIdx = c.getColumnIndex(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER)
                val e164Idx = c.getColumnIndex(BlockedNumberContract.BlockedNumbers.COLUMN_E164_NUMBER)
                while (c.moveToNext()) {
                    val raw = (if (origIdx >= 0) c.getString(origIdx) else null)
                        ?.takeIf { it.isNotBlank() }
                        ?: (if (e164Idx >= 0) c.getString(e164Idx) else null)
                    val norm = VietnamesePhoneClassifier.normalizeNumber(raw)
                    if (norm.isNotEmpty()) out.add(norm)
                }
            }
        } catch (_: Throwable) {
        }
        return out
    }

    fun pushNumberToSystem(context: Context, rawNumber: String): Boolean {
        val norm = VietnamesePhoneClassifier.normalizeNumber(rawNumber)
        if (norm.isEmpty() || !canAccess(context)) return false
        return try {
            if (BlockedNumberContract.isBlocked(context, norm)) return true
            val values = ContentValues().apply {
                put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, norm)
            }
            context.contentResolver.insert(BlockedNumberContract.BlockedNumbers.CONTENT_URI, values) != null
        } catch (_: Throwable) {
            false
        }
    }

    fun removeNumberFromSystem(context: Context, rawNumber: String): Boolean {
        val norm = VietnamesePhoneClassifier.normalizeNumber(rawNumber)
        if (norm.isEmpty() || !canAccess(context)) return false
        return try {
            BlockedNumberContract.unblock(context, norm) > 0
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Full 2-way merge:
     * 1) Imports all numbers previously blocked in stock ColorOS/Android dialer into ColorOS17Dialer.
     * 2) Pushes numbers blocked inside ColorOS17Dialer back to Android system blocklist.
     */
    fun syncTwoWay(context: Context): SyncReport {
        val prefs = DialerPrefs(context)
        if (!canAccess(context)) {
            return SyncReport(
                canAccessSystemBlocklist = false,
                systemTotalCount = 0,
                importedToAppCount = 0,
                pushedToSystemCount = 0,
                message = "Cần đặt làm Trình gọi điện mặc định để đồng bộ danh sách chặn hệ thống."
            )
        }

        val systemSet = readSystemBlockedNumbers(context)
        val appSet = prefs.getBlockedNumbers()

        var imported = 0
        for (num in systemSet) {
            if (!appSet.contains(num)) {
                prefs.addBlockedNumber(num)
                imported++
            }
        }

        var pushed = 0
        for (num in appSet) {
            if (!systemSet.contains(num)) {
                if (pushNumberToSystem(context, num)) pushed++
            }
        }

        val finalTotal = systemSet.size + pushed
        prefs.lastSystemBlockedSyncCount = finalTotal
        prefs.lastSystemBlockedSyncAtMs = System.currentTimeMillis()

        val msg = "Đồng bộ xong: nhập $imported số từ máy, đẩy $pushed số lên hệ thống (tổng $finalTotal số)."
        return SyncReport(
            canAccessSystemBlocklist = true,
            systemTotalCount = finalTotal,
            importedToAppCount = imported,
            pushedToSystemCount = pushed,
            message = msg
        )
    }
}
