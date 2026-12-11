package com.mb.contact.app.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Photo
import android.provider.ContactsContract.Data
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Kişi fotoğrafı: Rehber sağlayıcısındaki Photo veri satırı. */
object ContactPhoto {

    /** Varsa tam boy fotoğraf URI'si (yoksa sağlayıcı küçük resmi verir); fotoğraf yoksa null. */
    suspend fun fullUri(context: Context, contactId: Long): String? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.query(
                ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId),
                arrayOf(ContactsContract.Contacts.PHOTO_URI), null, null, null
            )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()
    }

    /** WRITE_CONTACTS gerekir. */
    suspend fun save(context: Context, rawContactId: Long, jpeg: ByteArray): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val rowId = resolver.query(
                Data.CONTENT_URI, arrayOf(Data._ID),
                "${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} = ?",
                arrayOf(rawContactId.toString(), Photo.CONTENT_ITEM_TYPE), null
            )?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
            val values = ContentValues().apply {
                put(Photo.PHOTO, jpeg)
                put(Data.IS_PRIMARY, 1)
                put(Data.IS_SUPER_PRIMARY, 1)
            }
            if (rowId != null) {
                resolver.update(ContentUris.withAppendedId(Data.CONTENT_URI, rowId), values, null, null) > 0
            } else {
                values.put(Data.RAW_CONTACT_ID, rawContactId)
                values.put(Data.MIMETYPE, Photo.CONTENT_ITEM_TYPE)
                resolver.insert(Data.CONTENT_URI, values) != null
            }
        }.getOrDefault(false)
    }

    /** Birleştirilmiş kişinin tüm fotoğraf satırlarını siler; WhatsApp kayıtlarına dokunmaz. */
    suspend fun remove(context: Context, contactId: Long): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val ids = ArrayList<Long>()
            context.contentResolver.query(
                Data.CONTENT_URI, arrayOf(Data._ID, ContactsContract.RawContacts.ACCOUNT_TYPE),
                "${Data.CONTACT_ID} = ? AND ${Data.MIMETYPE} = ?",
                arrayOf(contactId.toString(), Photo.CONTENT_ITEM_TYPE), null
            )?.use { c ->
                while (c.moveToNext()) {
                    val type = c.getString(1)
                    if (type != WA_PACKAGE && type != WA_BUSINESS_PACKAGE) ids += c.getLong(0)
                }
            }
            var deleted = 0
            for (id in ids) {
                deleted += context.contentResolver.delete(
                    ContentUris.withAppendedId(Data.CONTENT_URI, id), null, null
                )
            }
            deleted > 0
        }.getOrDefault(false)
    }
}
