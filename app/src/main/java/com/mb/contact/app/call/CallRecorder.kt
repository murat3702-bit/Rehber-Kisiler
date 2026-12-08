package com.mb.contact.app.call

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.system.Os
import android.system.OsConstants
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mb.contact.app.ui.CallParty
import com.mb.contact.app.ui.safeToast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileDescriptor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Görüşme kaydı: AAC (.m4a), mono, 44.1 kHz, 64 kbps.
 *
 * Android 10+ (ColorOS 13 dahil) çağrı sürerken sıradan uygulamaların mikrofon yakalamasını SESSİZ
 * veriyle (amp0) besler. İstisna: kayıt yapan uygulamanın kendi Erişilebilirlik hizmeti etkin ve bağlıyken,
 * uygulama ön plandayken (CallActivity açık) VOICE_RECOGNITION kaynağıyla yapılan yakalama. Bu yüzden
 * kaynak sırası VOICE_RECOGNITION → MIC'dir ve [CallA11yService] aynı uygulamadadır.
 *
 * - Tüm MediaRecorder / dosya işleri tek iş parçacıklı bir IO kuyruğunda ([worker]) sırayla çalışır;
 *   böylece "Durdur" ile görüşme bitişi aynı anda gelse bile çakışma olmaz.
 * - Aynı görüşmede her yeni başlatma ayrı bir parça dosyasıdır (_p2, _p3 …); önceki parça korunur.
 * - Görüşme bitince/değişince parça sayacı sıfırlanır.
 */
object CallRecorder {

    const val DEFAULT_FOLDER_LABEL = "Dahili depolama/Recordings/Rehber Kayıtları"
    private const val DEFAULT_SUBDIR = "Rehber Kayıtları"
    private const val MIME = "audio/mp4"

    /** Arayüz durumu (yalnızca ana iş parçacığında yazılır). */
    var isRecording by mutableStateOf(false)
        private set
    var startedAt by mutableLongStateOf(0L)
        private set
    var busy by mutableStateOf(false)
        private set

    /** Tek güvenli bayrak: gerçekten çalışan bir MediaRecorder var mı. */
    private val recordingFlag = AtomicBoolean(false)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val worker = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // ---- yalnızca [worker] içinde erişilir
    private var recorder: MediaRecorder? = null
    private var output: Output? = null
    private var sessionKey: Any? = null
    private var partCount = 0
    private var savedCallVolume = -1
    private var recorderGen = 0

    private class Output(
        val pfd: ParcelFileDescriptor,
        val uri: Uri?,
        val file: File?,
        val mediaStore: Boolean,
        val name: String,
        val folderLabel: String
    )

    private sealed interface StartResult {
        data class Started(val name: String, val folder: String, val fellBack: Boolean, val gen: Int) : StartResult
        data class Failed(val message: String) : StartResult
        data object Ignored : StartResult
    }

    private sealed interface StopResult {
        data class Saved(val name: String) : StopResult
        data object TooShort : StopResult
        data object None : StopResult
    }

    fun hasPermission(ctx: Context): Boolean =
        ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Yeni kayıt parçası başlatır (aynı görüşmede her başlatma _p2, _p3 … olur). */
    fun start(ctx: Context, callKey: Any, party: CallParty, folderUri: String, boostVolume: Boolean) {
        val app = ctx.applicationContext
        if (busy || recordingFlag.get()) return
        if (!hasPermission(app)) {
            safeToast(app, "Kayıt için mikrofon izni gerekli")
            return
        }
        busy = true
        // Mikrofon arka planda da çalışsın diye ön plan servisi (ekran açıkken başlatılır).
        CallRecordService.start(app)
        scope.launch {
            val result = try {
                withContext(worker) { startBlocking(app, callKey, party, folderUri, boostVolume) }
            } catch (e: Exception) {
                StartResult.Failed("Kayıt başlatılamadı")
            }
            busy = false
            when (result) {
                is StartResult.Started -> {
                    isRecording = true
                    startedAt = System.currentTimeMillis()
                    if (result.fellBack) {
                        safeToast(app, "Seçili klasöre erişilemedi; kayıt varsayılan klasöre yapılıyor: ${result.folder}")
                    }
                    if (!CallA11yService.isEnabled(app)) {
                        safeToast(app, "Uyarı: Rehber Erişilebilirlik hizmeti kapalı; kayıt sessiz (amp0) olabilir")
                    }
                    watchAmplitude(app, result.gen)
                }
                is StartResult.Failed -> {
                    CallRecordService.stop(app)
                    safeToast(app, result.message)
                }
                StartResult.Ignored -> Unit
            }
        }
    }

