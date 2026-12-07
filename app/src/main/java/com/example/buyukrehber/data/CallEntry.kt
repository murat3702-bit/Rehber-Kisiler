package com.example.buyukrehber.data

import android.content.Context
import android.provider.CallLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
}
