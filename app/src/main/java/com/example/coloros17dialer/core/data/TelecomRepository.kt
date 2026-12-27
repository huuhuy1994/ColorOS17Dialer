package com.example.coloros17dialer.core.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.text.format.DateUtils
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.example.coloros17dialer.core.model.CallerAssessment
import com.example.coloros17dialer.core.model.CallerTrustLevel
import com.example.coloros17dialer.core.model.ContactItem
import com.example.coloros17dialer.core.model.RecentCallItem
import com.example.coloros17dialer.core.spam.CommunitySpamDbManager
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import com.example.coloros17dialer.core.storage.DialerPrefs
import com.example.coloros17dialer.core.t9.VietnameseT9Matcher
import com.example.coloros17dialer.core.util.DialCodes
import com.example.coloros17dialer.service.CallSessionBus
import java.text.Collator
import java.util.Calendar
import java.util.Locale

class TelecomRepository(private val context: Context) {

    private val prefs = DialerPrefs(context)

    fun hasPermission(perm: String): Boolean =
        ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun getSimPhoneAccounts(): List<PhoneAccountHandle> {
        if (!hasPermission(Manifest.permission.READ_PHONE_STATE)) return emptyList()
        return try {
            val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
                ?: return emptyList()
            val all = tm.callCapablePhoneAccounts ?: return emptyList()
            // Bỏ tài khoản gọi qua Internet của ứng dụng khác; chỉ giữ SIM và xếp theo khe.
            val sims = all.filter {
                tm.getPhoneAccount(it)?.hasCapabilities(PhoneAccount.CAPABILITY_SIM_SUBSCRIPTION) == true
            }
            sims.ifEmpty { all }.sortedBy { simSlotIndexOf(it) }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /** Khe SIM (0, 1) của tài khoản gọi; không xác định được thì xếp cuối và giữ thứ tự hệ thống trả về. */
    @SuppressLint("MissingPermission")
    private fun simSlotIndexOf(handle: PhoneAccountHandle): Int {
        val subId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val telephony = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            telephony?.getSubscriptionId(handle)
        } else {
            handle.id.toIntOrNull()
        } ?: return UNKNOWN_SLOT
        val slot = SubscriptionManager.getSlotIndex(subId)
        return if (slot >= 0) slot else UNKNOWN_SLOT
    }

    fun resolveSmartSimSlot(rawNumber: String, explicitSlot: Int? = null): Int {
        val norm = VietnamesePhoneClassifier.normalizeNumber(rawNumber)
        if (explicitSlot != null) {
            if (prefs.smartDualSimMemory && norm.isNotEmpty()) {
                prefs.saveContactSimSlot(norm, explicitSlot)
            }
            return explicitSlot
        }
        if (prefs.smartDualSimMemory && norm.isNotEmpty()) {
            prefs.getContactSimSlot(norm)?.let { return it }
        }
        return prefs.preferredSimSlot
    }

    @SuppressLint("MissingPermission")
    fun placeCall(rawNumber: String, simSlotIndex: Int? = null): Boolean {
        val clean = rawNumber.trim()
        if (clean.isEmpty()) return false
        val resolvedSlot = resolveSmartSimSlot(DialCodes.withoutPostDial(clean), simSlotIndex)
        val uri = Uri.fromParts("tel", clean, null)
        return try {
            val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            val accounts = getSimPhoneAccounts()
            if (tm != null && hasPermission(Manifest.permission.CALL_PHONE)) {
                val extras = Bundle()
                // Đang có cuộc gọi thì gọi thêm bằng chính SIM đó; SIM kia thường không gọi song song được.
                val inUse = if (CallSessionBus.hasLiveCall()) CallSessionBus.activeCall?.details?.accountHandle else null
                if (inUse != null) {
                    extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, inUse)
                } else if (accounts.isNotEmpty()) {
                    val chosen = accounts[resolvedSlot.coerceIn(0, accounts.lastIndex)]
                    extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, chosen)
                }
                tm.placeCall(uri, extras)
                true
            } else {
                val dialIntent = Intent(Intent.ACTION_DIAL, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(dialIntent)
                true
            }
        } catch (_: Throwable) {
            try {
                context.startActivity(Intent(Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (_: Throwable) {
                false
            }
        }
    }

    fun loadContacts(limit: Int = MAX_CONTACT_ROWS): List<ContactItem> {
        if (!hasPermission(Manifest.permission.READ_CONTACTS)) return emptyList()
        val result = ArrayList<ContactItem>()
        val seen = HashSet<String>()
        try {
            val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.STARRED,
                ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI
            )
            context.contentResolver.query(
                uri,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.STARRED} DESC, ${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val starIdx = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.STARRED)
                val photoIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI)

                while (cursor.moveToNext() && result.size < limit) {
                    val name = cursor.getString(nameIdx)?.trim() ?: continue
                    val rawNum = cursor.getString(numIdx)?.trim() ?: continue
                    val norm = VietnamesePhoneClassifier.normalizeNumber(rawNum)
                    val dedupeKey = "$name|$norm"
                    if (norm.isEmpty() || !seen.add(dedupeKey)) continue
                    result.add(
                        ContactItem(
                            id = cursor.getLong(idIdx),
                            name = name,
                            phoneNumber = VietnamesePhoneClassifier.formatDisplayNumber(rawNum),
                            normalizedNumber = norm,
                            t9Digits = VietnameseT9Matcher.nameToT9Digits(name),
                            isStarred = cursor.getInt(starIdx) == 1,
                            photoUri = if (photoIdx >= 0) cursor.getString(photoIdx) else null,
                            rawNumber = rawNum
                        )
                    )
                }
            }
        } catch (_: Throwable) {
        }
        return sortVietnamese(result)
    }

