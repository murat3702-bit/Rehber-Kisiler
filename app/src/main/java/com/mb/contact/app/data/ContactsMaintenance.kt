package com.mb.contact.app.data

import com.mb.contact.app.str
import com.mb.contact.app.R
import android.content.ContentProviderOperation
import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.CommonDataKinds.Organization
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

// =============================================================================================
// Tekrarlanan kişiler
// =============================================================================================

/** Aynı adı ve/veya aynı numarayı paylaşan kişiler grubu. */
@Immutable
class DuplicateGroup(
    val contacts: List<Contact>,
    val sameName: Boolean,
    val samePhone: Boolean,
    /** Gruptaki kişilerin ortak paylaştığı numaralar (gösterim için, orijinal yazımla). */
    val sharedNumbers: List<String>
) {
    /** Grup kimliği: kişi kimliklerinden (sıralı) üretilir; LazyColumn anahtarı ve "yoksay" için. */
    val key: String = contacts.map { it.id }.sorted().joinToString("-")

    val reason: String get() = when {
        sameName && samePhone -> str(R.string.same_name_and_same_number)
        sameName -> str(R.string.same_name)
        else -> str(R.string.same_number)
    }
}

private fun nameKey(name: String): String =
    foldSearch(name).split(' ').filter { it.isNotBlank() }.joinToString(" ")

/**
 * Aynı ada (büyük/küçük harf ve boşluk duyarsız) veya aynı telefon numarasına (son 10 hane)
 * sahip kişileri gruplar. Zincirleme eşleşmeler (A~B adla, B~C numarayla) tek grupta toplanır.
 */
fun findDuplicates(all: List<Contact>): List<DuplicateGroup> {
    val n = all.size
    if (n < 2) return emptyList()
    val parent = IntArray(n) { it }
    fun find(x: Int): Int {
        var r = x
        while (parent[r] != r) r = parent[r]
        var y = x
        while (parent[y] != r) { val next = parent[y]; parent[y] = r; y = next }
        return r
    }
    fun union(a: Int, b: Int) { val ra = find(a); val rb = find(b); if (ra != rb) parent[rb] = ra }

    val byName = HashMap<String, Int>()
    val byPhone = HashMap<String, Int>()
    val nameHit = BooleanArray(n)
    val phoneHit = BooleanArray(n)
    val sharedPhones = HashSet<String>()

    all.forEachIndexed { i, c ->
        val nk = nameKey(c.displayName)
        if (nk.length >= 2) {
            val prev = byName.putIfAbsent(nk, i)
            if (prev != null) { union(prev, i); nameHit[prev] = true; nameHit[i] = true }
        }
        for (p in c.phones) {
            val pk = normalizePhone(p.number)
            if (pk.length < 7) continue
            val prev = byPhone.putIfAbsent(pk, i)
            if (prev != null && prev != i) {
                union(prev, i); phoneHit[prev] = true; phoneHit[i] = true; sharedPhones += pk
            }
        }
    }

    val groups = LinkedHashMap<Int, MutableList<Int>>()
    for (i in 0 until n) groups.getOrPut(find(i)) { ArrayList() } += i

    return groups.values
        .filter { it.size > 1 }
        .map { idx ->
            val members = idx.map { all[it] }
            val shared = LinkedHashMap<String, String>()
            members.forEach { c ->
                c.phones.forEach { p ->
                    val k = normalizePhone(p.number)
                    if (k in sharedPhones && !shared.containsKey(k)) shared[k] = p.number
                }
            }
            DuplicateGroup(
                contacts = members,
                sameName = idx.any { nameHit[it] },
                samePhone = idx.any { phoneHit[it] },
                sharedNumbers = shared.values.toList()
            )
        }
}

/**
 * Kişileri GÜVENLİ biçimde birleştirir: hiçbir kayıt veya bilgi silinmez. Android'in
 * "kişileri bağla" mekanizması (AggregationExceptions / KEEP_TOGETHER) kullanılır; tüm numaralar,
 * e-postalar ve notlar tek kişi altında toplanır. Sistem rehberinden "bağlantıyı kaldır" ile geri alınabilir.
 * WRITE_CONTACTS izni gerekir.
 */