    /**
     * Kaydı durdurup dosyayı kapatır. [endOfCall] true ise (görüşme bitti/değişti) parça sayacı da sıfırlanır;
     * o an kayıt olmasa bile güvenle çağrılabilir.
     */
    fun stop(ctx: Context?, endOfCall: Boolean = false) {
        val app = ctx?.applicationContext
        if (!endOfCall && !recordingFlag.get()) return
        scope.launch {
            val result = try {
                withContext(worker) { stopBlocking(app, endOfCall) }
            } catch (e: Exception) {
                StopResult.None
            }
            isRecording = recordingFlag.get()
            if (!isRecording) {
                startedAt = 0L
                app?.let { CallRecordService.stop(it) }
            }
            if (app != null) when (result) {
                is StopResult.Saved -> safeToast(app, "Kayıt kaydedildi: ${result.name}")
                StopResult.TooShort -> safeToast(app, "Kayıt çok kısaydı, kaydedilmedi")
                StopResult.None -> Unit
            }
        }
    }

    /**
     * Başladıktan sonra ~3 sn genliği izler; hiç ses gelmiyorsa (amp0) kullanıcıyı nedeniyle bilgilendirir.
     * Kayıt sürer; kullanıcı hizmeti açıp Durdur → Kaydet ile yeni parça başlatabilir.
     */
    private fun watchAmplitude(app: Context, gen: Int) {
        scope.launch {
            var heard = false
            repeat(7) { i ->
                delay(450L)
                val amp = withContext(worker) {
                    val r = recorder
                    if (r == null || recorderGen != gen) -1 else try { r.maxAmplitude } catch (e: Exception) { 0 }
                }
                if (amp < 0) return@launch          // kayıt bu arada durdu
                if (i > 0 && amp > 0) heard = true    // ilk okuma her zaman 0 döner
            }
            if (!heard && isRecording) {
                safeToast(
                    app,
                    if (CallA11yService.isEnabled(app))
                        "Kayıtta ses yok (amp0). Çağrı ekranı önde kalmalı; hizmeti kapatıp açmayı deneyin."
                    else
                        "Kayıtta ses yok (amp0). Ayarlar > Görüşme kaydı > Erişilebilirlik hizmetini açın."
                )
            }
        }
    }

    // ------------------------------------------------------------------ IO kuyruğu

    private fun startBlocking(
        ctx: Context,
        callKey: Any,
        party: CallParty,
        folderUri: String,
        boostVolume: Boolean
    ): StartResult {
        if (recordingFlag.get()) return StartResult.Ignored
        // Farklı bir görüşme: parça sayacı baştan.
        if (sessionKey !== callKey) {
            sessionKey = callKey
            partCount = 0
        }
        val part = partCount + 1
        val name = fileBase(party, part) + ".m4a"

        var fellBack = false
        var out: Output? = null
        if (folderUri.isNotBlank()) {
            out = try { openSaf(ctx, Uri.parse(folderUri), name) } catch (e: Exception) { null }
            if (out == null) fellBack = true
        }
        if (out == null) out = try { openMediaStore(ctx, name) } catch (e: Exception) { null }
        if (out == null) out = try { openAppDir(ctx, name) } catch (e: Exception) { null }
        if (out == null) return StartResult.Failed("Kayıt dosyası oluşturulamadı")

        val rec = startRecorder(ctx, out.pfd.fileDescriptor)
        if (rec == null) {
            discard(ctx, out)
            return StartResult.Failed("Mikrofon şu an kullanılamıyor, kayıt başlatılamadı")
        }
        recorder = rec
        output = out
        partCount = part
        recorderGen++
        recordingFlag.set(true)
        if (boostVolume) boostCallVolume(ctx)
        return StartResult.Started(out.name, out.folderLabel, fellBack, recorderGen)
    }

