package com.mb.contact.app.data

import android.content.ContentProviderOperation
import android.content.Context
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Organization
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/** Kişiye ait tek bir telefon numarası ve rehberdeki etiketi (Mobil, Ev, İş...). */
@Immutable
data class PhoneNumber(
    val number: String,
    val label: String?,
    /** Rehberde varsayılan olarak işaretli (IS_SUPER_PRIMARY veya IS_PRIMARY). */
    val isPrimary: Boolean = false,
    /** Rehberde IS_SUPER_PRIMARY = 1 (kişinin seçilmiş varsayılan numarası). */
    val isSuperPrimary: Boolean = false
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
    /** Ekranda gösterilen ad (seçili isim biçimine göre "Ad Soyad" veya "Soyad, Ad"). */
    val name: String,
    /** Varsayılan (birincil) numara her zaman ilk sıradadır. Numarasız kişilerde boştur. */
    val phones: List<PhoneNumber>,
    val photoUri: String? = null,
    val starred: Boolean = false,
    /** Rehberdeki ham görünen ad (DISPLAY_NAME). */
    val displayName: String = name,
    val givenName: String? = null,
    val familyName: String? = null,
    /** Sıralama ve harf başlığı için kullanılan metin (ada veya soyada göre). */
    val sortName: String = name,
    /** Şirket ve ünvan (boşsa ""). */
    val company: String = "",
    val jobTitle: String = ""
) {
    /** Liste satırında gösterilen "Şirket · Ünvan"; ikisi de boşsa "". */
    val organizationLine: String = listOf(company, jobTitle).filter { it.isNotBlank() }.joinToString(" · ")

    /** Kişinin tüm telefon numaraları (sırasıyla, ilk eleman varsayılan numara). */
    val phoneNumbers: List<String> = phones.map { it.number }

    /** Kişinin en az bir telefon numarası var mı. */
    val hasPhone: Boolean get() = phones.isNotEmpty()

    /** İlk / varsayılan numara. */
    val number: String = phones.firstOrNull()?.number.orEmpty()

    /** İlk / varsayılan numaranın aranabilir hâli. */
    val digits: String = phones.firstOrNull()?.digits.orEmpty()

    /** LazyColumn için benzersiz anahtar (kişi başına tek satır). */
    val key: String = "c$id"

    // Liste/arama/tuş takımında her seferinde hesaplanmasın diye okuma sırasında (arka plan) hazırlanır.
    /** Arama için normalize edilmiş isim (hem görünen hem ham ad aranır). */
    val searchName: String = if (displayName == name) foldSearch(name) else foldSearch("$name $displayName")

    /** Alfabe şeridi / harf başlığı (sıralama metninden; ada/soyada göre sıralamayla uyumlu). */
    val letter: String = run {
        val c = sortName.firstOrNull { it.isLetterOrDigit() }
        if (c == null || c.isDigit()) "#" else c.toString().uppercase(TrLocale)
    }

    /** Tuş takımı T9 isim eşleşmesi için kelime başına tuş dizisi. */
    val t9Words: List<String> = t9WordsOf(displayName)
}

object ContactsRepository {

    /** Okuma sırasında bir kişinin bilgilerini biriktirmek için geçici yapı. */
    private class Builder(
        val id: Long,
        var lookupKey: String?,
        val name: String,
        var photoUri: String?,
        var starred: Boolean
    ) {
        val phones = ArrayList<PhoneNumber>()
        val seenDigits = HashSet<String>()
        var given: String? = null
        var family: String? = null
        var middle: String? = null
        var company = ""
        var jobTitle = ""
    }

    /** Aynı numaranın farklı yazımlarını (0532..., +90532..., boşluklu) tek kabul etmek için. */
    private fun dedupeKey(digits: String): String {
        val only = digits.filter { it.isDigit() }
        return if (only.length > 10) only.takeLast(10) else only
    }

    /** Yeniden bağlanması denenmiş WhatsApp ham kişileri (yenileme döngüsü oluşmasın). */
    private val relinkTried = java.util.Collections.synchronizedSet(HashSet<Long>())