suspend fun mergeContacts(context: Context, contactIds: List<Long>): Boolean = withContext(Dispatchers.IO) {
    if (contactIds.size < 2) return@withContext false
    try {
        val rawIds = ArrayList<Long>()
        val placeholders = contactIds.joinToString(",") { "?" }
        context.contentResolver.query(
            ContactsContract.RawContacts.CONTENT_URI,
            arrayOf(ContactsContract.RawContacts._ID, ContactsContract.RawContacts.CONTACT_ID),
            "${ContactsContract.RawContacts.CONTACT_ID} IN ($placeholders) AND ${ContactsContract.RawContacts.DELETED} = 0",
            contactIds.map { it.toString() }.toTypedArray(),
            null
        )?.use { c ->
            // İlk seçilen kişinin ham kaydı başta olsun (birleşik kişinin adı ondan gelir).
            val byContact = LinkedHashMap<Long, MutableList<Long>>()
            contactIds.forEach { byContact[it] = ArrayList() }
            while (c.moveToNext()) byContact[c.getLong(1)]?.add(c.getLong(0))
            byContact.values.forEach { rawIds += it }
        }
        if (rawIds.size < 2) return@withContext false
        val first = rawIds.first()
        val ops = ArrayList<ContentProviderOperation>()
        for (other in rawIds.drop(1)) {
            ops += ContentProviderOperation.newUpdate(ContactsContract.AggregationExceptions.CONTENT_URI)
                .withValue(
                    ContactsContract.AggregationExceptions.TYPE,
                    ContactsContract.AggregationExceptions.TYPE_KEEP_TOGETHER
                )
                .withValue(ContactsContract.AggregationExceptions.RAW_CONTACT_ID1, first)
                .withValue(ContactsContract.AggregationExceptions.RAW_CONTACT_ID2, other)
                .build()
        }
        context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
        true
    } catch (e: Exception) {
        false
    }
}

// =============================================================================================
// .vcf dışa aktarma
// =============================================================================================

/**
 * Kişileri tek .vcf dosyasına yazar (arka planda, IO). Her kişinin vCard'ı sistem rehberinden
 * alınır; böylece numara, e-posta, adres, not gibi tüm bilgiler eksiksiz aktarılır.
 * Yazılan kişi sayısını döndürür.
 */
suspend fun exportVcf(
    context: Context,
    contacts: List<Contact>,
    target: Uri,
    onProgress: (done: Int, total: Int) -> Unit
): Int = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val list = contacts.filter { !it.lookupKey.isNullOrEmpty() }
    var written = 0
    resolver.openOutputStream(target, "wt")?.use { out ->
        list.forEachIndexed { i, c ->
            ensureActive()
            try {
                val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_VCARD_URI, c.lookupKey)
                resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    afd.createInputStream().use { input -> input.copyTo(out) }
                    written++
                }
            } catch (e: Exception) {
                // tek kişi okunamazsa diğerleri yazılmaya devam eder
            }
            if (i % 25 == 0 || i == list.size - 1) onProgress(i + 1, list.size)
        }
        out.flush()
    } ?: throw IllegalStateException(str(R.string.couldn_t_open_the_file))
    written
}

// =============================================================================================
// .vcf içe aktarma
// =============================================================================================

@Immutable
class VCardEntry(
    val displayName: String,
    val given: String?,
    val family: String?,
    val middle: String?,
    val phones: List<Pair<String, Int>>,
    val emails: List<String>,
    val organization: String?,
    val note: String?
)

/** İçe aktarma önizlemesi: dosyadaki kişiler ve rehberde zaten kayıtlı görünenler. */
@Immutable
class VcfPreview(
    val entries: List<VCardEntry>,
    /** [entries] içindeki, rehberde aynı numara (yoksa aynı ad) ile zaten bulunan kayıtların indeksleri. */
    val existingIndexes: Set<Int>
) {
    val newCount: Int get() = entries.size - existingIndexes.size
}

private fun decodeQuotedPrintable(s: String, charset: Charset): String {
    val out = ByteArrayOutputStream()
    var i = 0
    while (i < s.length) {
        val ch = s[i]
        if (ch == '=' && i + 2 < s.length) {
            val hex = s.substring(i + 1, i + 3)
            val v = hex.toIntOrNull(16)
            if (v != null) { out.write(v); i += 3; continue }
        }
        if (ch == '=' && i == s.length - 1) { i++; continue }
        val bytes = ch.toString().toByteArray(charset)
        out.write(bytes, 0, bytes.size)
        i++
    }
    return String(out.toByteArray(), charset)
}

private fun unescape(s: String): String {
    val sb = StringBuilder(s.length)
    var i = 0
    while (i < s.length) {
        val ch = s[i]
        if (ch == '\\' && i + 1 < s.length) {
            when (val n = s[i + 1]) {
                'n', 'N' -> sb.append('\n')
                else -> sb.append(n)
            }
            i += 2
        } else {
            sb.append(ch); i++
        }
    }
    return sb.toString()
}

