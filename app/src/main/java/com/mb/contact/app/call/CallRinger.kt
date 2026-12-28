package com.mb.contact.app.call

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.ContactsContract
import android.provider.Settings
import android.telecom.Call
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Gelen çağrı zili ve titreşimi. Sistem, uygulamanın seçtirdiği belge URI'sini okuyamadığı için
 * zili uygulama çalar (manifest: IN_CALL_SERVICE_RINGING). Ana iş parçacığından çağrılır.
 */
object CallRinger {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private var current: Call? = null
    private var job: Job? = null
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var audioManager: AudioManager? = null
    private var focus: AudioFocusRequest? = null

    /** [call] çalan çağrı (yoksa null). Aynı çağrı için yalnızca bir kez başlar. */
    fun update(context: Context, call: Call?, number: String, otherCallExists: Boolean) {
        if (call === current) return
        stop()
        current = call
        // Görüşme sırasında gelen ikinci çağrıda zil çalınmaz.
        if (call == null || otherCallExists) return

        val am = context.getSystemService(AudioManager::class.java) ?: return
        val filter = context.getSystemService(NotificationManager::class.java)?.currentInterruptionFilter
        if (filter == NotificationManager.INTERRUPTION_FILTER_NONE ||
            filter == NotificationManager.INTERRUPTION_FILTER_ALARMS
        ) return
        val mode = am.ringerMode
        // Flaş uyarısı: sessizde de çalışır (zil/titreşim koşullarından önce).
        CallFlasher.onRinging(context, mode)
        if (mode == AudioManager.RINGER_MODE_SILENT) return

        @Suppress("DEPRECATION")
        val vibrateToo = Settings.System.getInt(context.contentResolver, Settings.System.VIBRATE_WHEN_RINGING, 1) != 0
        if (mode == AudioManager.RINGER_MODE_VIBRATE || vibrateToo) startVibration(context)
        if (mode != AudioManager.RINGER_MODE_NORMAL) return

        audioManager = am
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes).build().also { am.requestAudioFocus(it) }

        job = scope.launch {
            val custom = withContext(Dispatchers.IO) { customRingtone(context, number) }
            // Özel ses silinmiş / erişilemiyorsa varsayılan zile düşülür.
            play(context, listOfNotNull(custom, Settings.System.DEFAULT_RINGTONE_URI))
        }
    }

    /** Ses tuşu / güç tuşu: çağrı sürerken yalnızca zil susar. */
    fun silence() = stop()

    fun reset() {
        stop()
        current = null
    }

    private fun stop() {
        CallFlasher.stop()
        job?.cancel()
        job = null
        release()
        runCatching { vibrator?.cancel() }
        vibrator = null
        focus?.let { f -> runCatching { audioManager?.abandonAudioFocusRequest(f) } }
        focus = null
    }

    private fun release() {
        runCatching { player?.release() }
        player = null
    }

    private fun play(context: Context, sources: List<Uri>) {
        val uri = sources.firstOrNull() ?: return
        release()
        val mp = MediaPlayer()
        player = mp
        try {
            mp.setAudioAttributes(attributes)
            mp.setDataSource(context, uri)
            mp.isLooping = true
            mp.setOnPreparedListener { if (player === it) it.start() }
            mp.setOnErrorListener { it, _, _ ->
                if (player === it) play(context, sources.drop(1))
                true
            }
            mp.prepareAsync()
        } catch (e: Exception) {
            play(context, sources.drop(1))
        }
    }

    private fun startVibration(context: Context) {
        runCatching {
            val v = context.getSystemService(Vibrator::class.java) ?: return
            vibrator = v
            v.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0, 1000, 1000), 0),
                VibrationAttributes.createForUsage(VibrationAttributes.USAGE_RINGTONE)
            )
        }
    }

    private fun customRingtone(context: Context, number: String): Uri? {
        if (number.isBlank()) return null
        return runCatching {
            val lookup = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)
            )
            context.contentResolver.query(
                lookup, arrayOf(ContactsContract.PhoneLookup.CUSTOM_RINGTONE), null, null, null
            )?.use { c -> if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() }?.let(Uri::parse) else null }
        }.getOrNull()
    }
}