    /** Yêu thích trước, sau đó xếp theo bảng chữ cái tiếng Việt (Đ đứng sau D). */
    private fun sortVietnamese(list: List<ContactItem>): List<ContactItem> = try {
        val collator = Collator.getInstance(Locale("vi", "VN"))
        list.map { it to collator.getCollationKey(it.name) }
            .sortedWith(compareByDescending<Pair<ContactItem, java.text.CollationKey>> { it.first.isStarred }.thenBy { it.second })
            .map { it.first }
    } catch (_: Throwable) {
        list
    }

    fun findContactNameByNumber(rawNumber: String?): String? {
        val norm = VietnamesePhoneClassifier.normalizeNumber(rawNumber)
        if (norm.isEmpty() || !hasPermission(Manifest.permission.READ_CONTACTS)) return null
        return try {
            val lookupUri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(rawNumber)
            )
            context.contentResolver.query(
                lookupUri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Throwable) {
            null
        }
    }

    /** Cấu hình lọc hiện tại, chưa gắn số cụ thể. Đọc một lần rồi dùng cho cả danh sách. */
    private fun baseSnapshot(): VietnamesePhoneClassifier.ConfigSnapshot = VietnamesePhoneClassifier.ConfigSnapshot(
        shieldEnabled = prefs.shieldEnabled,
        profile = prefs.getEffectiveShieldProfile(),
        blockInternationalWangiri = prefs.blockInternationalWangiri,
        blockAnonymous = prefs.blockAnonymousPrivate,
        blockedNumbers = prefs.getBlockedNumbers(),
        blockedPrefixes = prefs.getBlockedPrefixes(),
        vipWhitelistNumbers = prefs.getVipWhitelist(),
        verifiedUtilityIdEnabled = prefs.verifiedUtilityIdEnabled,
        communityDb = CommunitySpamDbManager.getActiveDb(context)
    )

    fun evaluateNumber(rawNumber: String?, isRepeatEmergency: Boolean = false): CallerAssessment {
        val norm = VietnamesePhoneClassifier.normalizeNumber(rawNumber)
        val contactName = findContactNameByNumber(rawNumber)
        val userTag = prefs.getUserTag(norm)
        val snapshot = baseSnapshot().copy(
            userTagLabel = userTag?.label,
            userTagTrust = userTag?.trustLevel,
            isSavedContact = contactName != null,
            contactName = contactName,
            isEmergencyRepeatCall = isRepeatEmergency,
            hourOfDay24 = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        )
        return VietnamesePhoneClassifier.classify(rawNumber, snapshot)
    }

