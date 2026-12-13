package com.mb.contact.app.data

import com.mb.contact.app.str
import com.mb.contact.app.R
import androidx.compose.runtime.Immutable
import java.util.Locale

private val TR = Locale("tr", "TR")

/**
 * Aynı kişi (rehber eşleşmesi / kayıtlı ad) veya aynı normalize numara → tek satır.
 * Satırda gösterilecek metinler burada (arka planda) önceden hazırlanır.
 */
@Immutable
class CallGroup(
    val key: String,
    val title: String,
    val contact: Contact?,
    /** En yeniden en eskiye. */
    val entries: List<CallEntry>
) {
    val latest: CallEntry = entries.first()

    /** Başlık bir isimse true (numara değilse). */
    val hasName: Boolean = contact != null || !latest.name.isNullOrBlank()

    val count: Int = entries.size
    val countText: String = if (count > 1) " ($count)" else ""
    val missed: Boolean = isMissed(latest.type)

    /** "Giden · 14:20" gibi son arama özeti. */
    val metaText: String get() = typeLabel(latest.type) + " · " + shortDate(latest.date)

    /** Geçmiş penceresinde gösterilen farklı numaralar (ham yazımlarıyla). */
    val historyNumbers: List<String> =
        entries.map { it.number }.filter { it.isNotBlank() }.distinctBy { normalizePhone(it) }

    /** Engelle / rehbere ekle işlemlerinde kullanılan farklı numaralar. */
    val actionNumbers: List<String> =
        entries.map { it.number }.filter { normalizePhone(it).isNotEmpty() }.distinctBy { normalizePhone(it) }

    /** Satırda "Engelli" işareti için hızlı eşleştirme kümesi. */
    val normalizedNumbers: Set<String> = actionNumbers.map { normalizePhone(it) }.toSet()
}

fun groupCalls(calls: List<CallEntry>, contacts: List<Contact>): List<CallGroup> {
    val contactByNumber = HashMap<String, Contact>()
    contacts.forEach { c ->
        c.phones.forEach { p ->
            val n = normalizePhone(p.digits)
            if (n.isNotEmpty()) contactByNumber.putIfAbsent(n, c)
        }
    }

    val buckets = LinkedHashMap<String, MutableList<CallEntry>>()
    val titles = HashMap<String, String>()
    val contactOf = HashMap<String, Contact?>()

    // calls zaten en yeniden en eskiye sıralı → her grubun ilk elemanı en son arama.
    for (e in calls) {
        val norm = e.normalized
        val contact = if (norm.isNotEmpty()) contactByNumber[norm] else null
        val cachedName = e.name?.trim()?.takeIf { it.isNotEmpty() }
        val key = when {
            contact != null -> "c:${contact.id}"
            cachedName != null -> "n:${cachedName.lowercase(TR)}"
            norm.isNotEmpty() -> "d:$norm"
            else -> "u:unknown"
        }
        buckets.getOrPut(key) { mutableListOf() }.add(e)
        if (key !in titles) {
            titles[key] = contact?.name ?: cachedName ?: e.number.ifBlank { str(R.string.unknown_number) }
            contactOf[key] = contact
        }
    }
    return buckets.map { (k, list) -> CallGroup(k, titles.getValue(k), contactOf[k], list) }
}
