package com.example.buyukrehber.data

import android.content.Context
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.Locale

/** Kişiye ait tek bir telefon numarası ve rehberdeki etiketi (Mobil, Ev, İş...). */
data class PhoneNumber(
    val number: String,
    val label: String?,
    val isPrimary: Boolean = false
) {
    /** Sadece rakamlar ve '+' içeren, aranabilir numara. */
    val digits: String = number.filter { it.isDigit() || it == '+' }
}

/**
 * Rehberdeki bir kişi. Aynı CONTACT_ID altındaki tüm numaralar tek kayıtta toplanır;
 * listede her kişi tek satır olarak görünür.
 */
data class Contact(
    val id: Long,
    val lookupKey: String?,
    val name: String,
    /** Varsayılan (birincil) numara her zaman ilk sıradadır. Boş olmaz. */
    val phones: List<PhoneNumber>,
    val photoUri: String? = null,
    val starred: Boolean = false
) {
    /** Kişinin tüm telefon numaraları (sırasıyla, ilk eleman varsayılan numara). */
    val phoneNumbers: List<String> = phones.map { it.number }

    /** İlk / varsayılan numara. */
    val number: String = phones.firstOrNull()?.number.orEmpty()

    /** İlk / varsayılan numaranın aranabilir hâli. */
    val digits: String = phones.firstOrNull()?.digits.orEmpty()

    /** LazyColumn için benzersiz anahtar (kişi başına tek satır). */
    val key: String = "c$id"
}

object ContactsRepository {

    /** Okuma sırasında bir kişinin numaralarını biriktirmek için geçici yapı. */
    private class Builder(
        val id: Long,
        var lookupKey: String?,
        val name: String,
        var photoUri: String?,
        var starred: Boolean
    ) {
        val phones = ArrayList<PhoneNumber>()
        val seenDigits = HashSet<String>()
    }

    /** Aynı numaranın farklı yazımlarını (0532..., +90532..., boşluklu) tek kabul etmek için. */
    private fun dedupeKey(digits: String): String {
        val only = digits.filter { it.isDigit() }
        return if (only.length > 10) only.takeLast(10) else only
    }

    suspend fun load(context: Context): List<Contact> = withContext(Dispatchers.IO) {
        val builders = LinkedHashMap<Long, Builder>()
        try {
            val projection = arrayOf(
                Phone.CONTACT_ID,
                Phone.LOOKUP_KEY,
                Phone.DISPLAY_NAME,
                Phone.NUMBER,
                Phone.TYPE,
                Phone.LABEL,
                Phone.IS_PRIMARY,
                Phone.IS_SUPER_PRIMARY,
                ContactsContract.Contacts.PHOTO_THUMBNAIL_URI,
                ContactsContract.Contacts.STARRED
            )
            context.contentResolver
                .query(Phone.CONTENT_URI, projection, null, null, "${Phone._ID} ASC")
                ?.use { c ->
                    val idIdx = c.getColumnIndexOrThrow(Phone.CONTACT_ID)
                    val lookupIdx = c.getColumnIndexOrThrow(Phone.LOOKUP_KEY)
                    val nameIdx = c.getColumnIndexOrThrow(Phone.DISPLAY_NAME)
                    val numIdx = c.getColumnIndexOrThrow(Phone.NUMBER)
                    val typeIdx = c.getColumnIndexOrThrow(Phone.TYPE)
                    val labelIdx = c.getColumnIndexOrThrow(Phone.LABEL)
                    val primaryIdx = c.getColumnIndexOrThrow(Phone.IS_PRIMARY)
                    val superPrimaryIdx = c.getColumnIndexOrThrow(Phone.IS_SUPER_PRIMARY)
                    val photoIdx = c.getColumnIndexOrThrow(ContactsContract.Contacts.PHOTO_THUMBNAIL_URI)
                    val starIdx = c.getColumnIndexOrThrow(ContactsContract.Contacts.STARRED)

                    while (c.moveToNext()) {
                        val name = c.getString(nameIdx)?.trim().orEmpty()
                        val number = c.getString(numIdx)?.trim().orEmpty()
                        if (name.isEmpty() || number.none { it.isDigit() }) continue

                        val id = c.getLong(idIdx)
                        val builder = builders.getOrPut(id) {
                            Builder(
                                id = id,
                                lookupKey = c.getString(lookupIdx),
                                name = name,
                                photoUri = c.getString(photoIdx),
                                starred = c.getInt(starIdx) == 1
                            )
                        }
                        if (builder.lookupKey.isNullOrEmpty()) builder.lookupKey = c.getString(lookupIdx)
                        if (builder.photoUri == null) builder.photoUri = c.getString(photoIdx)
                        if (c.getInt(starIdx) == 1) builder.starred = true

                        val label = try {
                            Phone.getTypeLabel(
                                context.resources,
                                c.getInt(typeIdx),
                                c.getString(labelIdx)
                            )?.toString()?.takeIf { it.isNotBlank() }
                        } catch (e: Exception) {
                            null
                        }
                        val phone = PhoneNumber(
                            number = number,
                            label = label,
                            isPrimary = c.getInt(superPrimaryIdx) == 1 || c.getInt(primaryIdx) == 1
                        )
                        // Aynı numara birden fazla hesapta kayıtlıysa bir kez göster.
                        if (builder.seenDigits.add(dedupeKey(phone.digits))) {
                            builder.phones += phone
                        }
                    }
                }
        } catch (e: SecurityException) {
            return@withContext emptyList<Contact>()
        } catch (e: Exception) {
            return@withContext emptyList<Contact>()
        }

        val contacts = builders.values
            .filter { it.phones.isNotEmpty() }
            .map { b ->
                // Varsayılan (birincil) numara başa; diğerleri rehberdeki sırasını korur.
                val ordered = b.phones.sortedByDescending { it.isPrimary }
                Contact(
                    id = b.id,
                    lookupKey = b.lookupKey,
                    name = b.name,
                    phones = ordered,
                    photoUri = b.photoUri,
                    starred = b.starred
                )
            }

        val collator = Collator.getInstance(Locale("tr", "TR")).apply {
            strength = Collator.SECONDARY
        }
        // Baştaki nokta/boşluk gibi işaretler sıralamayı bozmasın (ör. ". AŞKIM" → A harfi altında).
        contacts.sortedWith { a, b ->
            val ka = a.name.dropWhile { !it.isLetterOrDigit() }
            val kb = b.name.dropWhile { !it.isLetterOrDigit() }
            val r = collator.compare(ka, kb)
            if (r != 0) r else collator.compare(a.name, b.name)
        }
    }
}