    private fun stopBlocking(ctx: Context?, endOfCall: Boolean): StopResult {
        val rec = recorder
        val out = output
        recorder = null
        output = null
        var ok = false
        if (rec != null) {
            ok = try { rec.stop(); true } catch (e: Exception) { false } // çok kısa kayıtta stop() hata verir
            try { rec.reset() } catch (_: Exception) {}
            try { rec.release() } catch (_: Exception) {}
        }
        recordingFlag.set(false)
        if (ctx != null) restoreCallVolume(ctx)
        if (endOfCall) {
            sessionKey = null
            partCount = 0
        }
        if (out == null) return StopResult.None
        try { out.pfd.close() } catch (_: Exception) {}
        return if (ok && ctx != null) {
            if (out.mediaStore && out.uri != null) {
                try {
                    ctx.contentResolver.update(
                        out.uri,
                        ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) },
                        null, null
                    )
                } catch (_: Exception) {}
            }
            StopResult.Saved(out.name)
        } else {
            if (ctx != null) discard(ctx, out)
            if (rec != null) StopResult.TooShort else StopResult.None
        }
    }

    /**
     * VOICE_CALL / VOICE_COMMUNICATION / CAMCORDER bu cihaz sınıfında ya izin hatası verir ya da çağrıda
     * sessiz döner; Erişilebilirlik istisnası yalnızca VOICE_RECOGNITION için geçerlidir. MIC son çaredir.
     */
    private fun startRecorder(ctx: Context, fd: FileDescriptor): MediaRecorder? {
        val sources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )
        for (src in sources) {
            val r = MediaRecorder(ctx)
            try {
                // Önceki başarısız denemenin yazdığı baytları temizle.
                try {
                    Os.lseek(fd, 0, OsConstants.SEEK_SET)
                    Os.ftruncate(fd, 0)
                } catch (_: Exception) {}
                r.setAudioSource(src)
                r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                r.setAudioChannels(1)
                r.setAudioSamplingRate(44_100)
                r.setAudioEncodingBitRate(64_000)
                r.setOutputFile(fd)
                r.prepare()
                r.start()
                return r
            } catch (e: Exception) {
                try { r.reset() } catch (_: Exception) {}
                try { r.release() } catch (_: Exception) {}
            }
        }
        return null
    }

    /**
     * Mikrofon karşı tarafın sesini ahizeden/hoparlörden duyar; çağrı sesini en yükseğe almak karşı tarafı
     * kayıtta belirgin yapar (ACR'deki "Çağrı içi ses seviyesini artır" ile aynı fikir). Kayıt bitince geri alınır.
     */
    private fun boostCallVolume(ctx: Context) {
        try {
            val am = ctx.getSystemService(AudioManager::class.java) ?: return
            val max = am.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL)
            val cur = am.getStreamVolume(AudioManager.STREAM_VOICE_CALL)
            if (savedCallVolume < 0) savedCallVolume = cur
            if (cur < max) am.setStreamVolume(AudioManager.STREAM_VOICE_CALL, max, 0)
        } catch (_: Exception) {
        }
    }

    private fun restoreCallVolume(ctx: Context) {
        val v = savedCallVolume
        savedCallVolume = -1
        if (v < 0) return
        try {
            ctx.getSystemService(AudioManager::class.java)
                ?.setStreamVolume(AudioManager.STREAM_VOICE_CALL, v, 0)
        } catch (_: Exception) {
        }
    }

    // ------------------------------------------------------------------ hedef dosyalar

    private fun openSaf(ctx: Context, tree: Uri, name: String): Output? {
        val resolver = ctx.contentResolver
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val doc = DocumentsContract.createDocument(resolver, parent, MIME, name) ?: return null
        val pfd = try {
            resolver.openFileDescriptor(doc, "rw")
        } catch (e: Exception) {
            null
        }
        if (pfd == null) {
            try { DocumentsContract.deleteDocument(resolver, doc) } catch (_: Exception) {}
            return null
        }
        return Output(pfd, doc, null, mediaStore = false, name = name, folderLabel = "seçili klasör")
    }

    private fun openMediaStore(ctx: Context, name: String): Output? {
        val resolver = ctx.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, name)
            put(MediaStore.Audio.Media.MIME_TYPE, MIME)
            put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_RECORDINGS}/$DEFAULT_SUBDIR")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values
        ) ?: return null
        val pfd = try {
            resolver.openFileDescriptor(uri, "rw")
        } catch (e: Exception) {
            null
        }
        if (pfd == null) {
            try { resolver.delete(uri, null, null) } catch (_: Exception) {}
            return null
        }
        return Output(pfd, uri, null, mediaStore = true, name = name, folderLabel = DEFAULT_FOLDER_LABEL)
    }

    /** Son çare: uygulamaya özel klasör (izin gerektirmez). */
    private fun openAppDir(ctx: Context, name: String): Output {
        val dir = ctx.getExternalFilesDir(Environment.DIRECTORY_RECORDINGS) ?: File(ctx.filesDir, "recordings")
        dir.mkdirs()
        val file = File(dir, name)
        val pfd = ParcelFileDescriptor.open(
            file,
            ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE
        )
        return Output(pfd, null, file, mediaStore = false, name = name, folderLabel = dir.absolutePath)
    }

    private fun discard(ctx: Context, out: Output) {
        try { out.pfd.close() } catch (_: Exception) {}
        try {
            when {
                out.file != null -> out.file.delete()
                out.uri != null && out.mediaStore -> ctx.contentResolver.delete(out.uri, null, null)
                out.uri != null -> DocumentsContract.deleteDocument(ctx.contentResolver, out.uri)
            }
        } catch (_: Exception) {}
    }

    // ------------------------------------------------------------------ adlandırma

    /** KisiAdi_Numara_DDMMYYYY_HHmmss (2. parçadan itibaren _p2, _p3 …). */
    private fun fileBase(party: CallParty, part: Int): String {
        val saved = party.number.isNotBlank()
        val rawNumber = if (saved) party.number else party.name
        val number = rawNumber.filter { it.isDigit() || it == '+' }.ifBlank { "Gizli" }
        val name = if (saved) cleanName(party.name) else "Bilinmeyen"
        val stamp = SimpleDateFormat("ddMMyyyy_HHmmss", Locale.US).format(Date())
        return buildString {
            append(name).append('_').append(number).append('_').append(stamp)
            if (part > 1) append("_p").append(part)
        }
    }

    private fun cleanName(name: String): String =
        name.trim()
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "")
            .replace(Regex("\\s+"), "-")
            .take(40)
            .ifBlank { "Kisi" }

    /** SAF ağaç URI'sinden okunur klasör adı (ör. "Dahili depolama/Recordings/Aramalar"). */
    fun folderLabel(tree: Uri): String = try {
        val id = DocumentsContract.getTreeDocumentId(tree)
        val volume = id.substringBefore(':')
        val path = id.substringAfter(':', "")
        val root = if (volume.equals("primary", ignoreCase = true)) "Dahili depolama" else volume
        if (path.isBlank()) root else "$root/$path"
    } catch (e: Exception) {
        tree.toString()
    }
}