/** Kaçışlı (\;) olmayan ';' karakterlerinden böler. */
private fun splitUnescaped(s: String, sep: Char): List<String> {
    val parts = ArrayList<String>()
    val sb = StringBuilder()
    var i = 0
    while (i < s.length) {
        val ch = s[i]
        if (ch == '\\' && i + 1 < s.length) { sb.append(ch).append(s[i + 1]); i += 2; continue }
        if (ch == sep) { parts += sb.toString(); sb.clear() } else sb.append(ch)
        i++
    }
    parts += sb.toString()
    return parts
}

private fun phoneType(types: List<String>): Int = when {
    types.any { it == "CELL" || it == "MOBILE" } -> Phone.TYPE_MOBILE
    types.any { it == "FAX" } -> Phone.TYPE_FAX_WORK
    types.any { it == "WORK" } -> Phone.TYPE_WORK
    types.any { it == "HOME" } -> Phone.TYPE_HOME
    types.any { it == "PAGER" } -> Phone.TYPE_PAGER
    types.isEmpty() || types.all { it == "VOICE" || it == "PREF" } -> Phone.TYPE_MOBILE
    else -> Phone.TYPE_OTHER
}

/** vCard 2.1 / 3.0 / 4.0 dosyasını ayrıştırır (satır katlama, QUOTED-PRINTABLE ve CHARSET desteklenir). */
fun parseVcf(text: String): List<VCardEntry> {
    // 1) Satır katlamasını aç (boşluk/sekme ile başlayan satır önceki satırın devamıdır).
    val rawLines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    val lines = ArrayList<String>(rawLines.size)
    for (line in rawLines) {
        val last = lines.lastOrNull()
        when {
            last != null && (line.startsWith(" ") || line.startsWith("\t")) ->
                lines[lines.size - 1] = last + line.substring(1)
            // QUOTED-PRINTABLE yumuşak satır sonu: '=' ile biten satır sonraki satırla birleşir.
            last != null && last.endsWith("=") && last.uppercase().contains("QUOTED-PRINTABLE") ->
                lines[lines.size - 1] = last.dropLast(1) + line
            else -> lines += line
        }
    }

    val result = ArrayList<VCardEntry>()
    var fn: String? = null
    var given: String? = null
    var family: String? = null
    var middle: String? = null
    var org: String? = null
    var note: String? = null
    var phones = ArrayList<Pair<String, Int>>()
    var emails = ArrayList<String>()
    var inCard = false

    for (line in lines) {
        if (line.isBlank()) continue
        val colon = line.indexOf(':')
        if (colon <= 0) continue
        val left = line.substring(0, colon)
        val rawValue = line.substring(colon + 1)
        val segs = left.split(';')
        val prop = segs[0].substringAfterLast('.').uppercase()

        if (prop == "BEGIN" && rawValue.trim().equals("VCARD", true)) {
            inCard = true
            fn = null; given = null; family = null; middle = null; org = null; note = null
            phones = ArrayList(); emails = ArrayList()
            continue
        }
        if (!inCard) continue
        if (prop == "END" && rawValue.trim().equals("VCARD", true)) {
            inCard = false
            val composed = listOfNotNull(given, middle, family).joinToString(" ").trim()
            val display = fn?.trim()?.takeIf { it.isNotEmpty() }
                ?: composed.takeIf { it.isNotEmpty() }
                ?: org?.takeIf { it.isNotBlank() }
                ?: phones.firstOrNull()?.first
            if (display != null && (phones.isNotEmpty() || emails.isNotEmpty() || display.isNotBlank())) {
                result += VCardEntry(display, given, family, middle, phones.toList(), emails.toList(), org, note)
            }
            continue
        }

        val params = segs.drop(1).map { it.uppercase() }
        val qp = params.any { it == "QUOTED-PRINTABLE" || it == "ENCODING=QUOTED-PRINTABLE" }
        if (params.any { it == "ENCODING=B" || it == "ENCODING=BASE64" || it == "BASE64" }) continue
        val charset = params.firstOrNull { it.startsWith("CHARSET=") }
            ?.substringAfter("=")
            ?.let { runCatching { Charset.forName(it) }.getOrNull() } ?: Charsets.UTF_8
        val value = if (qp) decodeQuotedPrintable(rawValue, charset) else rawValue
        val types = params.flatMap { p ->
            if (p.startsWith("TYPE=")) p.substringAfter("=").trim('"').split(',') else listOf(p)
        }

        when (prop) {
            "FN" -> fn = unescape(value).trim()
            "N" -> {
                val parts = splitUnescaped(value, ';').map { unescape(it).trim().takeIf { s -> s.isNotEmpty() } }
                family = parts.getOrNull(0)
                given = parts.getOrNull(1)
                middle = parts.getOrNull(2)
            }
            "TEL" -> {
                val num = unescape(value).removePrefix("tel:").trim()
                if (num.any { it.isDigit() }) phones += num to phoneType(types)
            }
            "EMAIL" -> unescape(value).trim().takeIf { it.contains('@') }?.let { emails += it }
            "ORG" -> org = splitUnescaped(value, ';').map { unescape(it).trim() }
                .filter { it.isNotEmpty() }.joinToString(" ").takeIf { it.isNotEmpty() }
            "NOTE" -> note = unescape(value).trim().takeIf { it.isNotEmpty() }
        }
    }
    return result
}

