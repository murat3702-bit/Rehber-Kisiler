package com.example.buyukrehber.data

import android.content.Context
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.CommonDataKinds.Organization
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.MonthDay
import java.time.ZoneOffset
import java.util.Locale

/** Detay satırı: görüntülenen metin ve (varsa) türü/etiketi (Ev, İş, Doğum günü...). */
@Immutable
class DetailItem(val value: String, val label: String?)

/** WhatsApp işlem türü (rehberdeki WhatsApp veri satırlarının MIME tipine karşılık gelir). */
enum class WaKind { CHAT, VOICE, VIDEO }

/**
 * Rehberde WhatsApp'ın (veya WhatsApp Business'ın) eklediği tek bir veri satırı.
 * [dataId] = ContactsContract.Data._ID, [mimeType] = satırın MIME tipi, [waNumber] = JID'deki
 * uluslararası numara (ör. "905321234567"), [packageName] = satırı ekleyen uygulama paketi.
 */
@Immutable
class WhatsAppEntry(
    val dataId: Long,
    val mimeType: String,
    val kind: WaKind,
    val waNumber: String,
    val packageName: String
)

/**
 * Kişinin rehberdeki, telefon dışındaki dolu bilgileri. Yalnızca kişiye dokunulunca (kısa bir
 * Data sorgusuyla, arka planda) okunur; boş alanlar boş liste olarak gelir ve arayüzde gizlenir.
 */
@Immutable
class ContactDetails(
    val emails: List<DetailItem>,
    val addresses: List<DetailItem>,
    val events: List<DetailItem>,
    val organizations: List<DetailItem>,
    val notes: List<String>,
    val whatsapp: List<WhatsAppEntry> = emptyList(),
    /** WhatsApp hesabı ham kişisi (account type com.whatsapp / w4b) bulundu mu. */
    hasWhatsAppAccount: Boolean = false
) {
    /**
     * Kişinin rehberde WhatsApp kaydı var mı: WhatsApp profil / sesli / görüntülü arama MIME satırı
     * veya WhatsApp hesabına ait ham kişi. Yoksa (sabit hat, WhatsApp'sız kişi) false.
     */
    val hasWhatsApp: Boolean = whatsapp.isNotEmpty() || hasWhatsAppAccount

    /** Yalnızca metin bölümleri için (WhatsApp kartı ayrı gösterilir). */
    val isEmpty: Boolean =
        emails.isEmpty() && addresses.isEmpty() && events.isEmpty() &&
            organizations.isEmpty() && notes.isEmpty()
}

private val TR = Locale("tr", "TR")

// ---------------------------------------------------------------------------------------------
// Doğum günü / özel gün tarihi → GG.AA.YYYY (yılsızsa GG.AA)
// ---------------------------------------------------------------------------------------------

/** "19670521", "1967-05-21", "1967.05.21", "1967-05-21T00:00:00Z" → yıl, ay, gün. */
private val YEAR_FIRST = Regex("""^(\d{4})[-./]?(\d{2})[-./]?(\d{2})""")

/** "21.05.1967", "21/05/1967", "1-5-1967" → gün, ay, yıl (zaten gün önde yazılmış). */
private val DAY_FIRST = Regex("""^(\d{1,2})[./-](\d{1,2})[./-](\d{4})$""")

/** Yılsız: "--05-21" veya "--0521" → ay, gün. */
private val NO_YEAR = Regex("""^--(\d{2})-?(\d{2})$""")

/** iOS/iCloud eşitlemesinde "yıl yok" anlamında kullanılan yer tutucu yıl. */
private const val PLACEHOLDER_YEAR = 1604

private fun two(n: Int): String = if (n < 10) "0$n" else n.toString()

private fun dayMonth(month: Int, day: Int): String? =
    try {
        MonthDay.of(month, day)
        "${two(day)}.${two(month)}"
    } catch (e: Exception) {
        null
    }

private fun fullDate(year: Int, month: Int, day: Int): String? {
    if (year == PLACEHOLDER_YEAR) return dayMonth(month, day)
    return try {
        LocalDate.of(year, month, day)
        "${two(day)}.${two(month)}.$year"
    } catch (e: Exception) {
        // Geçersiz yıl/gün (ör. 29 Şubat yanlış yıl) → yine de okunaklı göster
        dayMonth(month, day)?.let { "$it.$year" }
    }
}

