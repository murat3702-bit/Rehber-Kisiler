package com.mb.contact.app.call

import android.app.Activity
import android.os.Bundle

/**
 * Gizlenen arama kartını bildirimden geri açar. Görünmez; etkinlik olduğu için bildirim paneli de kapanır
 * (kart panelin altında kalmaz).
 */
class ShowCallCardActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CallNotifier.restoreCard(applicationContext)
        finish()
    }
}
