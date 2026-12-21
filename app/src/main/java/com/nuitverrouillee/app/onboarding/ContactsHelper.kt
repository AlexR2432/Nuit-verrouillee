package com.nuitverrouillee.app.onboarding

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import com.nuitverrouillee.app.data.VipContact

/**
 * Lecture d'un contact choisi via le sélecteur système et marquage « favori »
 * (best effort) pour que le mode Ne pas déranger Priorité laisse sonner les VIP.
 */
object ContactsHelper {

    fun readPhone(context: Context, uri: Uri): VipContact? {
        var contactId = -1L
        var name = "Contact"
        try {
            context.contentResolver.query(
                uri,
                arrayOf(
                    ContactsContract.Contacts._ID,
                    ContactsContract.Contacts.DISPLAY_NAME
                ),
                null,
                null,
                null
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return null
                contactId = cursor.getLong(0)
                name = cursor.getString(1)?.takeIf { it.isNotBlank() } ?: "Contact"
            }
        } catch (_: Throwable) {
            return null
        }
        if (contactId < 0) return null

        var number: String? = null
        try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID + "=?",
                arrayOf(contactId.toString()),
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    number = cursor.getString(0)
                }
            }
        } catch (_: Throwable) {
            return null
        }
        return number?.takeIf { it.isNotBlank() }?.let { VipContact(name, it) }
    }

    fun starContacts(context: Context, numbers: List<String>): Int {
        var starred = 0
        for (number in numbers) {
            try {
                val lookup = Uri.withAppendedPath(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI,
                    Uri.encode(number)
                )
                var contactId: Long? = null
                context.contentResolver.query(
                    lookup,
                    arrayOf(ContactsContract.CommonDataKinds.Phone.CONTACT_ID),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) contactId = cursor.getLong(0)
                }
                val id = contactId ?: continue
                val values = ContentValues().apply {
                    put(ContactsContract.Contacts.STARRED, 1)
                }
                val updated = context.contentResolver.update(
                    ContactsContract.Contacts.CONTENT_URI,
                    values,
                    "${ContactsContract.Contacts._ID}=?",
                    arrayOf(id.toString())
                )
                if (updated > 0) starred++
            } catch (_: Throwable) {
                // Certains fournisseurs de contacts refusent la mise à jour : on continue.
            }
        }
        return starred
    }
}
