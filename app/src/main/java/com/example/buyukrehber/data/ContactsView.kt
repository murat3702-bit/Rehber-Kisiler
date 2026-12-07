package com.example.buyukrehber.data

import java.text.Collator
import java.util.Locale

// ---------------------------------------------------------------------------------------------
// Kişiler görünümü: "Kişileri Yönetin" ekranındaki filtre, isim biçimi ve sıralama ayarları.
// ViewModel bunu Dispatchers.Default üzerinde çalıştırır; ayar değişince liste anında yenilenir.
// ---------------------------------------------------------------------------------------------

/** Görünümü etkileyen ayarlar (yalnızca bunlar değişince liste yeniden üretilir). */
data class ContactsViewOptions(
    val onlyWithPhone: Boolean,
    val sortByLastName: Boolean,
    val lastNameFirst: Boolean
)

fun AppSettings.viewOptions() = ContactsViewOptions(onlyWithPhone, sortByLastName, lastNameFirst)

private fun formatName(c: Contact, lastNameFirst: Boolean): String {
    if (!lastNameFirst) return c.displayName
    val family = c.familyName
    val given = c.givenName
    return when {
        family.isNullOrBlank() -> c.displayName
        given.isNullOrBlank() -> family
        else -> "$family, $given"
    }
}

/** Baştaki nokta/boşluk gibi işaretler sıralamayı bozmasın (ör. ". AŞKIM" → A harfi altında). */
private fun stripLead(s: String): String = s.dropWhile { !it.isLetterOrDigit() }

/**
 * Ham rehber listesinden ekranda gösterilecek listeyi üretir:
 * numara filtresi → isim biçimi → (ada / soyada göre) Türkçe alfabetik sıralama.
 */
fun applyContactsView(all: List<Contact>, o: ContactsViewOptions): List<Contact> {
    val collator = Collator.getInstance(Locale("tr", "TR")).apply { strength = Collator.SECONDARY }
    val source = if (o.onlyWithPhone) all.filter { it.hasPhone } else all

    class Keyed(val contact: Contact, val primary: String, val secondary: String)

    return source
        .map { c ->
            val shown = formatName(c, o.lastNameFirst)
            val sortText = if (o.sortByLastName) {
                val family = c.familyName
                if (family.isNullOrBlank()) c.displayName
                else listOfNotNull(family, c.givenName).joinToString(" ")
            } else {
                // Ada göre: "Soyad, Ad" biçiminde bile ad önce gelir.
                c.givenName?.let { g -> listOfNotNull(g, c.familyName).joinToString(" ") } ?: c.displayName
            }
            val sortKey = stripLead(sortText)
            val updated = if (shown == c.name && sortKey == c.sortName) c
            else c.copy(name = shown, sortName = sortKey)
            Keyed(updated, sortKey, shown)
        }
        .sortedWith { a, b ->
            val r = collator.compare(a.primary, b.primary)
            if (r != 0) r else collator.compare(a.secondary, b.secondary)
        }
        .map { it.contact }
}

// ---------------------------------------------------------------------------------------------
// Rehber istatistikleri
// ---------------------------------------------------------------------------------------------

data class ContactStats(
    val total: Int,
    val favorites: Int,
    val withPhone: Int,
    val withoutPhone: Int,
    val blockedInApp: Int
)

fun computeStats(all: List<Contact>, favoriteIds: List<Long>, appBlocked: Set<String>): ContactStats {
    val ids = HashSet<Long>(all.size * 2)
    var withPhone = 0
    for (c in all) {
        ids += c.id
        if (c.hasPhone) withPhone++
    }
    return ContactStats(
        total = all.size,
        favorites = favoriteIds.count { it in ids },
        withPhone = withPhone,
        withoutPhone = all.size - withPhone,
        blockedInApp = appBlocked.size
    )
}
