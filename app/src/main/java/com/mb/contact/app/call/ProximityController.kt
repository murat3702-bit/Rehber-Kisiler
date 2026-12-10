package com.mb.contact.app.call

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Yakınlık sensörü + [PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK] yönetimi.
 */
internal object ProximityController {

    /** Cihaz kulağa yakın mı? */
    var near by mutableStateOf(false)
        private set

    /** Test sırasında sensör/WakeLock durumunu anlamak için anlık özet. */
    var statusText by mutableStateOf("Pasif")
        private set

    private var sensorManager: SensorManager? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var listening = false

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            try {
                val e = event ?: return
                val sensor = e.sensor ?: return
                if (e.values.isEmpty()) return
                val distance = e.values[0]
                val maxRange = sensor.maximumRange.takeIf { it > 0f } ?: NEAR_THRESHOLD_CM
                val isNear = distance < maxRange || distance == 0f
                near = isNear
                statusText = "d=$distance / max=$maxRange / near=$isNear / wl=${wakeLock?.isHeld == true}"
            } catch (t: Throwable) {
                statusText = "Sensör hatası: ${t.message}"
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    /**
     * Sensörün çalışacağı fazlar: görüşme açıkken (ACTIVE) ve giden arama çalarken / bağlanırken (DIALING).
     * Gelen çağrı çalarken (RINGING) çalıştırılmaz: ekran kapanırsa kullanıcı yanıtlayamaz (sistem
     * telefon uygulaması da böyle davranır). ENDING / NONE / diğer fazlarda her zaman serbest bırakılır.
     */
    fun isProximityPhase(phase: CallPhase): Boolean =
        phase == CallPhase.ACTIVE || phase == CallPhase.DIALING

    fun update(context: Context, phase: CallPhase, route: Int) {
        val shouldRun = isProximityPhase(phase) && route != android.telecom.CallAudioState.ROUTE_SPEAKER
        if (shouldRun) {
            start(context.applicationContext, phase, route)
        } else {
            stop("Pasif (phase=$phase, route=$route)")
        }
    }

    private fun start(ctx: Context, phase: CallPhase, route: Int) {
        acquireWakeLock(ctx)
        registerSensor(ctx, phase, route)
    }

    private fun acquireWakeLock(ctx: Context) {
        try {
            if (wakeLock?.isHeld == true) return
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            val wl = wakeLock ?: pm.newWakeLock(
                PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "BuyukRehber:ProximityCall"
            ).also {
                it.setReferenceCounted(false)
                wakeLock = it
            }
            wl.acquire()
        } catch (t: Throwable) {
            statusText = "WL alınamadı: ${t.message}"
        }
    }

    private fun registerSensor(ctx: Context, phase: CallPhase, route: Int) {
        if (listening) return
        try {
            val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            if (sm == null) {
                statusText = "SensorManager yok"
                return
            }
            val sensor = sm.getDefaultSensor(Sensor.TYPE_PROXIMITY)
            if (sensor == null) {
                statusText = "TYPE_PROXIMITY yok (phase=$phase, route=$route)"
                return
            }
            listening = sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
            if (listening) {
                sensorManager = sm
                statusText = "Dinleniyor (max=${sensor.maximumRange}, wl=${wakeLock?.isHeld == true})"
            } else {
                statusText = "registerListener false"
            }
        } catch (t: Throwable) {
            listening = false
            statusText = "Kayıt hatası: ${t.message}"
        }
    }

    fun stop(reason: String = "Durduruldu") {
        try {
            val wl = wakeLock
            if (wl != null && wl.isHeld) wl.release()
        } catch (_: Throwable) {
        }
        wakeLock = null
        try {
            sensorManager?.unregisterListener(listener)
        } catch (_: Throwable) {
        }
        sensorManager = null
        listening = false
        near = false
        statusText = reason
    }

    private const val NEAR_THRESHOLD_CM = 5f
}
