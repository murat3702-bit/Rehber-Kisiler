package com.mb.contact.app.data

import com.mb.contact.app.str
import com.mb.contact.app.R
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
    val isDefault: Boolean = false,
    /** [dataIds] ile aynı sırada: her Data satırının ait olduğu ham kişi (RAW_CONTACT_ID). */
    val rawIds: List<Long> = emptyList()
)

/**
 * Şirket / unvan satırı. [dataIds]: bu değeri taşıyan Data._ID'ler (birden çoksa mükerrerdir; ilki güncellenir,
 * kalanlar kayıtta silinir). [rawIds]: aynı sırada ait oldukları ham kişiler. Yeni satırda [dataIds] boştur.
 */
@Immutable
data class EditOrg(
    val localId: Long,
    val dataIds: List<Long>,
    val rawIds: List<Long>,
    val company: String,
    val title: String
)

/** Not satırı; [EditOrg] ile aynı kurallar. */
@Immutable
data class EditNote(
    val localId: Long,
    val dataIds: List<Long>,
    val rawIds: List<Long>,
    val text: String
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
    /** Rehberdeki tüm Organization satırları (her biri kendi Data._ID'siyle); arayüzde ayrı şirket / unvan çifti. */
    val orgs: List<EditOrg>,
    /** Rehberdeki tüm Note satırları (her biri kendi Data._ID'siyle). */
    val notes: List<EditNote>,
    /** Ek ad parçaları (ön ek / ikinci ad / son ek); çoğu kişide boştur. */
    val prefix: String = "",
    val middle: String = "",
    val suffix: String = ""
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
    val phoneTypes: List<Pair<Int, String>> get() = listOf(
        Phone.TYPE_MOBILE to str(R.string.mobile),
        Phone.TYPE_HOME to str(R.string.home),
        Phone.TYPE_WORK to str(R.string.work),
        Phone.TYPE_OTHER to str(R.string.other)
    )

    val emailTypes: List<Pair<Int, String>> get() = listOf(
        Email.TYPE_HOME to str(R.string.home),
        Email.TYPE_WORK to str(R.string.work),
        Email.TYPE_MOBILE to str(R.string.mobile),
        Email.TYPE_OTHER to str(R.string.other)
    )

    val addressTypes: List<Pair<Int, String>> get() = listOf(
        StructuredPostal.TYPE_HOME to str(R.string.home),
        StructuredPostal.TYPE_WORK to str(R.string.work),
        StructuredPostal.TYPE_OTHER to str(R.string.other)
    )

    val websiteTypes: List<Pair<Int, String>> get() = listOf(
        Website.TYPE_HOMEPAGE to str(R.string.home_page),
        Website.TYPE_WORK to str(R.string.work),
        Website.TYPE_HOME to str(R.string.home),
        Website.TYPE_OTHER to str(R.string.other)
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
    suspend fun load(
        context: Context,
        requestedContactId: Long,
        lookupKey: String? = null
    ): ContactEditData? = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            // WhatsApp eşitlemesi kişileri yeniden birleştirip CONTACT_ID'yi değiştirebilir; eski kimlik
            // artık geçerli değilse kalıcı LOOKUP_KEY ile güncel kişiye ulaşılır.
            val contactId = resolveEditableContactId(context, requestedContactId, lookupKey)

            // Düzenlenebilir ham kişiler: silinmemiş ve WhatsApp'a ait olmayan kayıtlar (yerel / Google vb.).
            // Veriler yalnızca bunlardan okunur; böylece düzenleme hedefi hiçbir zaman WhatsApp olmaz.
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
            val editableRaws = rawIds.toHashSet()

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
                    if (c.getLong(1) !in editableRaws) continue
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

            // Listede görünen adı veren ham kişinin ad satırı öncelikli.
            val nameRawId = displayNameRawId(context, contactId)
            val nameRows = rows.filter { it.mime == StructuredName.CONTENT_ITEM_TYPE }
            val nameRow = nameRows.firstOrNull { it.rawId == nameRawId } ?: nameRows.firstOrNull()
            val birthdayRow = rows.firstOrNull {
                it.mime == Event.CONTENT_ITEM_TYPE && it.d2 == Event.TYPE_BIRTHDAY && it.d1.isNotBlank()
            }
            // Hedef: ad satırını taşıyan düzenlenebilir ham kişi; yoksa veri taşıyan ilk düzenlenebilir
            // ham kişi; o da yoksa ilk düzenlenebilir ham kişi. Hiçbiri yoksa null (salt WhatsApp).
            val target = nameRow?.rawId?.takeIf { it in editableRaws }
                ?: rawIds.firstOrNull { id -> rows.any { it.rawId == id } }
                ?: rawIds.firstOrNull()

            // StructuredName parçaları metin olarak ayrıca okunur.
            val names = readNameParts(context, nameRow?.dataId)
            var given = names.given
            val family = names.family
            var suffix = names.suffix
            val parts = listOf(names.prefix, given, names.middle, family, suffix)
            if (nameRow != null) {
                if (parts.all { it.isBlank() }) {
                    given = nameRow.d1
                } else {
                    // Yalnızca görünen adda (DATA1) kalmış kelimeler kaybolmasın: son eke alınır.
                    val extra = missingWords(nameRow.d1, parts)
                    if (extra.isNotEmpty()) suffix = listOf(suffix, extra).filter { it.isNotBlank() }.joinToString(" ")
                }
            }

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
                        EditField(counter++, listOf(r.dataId), r.d1.trim(), r.d2, r.d3, flagged, listOf(r.rawId))
                    } else prev.copy(dataIds = prev.dataIds + r.dataId, isDefault = prev.isDefault || flagged, rawIds = prev.rawIds + r.rawId)
                }
                return out.values.toList()
            }

            // Şirket / unvan ve not: düzenlenebilir ham kişilerdeki TÜM satırlar, her biri kendi Data._ID'siyle
            // okunur. Aynı değeri taşıyan satırlar tek satırda toplanır (fazlalar kayıtta silinir).
            fun squash(t: String) = foldSearch(t.trim().replace(Regex("\\s+"), " "))
            val orgMap = LinkedHashMap<String, EditOrg>()
            for (r in rows) {
                if (r.mime != Organization.CONTENT_ITEM_TYPE) continue
                val company = r.d1.trim()
                val title = r.d4?.trim().orEmpty()
                if (company.isEmpty() && title.isEmpty()) continue
                val k = squash(company) + "|" + squash(title)
                val prev = orgMap[k]
                orgMap[k] = if (prev == null) EditOrg(counter++, listOf(r.dataId), listOf(r.rawId), company, title)
                else prev.copy(dataIds = prev.dataIds + r.dataId, rawIds = prev.rawIds + r.rawId)
            }
            val noteMap = LinkedHashMap<String, EditNote>()
            for (r in rows) {
                if (r.mime != Note.CONTENT_ITEM_TYPE || r.d1.isBlank()) continue
                val k = squash(r.d1)
                val prev = noteMap[k]
                noteMap[k] = if (prev == null) EditNote(counter++, listOf(r.dataId), listOf(r.rawId), r.d1.trim())
                else prev.copy(dataIds = prev.dataIds + r.dataId, rawIds = prev.rawIds + r.rawId)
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
                orgs = orgMap.values.toList(),
                notes = noteMap.values.toList(),
                prefix = names.prefix,
                middle = names.middle,
                suffix = suffix
            )
        } catch (e: SecurityException) {
            null
        } catch (e: Exception) {
            null
        }
    }

    /** [contactId] hâlâ geçerli (silinmemiş ham kişisi olan) bir kişiyse onu; değilse LOOKUP_KEY ile güncelini döndürür. */
    private fun resolveContactId(context: Context, contactId: Long, lookupKey: String?): Long {
        val resolver = context.contentResolver
        fun alive(id: Long): Boolean = runCatching {
            resolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(ContactsContract.RawContacts._ID),
                "${ContactsContract.RawContacts.CONTACT_ID} = ? AND ${ContactsContract.RawContacts.DELETED} = 0",
                arrayOf(id.toString()), null
            )?.use { it.moveToFirst() } == true
        }.getOrDefault(false)
        if (alive(contactId)) return contactId
        if (lookupKey.isNullOrEmpty()) return contactId
        return runCatching {
            ContactsContract.Contacts.getLookupUri(contactId, lookupKey)
                ?.let { ContactsContract.Contacts.lookupContact(resolver, it) }
                ?.lastPathSegment?.toLongOrNull()
        }.getOrNull() ?: contactId
    }

    /**
     * Düzenleme için güncel kişiyi bulur. Eski [contactId] hâlâ var ama yalnızca WhatsApp kaydı kalmışsa
     * (kişi bölünmüş olabilir) kalıcı LOOKUP_KEY ile ulaşılan kişi, düzenlenebilir ham kişi taşıyorsa o seçilir.
     * Silme bu işlevi KULLANMAZ: silme hiçbir zaman başka bir kişiye atlamaz.
     */
    private fun resolveEditableContactId(context: Context, contactId: Long, lookupKey: String?): Long {
        fun hasEditable(id: Long): Boolean = runCatching {
            context.contentResolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(ContactsContract.RawContacts.ACCOUNT_TYPE),
                "${ContactsContract.RawContacts.CONTACT_ID} = ? AND ${ContactsContract.RawContacts.DELETED} = 0",
                arrayOf(id.toString()), null
            )?.use { c ->
                var found = false
                while (c.moveToNext()) if (c.getString(0) !in readOnlyAccounts) { found = true; break }
                found
            } == true
        }.getOrDefault(false)
        if (hasEditable(contactId)) return contactId
        val viaLookup = if (lookupKey.isNullOrEmpty()) null else runCatching {
            ContactsContract.Contacts.getLookupUri(contactId, lookupKey)
                ?.let { ContactsContract.Contacts.lookupContact(context.contentResolver, it) }
                ?.lastPathSegment?.toLongOrNull()
        }.getOrNull()
        if (viaLookup != null && hasEditable(viaLookup)) return viaLookup
        return resolveContactId(context, contactId, lookupKey)
    }

    /** [deleteContact] sonucu. */
    sealed interface DeleteResult {
        data object Deleted : DeleteResult
        /** Kişi yalnızca WhatsApp'ın yönettiği kayıtlardan oluşuyor; rehberden silinmez. */
        data object WhatsAppOnly : DeleteResult
        data object Failed : DeleteResult
    }

    /**
     * Kişiyi siler. Yalnızca düzenlenebilir (WhatsApp'a ait olmayan) ham kişiler silinir; WhatsApp'ın
     * sistemce yönetilen ham kişilerine dokunulmaz. Kişi yalnızca WhatsApp kaydından oluşuyorsa hiçbir
     * şey silinmez. Böylece aynı kişiye (veya yeniden birleşen başka bir kişiye) ait asıl kayıt zarar görmez.
     */
    suspend fun deleteContact(context: Context, contactId: Long, lookupKey: String?): DeleteResult =
        withContext(Dispatchers.IO) {
            try {
                val resolver = context.contentResolver
                val id = resolveContactId(context, contactId, lookupKey)
                val editable = ArrayList<Long>()
                resolver.query(
                    ContactsContract.RawContacts.CONTENT_URI,
                    arrayOf(ContactsContract.RawContacts._ID, ContactsContract.RawContacts.ACCOUNT_TYPE),
                    "${ContactsContract.RawContacts.CONTACT_ID} = ? AND ${ContactsContract.RawContacts.DELETED} = 0",
                    arrayOf(id.toString()), null
                )?.use { c ->
                    while (c.moveToNext()) {
                        if (c.getString(1) !in readOnlyAccounts) editable += c.getLong(0)
                    }
                }
                if (editable.isEmpty()) return@withContext DeleteResult.WhatsAppOnly
                val ops = ArrayList<ContentProviderOperation>()
                for (raw in editable) {
                    ops += ContentProviderOperation.newDelete(
                        android.content.ContentUris.withAppendedId(ContactsContract.RawContacts.CONTENT_URI, raw)
                    ).build()
                }
                resolver.applyBatch(ContactsContract.AUTHORITY, ops)
                DeleteResult.Deleted
            } catch (e: Exception) {
                DeleteResult.Failed
            }
        }

    private data class NameParts(
        val prefix: String = "",
        val given: String = "",
        val middle: String = "",
        val family: String = "",
        val suffix: String = ""
    )

    /** Ad satırının tüm ad parçaları. */
    private fun readNameParts(context: Context, dataId: Long?): NameParts {
        if (dataId == null) return NameParts()
        return try {
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(
                    StructuredName.PREFIX, StructuredName.GIVEN_NAME, StructuredName.MIDDLE_NAME,
                    StructuredName.FAMILY_NAME, StructuredName.SUFFIX
                ),
                "${ContactsContract.Data._ID} = ?",
                arrayOf(dataId.toString()),
                null
            )?.use { c ->
                if (!c.moveToFirst()) return@use NameParts()
                fun text(i: Int) = c.getString(i)?.trim().orEmpty()
                NameParts(text(0), text(1), text(2), text(3), text(4))
            } ?: NameParts()
        } catch (e: Exception) {
            NameParts()
        }
    }

    private fun displayNameRawId(context: Context, contactId: Long): Long? = runCatching {
        context.contentResolver.query(
            android.content.ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId),
            arrayOf(ContactsContract.Contacts.NAME_RAW_CONTACT_ID), null, null, null
        )?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null }
    }.getOrNull()

    /** [display] içinde olup ad parçalarının hiçbirinde geçmeyen kelimeler. */
    private fun missingWords(display: String, parts: List<String>): String {
        fun words(s: String) = s.split(' ', ',').filter { w -> w.any { it.isLetterOrDigit() } }
        val known = parts.flatMap { words(it) }.map { foldSearch(it.trim('.')) }.toHashSet()
        return words(display).filter { foldSearch(it.trim('.')) !in known }.joinToString(" ")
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
        birthdayRowId = null, birthday = "", orgs = emptyList(), notes = emptyList()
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
                // Satır bulunamazsa sessizce "kaydedildi" denmesin; tüm işlem geri alınır.
                ops += b.withExpectedCount(1).build()
            }
            fun delete(id: Long) {
                ops += ContentProviderOperation.newDelete(data)
                    .withSelection("${ContactsContract.Data._ID} = ?", arrayOf(id.toString()))
                    .build()
            }

            // Her kayıtta (yalnızca ad değişince değil): Android veri değişince ham kişileri yeniden
            // birleştirirken karışık kaydı (rehber + WhatsApp) bölüp ikinci bir kişi gösterebilir.
            // Bunu önlemek için kişinin tüm ham kişileri "birlikte tut" olarak işaretlenir.
            val beforeRaws = if (isNew) emptyList() else rawIdsOf(context, orig.contactId)
            if (!isNew) ops += keepTogetherOps(raw, beforeRaws)

            // ---- Ad
            val given = edited.given.trim()
            val family = edited.family.trim()
            val prefix = edited.prefix.trim()
            val middle = edited.middle.trim()
            val suffix = edited.suffix.trim()
            val nameValues = arrayOf(
                StructuredName.PREFIX to prefix.ifEmpty { null },
                StructuredName.GIVEN_NAME to given.ifEmpty { null },
                StructuredName.MIDDLE_NAME to middle.ifEmpty { null },
                StructuredName.FAMILY_NAME to family.ifEmpty { null },
                StructuredName.SUFFIX to suffix.ifEmpty { null }
            )
            val nameChanged = given != orig.given.trim() || family != orig.family.trim() ||
                prefix != orig.prefix.trim() || middle != orig.middle.trim() || suffix != orig.suffix.trim()
            // Değişiklik varsa tüm parçalar birlikte yazılır; sağlayıcı görünen adı hepsinden üretir.
            if (nameChanged) {
                if (!isNew) {
                    // Aynı eski adı taşıyan diğer (yazılabilir) kopyalar da güncellenir.
                    orig.nameRowId?.let { id -> sameNameRows(context, orig.contactId, id) }
                        ?.forEach { update(it, *nameValues) }
                }
                val id = orig.nameRowId
                if (id != null) {
                    // Görünen ad bu satırdan alınsın.
                    update(id, *nameValues, ContactsContract.Data.IS_SUPER_PRIMARY to 1)
                } else if (nameValues.any { it.second != null }) {
                    insert(StructuredName.CONTENT_ITEM_TYPE, *nameValues)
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
                    ?: return@withContext EditSaveResult.Failed(str(R.string.invalid_date_of_birth)) to null
                val id = orig.birthdayRowId
                when {
                    id != null && iso == null -> delete(id)
                    id != null -> update(id, Event.START_DATE to iso, Event.TYPE to Event.TYPE_BIRTHDAY, Event.LABEL to null)
                    iso != null -> insert(Event.CONTENT_ITEM_TYPE, Event.START_DATE to iso, Event.TYPE to Event.TYPE_BIRTHDAY)
                }
            }

            // ---- Şirket / unvan: her satır kendi Data._ID'siyle güncellenir; yeni satır düzenlenebilir ham
            // kişinin altına eklenir. Aynı değeri taşıyan mükerrer satırlar silinir.
            fun squash(t: String) = foldSearch(t.trim().replace(Regex("\\s+"), " "))
            val editedOrgs = edited.orgs.associateBy { it.localId }
            val seenOrgs = HashSet<String>()
            for (o in orig.orgs) {
                val n = editedOrgs[o.localId]
                val c = n?.company?.trim().orEmpty()
                val t = n?.title?.trim().orEmpty()
                if (n == null || (c.isEmpty() && t.isEmpty()) || !seenOrgs.add(squash(c) + "|" + squash(t))) {
                    o.dataIds.forEach { delete(it) }
                    continue
                }
                val values = arrayOf(
                    Organization.COMPANY to c.ifEmpty { null },
                    Organization.TITLE to t.ifEmpty { null }
                )
                if (o.dataIds.isEmpty()) {
                    insert(Organization.CONTENT_ITEM_TYPE, *values)
                } else {
                    if (c != o.company.trim() || t != o.title.trim()) update(o.dataIds.first(), *values)
                    o.dataIds.drop(1).forEach { delete(it) }
                }
            }
            val origOrgIds = orig.orgs.map { it.localId }.toHashSet()
            for (n in edited.orgs) {
                if (n.localId in origOrgIds) continue
                val c = n.company.trim()
                val t = n.title.trim()
                if (c.isEmpty() && t.isEmpty()) continue
                if (!seenOrgs.add(squash(c) + "|" + squash(t))) continue
                insert(
                    Organization.CONTENT_ITEM_TYPE,
                    Organization.COMPANY to c.ifEmpty { null },
                    Organization.TITLE to t.ifEmpty { null }
                )
            }

            // ---- Not: aynı kurallar.
            val editedNotes = edited.notes.associateBy { it.localId }
            val seenNotes = HashSet<String>()
            for (o in orig.notes) {
                val n = editedNotes[o.localId]
                val text = n?.text?.trim().orEmpty()
                if (n == null || text.isEmpty() || !seenNotes.add(squash(text))) {
                    o.dataIds.forEach { delete(it) }
                    continue
                }
                if (o.dataIds.isEmpty()) {
                    insert(Note.CONTENT_ITEM_TYPE, Note.NOTE to text)
                } else {
                    if (text != o.text.trim()) update(o.dataIds.first(), Note.NOTE to text)
                    o.dataIds.drop(1).forEach { delete(it) }
                }
            }
            val origNoteIds = orig.notes.map { it.localId }.toHashSet()
            for (n in edited.notes) {
                if (n.localId in origNoteIds) continue
                val text = n.text.trim()
                if (text.isEmpty() || !seenNotes.add(squash(text))) continue
                insert(Note.CONTENT_ITEM_TYPE, Note.NOTE to text)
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
                // Güvence: kayıttan sonra ham kişiler yine de ayrıldıysa yeniden birleştirilir.
                if (!isNew) rejoinIfSplit(context, beforeRaws, raw)
                EditSaveResult.Saved to newId
            } catch (e: android.content.OperationApplicationException) {
                EditSaveResult.Failed(str(R.string.the_record_changed_in_the)) to null
            } catch (e: SecurityException) {
                EditSaveResult.NoPermission to null
            } catch (e: Exception) {
                EditSaveResult.Failed(e.message) to null
            }
        }

    /** Kişiyi oluşturan silinmemiş tüm ham kişilerin kimlikleri (WhatsApp dahil). */
    private fun rawIdsOf(context: Context, contactId: Long): List<Long> {
        val out = ArrayList<Long>()
        runCatching {
            context.contentResolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(ContactsContract.RawContacts._ID),
                "${ContactsContract.RawContacts.CONTACT_ID} = ? AND ${ContactsContract.RawContacts.DELETED} = 0",
                arrayOf(contactId.toString()), null
            )?.use { c -> while (c.moveToNext()) out += c.getLong(0) }
        }
        return out
    }

    /** [mainRawId] ile [raws] içindeki diğer ham kişileri "birlikte tut" olarak işaretler (verilerine dokunmaz). */
    private fun keepTogetherOps(mainRawId: Long, raws: List<Long>): List<ContentProviderOperation> =
        raws.filter { it != mainRawId }.map { other ->
            ContentProviderOperation.newUpdate(ContactsContract.AggregationExceptions.CONTENT_URI)
                .withValue(
                    ContactsContract.AggregationExceptions.TYPE,
                    ContactsContract.AggregationExceptions.TYPE_KEEP_TOGETHER
                )
                .withValue(ContactsContract.AggregationExceptions.RAW_CONTACT_ID1, mainRawId)
                .withValue(ContactsContract.AggregationExceptions.RAW_CONTACT_ID2, other)
                .build()
        }

    /** Kayıt öncesi aynı kişide olan ham kişiler artık farklı kişilere dağıldıysa tekrar birleştirir. */
    private fun rejoinIfSplit(context: Context, raws: List<Long>, mainRawId: Long) {
        if (raws.size < 2) return
        runCatching {
            val owners = HashSet<Long>()
            for (r in raws) {
                context.contentResolver.query(
                    ContactsContract.RawContacts.CONTENT_URI,
                    arrayOf(ContactsContract.RawContacts.CONTACT_ID),
                    "${ContactsContract.RawContacts._ID} = ? AND ${ContactsContract.RawContacts.DELETED} = 0",
                    arrayOf(r.toString()), null
                )?.use { c -> if (c.moveToFirst() && !c.isNull(0)) owners += c.getLong(0) }
            }
            if (owners.size > 1) {
                context.contentResolver.applyBatch(
                    ContactsContract.AUTHORITY, ArrayList(keepTogetherOps(mainRawId, raws))
                )
            }
        }
    }

    /** [nameRowId] ile aynı görünen adı taşıyan diğer ad satırları (WhatsApp kayıtları hariç). */
    private fun sameNameRows(context: Context, contactId: Long, nameRowId: Long): List<Long> {
        val rows = ArrayList<Pair<Long, String>>()
        var current: String? = null
        context.contentResolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data._ID, ContactsContract.Data.DATA1, ContactsContract.RawContacts.ACCOUNT_TYPE),
            "${ContactsContract.Data.CONTACT_ID} = ? AND ${ContactsContract.Data.MIMETYPE} = ?",
            arrayOf(contactId.toString(), StructuredName.CONTENT_ITEM_TYPE), null
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val name = foldSearch(c.getString(1)?.trim().orEmpty())
                if (id == nameRowId) current = name
                else if (c.getString(2) !in readOnlyAccounts) rows += id to name
            }
        }
        return rows.filter { it.second == current }.map { it.first }
    }

    private fun contactIdOfRaw(context: Context, rawUri: android.net.Uri): Long? = runCatching {
        context.contentResolver.query(
            rawUri, arrayOf(ContactsContract.RawContacts.CONTACT_ID), null, null, null
        )?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null }
    }.getOrNull()
}
