package com.example.buyukrehber.data

import android.content.ContentValues
import android.content.Context
import android.provider.BlockedNumberContract
import android.telecom.TelecomManager
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** 0532..., +90532..., 90532... aynı numara sayılsın diye son 10 rakam. */
fun normalizePhone(raw: String): String {
    val d = raw.filter { it.isDigit() }
    return if (d.length > 10) d.takeLast(10) else d
}

private val Context.callPrefsStore: DataStore<Preferences> by preferencesDataStore(name = "call_prefs")

/**
 * Sistem engelleme listesine / çağrı kaydına yazılamadığında devreye giren uygulama içi yedekler:
 * engellenen numaralar ve listeden gizlenen arama kayıtları.
 */
class CallPrefsRepository(private val context: Context) {

    private object Keys {
        val BLOCKED = stringSetPreferencesKey("app_blocked_numbers")
        val HIDDEN = stringSetPreferencesKey("app_hidden_call_ids")
    }

    /** Normalize edilmiş (son 10 haneli) uygulama içi engelli numaralar. */
    val blockedFlow: Flow<Set<String>> = context.callPrefsStore.data.map { it[Keys.BLOCKED].orEmpty() }

    val hiddenFlow: Flow<Set<Long>> = context.callPrefsStore.data.map { p ->
        p[Keys.HIDDEN].orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
    }

    suspend fun addBlocked(numbers: Collection<String>) {
        val add = numbers.map(::normalizePhone).filter { it.isNotEmpty() }
        if (add.isEmpty()) return
        context.callPrefsStore.edit { it[Keys.BLOCKED] = it[Keys.BLOCKED].orEmpty() + add }
    }

    suspend fun removeBlocked(numbers: Collection<String>) {
        val remove = numbers.map(::normalizePhone).toSet()
        context.callPrefsStore.edit { it[Keys.BLOCKED] = it[Keys.BLOCKED].orEmpty() - remove }
    }

    suspend fun addHidden(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        context.callPrefsStore.edit { p ->
            p[Keys.HIDDEN] = p[Keys.HIDDEN].orEmpty() + ids.map { it.toString() }
        }
    }
}

/**
 * Sistem engellenen numaralar (BlockedNumberContract). Yalnızca varsayılan telefon uygulaması /
 * sistem uygulaması yazabilir; diğer uygulamalarda SecurityException fırlar → çağıran yedeğe düşer.
 */
object SystemBlocklist {

    /** Bu uygulama şu an varsayılan Telefon (arama) uygulaması mı? */
    fun isDefaultDialer(context: Context): Boolean = try {
        context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage == context.packageName
    } catch (e: Exception) {
        false
    }

    /**
     * Sistem listesine eklendiyse true. Varsayılan telefon uygulaması değilse, izin yoksa veya
     * cihaz (ColorOS vb.) engellerse sessizce false döner; çağıran uygulama içi listeye düşer.
     */
    fun block(context: Context, number: String): Boolean = try {
        if (!isDefaultDialer(context) || !BlockedNumberContract.canCurrentUserBlockNumbers(context)) {
            false
        } else {
            val values = ContentValues().apply {
                put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, number)
            }
            context.contentResolver.insert(BlockedNumberContract.BlockedNumbers.CONTENT_URI, values) != null
        }
    } catch (e: SecurityException) {
        false
    } catch (e: Exception) {
        false
    }

    fun unblock(context: Context, number: String) {
        try {
            BlockedNumberContract.unblock(context, number)
        } catch (e: Exception) {
            // SecurityException dahil: sistem engeli buradan kaldırılamıyor
        }
    }

    /** Okunabiliyorsa sistem engel listesi (normalize); okunamazsa boş küme. */
    fun loadAll(context: Context): Set<String> {
        val result = HashSet<String>()
        try {
            context.contentResolver.query(
                BlockedNumberContract.BlockedNumbers.CONTENT_URI,
                arrayOf(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER),
                null, null, null
            )?.use { c ->
                while (c.moveToNext()) {
                    val n = normalizePhone(c.getString(0).orEmpty())
                    if (n.isNotEmpty()) result += n
                }
            }
        } catch (e: Exception) {
            // izin yok → yalnızca uygulama içi liste kullanılır
        }
        return result
    }
}
