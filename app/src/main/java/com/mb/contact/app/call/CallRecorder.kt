package com.mb.contact.app.call

import com.mb.contact.app.str
import com.mb.contact.app.R
import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Görüşme kaydı: AAC (.m4a), mono, 44.1 kHz, 96 kbps; ses yakalama ve kazanç [CallAudioEngine]'de.
 *
 * Android 10+ (ColorOS 13 dahil) çağrı sürerken sıradan uygulamaların mikrofon yakalamasını SESSİZ
 * veriyle (amp0) besler. İstisna: kayıt yapan uygulamanın kendi Erişilebilirlik hizmeti etkin ve bağlıyken,
 * uygulama ön plandayken (CallActivity açık) VOICE_RECOGNITION kaynağıyla yapılan yakalama. Bu yüzden
 * kaynak sırası VOICE_RECOGNITION → MIC'dir ve [CallA11yService] aynı uygulamadadır.
 *
 * - Tüm kayıt motoru / dosya işleri tek iş parçacıklı bir IO kuyruğunda ([worker]) sırayla çalışır;
 *   böylece "Durdur" ile görüşme bitişi aynı anda gelse bile çakışma olmaz.
 * - Aynı görüşmede her yeni başlatma ayrı bir parça dosyasıdır (_p2, _p3 …); önceki parça korunur.
 * - Görüşme bitince/değişince parça sayacı sıfırlanır.
 */
object CallRecorder {

    val DEFAULT_FOLDER_LABEL get() = str(R.string.internal_storage_recordings_rehber_kay)
    private const val DEFAULT_SUBDIR = "Rehber Kayıtları"
    private const val MIME = "audio/mp4"

    /** Arayüz durumu (yalnızca ana iş parçacığında yazılır). */
    var isRecording by mutableStateOf(false)
        private set
    var startedAt by mutableLongStateOf(0L)
        private set
    var busy by mutableStateOf(false)
        private set

    /** Tek güvenli bayrak: gerçekten çalışan bir kayıt motoru var mı. */
    private val recordingFlag = AtomicBoolean(false)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val worker = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // ---- yalnızca [worker] içinde erişilir
    private var recorder: CallAudioEngine? = null
    private var output: Output? = null
    private var sessionKey: Any? = null
    private var partCount = 0
    private var savedCallVolume = -1
    private var recorderGen = 0

    /** Süren dengeleme sayısı (yalnızca ana iş parçacığı); bitene kadar ön plan servisi açık kalır. */
    private var balancing = 0

    private class Output(
        val pfd: ParcelFileDescriptor,
        val uri: Uri?,
        val file: File?,
        val mediaStore: Boolean,
        val name: String,
        val folderLabel: String
    ) {
        var gainLevel = 0
        var targetLevel = 0
    }

    private sealed interface StartResult {
        data class Started(val name: String, val folder: String, val fellBack: Boolean, val gen: Int) : StartResult
        data class Failed(val message: String) : StartResult
        data object Ignored : StartResult
    }

    private sealed interface StopResult {
        data class Saved(val name: String, val uri: Uri, val gainLevel: Int, val targetLevel: Int) : StopResult
        data object TooShort : StopResult
        data object None : StopResult
    }

