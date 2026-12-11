package com.mb.contact.app.data

import android.content.ContentProviderOperation
import android.content.Context
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.CommonDataKinds.Organization
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.CommonDataKinds.Website
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.MonthDay

// ---------------------------------------------------------------------------------------------
// Uygulama içi kişi düzenleme: ContactsContract.Data satırlarını okur ve değişiklikleri tek bir
// toplu işlemle (ContentProviderOperation) Rehber Depolama sağlayıcısına yazar. WRITE_CONTACTS gerekir.
// ---------------------------------------------------------------------------------------------

/**
 * Telefon / e-posta düzenleme satırı. [dataIds]: bu satırın rehberdeki Data kayıtları (birleştirilmiş
 * kişide aynı numara birden çok ham kişide olabilir; hepsi birlikte güncellenir/silinir). Yeni satırda boş.
 * [localId]: yalnızca arayüzde satırı ayırt etmek için.
 */
@Immutable
data class EditField(
    val localId: Long,
    val dataIds: List<Long>,
    val value: String,
    val type: Int,
    val label: String?,
    /** Yalnızca telefon satırlarında anlamlı: bu numara rehberde varsayılan (IS_PRIMARY) mı. */
    val isDefault: Boolean = false
)

/** Düzenlenen kişinin tüm alanları (özgün hâl okunur, düzenlenen hâlle karşılaştırılıp yazılır). */
@Immutable
data class ContactEditData(
    val contactId: Long,
    /** Yeni satırların ekleneceği ham kişi; yoksa (yalnızca WhatsApp gibi) null → düzenlenemez. */
    val targetRawId: Long?,
    val nameRowId: Long?,
    val given: String,
    val family: String,
    val phones: List<EditField>,
    val emails: List<EditField>,
    /** Adresler (FORMATTED_ADDRESS metni). */
    val addresses: List<EditField>,
    val websites: List<EditField>,
    val birthdayRowId: Long?,
    /** Doğum tarihi GG.AA.YYYY (yılsızsa GG.AA); yoksa boş. */
    val birthday: String,
    val orgRowId: Long?,
    val company: String,
    val title: String,
    val noteRowId: Long?,
    val note: String
)

sealed interface EditSaveResult {
    data object Saved : EditSaveResult
    data object NoChange : EditSaveResult
    data object NoPermission : EditSaveResult
    data object NotEditable : EditSaveResult
    data class Failed(val reason: String?) : EditSaveResult
}

object ContactEditing {

    /** Düzenleyicide gösterilen telefon türleri (Android tür kodu → Türkçe ad). */
    val phoneTypes: List<Pair<Int, String>> = listOf(
        Phone.TYPE_MOBILE to "Mobil",
        Phone.TYPE_HOME to "Ev",
        Phone.TYPE_WORK to "İş",
        Phone.TYPE_OTHER to "Diğer"
    )

    val emailTypes: List<Pair<Int, String>> = listOf(
        Email.TYPE_HOME to "Ev",
        Email.TYPE_WORK to "İş",
        Email.TYPE_MOBILE to "Mobil",
        Email.TYPE_OTHER to "Diğer"
    )

    val addressTypes: List<Pair<Int, String>> = listOf(
        StructuredPostal.TYPE_HOME to "Ev",
        StructuredPostal.TYPE_WORK to "İş",
        StructuredPostal.TYPE_OTHER to "Diğer"
    )

    val websiteTypes: List<Pair<Int, String>> = listOf(
        Website.TYPE_HOMEPAGE to "Ana sayfa",
        Website.TYPE_WORK to "İş",
        Website.TYPE_HOME to "Ev",
        Website.TYPE_OTHER to "Diğer"
    )

    /** Boş olmayan telefonlar arasında varsayılan olan; işaretli yoksa ilk numara. */
    fun resolveDefault(phones: List<EditField>): EditField? {
        val filled = phones.filter { it.value.isNotBlank() }
        return filled.firstOrNull { it.isDefault } ?: filled.firstOrNull()
    }

