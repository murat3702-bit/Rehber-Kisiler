package com.mb.contact.app.call

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.widget.Toast

/** Mesajlaşma uygulamasına geçmeden SMS gönderir (SEND_SMS izni çağıran tarafta denetlenir). */
object DirectSms {

    /** Gönderim sisteme teslim edildiyse true. Operatör hatası [SmsSentReceiver] ile bildirilir. */
    fun send(ctx: Context, number: String, text: String, subscriptionId: Int?): Boolean = try {
        var manager = ctx.getSystemService(SmsManager::class.java)!!
        val subId = subscriptionId ?: SubscriptionManager.getDefaultSmsSubscriptionId()
        if (SubscriptionManager.isValidSubscriptionId(subId)) manager = manager.createForSubscriptionId(subId)

        val parts = manager.divideMessage(text)
        val sent = PendingIntent.getBroadcast(
            ctx, 0, Intent(ctx, SmsSentReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        manager.sendMultipartTextMessage(number, null, parts, ArrayList(parts.map { sent }), null)
        true
    } catch (e: Exception) {
        false
    }
}

class SmsSentReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (resultCode != android.app.Activity.RESULT_OK) {
            Toast.makeText(context, "Mesaj gönderilemedi", Toast.LENGTH_LONG).show()
        }
    }
}
