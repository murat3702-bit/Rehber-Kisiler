package com.mb.contact.app.data

import android.content.Intent
import android.provider.CallLog

/**
 * Bildirimden (cevapsız arama) uygulamaya taşınan yönlendirme: Aramalar sekmesini aç ve ilgili
 * son cevapsız aramaya kaydır. [number] boşsa (sistem bildirimi) en son cevapsız arama seçilir.
 * [nonce] her yeni yönlendirmeyi öncekinden ayırır; aynı numara için art arda tıklama da işlenir.
 */
data class RecentsTarget(
    val number: String,
    val time: Long,
    val nonce: Long = System.nanoTime()
) {
    companion object {
        const val ACTION_OPEN_RECENTS = "com.mb.contact.app.OPEN_RECENTS"
        const val EXTRA_OPEN_RECENTS = "com.mb.contact.app.extra.OPEN_RECENTS"
        const val EXTRA_NUMBER = "com.mb.contact.app.extra.MISSED_NUMBER"
        const val EXTRA_TIME = "com.mb.contact.app.extra.MISSED_TIME"

        /**
         * Intent'ten yönlendirmeyi okur ve verisini intent'ten siler (yeniden oluşturma / tekrar
         * tetikleme olmasın). Yönlendirme yoksa null.
         */
        fun consumeFrom(intent: Intent?): RecentsTarget? {
            if (intent == null) return null
            return try {
                val own = intent.getBooleanExtra(EXTRA_OPEN_RECENTS, false)
                // Sistem (Telecom) cevapsız arama bildirimi: ACTION_VIEW + çağrı kaydı türü.
                val system = intent.action == Intent.ACTION_VIEW && intent.type == CallLog.Calls.CONTENT_TYPE
                if (!own && !system) return null
                // Geçmişten (son uygulamalar) yeniden açılışta eski bildirim verisi işlenmez.
                if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) {
                    clear(intent)
                    return null
                }
                val target = RecentsTarget(
                    number = intent.getStringExtra(EXTRA_NUMBER).orEmpty(),
                    time = intent.getLongExtra(EXTRA_TIME, 0L)
                )
                clear(intent)
                target
            } catch (e: Exception) {
                null
            }
        }

        private fun clear(intent: Intent) {
            intent.removeExtra(EXTRA_OPEN_RECENTS)
            intent.removeExtra(EXTRA_NUMBER)
            intent.removeExtra(EXTRA_TIME)
            if (intent.action == ACTION_OPEN_RECENTS || intent.action == Intent.ACTION_VIEW) {
                intent.action = Intent.ACTION_MAIN
            }
            intent.type = null
        }
    }
}

/**
 * Hedefe en uygun kaydı seçer: aynı numaranın hedef zamana en yakın cevapsız araması; yoksa
 * numaradan bağımsız en son cevapsız arama; o da yoksa null.
 */
fun pickMissedEntry(calls: List<CallEntry>, target: RecentsTarget): CallEntry? {
    val missed = calls.filter { it.type == CallLog.Calls.MISSED_TYPE }
    val key = normalizePhone(target.number)
    if (key.isNotEmpty()) {
        val same = missed.filter { it.normalized == key }
        val best = if (target.time > 0L) {
            same.minByOrNull { kotlin.math.abs(it.date - target.time) }
        } else {
            same.firstOrNull()
        }
        if (best != null) return best
    }
    return missed.firstOrNull()
}