    fun hasPermission(ctx: Context): Boolean =
        ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Yeni kayıt parçası başlatır (aynı görüşmede her başlatma _p2, _p3 … olur). */
    fun start(
        ctx: Context,
        callKey: Any,
        party: CallParty,
        folderUri: String,
        boostVolume: Boolean,
        gainLevel: Int,
        targetLevel: Int = CallAudioEngine.DEFAULT_TARGET.toInt()
    ) {
        val app = ctx.applicationContext
        if (busy || recordingFlag.get()) return
        if (!hasPermission(app)) {
            safeToast(app, str(R.string.microphone_permission_is_required_to))
            return
        }
        busy = true
        // Mikrofon arka planda da çalışsın diye ön plan servisi (ekran açıkken başlatılır).
        CallRecordService.start(app)
        scope.launch {
            val result = try {
                withContext(worker) { startBlocking(app, callKey, party, folderUri, boostVolume, gainLevel, targetLevel) }
            } catch (e: Exception) {
                StartResult.Failed(str(R.string.couldn_t_start_recording))
            }
            busy = false
            when (result) {
                is StartResult.Started -> {
                    isRecording = true
                    startedAt = System.currentTimeMillis()
                    if (result.fellBack) {
                        safeToast(app, str(R.string.selected_folder_is_unavailable_recording, result.folder))
                    }
                    if (!CallA11yService.isEnabled(app)) {
                        safeToast(app, str(R.string.warning_rehber_accessibility_service_is))
                    }
                    watchAmplitude(app, result.gen)
                }
                is StartResult.Failed -> {
                    stopServiceIfIdle(app)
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
                if (result !is StopResult.Saved) app?.let { stopServiceIfIdle(it) }
            }
            if (app != null) when (result) {
                is StopResult.Saved -> {
                    safeToast(app, str(R.string.recording_saved_x, result.name))
                    balanceSaved(app, result)
                }
                StopResult.TooShort -> safeToast(app, str(R.string.recording_was_too_short_and))
                StopResult.None -> Unit
            }
        }
    }

    /** Kapatılan dosyayı arka planda dengeler; başarısız olursa orijinal kayıt kalır. */
    private fun balanceSaved(app: Context, saved: StopResult.Saved) {
        balancing++
        scope.launch {
            try {
                if (saved.gainLevel > 0 && !recordingFlag.get()) CallRecordService.showBalancing(app)
                when (RecordingBalancer.balance(app, saved.uri, saved.gainLevel, saved.targetLevel)) {
                    RecordingBalancer.Result.BALANCED -> safeToast(app, str(R.string.recording_audio_balanced))
                    RecordingBalancer.Result.FAILED -> safeToast(app, str(R.string.recording_balance_failed))
                    RecordingBalancer.Result.NOT_NEEDED -> Unit
                }
            } finally {
                balancing--
                stopServiceIfIdle(app)
            }
        }
    }

    private fun stopServiceIfIdle(app: Context) {
        if (balancing == 0 && !recordingFlag.get() && !busy) CallRecordService.stop(app)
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
                    if (r == null || recorderGen != gen) -1 else r.takePeak()
                }
                if (amp < 0) return@launch          // kayıt bu arada durdu
                if (amp > 0) heard = true
            }
            if (!heard && isRecording) {
                safeToast(
                    app,
                    if (CallA11yService.isEnabled(app))
                        str(R.string.no_sound_in_the_recording)
                    else
                        str(R.string.no_sound_in_the_recording_2)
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
        boostVolume: Boolean,
        gainLevel: Int,
        targetLevel: Int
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
        if (out == null) return StartResult.Failed(str(R.string.couldn_t_create_the_recording))

        val rec = CallAudioEngine.start(out.pfd.fileDescriptor, gainLevel, targetLevel.toFloat())
        if (rec == null) {
            discard(ctx, out)
            return StartResult.Failed(str(R.string.the_microphone_is_busy_couldn))
        }
        out.gainLevel = gainLevel
        out.targetLevel = targetLevel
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
            ok = try { rec.stop() } catch (e: Exception) { false } // ses örneği yazılmadıysa false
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
            val uri = out.uri ?: Uri.fromFile(out.file!!)
            StopResult.Saved(out.name, uri, out.gainLevel, out.targetLevel)
        } else {
            if (ctx != null) discard(ctx, out)
            if (rec != null) StopResult.TooShort else StopResult.None
        }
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
        return Output(pfd, doc, null, mediaStore = false, name = name, folderLabel = str(R.string.selected_folder))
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
        val root = if (volume.equals("primary", ignoreCase = true)) str(R.string.internal_storage) else volume
        if (path.isBlank()) root else "$root/$path"
    } catch (e: Exception) {
        tree.toString()
    }
}