    /** Birden fazla numara varken varsayılan seçim özgün hâlden farklıysa true. */
    fun defaultPhoneChanged(orig: ContactEditData, edited: ContactEditData): Boolean {
        if (edited.phones.count { it.value.isNotBlank() } < 2) return false
        val newDef = resolveDefault(edited.phones) ?: return false
        return resolveDefault(orig.phones)?.localId != newDef.localId
    }

    private val birthdayRegex = Regex("""^(\d{1,2})[./-](\d{1,2})(?:[./-](\d{4}))?$""")

    /**
     * "21.05.1967" / "21/05/1967" -> "1967-05-21"; yılsız "21.05" -> "--05-21". Geçersizse (ör. 31.02) null.
     */
    fun birthdayToIso(text: String): String? {
        val m = birthdayRegex.matchEntire(text.trim()) ?: return null
        val day = m.groupValues[1].toInt()
        val month = m.groupValues[2].toInt()
        val year = m.groupValues[3]
        return try {
            fun two(n: Int) = if (n < 10) "0$n" else n.toString()
            if (year.isEmpty()) {
                MonthDay.of(month, day)
                "--${two(month)}-${two(day)}"
            } else {
                LocalDate.of(year.toInt(), month, day)
                "$year-${two(month)}-${two(day)}"
            }
        } catch (e: Exception) {
            null
        }
    }

    /** WhatsApp'ın ham kişileri sistemce yönetilir; düzenleme hedefi yapılmaz, satırları okunmaz. */
    private val readOnlyAccounts = setOf(WA_PACKAGE, WA_BUSINESS_PACKAGE)

    private class RawRow(
        val dataId: Long,
        val rawId: Long,
        val mime: String,
        val d1: String,
        val d2: Int,
        val d3: String?,
        val d4: String?,
        val d5: String?,
        val super_: Boolean,
        val primary: Boolean
    )

