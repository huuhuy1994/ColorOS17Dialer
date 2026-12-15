package com.example.coloros17dialer.core.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import com.example.coloros17dialer.core.model.CallerAssessment
import com.example.coloros17dialer.core.model.ContactItem
import com.example.coloros17dialer.core.model.RecentCallItem
import com.example.coloros17dialer.core.spam.CommunitySpamDbManager
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier
import com.example.coloros17dialer.core.storage.DialerPrefs
import com.example.coloros17dialer.core.t9.VietnameseT9Matcher

class TelecomRepository(private val context: Context) {

    private val prefs = DialerPrefs(context)

    fun hasPermission(perm: String): Boolean =
        ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun getSimPhoneAccounts(): List<PhoneAccountHandle> {
        if (!hasPermission(Manifest.permission.READ_PHONE_STATE)) return emptyList()
        return try {
            val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            tm?.callCapablePhoneAccounts ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    @SuppressLint("MissingPermission")
    fun placeCall(rawNumber: String, simSlotIndex: Int = prefs.preferredSimSlot): Boolean {
        val clean = rawNumber.trim()
        if (clean.isEmpty()) return false
        val uri = Uri.fromParts("tel", clean, null)
        return try {
            val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            val accounts = getSimPhoneAccounts()
            if (tm != null && hasPermission(Manifest.permission.CALL_PHONE)) {
                val extras = Bundle()
                if (accounts.isNotEmpty()) {
                    val chosen = accounts[simSlotIndex.coerceIn(0, accounts.lastIndex)]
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

    fun loadContacts(limit: Int = 500): List<ContactItem> {
        if (!hasPermission(Manifest.permission.READ_CONTACTS)) return emptyList()
        val result = ArrayList<ContactItem>()
        val seen = HashSet<String>()
        try {
            val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.STARRED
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
                            isStarred = cursor.getInt(starIdx) == 1
                        )
                    )
                }
            }
        } catch (_: Throwable) {
        }
        return result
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

    fun evaluateNumber(rawNumber: String?, isRepeatEmergency: Boolean = false): CallerAssessment {
        val norm = VietnamesePhoneClassifier.normalizeNumber(rawNumber)
        val contactName = findContactNameByNumber(rawNumber)
        val userTag = prefs.getUserTag(norm)
        val snapshot = VietnamesePhoneClassifier.ConfigSnapshot(
            shieldEnabled = prefs.shieldEnabled,
            profile = prefs.getEffectiveShieldProfile(),
            blockInternationalWangiri = prefs.blockInternationalWangiri,
            blockAnonymous = prefs.blockAnonymousPrivate,
            blockedNumbers = prefs.getBlockedNumbers(),
            blockedPrefixes = prefs.getBlockedPrefixes(),
            userTagLabel = userTag?.label,
            userTagTrust = userTag?.trustLevel,
            isSavedContact = contactName != null,
            contactName = contactName,
            isEmergencyRepeatCall = isRepeatEmergency,
            verifiedUtilityIdEnabled = prefs.verifiedUtilityIdEnabled,
            communityDb = CommunitySpamDbManager.getActiveDb(context)
        )
        return VietnamesePhoneClassifier.classify(rawNumber, snapshot)
    }

    fun loadRecentCalls(limit: Int = 120): List<RecentCallItem> {
        if (!hasPermission(Manifest.permission.READ_CALL_LOG)) return emptyList()
        val list = ArrayList<RecentCallItem>()
        val contactsMap = loadContacts(600).associateBy({ it.normalizedNumber }, { it.name })
        val accounts = getSimPhoneAccounts()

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
                    val cachedName = c.getString(nameIdx)?.takeIf { it.isNotBlank() } ?: contactsMap[norm]
                    val userTag = prefs.getUserTag(norm)
                    val simId = c.getString(accIdx) ?: ""
                    val simSlot = when {
                        accounts.size >= 2 && accounts[1].id == simId -> "SIM 2"
                        else -> "SIM 1"
                    }
                    val assessment = VietnamesePhoneClassifier.classify(
                        rawNumber = rawNum,
                        cfg = VietnamesePhoneClassifier.ConfigSnapshot(
                            shieldEnabled = prefs.shieldEnabled,
                            profile = prefs.getEffectiveShieldProfile(),
                            blockInternationalWangiri = prefs.blockInternationalWangiri,
                            blockAnonymous = prefs.blockAnonymousPrivate,
                            blockedNumbers = prefs.getBlockedNumbers(),
                            blockedPrefixes = prefs.getBlockedPrefixes(),
                            userTagLabel = userTag?.label,
                            userTagTrust = userTag?.trustLevel,
                            isSavedContact = cachedName != null,
                            contactName = cachedName,
                            verifiedUtilityIdEnabled = prefs.verifiedUtilityIdEnabled,
                            communityDb = CommunitySpamDbManager.getActiveDb(context)
                        )
                    )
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
}