    /**
     * Yalnızca WhatsApp kaydından oluşan kişiler listeden çıkarılır. Numarası tek bir rehber kişisiyle
     * eşleşenler (düzenleme / WhatsApp eşitlemesi sonrası kopmuş kayıt) o kişiye yeniden bağlanır.
     * Okuma ya da yazma başarısız olursa liste yine döner.
     */
    private fun hideWhatsAppOnly(context: Context, builders: LinkedHashMap<Long, Builder>) {
        val waRaws = HashMap<Long, MutableList<Long>>()
        val ownRaw = HashMap<Long, Long>()
        val read = runCatching {
            context.contentResolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(
                    ContactsContract.RawContacts._ID,
                    ContactsContract.RawContacts.CONTACT_ID,
                    ContactsContract.RawContacts.ACCOUNT_TYPE
                ),
                "${ContactsContract.RawContacts.DELETED} = 0", null, null
            )?.use { c ->
                while (c.moveToNext()) {
                    val raw = c.getLong(0)
                    val contactId = c.getLong(1)
                    val type = c.getString(2)
                    if (type == WA_PACKAGE || type == WA_BUSINESS_PACKAGE) {
                        waRaws.getOrPut(contactId) { ArrayList() } += raw
                    } else {
                        ownRaw.putIfAbsent(contactId, raw)
                    }
                }
            }
        }
        if (read.isFailure) return

        val orphans = waRaws.keys.filter { it !in ownRaw }.mapNotNull { builders.remove(it) }
        if (orphans.isEmpty()) return