    /** Kişiyi okur (IO). Okunamazsa null. */
    suspend fun load(context: Context, contactId: Long): ContactEditData? = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val rows = ArrayList<RawRow>()
            val mimes = arrayOf(
                StructuredName.CONTENT_ITEM_TYPE, Phone.CONTENT_ITEM_TYPE, Email.CONTENT_ITEM_TYPE,
                Organization.CONTENT_ITEM_TYPE, Note.CONTENT_ITEM_TYPE,
                StructuredPostal.CONTENT_ITEM_TYPE, Website.CONTENT_ITEM_TYPE, Event.CONTENT_ITEM_TYPE
            )
            resolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(
                    ContactsContract.Data._ID,                       // 0
                    ContactsContract.Data.RAW_CONTACT_ID,            // 1
                    ContactsContract.Data.MIMETYPE,                  // 2
                    ContactsContract.Data.DATA1,                     // 3
                    ContactsContract.Data.DATA2,                     // 4
                    ContactsContract.Data.DATA3,                     // 5
                    ContactsContract.Data.DATA4,                     // 6
                    ContactsContract.Data.DATA5,                     // 7 (ikinci ad; okunur, yazılmaz)
                    ContactsContract.RawContacts.ACCOUNT_TYPE,       // 8
                    ContactsContract.Data.IS_SUPER_PRIMARY,          // 9
                    ContactsContract.Data.IS_PRIMARY                 // 10
                ),
                "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} IN (${mimes.joinToString(",") { "?" }})",
                arrayOf(contactId.toString()) + mimes,
                "${ContactsContract.Data._ID} ASC"
            )?.use { c ->
                while (c.moveToNext()) {
                    if (c.getString(8) in readOnlyAccounts) continue
                    val d2 = try { c.getInt(4) } catch (e: Exception) { 0 }
                    rows += RawRow(
                        dataId = c.getLong(0),
                        rawId = c.getLong(1),
                        mime = c.getString(2) ?: continue,
                        d1 = c.getString(3).orEmpty(),
                        d2 = d2,
                        d3 = c.getString(5),
                        d4 = c.getString(6),
                        d5 = c.getString(7),
                        super_ = c.getInt(9) == 1,
                        primary = c.getInt(10) == 1
                    )
                }
            }

            // Yazılabilir ham kişiler (WhatsApp hariç, silinmemiş).
            val rawIds = ArrayList<Long>()
            resolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(ContactsContract.RawContacts._ID, ContactsContract.RawContacts.ACCOUNT_TYPE),
                "${ContactsContract.RawContacts.CONTACT_ID} = ? AND ${ContactsContract.RawContacts.DELETED} = 0",
                arrayOf(contactId.toString()),
                "${ContactsContract.RawContacts._ID} ASC"
            )?.use { c ->
                while (c.moveToNext()) {
                    if (c.getString(1) !in readOnlyAccounts) rawIds += c.getLong(0)
                }
            }

            val nameRow = rows.firstOrNull { it.mime == StructuredName.CONTENT_ITEM_TYPE }
            val orgRow = rows.firstOrNull { it.mime == Organization.CONTENT_ITEM_TYPE }
            val noteRow = rows.firstOrNull { it.mime == Note.CONTENT_ITEM_TYPE }
            val birthdayRow = rows.firstOrNull {
                it.mime == Event.CONTENT_ITEM_TYPE && it.d2 == Event.TYPE_BIRTHDAY && it.d1.isNotBlank()
            }
            val target = nameRow?.rawId?.takeIf { it in rawIds } ?: rawIds.firstOrNull()

            // StructuredName: DATA2 = GIVEN_NAME, DATA3 = FAMILY_NAME (metin olarak ayrıca okunur).
            val names = readNameParts(context, nameRow?.dataId)
            var given = names.first
            val family = names.second
            if (given.isBlank() && family.isBlank() && nameRow != null) given = nameRow.d1

            var counter = 0L
            fun group(mime: String, keyOf: (String) -> String): List<EditField> {
                val src = rows.filter { it.mime == mime && it.d1.isNotBlank() }
                    .sortedWith(compareByDescending<RawRow> { it.super_ }.thenByDescending { it.primary })
                val out = LinkedHashMap<String, EditField>()
                for (r in src) {
                    val k = keyOf(r.d1.trim())
                    val prev = out[k]
                    val flagged = mime == Phone.CONTENT_ITEM_TYPE && (r.super_ || r.primary)
                    out[k] = if (prev == null) {
                        EditField(counter++, listOf(r.dataId), r.d1.trim(), r.d2, r.d3, flagged)
                    } else prev.copy(dataIds = prev.dataIds + r.dataId, isDefault = prev.isDefault || flagged)
                }
                return out.values.toList()
            }

            ContactEditData(
                contactId = contactId,
                targetRawId = target,
                nameRowId = nameRow?.dataId,
                given = given,
                family = family,
                phones = group(Phone.CONTENT_ITEM_TYPE) { normalizePhone(it).ifEmpty { it } }.let { list ->
                    // Tam olarak bir varsayılan: işaretli ilk satır, yoksa ilk satır (kişi kartındaki sıra).
                    val di = list.indexOfFirst { it.isDefault }.coerceAtLeast(0)
                    list.mapIndexed { i, f -> f.copy(isDefault = i == di) }
                },
                emails = group(Email.CONTENT_ITEM_TYPE) { it.lowercase() },
                addresses = group(StructuredPostal.CONTENT_ITEM_TYPE) { it },
                websites = group(Website.CONTENT_ITEM_TYPE) { it.lowercase() },
                birthdayRowId = birthdayRow?.dataId,
                birthday = birthdayRow?.let { formatEventDate(it.d1) }.orEmpty(),
                orgRowId = orgRow?.dataId,
                company = orgRow?.d1?.trim().orEmpty(),
                title = orgRow?.d4?.trim().orEmpty(),
                noteRowId = noteRow?.dataId,
                note = noteRow?.d1.orEmpty()
            )
        } catch (e: SecurityException) {
            null
        } catch (e: Exception) {
            null
        }
    }

    /** Ad satırının ad / soyad metinleri (DATA2 / DATA3 metin olarak). */
    private fun readNameParts(context: Context, dataId: Long?): Pair<String, String> {
        if (dataId == null) return "" to ""
        return try {
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(StructuredName.GIVEN_NAME, StructuredName.FAMILY_NAME),
                "${ContactsContract.Data._ID} = ?",
                arrayOf(dataId.toString()),
                null
            )?.use { c ->
                if (c.moveToFirst()) (c.getString(0)?.trim().orEmpty() to c.getString(1)?.trim().orEmpty())
                else "" to ""
            } ?: ("" to "")
        } catch (e: Exception) {
            "" to ""
        }
    }

    /**
     * [edited] ile [orig] arasındaki farkı tek bir toplu işlemle yazar (hepsi ya da hiçbiri).
     * Yeni kayıtlar [ContactEditData.targetRawId] ham kişisine eklenir; WhatsApp ham kişilerine dokunulmaz.
     */
    suspend fun save(context: Context, orig: ContactEditData, edited: ContactEditData): EditSaveResult =
        write(context, orig, edited, isNew = false, photo = null).first

    /** Yeni kişinin boş başlangıç hâli ([ContactEditData.targetRawId] yalnızca yer tutucudur). */
    fun blank() = ContactEditData(
        contactId = 0L, targetRawId = 0L, nameRowId = null, given = "", family = "",
        phones = emptyList(), emails = emptyList(), addresses = emptyList(), websites = emptyList(),
        birthdayRowId = null, birthday = "", orgRowId = null, company = "", title = "",
        noteRowId = null, note = ""
    )

    /**
     * Yeni ham kişiyi tüm alanları ve (varsa) fotoğrafıyla tek işlemde ekler.
     * Başarılıysa ikinci değer yeni kişinin kimliğidir.
     */
    suspend fun create(context: Context, edited: ContactEditData, photo: ByteArray?): Pair<EditSaveResult, Long?> =
        write(context, blank(), edited, isNew = true, photo = photo)

    private suspend fun write(
        context: Context,
        orig: ContactEditData,
        edited: ContactEditData,
        isNew: Boolean,
        photo: ByteArray?
    ): Pair<EditSaveResult, Long?> =
        withContext(Dispatchers.IO) {
            val raw = orig.targetRawId ?: return@withContext EditSaveResult.NotEditable to null
            val data = ContactsContract.Data.CONTENT_URI
            val ops = ArrayList<ContentProviderOperation>()
            if (isNew) {
                // Cihazın yerel hesabı (çoğu telefonda null/null).
                ops += ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                    .withValue(
                        ContactsContract.RawContacts.ACCOUNT_TYPE,
                        ContactsContract.RawContacts.getLocalAccountType(context)
                    )
                    .withValue(
                        ContactsContract.RawContacts.ACCOUNT_NAME,
                        ContactsContract.RawContacts.getLocalAccountName(context)
                    )
                    .build()
            }

            fun insert(mime: String, vararg kv: Pair<String, Any?>) {
                val b = ContentProviderOperation.newInsert(data)
                    .withValue(ContactsContract.Data.MIMETYPE, mime)
                if (isNew) b.withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                else b.withValue(ContactsContract.Data.RAW_CONTACT_ID, raw)
                kv.forEach { (k, v) -> b.withValue(k, v) }
                ops += b.build()
            }
            fun update(id: Long, vararg kv: Pair<String, Any?>) {
                val b = ContentProviderOperation.newUpdate(data)
                    .withSelection("${ContactsContract.Data._ID} = ?", arrayOf(id.toString()))
                kv.forEach { (k, v) -> b.withValue(k, v) }
                ops += b.build()
            }
            fun delete(id: Long) {
                ops += ContentProviderOperation.newDelete(data)
                    .withSelection("${ContactsContract.Data._ID} = ?", arrayOf(id.toString()))
                    .build()
            }

            // ---- Ad
            val given = edited.given.trim()
            val family = edited.family.trim()
            if (given != orig.given.trim() || family != orig.family.trim()) {
                val id = orig.nameRowId
                if (id != null) {
                    update(
                        id,
                        StructuredName.GIVEN_NAME to given.ifEmpty { null },
                        StructuredName.FAMILY_NAME to family.ifEmpty { null }
                    )
                } else if (given.isNotEmpty() || family.isNotEmpty()) {
                    insert(
                        StructuredName.CONTENT_ITEM_TYPE,
                        StructuredName.GIVEN_NAME to given.ifEmpty { null },
                        StructuredName.FAMILY_NAME to family.ifEmpty { null }
                    )
                }
            }

            // ---- Telefon / e-posta
            fun diffFields(
                mime: String,
                origList: List<EditField>,
                newList: List<EditField>,
                valueCol: String,
                typeCol: String,
                labelCol: String,
                customType: Int,
                newDefaultId: Long? = null
            ) {
                val newById = newList.associateBy { it.localId }
                // Silinen satırlar
                for (o in origList) {
                    val n = newById[o.localId]
                    if (n == null || n.value.isBlank()) o.dataIds.forEach { delete(it) }
                }
                for (n in newList) {
                    val v = n.value.trim()
                    if (v.isEmpty()) continue
                    val o = origList.firstOrNull { it.localId == n.localId }
                    val label = if (n.type == customType) n.label?.trim()?.takeIf { it.isNotEmpty() } else null
                    // Telefonda "Diğer" seçilip etiket boş bırakıldıysa sistemin "Özel" yazısı çıkmasın:
                    // TYPE_OTHER olarak kaydedilir. Etiket doluysa TYPE_CUSTOM + LABEL yazılır.
                    val type = if (mime == Phone.CONTENT_ITEM_TYPE && n.type == customType && label == null) {
                        Phone.TYPE_OTHER
                    } else n.type
                    if (o == null || o.dataIds.isEmpty()) {
                        // Yeni eklenen numara varsayılan seçildiyse bayrak satırla birlikte yazılır.
                        val flags: Array<Pair<String, Any?>> = if (newDefaultId != null && n.localId == newDefaultId) {
                            arrayOf(
                                ContactsContract.Data.IS_PRIMARY to 1,
                                ContactsContract.Data.IS_SUPER_PRIMARY to 1
                            )
                        } else emptyArray()
                        insert(mime, valueCol to v, typeCol to type, labelCol to label, *flags)
                    } else if (o.value != v || o.type != type || o.label != label) {
                        o.dataIds.forEach { update(it, valueCol to v, typeCol to type, labelCol to label) }
                    }
                }
            }
            // Varsayılan numara (IS_PRIMARY / IS_SUPER_PRIMARY): yalnızca seçim değiştiyse yazılır.
            val phoneDefaultChanged = defaultPhoneChanged(orig, edited)
            val newDefault = if (phoneDefaultChanged) resolveDefault(edited.phones) else null
            diffFields(
                Phone.CONTENT_ITEM_TYPE, orig.phones, edited.phones,
                Phone.NUMBER, Phone.TYPE, Phone.LABEL, Phone.TYPE_CUSTOM,
                newDefaultId = newDefault?.localId
            )
            if (newDefault != null) {
                // Önce diğer satırların işareti kaldırılır, sonra seçilen satıra yazılır (mevcut satırlar).
                val existing = edited.phones.filter { it.value.isNotBlank() }
                    .mapNotNull { f -> orig.phones.firstOrNull { it.localId == f.localId }?.let { f to it } }
                for ((f, o) in existing) {
                    if (f.localId == newDefault.localId) continue
                    o.dataIds.forEach {
                        update(it, ContactsContract.Data.IS_PRIMARY to 0, ContactsContract.Data.IS_SUPER_PRIMARY to 0)
                    }
                }
                for ((f, o) in existing) {
                    if (f.localId != newDefault.localId) continue
                    o.dataIds.forEach {
                        update(it, ContactsContract.Data.IS_PRIMARY to 1, ContactsContract.Data.IS_SUPER_PRIMARY to 1)
                    }
                }
            }
            diffFields(
                Email.CONTENT_ITEM_TYPE, orig.emails, edited.emails,
                Email.ADDRESS, Email.TYPE, Email.LABEL, Email.TYPE_CUSTOM
            )

            diffFields(
                StructuredPostal.CONTENT_ITEM_TYPE, orig.addresses, edited.addresses,
                StructuredPostal.FORMATTED_ADDRESS, StructuredPostal.TYPE, StructuredPostal.LABEL,
                StructuredPostal.TYPE_CUSTOM
            )
            diffFields(
                Website.CONTENT_ITEM_TYPE, orig.websites, edited.websites,
                Website.URL, Website.TYPE, Website.LABEL, Website.TYPE_CUSTOM
            )

            // ---- Doğum tarihi (Event, TYPE_BIRTHDAY)
            val birthday = edited.birthday.trim()
            if (birthday != orig.birthday.trim()) {
                val iso = if (birthday.isEmpty()) null else birthdayToIso(birthday)
                    ?: return@withContext EditSaveResult.Failed("Doğum tarihi geçersiz") to null
                val id = orig.birthdayRowId
                when {
                    id != null && iso == null -> delete(id)
                    id != null -> update(id, Event.START_DATE to iso, Event.TYPE to Event.TYPE_BIRTHDAY, Event.LABEL to null)
                    iso != null -> insert(Event.CONTENT_ITEM_TYPE, Event.START_DATE to iso, Event.TYPE to Event.TYPE_BIRTHDAY)
                }
            }

            // ---- Şirket / unvan
            val company = edited.company.trim()
            val title = edited.title.trim()
            if (company != orig.company || title != orig.title) {
                val id = orig.orgRowId
                when {
                    id != null && company.isEmpty() && title.isEmpty() -> delete(id)
                    id != null -> update(
                        id,
                        Organization.COMPANY to company.ifEmpty { null },
                        Organization.TITLE to title.ifEmpty { null }
                    )
                    company.isNotEmpty() || title.isNotEmpty() -> insert(
                        Organization.CONTENT_ITEM_TYPE,
                        Organization.COMPANY to company.ifEmpty { null },
                        Organization.TITLE to title.ifEmpty { null }
                    )
                }
            }

            // ---- Not
            val note = edited.note.trim()
            if (note != orig.note.trim()) {
                val id = orig.noteRowId
                when {
                    id != null && note.isEmpty() -> delete(id)
                    id != null -> update(id, Note.NOTE to note)
                    note.isNotEmpty() -> insert(Note.CONTENT_ITEM_TYPE, Note.NOTE to note)
                }
            }

            if (photo != null) {
                insert(
                    ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE,
                    ContactsContract.CommonDataKinds.Photo.PHOTO to photo
                )
            }

            if (ops.isEmpty()) return@withContext EditSaveResult.NoChange to null
            try {
                val results = context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
                val newId = if (isNew) results.firstOrNull()?.uri?.let { contactIdOfRaw(context, it) } else null
                EditSaveResult.Saved to newId
            } catch (e: SecurityException) {
                EditSaveResult.NoPermission to null
            } catch (e: Exception) {
                EditSaveResult.Failed(e.message) to null
            }
        }

    private fun contactIdOfRaw(context: Context, rawUri: android.net.Uri): Long? = runCatching {
        context.contentResolver.query(
            rawUri, arrayOf(ContactsContract.RawContacts.CONTACT_ID), null, null, null
        )?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null }
    }.getOrNull()
}
