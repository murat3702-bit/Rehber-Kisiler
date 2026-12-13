package com.mb.contact.app.data

import com.mb.contact.app.str
import com.mb.contact.app.R
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.RingtoneManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Kişiye özel zil sesi (ContactsContract.Contacts.CUSTOM_RINGTONE). null = varsayılan. */
object ContactRingtone {

    private fun contactUri(id: Long) = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, id)

    suspend fun load(context: Context, contactId: Long): String? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.query(
                contactUri(contactId), arrayOf(ContactsContract.Contacts.CUSTOM_RINGTONE), null, null, null
            )?.use { c -> if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null }
        }.getOrNull()
    }

    /** WRITE_CONTACTS gerekir. [uri] null ise varsayılana döner. */
    suspend fun save(context: Context, contactId: Long, uri: String?): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val values = ContentValues()
            if (uri == null) values.putNull(ContactsContract.Contacts.CUSTOM_RINGTONE)
            else values.put(ContactsContract.Contacts.CUSTOM_RINGTONE, uri)
            context.contentResolver.update(contactUri(contactId), values, null, null) > 0
        }.getOrDefault(false)
    }

    /** Ekranda gösterilecek dosya / ses adı. */
    suspend fun title(context: Context, uri: String): String = withContext(Dispatchers.IO) {
        val parsed = Uri.parse(uri)
        runCatching {
            context.contentResolver.query(parsed, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: runCatching { RingtoneManager.getRingtone(context, parsed)?.getTitle(context) }.getOrNull()
            ?: str(R.string.custom_sound)
    }
}
