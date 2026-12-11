package com.mb.contact.app.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import com.mb.contact.app.MainActivity
import com.mb.contact.app.data.RecentsTarget

/**
 * Gelen çağrıda tam ekran bildirim (kilit ekranı / arka plan için), konuşmada kalıcı bildirim.
 * Çağrı zili ve titreşimini [CallRinger] çalar; kanallar sessizdir.
 */
object CallNotifier {

    private const val CH_INCOMING = "calls_incoming"
    private const val CH_ONGOING = "calls_ongoing"
    private const val CH_MISSED = "calls_missed"
    private const val ID = 4201
    private const val MISSED_BASE_ID = 4300

    const val ACTION_ANSWER = "com.mb.contact.app.call.ANSWER"
    const val ACTION_DECLINE = "com.mb.contact.app.call.DECLINE"
    const val ACTION_HANGUP = "com.mb.contact.app.call.HANGUP"

    fun callActivityIntent(ctx: Context): Intent =
        Intent(ctx, CallActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    private fun ensureChannels(nm: NotificationManager) {
        if (nm.getNotificationChannel(CH_INCOMING) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CH_INCOMING, "Gelen aramalar", NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
            )
        }
        if (nm.getNotificationChannel(CH_ONGOING) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CH_ONGOING, "Süren aramalar", NotificationManager.IMPORTANCE_LOW).apply {
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
            )
        }
    }

    private fun action(ctx: Context, code: Int, act: String, title: String, icon: Int): Notification.Action {
        val pi = PendingIntent.getBroadcast(
            ctx, code,
            Intent(ctx, CallActionReceiver::class.java).setAction(act),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Action.Builder(Icon.createWithResource(ctx, icon), title, pi).build()
    }

    /**
     * Cevapsız arama bildirimi. Dokunulunca MainActivity açılır; PendingIntent'teki Intent,
     * Aramalar sekmesine geçme bilgisini ve arayan numara / çağrı zamanını taşır.
     */
    fun showMissed(ctx: Context, number: String, name: String, time: Long) {
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CH_MISSED) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CH_MISSED, "Cevapsız aramalar", NotificationManager.IMPORTANCE_DEFAULT).apply {
                        lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    }
                )
            }
            val id = MISSED_BASE_ID + (number.hashCode() and 0x0FFF)
            val intent = Intent(ctx, MainActivity::class.java)
                .setAction(RecentsTarget.ACTION_OPEN_RECENTS)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                .putExtra(RecentsTarget.EXTRA_OPEN_RECENTS, true)
                .putExtra(RecentsTarget.EXTRA_NUMBER, number)
                .putExtra(RecentsTarget.EXTRA_TIME, time)
            val pi = PendingIntent.getActivity(
                ctx, id, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val title = name.ifBlank { number }.ifBlank { "Bilinmeyen numara" }
            val n = Notification.Builder(ctx, CH_MISSED)
                .setSmallIcon(android.R.drawable.sym_call_missed)
                .setContentTitle(title)
                .setContentText("Cevapsız arama")
                .setWhen(time)
                .setShowWhen(true)
                .setAutoCancel(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(pi)
                .build()
            nm.notify(id, n)
        } catch (e: Exception) {
            // bildirim izni yok / ROM kısıtı: sessizce geç
        }
    }

    fun update(ctx: Context, ui: CallUiState) {
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            if (ui.phase == CallPhase.NONE) {
                nm.cancel(ID)
                return
            }
            ensureChannels(nm)

            val open = PendingIntent.getActivity(
                ctx, 0, callActivityIntent(ctx),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val title = ui.party.name.ifBlank { "Arama" }

            val n = if (ui.phase == CallPhase.RINGING) {
                Notification.Builder(ctx, CH_INCOMING)
                    .setSmallIcon(android.R.drawable.sym_action_call)
                    .setContentTitle(title)
                    .setContentText("Gelen arama")
                    .setCategory(Notification.CATEGORY_CALL)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setContentIntent(open)
                    .setFullScreenIntent(open, true)
                    .addAction(action(ctx, 1, ACTION_DECLINE, "Reddet", android.R.drawable.ic_menu_close_clear_cancel))
                    .addAction(action(ctx, 2, ACTION_ANSWER, "Cevapla", android.R.drawable.ic_menu_call))
                    .build()
            } else {
                val text = when (ui.phase) {
                    CallPhase.DIALING, CallPhase.SELECT_ACCOUNT -> "Aranıyor…"
                    CallPhase.HOLDING -> "Beklemede"
                    CallPhase.ENDING -> "Görüşme bitti"
                    else -> "Görüşme sürüyor"
                }
                Notification.Builder(ctx, CH_ONGOING)
                    .setSmallIcon(android.R.drawable.stat_sys_phone_call)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setCategory(Notification.CATEGORY_CALL)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setContentIntent(open)
                    .apply {
                        if (ui.phase == CallPhase.ACTIVE && ui.connectTimeMillis > 0L) {
                            setShowWhen(true)
                            setWhen(ui.connectTimeMillis)
                            setUsesChronometer(true)
                        }
                    }
                    .addAction(action(ctx, 3, ACTION_HANGUP, "Kapat", android.R.drawable.ic_menu_close_clear_cancel))
                    .build()
            }
            nm.notify(ID, n)
        } catch (e: Exception) {
            // bildirim izni yok / ROM kısıtı: sessizce geç
        }
    }
}
