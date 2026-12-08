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
 *
 * Aktif görüşmede ve hoparlör kapalıyken telefon kulağa yaklaşınca ekran söner (dokunma engellenir),
 * uzaklaşınca açılır. Sensör ya da WakeLock cihazda yoksa/alınamazsa sessizce devre dışı kalır;
 * hiçbir koşulda istisna dışarı sızmaz. Tüm çağrılar ana iş parçacığından yapılır.
 */
internal object ProximityController {

    /** Cihaz kulağa yakın mı? Arayüz, ekran sönmeyen cihazlarda dokunmaları yutmak için okur. */
    var near by mutableStateOf(false)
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
                near = e.values[0] < sensor.maximumRange && e.values[0] < NEAR_THRESHOLD_CM
            } catch (t: Throwable) {
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    /** Görüşme koşulları sağlanıyorsa başlatır, sağlanmıyorsa her şeyi serbest bırakır. */
    fun update(context: Context, phase: CallPhase, route: Int) {
        val shouldRun = phase == CallPhase.ACTIVE && route != android.telecom.CallAudioState.ROUTE_SPEAKER
        if (shouldRun) start(context.applicationContext) else stop()
    }

    private fun start(ctx: Context) {
        acquireWakeLock(ctx)
        registerSensor(ctx)
    }

    private fun acquireWakeLock(ctx: Context) {
        try {
            if (wakeLock?.isHeld == true) return
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            if (!pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) return
            val wl = wakeLock ?: pm.newWakeLock(
                PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "BuyukRehber:ProximityCall"
            ).also {
                it.setReferenceCounted(false)
                wakeLock = it
            }
            wl.acquire()
        } catch (t: Throwable) {
            // WakeLock alınamadı: ekran karartma olmadan devam et
        }
    }

    private fun registerSensor(ctx: Context) {
        if (listening) return
        try {
            val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
            val sensor = sm.getDefaultSensor(Sensor.TYPE_PROXIMITY) ?: return
            listening = sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            if (listening) sensorManager = sm
        } catch (t: Throwable) {
            listening = false
        }
    }

    /** WakeLock'u ve sensör dinleyicisini serbest bırakır; birden çok kez çağrılması güvenlidir. */
    fun stop() {
        try {
            val wl = wakeLock
            if (wl != null && wl.isHeld) wl.release()
        } catch (t: Throwable) {
        }
        wakeLock = null
        try {
            sensorManager?.unregisterListener(listener)
        } catch (t: Throwable) {
        }
        sensorManager = null
        listening = false
        near = false
    }

    private const val NEAR_THRESHOLD_CM = 5f
}
