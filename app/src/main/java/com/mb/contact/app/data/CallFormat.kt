package com.mb.contact.app.data

import com.mb.contact.app.str
import com.mb.contact.app.uiLocale
import com.mb.contact.app.R
import android.provider.CallLog
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// Çağrı kaydı metin biçimlendirmeleri. DateTimeFormatter iş parçacığı güvenlidir; bu yüzden
// biçimlendirme arka planda (yükleme/gruplama sırasında) önceden yapılıp satırlara hazır metin verilir.

private val TIME_FMT: DateTimeFormatter get() = DateTimeFormatter.ofPattern("HH:mm", uiLocale())
private val DATE_FMT: DateTimeFormatter get() = DateTimeFormatter.ofPattern(str(R.string.fmt_date), uiLocale())
private val LONG_FMT: DateTimeFormatter get() = DateTimeFormatter.ofPattern(str(R.string.fmt_long), uiLocale())

fun typeLabel(type: Int): String = when (type) {
    CallLog.Calls.INCOMING_TYPE -> str(R.string.incoming)
    CallLog.Calls.OUTGOING_TYPE -> str(R.string.outgoing)
    CallLog.Calls.MISSED_TYPE -> str(R.string.missed)
    CallLog.Calls.REJECTED_TYPE -> str(R.string.declined)
    CallLog.Calls.VOICEMAIL_TYPE -> str(R.string.voicemail)
    CallLog.Calls.BLOCKED_TYPE -> str(R.string.blocked)
    else -> str(R.string.call)
}

fun isMissed(type: Int): Boolean =
    type == CallLog.Calls.MISSED_TYPE ||
        type == CallLog.Calls.REJECTED_TYPE ||
        type == CallLog.Calls.BLOCKED_TYPE

/** Liste için kısa tarih: bugün "14:20", dün "Dün 14:20", diğer "3.12.2026". */
fun shortDate(millis: Long): String {
    val zone = ZoneId.systemDefault()
    val then = Instant.ofEpochMilli(millis).atZone(zone)
    val today = LocalDate.now(zone)
    val day = then.toLocalDate()
    val time = TIME_FMT.format(then)
    return when {
        day == today -> time
        day == today.minusDays(1) -> str(R.string.yesterday_x, time)
        else -> DATE_FMT.format(then)
    }
}

private val DAY_FMT: DateTimeFormatter get() = DateTimeFormatter.ofPattern(str(R.string.fmt_day), uiLocale())

fun callDay(millis: Long): LocalDate =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()

/** Gün başlığı: "Bugün", "Dün" veya "28 Kasım 2026 Cumartesi". */
fun dayTitle(day: LocalDate): String {
    val today = LocalDate.now()
    return when (day) {
        today -> str(R.string.today)
        today.minusDays(1) -> str(R.string.yesterday)
        else -> DAY_FMT.format(day)
    }
}

fun timeText(millis: Long): String =
    TIME_FMT.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

/** Ayrıntı için uzun tarih: "3 Aralık 2026 Perşembe, 14:20". */
fun longDate(millis: Long): String =
    LONG_FMT.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

fun durationText(seconds: Long): String? = when {
    seconds <= 0 -> null
    seconds < 60 -> str(R.string.x_sec, seconds)
    seconds < 3600 -> str(R.string.x_min_x_sec, seconds / 60, seconds % 60)
    else -> str(R.string.x_hr_x_min, seconds / 3600, (seconds % 3600) / 60)
}
