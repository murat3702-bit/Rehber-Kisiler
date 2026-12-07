package com.example.buyukrehber.data

import android.content.Context
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.Locale

/** Kişiye ait tek bir telefon numarası ve rehberdeki etiketi (Mobil, Ev, İş...). */
@Immutable
data class PhoneNumber(
    val number: String,
    val label: String?,
    val isPrimary: Boolean = false
) {
    /** Sadece rakamlar ve '+' içeren, aranabilir numara. */
    val digits: String = number.filter { it.isDigit() || it == '+' }

    /** Yalnızca rakamlar (tuş takımı filtresi için önceden hazırlanır). */
    val pureDigits: String = number.filter { it.isDigit() }
}

private val TrLocale = Locale("tr", "TR")

/** Arama için: tüm i/İ/ı/I biçimleri 'i', diğer harfler küçük harf. Büyük/küçük harf duyarsız eşleşme sağlar. */
fun foldSearch(s: String): String {
    val sb = StringBuilder(s.length)
    for (ch in s) {
        sb.append(
            when (ch) {
                'İ', 'I', 'ı', 'i' -> 'i'
                else -> ch.lowercaseChar()
            }
        )
    }
    return sb.toString()
}

/** Bir harfin telefon tuş takımındaki rakamı (T9). Harf/rakam değilse null. */
fun t9Digit(ch: Char): Char? = when (ch.lowercaseChar()) {
    'a', 'b', 'c', 'ç' -> '2'
    'd', 'e', 'f' -> '3'
    'g', 'ğ', 'h', 'ı', 'i' -> '4'
    'j', 'k', 'l' -> '5'
    'm', 'n', 'o', 'ö' -> '6'
    'p', 'q', 'r', 's', 'ş' -> '7'
    't', 'u', 'ü', 'v' -> '8'
    'w', 'x', 'y', 'z' -> '9'
    else -> if (ch.isDigit()) ch else null
}

/** İsmin her kelimesinin T9 karşılığı (ör. "Ali Veli" → ["254", "8354"]). */
fun t9WordsOf(name: String): List<String> =
    name.split(' ', '-', '.', '_')
        .filter { it.isNotBlank() }
        .map { w -> buildString { w.forEach { c -> t9Digit(c)?.let { append(it) } } } }
        .filter { it.isNotEmpty() }

/**
 * Rehberdeki bir kişi. Aynı CONTACT_ID altındaki tüm numaralar tek kayıtta toplanır;
 * listede her kişi tek satır olarak görünür.
 */
@Immutable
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

    // Liste/arama/tuş takımında her seferinde hesaplanmasın diye okuma sırasında (arka plan) hazırlanır.
    /** Arama için normalize edilmiş isim. */
    val searchName: String = foldSearch(name)

    /** Alfabe şeridi / harf başlığı. */
    val letter: String = run {
        val c = name.firstOrNull { it.isLetterOrDigit() }
        if (c == null || c.isDigit()) "#" else c.toString().uppercase(TrLocale)
    }

    /** Tuş takımı T9 isim eşleşmesi için kelime başına tuş dizisi. */
    val t9Words: List<String> = t9WordsOf(name)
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
        val labelCache = HashMap<String, String?>()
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

                        val typeInt = c.getInt(typeIdx)
                        val customLabel = c.getString(labelIdx)
                        // Aynı (tür, etiket) çiftinin metni her satırda yeniden çözülmesin.
                        val label = labelCache.getOrPut("$typeInt|$customLabel") {
                            try {
                                Phone.getTypeLabel(context.resources, typeInt, customLabel)
                                    ?.toString()?.takeIf { it.isNotBlank() }
                            } catch (e: Exception) {
                                null
                            }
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
        // Sıralama anahtarları bir kez hesaplanır (karşılaştırma başına string üretilmez).
        class Keyed(val contact: Contact, val key: String)
        contacts
            .map { Keyed(it, it.name.dropWhile { ch -> !ch.isLetterOrDigit() }) }
            .sortedWith { a, b ->
                val r = collator.compare(a.key, b.key)
                if (r != 0) r else collator.compare(a.contact.name, b.contact.name)
            }
            .map { it.contact }
    }
}
