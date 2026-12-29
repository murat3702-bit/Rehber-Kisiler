package com.mb.contact.app.call

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Bildirimdeki Cevapla / Reddet / Kapat düğmeleri. */
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        try {
            when (intent.action) {
                CallNotifier.ACTION_ANSWER -> {
                    CallManager.answer()
                    CallManager.launchCallUi()
                }
                CallNotifier.ACTION_DECLINE -> CallManager.decline()
                CallNotifier.ACTION_HANGUP -> CallManager.hangUp()
                CallNotifier.ACTION_DISMISSED -> CallNotifier.onDismissed(context)
            }
        } catch (e: Exception) {
        }
    }
}