/**
 * Event.START_DATE ham değerini her zaman GG.AA.YYYY biçimine çevirir:
 * `19670521` / `1967-05-21` → `21.05.1967`; yılsız `--05-21` / `--0521` → `21.05`.
 * Hiçbir kalıba uymazsa ham metin gösterilir (bilgi kaybolmasın).
 */
internal fun formatEventDate(raw: String): String {
    val s = raw.trim()
    if (s.isEmpty()) return s

    NO_YEAR.find(s)?.let { m ->
        val (mm, dd) = m.destructured
        dayMonth(mm.toInt(), dd.toInt())?.let { return it }
    }
    // Bazı uygulamalar 8 haneden uzun bir epoch milisaniye değeri yazar.
    if (s.length >= 11 && s.all { it.isDigit() }) {
        s.toLongOrNull()?.let { ms ->
            try {
                val d = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                return fullDate(d.year, d.monthValue, d.dayOfMonth) ?: s
            } catch (e: Exception) {
                // kalıplara devam
            }
        }
    }
    YEAR_FIRST.find(s)?.let { m ->
        val (yyyy, mm, dd) = m.destructured
        fullDate(yyyy.toInt(), mm.toInt(), dd.toInt())?.let { return it }
    }
    DAY_FIRST.find(s)?.let { m ->
        val (dd, mm, yyyy) = m.destructured
        fullDate(yyyy.toInt(), mm.toInt(), dd.toInt())?.let { return it }
    }
    return s
}

// ---------------------------------------------------------------------------------------------
// WhatsApp MIME tipleri (WhatsApp ve WhatsApp Business)
// ---------------------------------------------------------------------------------------------

internal const val WA_PACKAGE = "com.whatsapp"
internal const val WA_BUSINESS_PACKAGE = "com.whatsapp.w4b"

/** WhatsApp'ın rehbere eklediği ham kişilerin hesap türleri. */
private val WA_ACCOUNT_TYPES = setOf(WA_PACKAGE, WA_BUSINESS_PACKAGE)

private val WA_MIME_TYPES: Map<String, Pair<WaKind, String>> = mapOf(
    "vnd.android.cursor.item/vnd.com.whatsapp.profile" to (WaKind.CHAT to WA_PACKAGE),
    "vnd.android.cursor.item/vnd.com.whatsapp.voip.call" to (WaKind.VOICE to WA_PACKAGE),
    "vnd.android.cursor.item/vnd.com.whatsapp.video.call" to (WaKind.VIDEO to WA_PACKAGE),
    "vnd.android.cursor.item/vnd.com.whatsapp.w4b.profile" to (WaKind.CHAT to WA_BUSINESS_PACKAGE),
    "vnd.android.cursor.item/vnd.com.whatsapp.w4b.voip.call" to (WaKind.VOICE to WA_BUSINESS_PACKAGE),
    "vnd.android.cursor.item/vnd.com.whatsapp.w4b.video.call" to (WaKind.VIDEO to WA_BUSINESS_PACKAGE)
)

object ContactDetailsRepository {

