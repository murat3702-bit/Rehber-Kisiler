package com.mb.contact.app.call

import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService

/**
 * Sistem (Telecom), varsayılan telefon uygulaması olduğumuzda tüm gelen/giden çağrıları bu servise
 * bağlar. Asıl iş [CallManager]'da yapılır; servis yalnızca olayları iletir.
 */
class CallInService : InCallService() {

    override fun onCreate() {
        super.onCreate()
        try {
            CallManager.attach(this)
        } catch (e: Exception) {
            // servis ayağa kalkarken çökmesin
        }
    }

    override fun onDestroy() {
        try {
            CallManager.detach(this)
        } catch (e: Exception) {
        }
        super.onDestroy()
    }

    override fun onSilenceRinger() {
        super.onSilenceRinger()
        CallRinger.silence()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        try {
            CallManager.onCallAdded(call)
        } catch (e: Exception) {
        }
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        try {
            CallManager.onCallRemoved(call)
        } catch (e: Exception) {
        }
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        super.onCallAudioStateChanged(audioState)
        try {
            CallManager.onAudioState(audioState)
        } catch (e: Exception) {
        }
    }
}
