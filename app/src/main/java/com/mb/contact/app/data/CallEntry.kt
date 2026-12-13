package com.mb.contact.app.data

import android.content.Context
import android.provider.CallLog
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Immutable
data class CallEntry(
    val id: Long,
    val number: String,
    val name: String?,
    val type: Int,
    val date: Long,
    /** Görüşme süresi (saniye). */
    val duration: Long = 0
) {
    val digits: String = number.filter { it.isDigit() || it == '+' }

    // Satırlarda hesaplanmasın diye yükleme sırasında (arka plan) hazırlanan değerler.
    /** Son 10 rakam: farklı yazımlar (0532…, +90532…) aynı numara sayılır. */
    val normalized: String = normalizePhone(number)
    val longDateText: String get() = longDate(date)
    val metaText: String get() = listOfNotNull(typeLabel(type), durationText(duration)).joinToString(" · ")
}

object CallLogRepository {

    private const val LIMIT = 500

    suspend fun load(context: Context): List<CallEntry> = withContext(Dispatchers.IO) {
        val result = ArrayList<CallEntry>()
        try {
            val projection = arrayOf(
                CallLog.Calls._ID,
                CallLog.Calls.NUMBER,
                CallLog.Calls.CACHED_NAME,
                CallLog.Calls.TYPE,
                CallLog.Calls.DATE,
                CallLog.Calls.DURATION
            )
            context.contentResolver
                .query(CallLog.Calls.CONTENT_URI, projection, null, null, "${CallLog.Calls.DATE} DESC")
                ?.use { c ->
                    val idIdx = c.getColumnIndexOrThrow(CallLog.Calls._ID)
                    val numIdx = c.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
                    val nameIdx = c.getColumnIndexOrThrow(CallLog.Calls.CACHED_NAME)
                    val typeIdx = c.getColumnIndexOrThrow(CallLog.Calls.TYPE)
                    val dateIdx = c.getColumnIndexOrThrow(CallLog.Calls.DATE)
                    val durIdx = c.getColumnIndexOrThrow(CallLog.Calls.DURATION)
                    while (c.moveToNext() && result.size < LIMIT) {
                        result += CallEntry(
                            id = c.getLong(idIdx),
                            number = c.getString(numIdx)?.trim().orEmpty(),
                            name = c.getString(nameIdx)?.trim()?.takeIf { it.isNotEmpty() },
                            type = c.getInt(typeIdx),
                            date = c.getLong(dateIdx),
                            duration = c.getLong(durIdx)
                        )
                    }
                }
        } catch (e: SecurityException) {
            return@withContext emptyList<CallEntry>()
        } catch (e: Exception) {
            return@withContext emptyList<CallEntry>()
        }
        result
    }

    /**
     * Çağrı kayıtlarını siler: önce [ids] ile, sonra aynı numaralı (yüklenen 500 kayıt dışında kalmış
     * olabilecek) kayıtları [numbers] ile. Silinen kayıt sayısını döndürür; WRITE_CALL_LOG yoksa
     * veya sistem reddederse -1.
     */
    suspend fun delete(context: Context, ids: Collection<Long>, numbers: Collection<String>): Int =
        withContext(Dispatchers.IO) {
            try {
                var total = 0
                ids.toList().chunked(400).forEach { chunk ->
                    val marks = chunk.joinToString(",") { "?" }
                    total += context.contentResolver.delete(
                        CallLog.Calls.CONTENT_URI,
                        "${CallLog.Calls._ID} IN ($marks)",
                        chunk.map { it.toString() }.toTypedArray()
                    )
                }
                numbers.filter { it.isNotBlank() }.distinct().forEach { n ->
                    total += context.contentResolver.delete(
                        CallLog.Calls.CONTENT_URI,
                        "${CallLog.Calls.NUMBER} = ?",
                        arrayOf(n)
                    )
                }
                total
            } catch (e: SecurityException) {
                -1
            } catch (e: Exception) {
                -1
            }
        }
}
