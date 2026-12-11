package com.mb.contact.app.data

import android.content.ContentProviderOperation
import android.content.Context
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone

// ---------------------------------------------------------------------------------------------
// Varsayılan (birincil) telefon numarası: Android rehberine (IS_SUPER_PRIMARY / IS_PRIMARY) yazma
// ve rehbere yazılamadığında uygulama içi yedek seçim.
// ---------------------------------------------------------------------------------------------

/** [Contact.phones] listesinde [key] (normalize numara) varsa o numarayı başa alıp varsayılan işaretler. */
fun List<PhoneNumber>.withDefault(key: String): List<PhoneNumber>? {
    val idx = indexOfFirst { normalizePhone(it.number) == key }
    if (idx < 0) return null
    val chosen = this[idx].copy(isPrimary = true, isSuperPrimary = true)
    val rest = filterIndexed { i, _ -> i != idx }
        .map { it.copy(isPrimary = false, isSuperPrimary = false) }
    return listOf(chosen) + rest
}

/** Kişinin varsayılan numarasını [key] yapar; numara kişide yoksa kişi aynen döner. */
fun Contact.withDefaultPhone(key: String): Contact {
    if (phones.firstOrNull()?.let { normalizePhone(it.number) } == key && phones.first().isPrimary) return this
    val reordered = phones.withDefault(key) ?: return this
    return copy(phones = reordered)
}

/**
 * Rehbere yazılamayan (izin yok / salt okunur hesap) seçimlerin uygulama içi kalıcı kaydı:
 * kişi kimliği → varsayılan yapılan numaranın normalize hâli. Rehbere başarıyla yazılan seçimler
 * buradan silinir; böylece rehber tek gerçek kaynak olarak kalır.
 */
class DefaultPhoneOverrides(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("default_phone_overrides", Context.MODE_PRIVATE)

    fun put(contactId: Long, key: String) {
        prefs.edit().putString("c$contactId", key).apply()
    }

    /** Kişinin uygulama içi varsayılan numara kaydını siler (düzenleyiciden rehbere yazıldıktan sonra). */
    fun clear(contactId: Long) {
        prefs.edit().remove("c$contactId").apply()
    }

    /** Yalnızca kayıt hâlâ [key] ise siler (arada başka numara seçildiyse yenisini korur). */
    fun remove(contactId: Long, key: String) {
        if (prefs.getString("c$contactId", null) == key) prefs.edit().remove("c$contactId").apply()
    }

    /** Kayıtlı seçimleri okunan rehbere uygular. */
    fun applyTo(contacts: List<Contact>): List<Contact> {
        val stored = prefs.all
        if (stored.isEmpty()) return contacts
        return contacts.map { c ->
            val key = stored["c${c.id}"] as? String
            if (key == null) c else c.withDefaultPhone(key)
        }
    }
}

object ContactsDefaultPhone {

    /**
     * Kişinin [number] numarasını Android rehberinde varsayılan yapar: eşleşen telefon satırına
     * IS_SUPER_PRIMARY = 1 (ve IS_PRIMARY = 1), kişinin diğer telefon satırlarına 0 yazılır.
     * Tek toplu işlemdir (hepsi ya da hiçbiri). WRITE_CONTACTS yoksa, kayıt bulunamazsa veya
     * satır yazılamazsa false döner.
     */
    fun write(context: Context, contactId: Long, number: String): Boolean {
        val key = normalizePhone(number)
        if (key.isEmpty()) return false
        return try {
            val resolver = context.contentResolver
            class Row(val id: Long, val key: String, val flagged: Boolean)

            val rows = ArrayList<Row>()
            resolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(
                    ContactsContract.Data._ID,
                    Phone.NUMBER,
                    ContactsContract.Data.IS_PRIMARY,
                    ContactsContract.Data.IS_SUPER_PRIMARY
                ),
                "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
                arrayOf(contactId.toString(), Phone.CONTENT_ITEM_TYPE),
                null
            )?.use { c ->
                while (c.moveToNext()) {
                    rows += Row(
                        id = c.getLong(0),
                        key = normalizePhone(c.getString(1).orEmpty()),
                        flagged = c.getInt(2) == 1 || c.getInt(3) == 1
                    )
                }
            }

            val target = rows.firstOrNull { it.key == key } ?: return false
            val ops = ArrayList<ContentProviderOperation>()
            // Önce diğer satırların varsayılan işareti kaldırılır (aynı numaranın başka hesaptaki kopyası dahil).
            for (r in rows) {
                if (r.id == target.id || !r.flagged) continue
                ops += ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                    .withSelection("${ContactsContract.Data._ID} = ?", arrayOf(r.id.toString()))
                    .withValue(ContactsContract.Data.IS_SUPER_PRIMARY, 0)
                    .withValue(ContactsContract.Data.IS_PRIMARY, 0)
                    .build()
            }
            ops += ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                .withSelection("${ContactsContract.Data._ID} = ?", arrayOf(target.id.toString()))
                .withValue(ContactsContract.Data.IS_PRIMARY, 1)
                .withValue(ContactsContract.Data.IS_SUPER_PRIMARY, 1)
                .build()
            resolver.applyBatch(ContactsContract.AUTHORITY, ops)
            true
        } catch (e: SecurityException) {
            false
        } catch (e: Exception) {
            false
        }
    }
}
