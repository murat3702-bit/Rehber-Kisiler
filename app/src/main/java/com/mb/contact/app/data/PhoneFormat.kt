package com.mb.contact.app.data

import android.content.ContentProviderOperation
import android.content.ContentValues
import android.content.Context
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

// =============================================================================================
// Telefon numarası biçimlendirme: yurt içi  0XXX XXX XX XX
//                                  yurt dışı +CC XXX XXX XX XX (sondan iki adet 2'li grup)
// =============================================================================================

/** Biçimlendirilmiş numara ve türü. */
@Immutable
class FormattedPhone(val text: String, val international: Boolean)

private val IgnorableChars = setOf(
    ' ', '-', '(', ')', '.', '/', '\u00A0', '\u202F', '\u2010', '\u2011', '\u2013',
    '\u200E', '\u200F', '\u202A', '\u202C'
)

/** Ülke kodu uzunluğu (ITU-T E.164 planına göre); geçersizse 0. */
private fun countryCodeLength(d: String): Int {
    if (d.length < 3) return 0
    val second = d[1]
    return when (d[0]) {
        '1', '7' -> 1
        '2' -> if (d.startsWith("20") || d.startsWith("27")) 2 else 3
        '3' -> if (second in "0123469") 2 else 3
        '4' -> if (second == '2') 3 else 2
        '5' -> if (second == '0' || second == '9') 3 else 2
        '6' -> if (second in '0'..'6') 2 else 3
        '8' -> if (second in "1246") 2 else 3
        '9' -> if (second in "0123458") 2 else 3
        else -> 0
    }
}

/** Yerel kısmı sondan iki adet 2'li grup, öncesi 3'lü gruplar olacak şekilde böler. */
private fun groupLocal(local: String): String {
    if (local.length <= 4) return local
    val head = local.dropLast(4)
    val tmp = ArrayList<String>()
    var idx = head.length
    while (idx > 0) {
        val start = maxOf(0, idx - 3)
        tmp.add(head.substring(start, idx))
        idx = start
    }
    tmp.reverse()
    // Başta tek haneli artık grup kalırsa bir sonraki grupla birleştirilir.
    if (tmp.size > 1 && tmp[0].length == 1) {
        tmp[1] = tmp[0] + tmp[1]
        tmp.removeAt(0)
    }
    val tail = local.takeLast(4)
    tmp.add(tail.substring(0, 2))
    tmp.add(tail.substring(2, 4))
    return tmp.joinToString(" ")
}

private fun trNational(rest: String): String? {
    val n = when {
        rest.length == 11 && rest[0] == '0' -> rest.substring(1)
        rest.length == 10 -> rest
        else -> return null
    }
    return if (n[0] in '2'..'9') n else null
}

/**
 * Numarayı ortak okunaklı düzene çevirir. Tanınmayan / kısa (7 hane altı: 112, 155, 182…) /
 * dahili (p, ;, *, # içeren) numaralarda null döner ve kayda dokunulmaz.
 */
fun formatPhone(raw: String): FormattedPhone? {
    val s = raw.trim()
    if (s.isEmpty()) return null
    val sb = StringBuilder()
    var plus = false
    for (ch in s) {
        when {
            ch in '0'..'9' -> sb.append(ch)
            ch == '+' && sb.isEmpty() && !plus -> plus = true
            ch in IgnorableChars -> Unit
            else -> return null
        }
    }
    val d = sb.toString()
    if (d.length < 7) return null

    var tr: String? = null
    var intl: String? = null
    if (plus) {
        if (d.startsWith("90")) {
            tr = trNational(d.substring(2)) ?: return null
        } else {
            intl = d
        }
    } else if (d.startsWith("00")) {
        val r = d.substring(2)
        if (r.startsWith("90")) {
            tr = trNational(r.substring(2)) ?: return null
        } else {
            intl = r
        }
    } else if (d.startsWith("0")) {
        if (d.length != 11 || d[1] !in '2'..'9') return null
        tr = d.substring(1)
    } else if (d.length == 12 && d.startsWith("90")) {
        tr = trNational(d.substring(2)) ?: return null
    } else if (d.length == 10 && d[0] in '2'..'5') {
        tr = d
    } else {
        return null
    }

    return if (tr != null) {
        FormattedPhone(
            "0${tr.substring(0, 3)} ${tr.substring(3, 6)} ${tr.substring(6, 8)} ${tr.substring(8, 10)}",
            international = false
        )
    } else {
        val full = intl ?: return null
        if (full.length > 15 || full[0] == '0') return null
        val cc = countryCodeLength(full)
        if (cc == 0 || full.length < cc + 4) return null
        FormattedPhone("+${full.substring(0, cc)} ${groupLocal(full.substring(cc))}", international = true)
    }
}

