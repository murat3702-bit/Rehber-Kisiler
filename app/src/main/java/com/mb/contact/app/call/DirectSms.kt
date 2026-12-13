package com.mb.contact.app.call

import com.mb.contact.app.str
import com.mb.contact.app.R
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
        // Teslim raporu yalnızca deliveryIntent verilirse istenir. Varsayılan SMS uygulaması olmadığımız için
        // gönderilen mesajı sistem kaydeder; rapor gelince o kaydın STATUS alanını da sistem günceller.
        // Sistem rapor verisini (pdu) eklediğinden PendingIntent değiştirilebilir olmalıdır.
        val delivered = PendingIntent.getBroadcast(
            ctx, 1, Intent(ctx, SmsDeliveredReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        manager.sendMultipartTextMessage(
            number, null, parts,
            ArrayList(parts.map { sent }), ArrayList(parts.map { delivered })
        )
        true
    } catch (e: Exception) {
        false
    }
}

class SmsSentReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (resultCode != android.app.Activity.RESULT_OK) {
            Toast.makeText(context, str(R.string.message_could_not_be_sent), Toast.LENGTH_LONG).show()
        }
    }
}

/** Teslim raporunun hedefi. Mesaj kaydını sistem güncellediği için burada ek iş yapılmaz. */
class SmsDeliveredReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Unit
}