/** Dosyayı okur, ayrıştırır ve rehberdeki mevcut kayıtlarla karşılaştırır (IO). */
suspend fun readVcfPreview(context: Context, source: Uri, existing: List<Contact>): VcfPreview =
    withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(source)?.use { it.readBytes() }
            ?: throw IllegalStateException(str(R.string.couldn_t_read_the_file))
        val entries = parseVcf(String(bytes, Charsets.UTF_8))
        val phoneSet = HashSet<String>()
        val nameSet = HashSet<String>()
        existing.forEach { c ->
            c.phones.forEach { p -> normalizePhone(p.number).takeIf { it.length >= 7 }?.let(phoneSet::add) }
            nameSet += nameKey(c.displayName)
        }
        val dup = HashSet<Int>()
        entries.forEachIndexed { i, e ->
            val keys = e.phones.map { normalizePhone(it.first) }.filter { it.length >= 7 }
            val exists = if (keys.isNotEmpty()) keys.any { it in phoneSet } else nameKey(e.displayName) in nameSet
            if (exists) dup += i
        }
        VcfPreview(entries, dup)
    }

/**
 * Kişileri cihaz rehberine ekler (arka planda, toplu işlemlerle). Mevcut hiçbir kayıt değiştirilmez
 * veya silinmez. Eklenen kişi sayısını döndürür. WRITE_CONTACTS izni gerekir.
 */
suspend fun importVcf(
    context: Context,
    entries: List<VCardEntry>,
    onProgress: (done: Int, total: Int) -> Unit
): Int = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    var inserted = 0
    val ops = ArrayList<ContentProviderOperation>()
    var pending = 0

    fun flush() {
        if (ops.isEmpty()) return
        try {
            resolver.applyBatch(ContactsContract.AUTHORITY, ops)
            inserted += pending
        } catch (e: Exception) {
            // bu paket eklenemedi; diğer paketlerle devam edilir
        }
        ops.clear()
        pending = 0
    }

    entries.forEachIndexed { i, e ->
        ensureActive()
        val back = ops.size
        ops += ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
            .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
            .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
            .build()
        ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, back)
            .withValue(ContactsContract.Data.MIMETYPE, StructuredName.CONTENT_ITEM_TYPE)
            .withValue(StructuredName.DISPLAY_NAME, e.displayName)
            .withValue(StructuredName.GIVEN_NAME, e.given)
            .withValue(StructuredName.MIDDLE_NAME, e.middle)
            .withValue(StructuredName.FAMILY_NAME, e.family)
            .build()
        e.phones.forEach { (num, type) ->
            ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, back)
                .withValue(ContactsContract.Data.MIMETYPE, Phone.CONTENT_ITEM_TYPE)
                .withValue(Phone.NUMBER, num)
                .withValue(Phone.TYPE, type)
                .build()
        }
        e.emails.forEach { mail ->
            ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, back)
                .withValue(ContactsContract.Data.MIMETYPE, Email.CONTENT_ITEM_TYPE)
                .withValue(Email.ADDRESS, mail)
                .withValue(Email.TYPE, Email.TYPE_OTHER)
                .build()
        }
        e.organization?.let { o ->
            ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, back)
                .withValue(ContactsContract.Data.MIMETYPE, Organization.CONTENT_ITEM_TYPE)
                .withValue(Organization.COMPANY, o)
                .build()
        }
        e.note?.let { n ->
            ops += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, back)
                .withValue(ContactsContract.Data.MIMETYPE, Note.CONTENT_ITEM_TYPE)
                .withValue(Note.NOTE, n)
                .build()
        }
        pending++
        // Sağlayıcının tek işlemdeki sınırı (~500) aşılmasın.
        if (ops.size >= 350) flush()
        if (i % 20 == 0 || i == entries.size - 1) onProgress(i + 1, entries.size)
    }
    flush()
    inserted
}
