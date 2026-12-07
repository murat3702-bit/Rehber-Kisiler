package com.example.buyukrehber.data

import androidx.compose.runtime.Immutable

// ---------------------------------------------------------------------------------------------
// Kişiler listesi modeli: başlık, favoriler, harf başlıkları ve kişiler tek listede.
// ViewModel tarafından arka planda (Dispatchers.Default) üretilir ve sekmeler arasında önbellekte tutulur.
// ---------------------------------------------------------------------------------------------

sealed interface ListEntry {
    val key: String
}

object TitleEntry : ListEntry { override val key = "title" }

object FavHeader : ListEntry { override val key = "fav_header" }

@Immutable
class LetterEntry(val letter: String) : ListEntry { override val key = "L_$letter" }

/** [favIndex] ≥ 0 ise kişi favori bölümündedir ve o bölümdeki sırasıdır. */
@Immutable
class ContactEntry(
    val contact: Contact,
    prefix: String,
    val favIndex: Int = -1
) : ListEntry {
    override val key = prefix + contact.key
}

@Immutable
class ListModel(
    val entries: List<ListEntry>,
    val favoriteCount: Int,
    val letters: List<String>,
    val letterIndex: Map<String, Int>
)

val EmptyListModel = ListModel(listOf(TitleEntry), 0, emptyList(), emptyMap())

/**
 * Favoriler: kullanıcının kaydettiği özel sırayla en üstte.
 * Diğer kişiler: her zaman standart A–Z (rehber okuyucu zaten Türkçe alfabetik sıralar).
 */
fun buildContactsModel(contacts: List<Contact>, favoriteIds: List<Long>): ListModel {
    val entries = ArrayList<ListEntry>(contacts.size + 32)
    entries += TitleEntry

    val byId = HashMap<Long, Contact>(contacts.size * 2)
    contacts.forEach { byId[it.id] = it }
    val favorites = favoriteIds.mapNotNull { byId[it] }
    val favSet = HashSet<Long>()
    favorites.forEach { favSet += it.id }
    if (favorites.isNotEmpty()) {
        entries += FavHeader
        favorites.forEachIndexed { i, c -> entries += ContactEntry(c, "f_", favIndex = i) }
    }

    val index = LinkedHashMap<String, Int>()
    for (c in contacts) {
        if (c.id in favSet) continue
        val letter = c.letter
        if (!index.containsKey(letter)) {
            index[letter] = entries.size
            entries += LetterEntry(letter)
        }
        entries += ContactEntry(c, "a_")
    }
    return ListModel(entries, favorites.size, index.keys.toList(), index)
}

/** Arama kutusu filtresi: ön hazırlıklı (normalize) isim + kişinin TÜM numaralarında arar. */
fun filterContacts(list: List<Contact>, raw: String): List<Contact> {
    val q = raw.trim()
    if (q.isEmpty()) return list
    val qFolded = foldSearch(q)
    val qDigits = q.filter { it.isDigit() }
    return list.filter { c ->
        c.searchName.contains(qFolded) ||
            c.phones.any { p ->
                p.number.contains(q) || (qDigits.isNotEmpty() && p.digits.contains(qDigits))
            }
    }
}