    /** Tek kişinin e-posta, adres, özel gün, şirket, not ve WhatsApp bilgilerini okur (IO). */
    suspend fun load(context: Context, contactId: Long): ContactDetails = withContext(Dispatchers.IO) {
        val emails = ArrayList<DetailItem>()
        val addresses = ArrayList<DetailItem>()
        val events = ArrayList<DetailItem>()
        val orgs = ArrayList<DetailItem>()
        val notes = ArrayList<String>()
        val whatsapp = ArrayList<WhatsAppEntry>()
        var hasWaAccount = false

        val mimeTypes = arrayOf(
            Email.CONTENT_ITEM_TYPE,
            StructuredPostal.CONTENT_ITEM_TYPE,
            Event.CONTENT_ITEM_TYPE,
            Organization.CONTENT_ITEM_TYPE,
            Note.CONTENT_ITEM_TYPE
        ) + WA_MIME_TYPES.keys.toTypedArray()
        val marks = mimeTypes.joinToString(",") { "?" }
        val accountMarks = WA_ACCOUNT_TYPES.joinToString(",") { "?" }

        try {
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.Data.DATA1,
                    ContactsContract.Data.DATA2,
                    ContactsContract.Data.DATA3,
                    ContactsContract.Data.DATA4,
                    ContactsContract.Data._ID,
                    ContactsContract.RawContacts.ACCOUNT_TYPE
                ),
                // Tek sorgu: bilgi satırları + WhatsApp MIME satırları + WhatsApp hesabına ait satırlar.
                // CONTACT_ID, birleştirilmiş kişinin tüm RAW_CONTACT_ID kayıtlarını kapsar.
                "${ContactsContract.Data.CONTACT_ID} = ? AND (" +
                    "${ContactsContract.Data.MIMETYPE} IN ($marks) OR " +
                    "${ContactsContract.RawContacts.ACCOUNT_TYPE} IN ($accountMarks))",
                arrayOf(contactId.toString()) + mimeTypes + WA_ACCOUNT_TYPES.toTypedArray(),
                null
            )?.use { c ->
                val res = context.resources
                while (c.moveToNext()) {
                    if (c.getString(6) in WA_ACCOUNT_TYPES) hasWaAccount = true
                    val mime = c.getString(0) ?: continue
                    val d1 = c.getString(1)?.trim().orEmpty()

                    // WhatsApp satırları: DATA1 = "905321234567@s.whatsapp.net"
                    val waInfo = WA_MIME_TYPES[mime]
                    if (waInfo != null) {
                        val waNumber = d1.substringBefore('@').filter { it.isDigit() }
                        whatsapp += WhatsAppEntry(c.getLong(5), mime, waInfo.first, waNumber, waInfo.second)
                        continue
                    }

                    // DATA2 bazı satırlarda sayı değildir; tür yalnızca standart tiplerde okunur.
                    val type = try { c.getInt(2) } catch (e: Exception) { 0 }
                    val custom = c.getString(3)
                    val d4 = c.getString(4)?.trim().orEmpty()

                    when (mime) {
                        Email.CONTENT_ITEM_TYPE -> if (d1.isNotEmpty()) {
                            emails += DetailItem(d1, labelOf { Email.getTypeLabel(res, type, custom) })
                        }
                        StructuredPostal.CONTENT_ITEM_TYPE -> if (d1.isNotEmpty()) {
                            addresses += DetailItem(d1, labelOf { StructuredPostal.getTypeLabel(res, type, custom) })
                        }
                        Event.CONTENT_ITEM_TYPE -> if (d1.isNotEmpty()) {
                            // DATA1 = Event.START_DATE: ham değer asla gösterilmez, GG.AA.YYYY'ye çevrilir.
                            val label = when (type) {
                                Event.TYPE_BIRTHDAY -> "Doğum günü"
                                Event.TYPE_ANNIVERSARY -> "Yıldönümü"
                                Event.TYPE_OTHER -> "Diğer"
                                else -> custom?.takeIf { it.isNotBlank() } ?: "Özel gün"
                            }
                            events += DetailItem(formatEventDate(d1), label)
                        }
                        Organization.CONTENT_ITEM_TYPE -> {
                            // DATA1 = şirket, DATA4 = unvan
                            val text = listOf(d1, d4).filter { it.isNotEmpty() }.joinToString(" · ")
                            if (text.isNotEmpty()) orgs += DetailItem(text, null)
                        }
                        Note.CONTENT_ITEM_TYPE -> if (d1.isNotEmpty()) notes += d1
                    }
                }
            }
        } catch (e: SecurityException) {
            // READ_CONTACTS yok → detay yok
        } catch (e: Exception) {
            // okunamayan alanlar sessizce atlanır
        }

        // Birleştirilmiş kişilerde aynı bilgi birden çok ham kayıtta olabilir → tekilleştir.
        ContactDetails(
            emails = emails.distinctBy { it.value.lowercase(TR) },
            addresses = addresses.distinctBy { it.value },
            events = events.distinctBy { it.label + "|" + it.value },
            organizations = orgs.distinctBy { it.value },
            notes = notes.distinct(),
            // Normal WhatsApp, Business'tan önce gelsin.
            whatsapp = whatsapp
                .distinctBy { it.mimeType + "|" + it.waNumber }
                .sortedBy { if (it.packageName == WA_PACKAGE) 0 else 1 },
            hasWhatsAppAccount = hasWaAccount
        )
    }

    private inline fun labelOf(block: () -> CharSequence?): String? =
        try {
            block()?.toString()?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            null
        }
}
