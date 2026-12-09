package com.mb.contact.app.data

import android.provider.CallLog
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// Çağrı kaydı metin biçimlendirmeleri. DateTimeFormatter iş parçacığı güvenlidir; bu yüzden
// biçimlendirme arka planda (yükleme/gruplama sırasında) önceden yapılıp satırlara hazır metin verilir.

private val TR = Locale("tr", "TR")
private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", TR)
private val DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("d.MM.yyyy", TR)
private val LONG_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy EEEE, HH:mm", TR)

fun typeLabel(type: Int): String = when (type) {
    CallLog.Calls.INCOMING_TYPE -> "Gelen"
    CallLog.Calls.OUTGOING_TYPE -> "Giden"
    CallLog.Calls.MISSED_TYPE -> "Cevapsız"
    CallLog.Calls.REJECTED_TYPE -> "Reddedilen"
    CallLog.Calls.VOICEMAIL_TYPE -> "Sesli mesaj"
    CallLog.Calls.BLOCKED_TYPE -> "Engellendi"
    else -> "Arama"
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
        day == today.minusDays(1) -> "Dün $time"
        else -> DATE_FMT.format(then)
    }
}

private val DAY_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy EEEE", TR)

fun callDay(millis: Long): LocalDate =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()

/** Gün başlığı: "Bugün", "Dün" veya "28 Kasım 2026 Cumartesi". */
fun dayTitle(day: LocalDate): String {
    val today = LocalDate.now()
    return when (day) {
        today -> "Bugün"
        today.minusDays(1) -> "Dün"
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
    seconds < 60 -> "$seconds sn"
    seconds < 3600 -> "${seconds / 60} dk ${seconds % 60} sn"
    else -> "${seconds / 3600} sa ${(seconds % 3600) / 60} dk"
}
