package com.example.buyukrehber.data

import android.content.Context
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.Locale

data class Contact(
    val id: Long,
    val lookupKey: String?,
    val name: String,
    val number: String,
    val photoUri: String? = null,
    val starred: Boolean = false
) {
    /** Sadece rakamlar ve '+' içeren, aranabilir numara. */
    val digits: String = number.filter { it.isDigit() || it == '+' }

    /** LazyColumn için benzersiz anahtar. */
    val key: String = "$id|$digits"
}

object ContactsRepository {

    suspend fun load(context: Context): List<Contact> = withContext(Dispatchers.IO) {
        val unique = LinkedHashMap<String, Contact>()
        try {
            val projection = arrayOf(
                Phone.CONTACT_ID,
                Phone.LOOKUP_KEY,
                Phone.DISPLAY_NAME,
                Phone.NUMBER,
                ContactsContract.Contacts.PHOTO_THUMBNAIL_URI,
                ContactsContract.Contacts.STARRED
            )
            context.contentResolver
                .query(Phone.CONTENT_URI, projection, null, null, null)
                ?.use { c ->
                    val idIdx = c.getColumnIndexOrThrow(Phone.CONTACT_ID)
                    val lookupIdx = c.getColumnIndexOrThrow(Phone.LOOKUP_KEY)
                    val nameIdx = c.getColumnIndexOrThrow(Phone.DISPLAY_NAME)
                    val numIdx = c.getColumnIndexOrThrow(Phone.NUMBER)
                    val photoIdx = c.getColumnIndexOrThrow(ContactsContract.Contacts.PHOTO_THUMBNAIL_URI)
                    val starIdx = c.getColumnIndexOrThrow(ContactsContract.Contacts.STARRED)
                    while (c.moveToNext()) {
                        val name = c.getString(nameIdx)?.trim().orEmpty()
                        val number = c.getString(numIdx)?.trim().orEmpty()
                        if (name.isEmpty() || number.none { it.isDigit() }) continue
                        val contact = Contact(
                            id = c.getLong(idIdx),
                            lookupKey = c.getString(lookupIdx),
                            name = name,
                            number = number,
                            photoUri = c.getString(photoIdx),
                            starred = c.getInt(starIdx) == 1
                        )
                        unique.putIfAbsent(contact.key, contact)
                    }
                }
        } catch (e: SecurityException) {
            return@withContext emptyList<Contact>()
        } catch (e: Exception) {
            return@withContext emptyList<Contact>()
        }

        val collator = Collator.getInstance(Locale("tr", "TR")).apply {
            strength = Collator.SECONDARY
        }
        // Baştaki nokta/boşluk gibi işaretler sıralamayı bozmasın (ör. ". AŞKIM" → A harfi altında).
        unique.values.sortedWith { a, b ->
            val ka = a.name.dropWhile { !it.isLetterOrDigit() }
            val kb = b.name.dropWhile { !it.isLetterOrDigit() }
            val r = collator.compare(ka, kb)
            if (r != 0) r else collator.compare(a.name, b.name)
        }
    }
}
