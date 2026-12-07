package com.mb.contact.app.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon

/**
 * Gelen çağrıda tam ekran bildirim (kilit ekranı / arka plan için), konuşmada kalıcı bildirim.
 * Çağrı zili ve titreşimini sistem (Telecom) çalar; kanallar sessizdir.
 */
object CallNotifier {

    private const val CH_INCOMING = "calls_incoming"
    private const val CH_ONGOING = "calls_ongoing"
    private const val ID = 4201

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
