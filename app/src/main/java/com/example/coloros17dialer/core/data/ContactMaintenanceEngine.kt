package com.example.coloros17dialer.core.data

import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.ContactsContract
import com.example.coloros17dialer.core.model.ContactItem
import com.example.coloros17dialer.core.spam.VietnamesePhoneClassifier

object ContactMaintenanceEngine {

    data class DuplicateGroup(
        val normalizedNumber: String,
        val contacts: List<ContactItem>
    )

    data class LegacyNumberCandidate(
        val contact: ContactItem,
        val converted10Digit: String
    )

    private val legacyVnMap = mapOf(
        // Viettel
        "0162" to "032", "0163" to "033", "0164" to "034", "0165" to "035",
        "0166" to "036", "0167" to "037", "0168" to "038", "0169" to "039",
        // Mobifone
        "0120" to "070", "0121" to "079", "0122" to "077", "0126" to "076", "0128" to "078",
        // Vinaphone
        "0123" to "083", "0124" to "084", "0125" to "085", "0127" to "081", "0129" to "082",
        // Vietnamobile
        "0186" to "056", "0188" to "058",
        // Gmobile
        "0199" to "059"
    )

    fun convertLegacy11To10(rawNumber: String?): String? {
        val norm = VietnamesePhoneClassifier.normalizeNumber(rawNumber)
        if (norm.length != 11 || !norm.startsWith("01")) return null
        val pfx4 = norm.take(4)
        val newPfx = legacyVnMap[pfx4] ?: return null
        return newPfx + norm.substring(4)
    }

    fun findDuplicateContacts(contacts: List<ContactItem>): List<DuplicateGroup> {
        return contacts
            .filter { it.normalizedNumber.length >= 7 }
            .groupBy { it.normalizedNumber }
            .filterValues { list -> list.map { it.id }.distinct().size > 1 || list.size > 1 }
            .map { (num, list) -> DuplicateGroup(num, list) }
            .sortedByDescending { it.contacts.size }
    }

    fun findLegacy11DigitContacts(contacts: List<ContactItem>): List<LegacyNumberCandidate> {
        return contacts.mapNotNull { c ->
            val conv = convertLegacy11To10(c.normalizedNumber)
            if (conv != null) LegacyNumberCandidate(c, conv) else null
        }
    }

    fun insertNewContact(context: Context, displayName: String, phoneNumber: String): Boolean {
        val cleanName = displayName.trim()
        val cleanPhone = phoneNumber.trim()
        if (cleanName.isEmpty() || cleanPhone.isEmpty()) return false
        return try {
            val ops = ArrayList<ContentProviderOperation>()
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
                    .build()
            )
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE
                    )
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, cleanName)
                    .build()
            )
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE
                    )
                    .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, cleanPhone)
                    .withValue(
                        ContactsContract.CommonDataKinds.Phone.TYPE,
                        ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                    )
                    .build()
            )
            context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun updateContactPhoneNumber(context: Context, contactId: Long, oldNumber: String, newNumber: String): Boolean {
        return try {
            val ops = ArrayList<ContentProviderOperation>()
            ops.add(
                ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                    .withSelection(
                        "${ContactsContract.Data.CONTACT_ID}=? AND ${ContactsContract.Data.MIMETYPE}=? AND ${ContactsContract.CommonDataKinds.Phone.NUMBER}=?",
                        arrayOf(
                            contactId.toString(),
                            ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
                            oldNumber
                        )
                    )
                    .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, newNumber)
                    .build()
            )
            val res = context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            res.firstOrNull()?.count ?: 0 > 0
        } catch (_: Throwable) {
            false
        }
    }

    fun setContactStarred(context: Context, contactId: Long, starred: Boolean): Boolean {
        return try {
            val uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)
            val cv = ContentValues().apply {
                put(ContactsContract.Contacts.STARRED, if (starred) 1 else 0)
            }
            context.contentResolver.update(uri, cv, null, null) > 0
        } catch (_: Throwable) {
            false
        }
    }

    fun updateContactDisplayName(context: Context, contactId: Long, newName: String): Boolean {
        val clean = newName.trim()
        if (clean.isEmpty()) return false
        return try {
            val ops = ArrayList<ContentProviderOperation>()
            ops.add(
                ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                    .withSelection(
                        "${ContactsContract.Data.CONTACT_ID}=? AND ${ContactsContract.Data.MIMETYPE}=?",
                        arrayOf(
                            contactId.toString(),
                            ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE
                        )
                    )
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, clean)
                    .build()
            )
            val res = context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            (res.firstOrNull()?.count ?: 0) > 0
        } catch (_: Throwable) {
            false
        }
    }

    fun deleteContact(context: Context, contactId: Long): Boolean {
        return try {
            context.contentResolver.delete(
                ContactsContract.RawContacts.CONTENT_URI,
                "${ContactsContract.RawContacts.CONTACT_ID}=?",
                arrayOf(contactId.toString())
            ) > 0
        } catch (_: Throwable) {
            false
        }
    }

    fun formatDurationVi(durationSec: Long): String {
        val s = durationSec.coerceAtLeast(0L)
        return when {
            s == 0L -> "Không kết nối"
            s < 60L -> "${s}s"
            s < 3600L -> "${s / 60}p ${s % 60}s"
            else -> "${s / 3600}g ${(s % 3600) / 60}p"
        }
    }
}
