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
import java.time.LocalDate
import java.time.MonthDay
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Detay satırı: görüntülenen metin ve (varsa) türü/etiketi (Ev, İş, Doğum günü...). */
@Immutable
class DetailItem(val value: String, val label: String?)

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
    val notes: List<String>
) {
    val isEmpty: Boolean =
        emails.isEmpty() && addresses.isEmpty() && events.isEmpty() &&
            organizations.isEmpty() && notes.isEmpty()
}

private val TR = Locale("tr", "TR")
private val FULL_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", TR)
private val NO_YEAR_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM", TR)

/** "1990-03-15" → "15 Mart 1990"; yılsız "--03-15" → "15 Mart". Çözülemezse ham metin. */
private fun formatEventDate(raw: String): String {
    val s = raw.trim()
    return try {
        if (s.startsWith("--")) {
            NO_YEAR_DATE.format(MonthDay.parse(s))
        } else {
            FULL_DATE.format(LocalDate.parse(s.take(10)))
        }
    } catch (e: Exception) {
        s
    }
}

object ContactDetailsRepository {

    /** Tek kişinin e-posta, adres, özel gün, şirket ve not bilgilerini okur (IO). */
    suspend fun load(context: Context, contactId: Long): ContactDetails = withContext(Dispatchers.IO) {
        val emails = ArrayList<DetailItem>()
        val addresses = ArrayList<DetailItem>()
        val events = ArrayList<DetailItem>()
        val orgs = ArrayList<DetailItem>()
        val notes = ArrayList<String>()

        val mimeTypes = arrayOf(
            Email.CONTENT_ITEM_TYPE,
            StructuredPostal.CONTENT_ITEM_TYPE,
            Event.CONTENT_ITEM_TYPE,
            Organization.CONTENT_ITEM_TYPE,
            Note.CONTENT_ITEM_TYPE
        )
        val marks = mimeTypes.joinToString(",") { "?" }

        try {
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(
                    ContactsContract.Data.MIMETYPE,
                    ContactsContract.Data.DATA1,
                    ContactsContract.Data.DATA2,
                    ContactsContract.Data.DATA3,
                    ContactsContract.Data.DATA4
                ),
                "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} IN ($marks)",
                arrayOf(contactId.toString()) + mimeTypes,
                null
            )?.use { c ->
                while (c.moveToNext()) {
                    val mime = c.getString(0) ?: continue
                    val d1 = c.getString(1)?.trim().orEmpty()
                    val type = c.getInt(2)
                    val custom = c.getString(3)
                    val d4 = c.getString(4)?.trim().orEmpty()
                    val res = context.resources

                    when (mime) {
                        Email.CONTENT_ITEM_TYPE -> if (d1.isNotEmpty()) {
                            emails += DetailItem(d1, labelOf { Email.getTypeLabel(res, type, custom) })
                        }
                        StructuredPostal.CONTENT_ITEM_TYPE -> if (d1.isNotEmpty()) {
                            addresses += DetailItem(d1, labelOf { StructuredPostal.getTypeLabel(res, type, custom) })
                        }
                        Event.CONTENT_ITEM_TYPE -> if (d1.isNotEmpty()) {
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
            notes = notes.distinct()
        )
    }

    private inline fun labelOf(block: () -> CharSequence?): String? =
        try {
            block()?.toString()?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            null
        }
}