    /**
     * Bỏ chặn hẳn một số: xóa khỏi danh sách chặn của app, nhãn chặn đã gắn và danh sách chặn của máy.
     * Nếu số vẫn bị một quy tắc đầu số chặn thì đưa vào danh sách tin cậy để chắc chắn gọi được.
     */
    fun unblockNumber(rawNumber: String) {
        val norm = VietnamesePhoneClassifier.normalizeNumber(rawNumber)
        if (norm.isEmpty()) return
        prefs.removeBlockedNumber(norm)
        if (prefs.getUserTag(norm)?.trustLevel == CallerTrustLevel.SCAM_BLOCKED) prefs.removeUserTag(norm)
        SystemBlockedNumberSync.removeNumberFromSystem(context, norm)
        CallSessionBus.clearScreened()
        if (evaluateNumber(rawNumber).trustLevel == CallerTrustLevel.SCAM_BLOCKED) prefs.addVipNumber(norm)
    }

    /** Chặn một số trong app và trong danh sách chặn của máy (nếu người dùng bật đồng bộ). */
    fun blockNumber(rawNumber: String, label: String) {
        val norm = VietnamesePhoneClassifier.normalizeNumber(rawNumber)
        if (norm.isEmpty()) return
        prefs.removeVipNumber(norm)
        prefs.saveUserTag(norm, label, CallerTrustLevel.SCAM_BLOCKED)
        if (prefs.autoSyncSystemBlocked) SystemBlockedNumberSync.pushNumberToSystem(context, norm)
        CallSessionBus.clearScreened()
    }

    /** Tin cậy một số: gỡ mọi hình thức chặn rồi thêm vào danh sách luôn cho gọi. */
    fun trustNumber(rawNumber: String) {
        val norm = VietnamesePhoneClassifier.normalizeNumber(rawNumber)
        if (norm.isEmpty()) return
        unblockNumber(rawNumber)
        prefs.addVipNumber(norm)
        CallSessionBus.clearScreened()
    }

