package com.mb.contact.app.call

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.mb.contact.app.data.AppSettings
import com.mb.contact.app.data.FlashRhythm
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Aramada flaş uyarısı: çalan çağrıda LED'i seçili ritimle yakıp söndürür.
 *
 * - [onRinging] / [stop]: [CallRinger] zil yaşam döngüsüne bağlıdır; cevap, ret, düşme, ses tuşuyla
 *   susturma ve servis kapanışında [stop] çalışır ve flaş kesinlikle söner.
 * - [startPreview]: Ayarlar'daki "Test et"; en fazla [PREVIEW_MS] sürer, ekran/uygulama terk edilince
 *   [stop] ile iptal edilir.
 * - Kamera başka uygulamada açıksa (TorchCallback "kullanılamıyor") yakma atlanır, çökme olmaz.
 */
object CallFlasher {

    /** "Test et" önizlemesinin en uzun süresi. */
    const val PREVIEW_MS = 3000L

    /** Zil sırasında güvenlik sınırı: çağrı bildirimi hiç sönmese bile flaş sonsuza dek yanmaz. */
    private const val RING_MAX_MS = 120_000L

    private enum class Owner { CALL, PREVIEW }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private var owner: Owner? = null
    private var manager: CameraManager? = null
    private var torchId: String? = null
    private var callbackRegistered = false

    @Volatile
    private var torchAvailable = true

    /** [CallManager] ayarları canlı olarak buraya yazar. */
    @Volatile
    var settings: AppSettings? = null

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeUnavailable(cameraId: String) {
            if (cameraId == torchId) torchAvailable = false
        }

        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchId) torchAvailable = true
        }
    }

    /** Cihazda kullanılabilir bir flaş (LED) var mı? */
    fun hasFlash(context: Context): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH) &&
            prepare(context) != null

    /** Zil başladı: ayar açıksa (ve "yalnızca sessiz/titreşim" koşulu sağlanıyorsa) flaşı başlatır. */
    fun onRinging(context: Context, ringerMode: Int) {
        val s = settings ?: return
        if (!s.flashAlert) return
        if (s.flashOnlySilent && ringerMode == AudioManager.RINGER_MODE_NORMAL) return
        begin(context.applicationContext, FlashRhythm.patternOf(s), RING_MAX_MS, Owner.CALL, null)
    }

    /** Ayarlar > "Test et": [PREVIEW_MS] boyunca yanar; bitince veya iptalde [onFinished] çağrılır. */
    fun startPreview(context: Context, pattern: LongArray, onFinished: () -> Unit) {
        // Gerçek bir çağrı çalıyorsa önizleme ona karışmaz.
        if (owner == Owner.CALL) {
            onFinished()
            return
        }
        begin(context.applicationContext, pattern, PREVIEW_MS, Owner.PREVIEW, onFinished)
    }

    /** Döngüyü iptal eder ve flaşı hemen söndürür (her zaman güvenli; birden çok kez çağrılabilir). */
    fun stop() {
        val running = job
        job = null
        owner = null
        running?.cancel()
        // İptal edilen döngünün finally'sini beklemeden de söndür.
        setTorch(false)
    }

    /** Yalnızca önizleme çalışıyorsa durdurur (ekran terk edilirken); çalan çağrının flaşına dokunmaz. */
    fun stopPreview() {
        if (owner == Owner.PREVIEW) stop()
    }

    private fun begin(context: Context, pattern: LongArray, maxMs: Long, who: Owner, onFinished: (() -> Unit)?) {
        stop()
        if (pattern.isEmpty()) {
            onFinished?.invoke()
            return
        }
        if (prepare(context) == null) {
            onFinished?.invoke()
            return
        }
        owner = who
        val mine = scope.launch {
            val self = coroutineContext[Job]
            val start = SystemClock.elapsedRealtime()
            try {
                var i = 0
                while (isActive && SystemClock.elapsedRealtime() - start < maxMs) {
                    val on = i % 2 == 0
                    if (on && !torchAvailable) {
                        // Kamera meşgul: bu darbeyi atla, kısa süre sonra yeniden dene.
                        delay(400L)
                    } else {
                        setTorch(on)
                        delay(pattern[i % pattern.size])
                        i++
                    }
                }
            } finally {
                withContext(NonCancellable) {
                    setTorch(false)
                    if (job === self) {
                        job = null
                        owner = null
                    }
                    onFinished?.invoke()
                }
            }
        }
        job = mine
    }

    /** Flaşlı arka kamerayı bulur ve TorchCallback'i bir kez kaydeder; yoksa null. */
    private fun prepare(context: Context): String? {
        torchId?.let { return it }
        return runCatching {
            val cm = context.applicationContext.getSystemService(CameraManager::class.java) ?: return null
            val id = cm.cameraIdList.firstOrNull { id ->
                val c = cm.getCameraCharacteristics(id)
                c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return null
            manager = cm
            torchId = id
            if (!callbackRegistered) {
                cm.registerTorchCallback(torchCallback, Handler(Looper.getMainLooper()))
                callbackRegistered = true
            }
            id
        }.getOrNull()
    }

    private fun setTorch(on: Boolean) {
        val cm = manager ?: return
        val id = torchId ?: return
        // Kamera meşgulse veya erişim reddedilirse sessizce atlanır.
        runCatching { cm.setTorchMode(id, on) }
    }
}