        val owners = HashMap<String, MutableSet<Long>>()
        for (b in builders.values) {
            if (b.id !in ownRaw) continue
            for (p in b.phones) owners.getOrPut(dedupeKey(p.digits)) { HashSet() } += b.id
        }
        for (orphan in orphans) {
            val target = orphan.phones
                .map { dedupeKey(it.digits) }
                .filter { it.length >= 10 }
                .flatMap { owners[it].orEmpty() }
                .toSet()
                .singleOrNull() ?: continue
            val main = ownRaw[target] ?: continue
            val ops = ArrayList<ContentProviderOperation>()
            for (raw in waRaws[orphan.id].orEmpty()) {
                if (!relinkTried.add(raw)) continue
                ops += ContentProviderOperation.newUpdate(ContactsContract.AggregationExceptions.CONTENT_URI)
                    .withValue(
                        ContactsContract.AggregationExceptions.TYPE,
                        ContactsContract.AggregationExceptions.TYPE_KEEP_TOGETHER
                    )
                    .withValue(ContactsContract.AggregationExceptions.RAW_CONTACT_ID1, main)
                    .withValue(ContactsContract.AggregationExceptions.RAW_CONTACT_ID2, raw)
                    .build()
            }
            if (ops.isNotEmpty()) {
                runCatching { context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops) }
            }
        }
    }

    /**
     * Rehberdeki TÜM kişileri (numarası olan/olmayan) üç toplu sorguyla okur:
     * kişiler, telefon numaraları ve yapısal ad (ad/soyad). Ham ad sırasıyla (Türkçe A–Z) döner;
     * görünüm ayarları (filtre, isim biçimi, sıralama) [applyContactsView] ile uygulanır.
     */
    suspend fun load(context: Context): List<Contact> = withContext(Dispatchers.IO) {
        val builders = LinkedHashMap<Long, Builder>()
        val labelCache = HashMap<String, String?>()
        val resolver = context.contentResolver
        try {
            // 1) Tüm kişiler (numarası olmayanlar dahil).
            resolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                arrayOf(
                    ContactsContract.Contacts._ID,
                    ContactsContract.Contacts.LOOKUP_KEY,
                    ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                    ContactsContract.Contacts.PHOTO_THUMBNAIL_URI,
                    ContactsContract.Contacts.STARRED
                ),
                null, null, null
            )?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(2)?.trim().orEmpty()
                    if (name.isEmpty()) continue
                    val id = c.getLong(0)
                    builders[id] = Builder(
                        id = id,
                        lookupKey = c.getString(1),
                        name = name,
                        photoUri = c.getString(3),
                        starred = c.getInt(4) == 1
                    )
                }
            }

            // 2) Telefon numaraları.
            val projection = arrayOf(
                Phone.CONTACT_ID,
                Phone.NUMBER,
                Phone.TYPE,
                Phone.LABEL,
                Phone.IS_PRIMARY,
                Phone.IS_SUPER_PRIMARY
            )
            resolver.query(Phone.CONTENT_URI, projection, null, null, "${Phone._ID} ASC")
                ?.use { c ->
                    while (c.moveToNext()) {
                        val builder = builders[c.getLong(0)] ?: continue
                        val number = c.getString(1)?.trim().orEmpty()
                        if (number.none { it.isDigit() }) continue
                        val typeInt = c.getInt(2)
                        val customLabel = c.getString(3)
                        // Aynı (tür, etiket) çiftinin metni her satırda yeniden çözülmesin.
                        val label = labelCache.getOrPut("$typeInt|$customLabel") {
                            try {
                                Phone.getTypeLabel(context.resources, typeInt, customLabel)
                                    ?.toString()?.takeIf { it.isNotBlank() }
                            } catch (e: Exception) {
                                null
                            }
                        }
                        val isSuper = c.getInt(5) == 1
                        val isPrim = isSuper || c.getInt(4) == 1
                        val phone = PhoneNumber(
                            number = number,
                            label = label,
                            isPrimary = isPrim,
                            isSuperPrimary = isSuper
                        )
                        // Aynı numara birden fazla hesapta kayıtlıysa bir kez göster.
                        val dKey = dedupeKey(phone.digits)
                        if (builder.seenDigits.add(dKey)) {
                            builder.phones += phone
                        } else if (isPrim) {
                            // Varsayılan işareti kopyada ise ilk kayda taşınır.
                            val i = builder.phones.indexOfFirst { dedupeKey(it.digits) == dKey }
                            if (i >= 0) {
                                val old = builder.phones[i]
                                builder.phones[i] = old.copy(
                                    isPrimary = old.isPrimary || isPrim,
                                    isSuperPrimary = old.isSuperPrimary || isSuper
                                )
                            }
                        }
                    }
                }

            // Şirket / ünvan: birincil kayıt önce; ilk dolu kayıt kullanılır.
            // Okunamazsa liste bu bilgi olmadan devam eder.
            runCatching {
                resolver.query(
                    ContactsContract.Data.CONTENT_URI,
                    arrayOf(ContactsContract.Data.CONTACT_ID, Organization.COMPANY, Organization.TITLE),
                    "${ContactsContract.Data.MIMETYPE} = ?",
                    arrayOf(Organization.CONTENT_ITEM_TYPE),
                    "${ContactsContract.Data.IS_SUPER_PRIMARY} DESC, ${ContactsContract.Data._ID} ASC"
                )?.use { c ->
                    while (c.moveToNext()) {
                        val builder = builders[c.getLong(0)] ?: continue
                        if (builder.company.isNotEmpty() || builder.jobTitle.isNotEmpty()) continue
                        builder.company = c.getString(1)?.trim().orEmpty()
                        builder.jobTitle = c.getString(2)?.trim().orEmpty()
                    }
                }
            }

            // 3) Yapısal ad (ad / ikinci ad / soyad): isim biçimi ve soyada göre sıralama için.
            resolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(
                    ContactsContract.Data.CONTACT_ID,
                    StructuredName.GIVEN_NAME,
                    StructuredName.MIDDLE_NAME,
                    StructuredName.FAMILY_NAME
                ),
                "${ContactsContract.Data.MIMETYPE} = ?",
                arrayOf(StructuredName.CONTENT_ITEM_TYPE),
                null
            )?.use { c ->
                while (c.moveToNext()) {
                    val b = builders[c.getLong(0)] ?: continue
                    if (b.given != null || b.family != null) continue
                    b.given = c.getString(1)?.trim()?.takeIf { it.isNotEmpty() }
                    b.middle = c.getString(2)?.trim()?.takeIf { it.isNotEmpty() }
                    b.family = c.getString(3)?.trim()?.takeIf { it.isNotEmpty() }
                }
            }
            hideWhatsAppOnly(context, builders)
        } catch (e: SecurityException) {
            return@withContext emptyList<Contact>()
        } catch (e: Exception) {
            return@withContext emptyList<Contact>()
        }

        builders.values.map { b ->
            // Varsayılan (birincil) numara başa; diğerleri rehberdeki sırasını korur.
            // Seçilmiş varsayılan (IS_SUPER_PRIMARY) en başta, ardından IS_PRIMARY; yalnızca ilk numara
            // "varsayılan" sayılır (her ham kişide kalan eski IS_PRIMARY işaretleri çakışmasın).
            val sorted = b.phones.sortedWith(
                compareByDescending<PhoneNumber> { it.isSuperPrimary }.thenByDescending { it.isPrimary }
            )
            val ordered = sorted.mapIndexed { i, p ->
                if (i == 0) p else if (p.isPrimary || p.isSuperPrimary) p.copy(isPrimary = false, isSuperPrimary = false) else p
            }
            val given = listOfNotNull(b.given, b.middle).joinToString(" ").takeIf { it.isNotEmpty() }
            Contact(
                id = b.id,
                lookupKey = b.lookupKey,
                name = b.name,
                phones = ordered,
                photoUri = b.photoUri,
                starred = b.starred,
                displayName = b.name,
                givenName = given,
                familyName = b.family,
                company = b.company,
                jobTitle = b.jobTitle
            )
        }
    }
}
