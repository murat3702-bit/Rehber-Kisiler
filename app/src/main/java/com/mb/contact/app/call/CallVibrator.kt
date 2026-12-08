package com.mb.contact.app.call

import android.content.Context
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Görüşme cevaplandığında / bittiğinde kısa titreşim. Hata durumunda sessizce vazgeçer. */
object CallVibrator {

    private fun pulse(context: Context, pattern: LongArray) {
        try {
            // Önce VibratorManager; bazı ROM'larda null dönerse doğrudan Vibrator hizmetine düşülür.
            val vibrator = try {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } catch (e: Exception) {
                null
            } ?: context.getSystemService(Vibrator::class.java) ?: return
            if (!vibrator.hasVibrator()) return
            vibrator.vibrate(
                VibrationEffect.createWaveform(pattern, -1),
                VibrationAttributes.createForUsage(VibrationAttributes.USAGE_COMMUNICATION_REQUEST)
            )
        } catch (e: Exception) {
            // titreşim motoru yok / izin yok / ROM kısıtı: çağrıyı etkilemesin
        }
    }

    /** Tek, kısa titreşim. */
    fun answered(context: Context) = pulse(context, longArrayOf(0, 120))

    /** İki kısa titreşim. */
    fun ended(context: Context) = pulse(context, longArrayOf(0, 80, 80, 80))
}