// ---------------------------------------------------------------------------------------------
// Rehberde tarama ve toplu güncelleme
// ---------------------------------------------------------------------------------------------

@Immutable
class PhoneFormatChange(
    val dataId: Long,
    val contactId: Long,
    val old: String,
    val new: String,
    val international: Boolean
)

@Immutable
class PhoneFormatPreview(val changes: List<PhoneFormatChange>) {
    val domesticCount: Int = changes.count { !it.international }
    val internationalCount: Int = changes.count { it.international }
    val contactCount: Int = changes.map { it.contactId }.toSet().size
}

/**
 * Kişi eklendikten/düzenlendikten sonra yalnızca yeni değişen kayıtları biçimlendirmek için
 * kısa süreli işaret: rehber ekranı açılınca kurulur, 30 dakika sonra kendiliğinden geçer.
 */
object PhoneFormatHook {
    @Volatile private var armedAt = 0L

    fun arm() {
        armedAt = System.currentTimeMillis()
    }

    /** Etkinse bu tarihten sonra güncellenen kişiler taranır; değilse null. */
    fun since(): Long? {
        val t = armedAt
        if (t == 0L) return null
        if (System.currentTimeMillis() - t > 30 * 60_000L) {
            armedAt = 0L
            return null
        }
        return t - 2_000L
    }
}

/** Rehberdeki tüm telefon numaralarını tarar; biçimi değişecekleri döndürür (IO). */
suspend fun scanPhoneFormat(context: Context, sinceMillis: Long? = null): PhoneFormatPreview =
    withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        // Yalnızca belirli bir andan sonra güncellenen kişiler isteniyorsa önce onların kimlikleri alınır.
        val recent: Set<Long>? = if (sinceMillis != null) {
            val ids = HashSet<Long>()
            resolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                arrayOf(ContactsContract.Contacts._ID),
                "${ContactsContract.Contacts.CONTACT_LAST_UPDATED_TIMESTAMP}>=?",
                arrayOf(sinceMillis.toString()),
                null
            )?.use { c -> while (c.moveToNext()) ids += c.getLong(0) }
            ids
        } else null
        if (recent != null && recent.isEmpty()) return@withContext PhoneFormatPreview(emptyList())

        val changes = ArrayList<PhoneFormatChange>()
        // Rehber listesinin kullandığı aynı sorgu (Phone.CONTENT_URI): _ID = data satırı kimliği.
        resolver.query(
            Phone.CONTENT_URI,
            arrayOf(Phone._ID, Phone.CONTACT_ID, Phone.NUMBER),
            null,
            null,
            "${Phone._ID} ASC"
        )?.use { c ->
            while (c.moveToNext()) {
                ensureActive()
                val contactId = c.getLong(1)
                if (recent != null && contactId !in recent) continue
                val raw = c.getString(2) ?: continue
                val f = formatPhone(raw) ?: continue
                if (f.text != raw) {
                    changes += PhoneFormatChange(c.getLong(0), contactId, raw, f.text, f.international)
                }
            }
        }
        PhoneFormatPreview(changes)
    }

/** Biçimleri rehbere yazar (IO, 200'erli paketler). Başarıyla güncellenen numara sayısını döndürür. */
suspend fun applyPhoneFormat(
    context: Context,
    changes: List<PhoneFormatChange>,
    onProgress: (done: Int, total: Int) -> Unit
): Int = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val where = "${ContactsContract.Data._ID}=? AND ${ContactsContract.Data.MIMETYPE}=?"
    var updated = 0
    var processed = 0
    for (chunk in changes.chunked(200)) {
        ensureActive()
        val ops = ArrayList<ContentProviderOperation>(chunk.size)
        for (ch in chunk) {
            ops += ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                .withSelection(where, arrayOf(ch.dataId.toString(), Phone.CONTENT_ITEM_TYPE))
                .withValue(Phone.NUMBER, ch.new)
                .build()
        }
        updated += try {
            resolver.applyBatch(ContactsContract.AUTHORITY, ops).count { r ->
                val n = r.count
                n != null && n > 0
            }
        } catch (e: Exception) {
            // Paket reddedilirse (ör. salt okunur hesap) tek tek denenir; olmayanlar atlanır.
            chunk.count { ch ->
                try {
                    val values = ContentValues().apply { put(Phone.NUMBER, ch.new) }
                    resolver.update(
                        ContactsContract.Data.CONTENT_URI,
                        values,
                        where,
                        arrayOf(ch.dataId.toString(), Phone.CONTENT_ITEM_TYPE)
                    ) > 0
                } catch (e2: Exception) {
                    false
                }
            }
        }
        processed += chunk.size
        onProgress(processed, changes.size)
    }
    updated
}
