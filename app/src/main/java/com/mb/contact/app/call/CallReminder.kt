package com.mb.contact.app.call

import com.mb.contact.app.str
import com.mb.contact.app.R
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Gelen aramada "1 saat sonra hatırlat": çağrı reddedilir, bir saat sonra "Geri ara" bildirimi çıkar.
 * Bildirime dokunmak numarayı tuş takımında açar.
 */
object CallReminder {
    const val ACTION_REMIND = "com.mb.contact.app.call.REMIND"
    const val EXTRA_NAME = "name"
    const val EXTRA_NUMBER = "number"

    private const val CH_REMINDER = "calls_reminder"
    private const val BASE_ID = 4400
    private const val DELAY_MS = 60L * 60L * 1000L

    fun schedule(ctx: Context, name: String, number: String) {
        try {
            val am = ctx.getSystemService(AlarmManager::class.java) ?: return
            val pi = PendingIntent.getBroadcast(
                ctx, number.hashCode(),
                Intent(ctx, CallReminderReceiver::class.java)
                    .setAction(ACTION_REMIND)
                    .putExtra(EXTRA_NAME, name)
                    .putExtra(EXTRA_NUMBER, number),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + DELAY_MS, pi)
        } catch (e: Exception) {
            // alarm kurulamadı: sessizce geç
        }
    }

    fun show(ctx: Context, name: String, number: String) {
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            run {
                nm.createNotificationChannel(
                    NotificationChannel(CH_REMINDER, str(R.string.call_reminders), NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
            val id = BASE_ID + (number.hashCode() and 0x0FFF)
            val open = PendingIntent.getActivity(
                ctx, id,
                Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number)))
                    .setPackage(ctx.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val who = name.ifBlank { number }.ifBlank { str(R.string.unknown_number) }
            nm.notify(
                id,
                Notification.Builder(ctx, CH_REMINDER)
                    .setSmallIcon(android.R.drawable.sym_action_call)
                    .setContentTitle(str(R.string.call_back_x, who))
                    .setContentText(if (name.isNotBlank() && number.isNotBlank()) number else str(R.string.call_reminder))
                    .setAutoCancel(true)
                    .setContentIntent(open)
                    .build()
            )
        } catch (e: Exception) {
            // bildirim izni yok / ROM kısıtı: sessizce geç
        }
    }
}

class CallReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != CallReminder.ACTION_REMIND) return
        CallReminder.show(
            context,
            intent.getStringExtra(CallReminder.EXTRA_NAME).orEmpty(),
            intent.getStringExtra(CallReminder.EXTRA_NUMBER).orEmpty()
        )
    }
}