    fun loadRecentCalls(limit: Int = MAX_RECENT_ROWS): List<RecentCallItem> {
        if (!hasPermission(Manifest.permission.READ_CALL_LOG)) return emptyList()
        val list = ArrayList<RecentCallItem>()
        val contactsMap = loadContacts().associateBy({ it.normalizedNumber }, { it.name })
        val accounts = getSimPhoneAccounts()
        val base = baseSnapshot()
        val assessed = HashMap<String, CallerAssessment>()

        try {
            val projection = arrayOf(
                CallLog.Calls._ID,
                CallLog.Calls.NUMBER,
                CallLog.Calls.CACHED_NAME,
                CallLog.Calls.TYPE,
                CallLog.Calls.DATE,
                CallLog.Calls.DURATION,
                CallLog.Calls.PHONE_ACCOUNT_ID
            )
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                null,
                null,
                "${CallLog.Calls.DATE} DESC"
            )?.use { c ->
                val idIdx = c.getColumnIndexOrThrow(CallLog.Calls._ID)
                val numIdx = c.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
                val nameIdx = c.getColumnIndexOrThrow(CallLog.Calls.CACHED_NAME)
                val typeIdx = c.getColumnIndexOrThrow(CallLog.Calls.TYPE)
                val dateIdx = c.getColumnIndexOrThrow(CallLog.Calls.DATE)
                val durIdx = c.getColumnIndexOrThrow(CallLog.Calls.DURATION)
                val accIdx = c.getColumnIndexOrThrow(CallLog.Calls.PHONE_ACCOUNT_ID)

                while (c.moveToNext() && list.size < limit) {
                    val rawNum = c.getString(numIdx) ?: ""
                    val norm = VietnamesePhoneClassifier.normalizeNumber(rawNum)
                    // Tên trong danh bạ hiện tại đúng hơn tên hệ thống lưu lúc gọi.
                    val cachedName = contactsMap[norm] ?: c.getString(nameIdx)?.takeIf { it.isNotBlank() }
                    val simId = c.getString(accIdx) ?: ""
                    val simSlot = when {
                        accounts.size >= 2 && accounts[1].id == simId -> "SIM 2"
                        accounts.size >= 2 && accounts[0].id != simId && simId.isNotEmpty() -> "SIM khác"
                        else -> "SIM 1"
                    }
                    val assessment = assessed.getOrPut("$rawNum|${cachedName.orEmpty()}") {
                        val userTag = prefs.getUserTag(norm)
                        VietnamesePhoneClassifier.classify(
                            rawNumber = rawNum,
                            cfg = base.copy(
                                userTagLabel = userTag?.label,
                                userTagTrust = userTag?.trustLevel,
                                isSavedContact = cachedName != null,
                                contactName = cachedName
                            )
                        )
                    }
                    list.add(
                        RecentCallItem(
                            id = c.getLong(idIdx),
                            number = rawNum,
                            cachedName = cachedName,
                            callType = c.getInt(typeIdx),
                            timestampMs = c.getLong(dateIdx),
                            durationSec = c.getLong(durIdx),
                            simSlotLabel = simSlot,
                            assessment = assessment
                        )
                    )
                }
            }
        } catch (_: Throwable) {
        }
        return list
    }

    /**
     * Builds a concise Pre-Call Context string (last call history + saved call note)
     * so the user immediately remembers prior context BEFORE answering.
     */
    fun buildPreCallContextSummary(rawNumber: String?): String? {
        val norm = VietnamesePhoneClassifier.normalizeNumber(rawNumber)
        if (norm.length < 4) return null
        val parts = mutableListOf<String>()

        val note = prefs.getCallNote(norm)
        if (note.isNotBlank()) {
            parts.add("Ghi chú: ${note.take(90)}")
        }

        if (hasPermission(Manifest.permission.READ_CALL_LOG)) {
            val tail = norm.takeLast(minOf(8, norm.length))
            try {
                context.contentResolver.query(
                    CallLog.Calls.CONTENT_URI,
                    arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.DATE, CallLog.Calls.DURATION, CallLog.Calls.TYPE),
                    "${CallLog.Calls.NUMBER} LIKE ?",
                    arrayOf("%$tail"),
                    "${CallLog.Calls.DATE} DESC"
                )?.use { c ->
                    if (c.moveToFirst()) {
                        val ts = c.getLong(1)
                        val durSec = c.getLong(2)
                        val type = c.getInt(3)
                        val rel = DateUtils.getRelativeTimeSpanString(
                            ts, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
                        )
                        val typeStr = when (type) {
                            CallLog.Calls.MISSED_TYPE -> "Nhỡ"
                            CallLog.Calls.OUTGOING_TYPE -> "Gọi đi"
                            else -> "Gọi đến"
                        }
                        val durStr = if (durSec >= 60) "${durSec / 60}p${durSec % 60}s" else if (durSec > 0) "${durSec}s" else ""
                        parts.add(if (durStr.isNotEmpty()) "$typeStr $rel · $durStr" else "$typeStr $rel")
                    }
                }
            } catch (_: Throwable) {
            }
        }
        return if (parts.isEmpty()) null else parts.joinToString("  ·  ")
    }

    fun deleteCallLogIds(ids: List<Long>): Int {
        if (ids.isEmpty() || !hasPermission(Manifest.permission.WRITE_CALL_LOG)) return 0
        return try {
            val placeholders = ids.joinToString(",") { "?" }
            val args = ids.map { it.toString() }.toTypedArray()
            context.contentResolver.delete(
                CallLog.Calls.CONTENT_URI,
                "${CallLog.Calls._ID} IN ($placeholders)",
                args
            )
        } catch (_: Throwable) {
            0
        }
    }

    /** Đánh dấu đã xem mọi cuộc gọi nhỡ và xóa thông báo nhỡ của hệ thống. */
    @SuppressLint("MissingPermission")
    fun markMissedCallsSeen() {
        try {
            (context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager)?.cancelMissedCallsNotification()
        } catch (_: Throwable) {
        }
        if (!hasPermission(Manifest.permission.WRITE_CALL_LOG)) return
        try {
            val values = ContentValues().apply {
                put(CallLog.Calls.NEW, 0)
                put(CallLog.Calls.IS_READ, 1)
            }
            context.contentResolver.update(
                CallLog.Calls.CONTENT_URI,
                values,
                "${CallLog.Calls.NEW} = 1 AND ${CallLog.Calls.TYPE} = ?",
                arrayOf(CallLog.Calls.MISSED_TYPE.toString())
            )
        } catch (_: Throwable) {
        }
    }

    private companion object {
        const val UNKNOWN_SLOT = 99
        const val MAX_CONTACT_ROWS = 20_000
        const val MAX_RECENT_ROWS = 600
    }
}
