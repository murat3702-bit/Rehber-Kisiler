package com.mb.contact.app.call

import android.content.Context
import android.net.Uri
import android.util.Log
import com.mb.contact.app.R
import com.mb.contact.app.str
import com.mb.contact.app.ui.safeToast
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Ses dengeleme için bağımsız FIFO kuyruk. Çağrı/kayıt yaşam döngüsünden ayrıdır: yeni görüşme
 * süren işi iptal etmez, yalnızca duraklatır ([setPaused]).
 *
 * - İşler diske yazılır; süreç kapanırsa sonraki açılışta kaldığı sıradan devam eder ([restore]).
 * - Her iş ayrı bir iş parçacığında, süre sınırıyla çalışır. MediaCodec çağrıları bloklayıcı olduğu için
 *   takılan iş parçacığı terk edilir; iptal edilen iş orijinal dosyaya asla yazamaz.
 * - Kuyruk durumu yalnızca ana iş parçacığında değiştirilir.
 */
object RecordingBalanceQueue {

    const val TAG = "RecBalance"
    private const val MAX_ATTEMPTS = 2
    private const val TICK_MS = 250L
    private const val COMMIT_GRACE_MS = 60_000L

    class Cancelled : RuntimeException()

    /** Tek bir işin iptal / yazma / duraklatma durumu. İptal ile yazma birbirini dışlar. */
    class Ticket(val id: Long) {
        private val state = AtomicInteger(RUNNING)
        @Volatile var wasPaused = false
            private set
        val committing get() = state.get() == COMMITTING

        fun cancel() = state.compareAndSet(RUNNING, CANCELLED)

        /** Orijinalin üstüne yazmadan hemen önce; iş iptal edildiyse fırlatır. */
        fun beginCommit() {
            if (!state.compareAndSet(RUNNING, COMMITTING)) throw Cancelled()
        }

        /** Çözme/kodlama döngülerinde çağrılır: iptalde çıkar, duraklatmada bekler. */
        fun checkpoint() {
            while (true) {
                if (state.get() == CANCELLED) throw Cancelled()
                if (!paused) return
                wasPaused = true
                Thread.sleep(200)
            }
        }

        private companion object {
            const val RUNNING = 0
            const val COMMITTING = 1
            const val CANCELLED = 2
        }
    }

    private class Job(val id: Long, val uri: Uri, val gain: Int, val target: Int, var attempts: Int)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val pending = ArrayDeque<Job>()
    private var running = false
    private var restored = false
    private var lastId = 0L
    private var finishedInBatch = 0

    @Volatile var paused = false
        private set

    val isIdle get() = pending.isEmpty()
    /** Bildirimdeki sıra göstergesi: (işlenen, toplam). */
    val position get() = (finishedInBatch + 1) to (finishedInBatch + pending.size)

    private fun dir(ctx: Context) = File(ctx.noBackupFilesDir, "rec_queue").apply { mkdirs() }
    private fun jobFile(ctx: Context, job: Job) = File(dir(ctx), "${job.id}.job")

    /** Kapatılmış bir kaydı sıraya ekler. */
    fun enqueue(context: Context, uri: Uri, gain: Int, target: Int) {
        if (gain <= 0) return // "Gelen sesi güçlendir: Kapalı"
        val app = context.applicationContext
        restore(app)
        lastId = maxOf(System.currentTimeMillis(), lastId + 1)
        val job = Job(lastId, uri, gain, target, 0)
        save(app, job)
        pending.addLast(job)
        Log.i(TAG, "iş ${job.id} sıraya eklendi (bekleyen=${pending.size})")
        RecordingBalanceService.start(app)
        pump(app)
    }

    /** Uygulama açılışında: yarım kalan yazmayı geri alır ve diskteki işleri sırayla yükler. */
    fun restore(context: Context) {
        if (restored) return
        restored = true
        val app = context.applicationContext
        dir(app).listFiles().orEmpty()
            .filter { it.extension == "job" }
            .sortedBy { it.nameWithoutExtension.toLongOrNull() ?: 0L }
            .forEach { file ->
                val job = try {
                    val (uri, gain, target, attempts) = file.readLines()
                    Job(file.nameWithoutExtension.toLong(), Uri.parse(uri), gain.toInt(), target.toInt(), attempts.toInt())
                } catch (_: Exception) {
                    null
                }
                // Süreci iki kez düşürmüş iş atlanır; ham kayıt zaten yerindedir.
                if (job == null || job.attempts >= MAX_ATTEMPTS) file.delete()
                else {
                    pending.addLast(job)
                    lastId = maxOf(lastId, job.id)
                }
            }
        RecordingBalanceService.clearStale(app)
        if (pending.isNotEmpty()) RecordingBalanceService.start(app)
        pump(app, recoverFirst = true)
    }

    /** Görüşme sürerken CPU/IO yükü olmasın; bitince kaldığı yerden devam eder. */
    fun setPaused(value: Boolean) {
        if (paused == value) return
        paused = value
        Log.i(TAG, if (value) "kuyruk duraklatıldı" else "kuyruk devam ediyor")
        RecordingBalanceService.refresh()
    }

    private fun save(ctx: Context, job: Job) {
        try {
            val tmp = File(dir(ctx), "${job.id}.tmp")
            tmp.writeText("${job.uri}\n${job.gain}\n${job.target}\n${job.attempts}")
            check(tmp.renameTo(jobFile(ctx, job)))
        } catch (e: Exception) {
            Log.w(TAG, "iş ${job.id} diske yazılamadı", e)
        }
    }

    private fun pump(app: Context, recoverFirst: Boolean = false) {
        if (running) return
        running = true
        scope.launch {
            try {
                if (recoverFirst) withContext(Dispatchers.IO) {
                    runCatching { RecordingBalancer.recover(app) }
                        .onFailure { Log.w(TAG, "geri yükleme başarısız", it) }
                }
                while (pending.isNotEmpty()) {
                    while (paused) delay(TICK_MS)
                    val job = pending.first()
                    try {
                        process(app, job)
                    } catch (e: Exception) {
                        Log.e(TAG, "iş ${job.id} beklenmeyen hata", e)
                    }
                    jobFile(app, job).delete()
                    pending.removeFirst()
                    finishedInBatch++
                    RecordingBalanceService.refresh()
                }
            } finally {
                running = false
                if (pending.isEmpty()) finishedInBatch = 0
                // Bildirim her durumda kaldırılır.
                RecordingBalanceService.finish()
            }
        }
    }

    private suspend fun process(app: Context, job: Job) {
        job.attempts++
        save(app, job)
        RecordingBalanceService.refresh()
        val limit = withContext(Dispatchers.IO) { timeoutMs(app, job.uri) }
        var ticket = Ticket(job.id)
        var result = runWithTimeout(app, job, ticket, limit)
        // Duraklatma sırasında sistem kodlayıcıyı geri almış olabilir: bir kez daha dene.
        if (result == RecordingBalancer.Result.FAILED && ticket.wasPaused) {
            ticket = Ticket(job.id)
            result = runWithTimeout(app, job, ticket, limit)
        }
        Log.i(TAG, "iş ${job.id} bitti: ${result ?: "ZAMAN AŞIMI"}")
        when (result) {
            RecordingBalancer.Result.BALANCED -> safeToast(app, str(R.string.recording_audio_balanced))
            RecordingBalancer.Result.FAILED -> safeToast(app, str(R.string.recording_balance_failed))
            RecordingBalancer.Result.NOT_NEEDED -> Unit
            null -> safeToast(app, str(R.string.recording_balance_timed_out))
        }
    }

    /** null = süre aşıldı. Duraklatılan süre sayılmaz. */
    private suspend fun runWithTimeout(app: Context, job: Job, ticket: Ticket, limit: Long): RecordingBalancer.Result? {
        val done = CompletableDeferred<RecordingBalancer.Result>()
        Log.i(TAG, "iş ${job.id} başladı (süre sınırı ${limit / 1000} sn)")
        thread(name = "rec-balance-${job.id}", priority = Thread.MIN_PRIORITY) {
            var result = RecordingBalancer.Result.FAILED
            try {
                result = RecordingBalancer.balance(app, job.uri, job.gain, job.target, ticket)
            } catch (e: Throwable) {
                Log.w(TAG, "iş ${job.id} hata", e)
            } finally {
                done.complete(result)
            }
        }
        var active = 0L
        while (!done.isCompleted) {
            delay(TICK_MS)
            if (!paused || ticket.committing) active += TICK_MS
            if (active < limit) continue
            if (ticket.cancel()) return null
            // Dosya yazılıyor: yarıda kesilmez, ama sonsuza dek de beklenmez (yedek açılışta geri yüklenir).
            if (active >= limit + COMMIT_GRACE_MS) return null
        }
        return done.await()
    }

    /** 30 sn + her 30 sn'lik kayıt için 1 sn, en çok 60 sn (96 kbps ≈ 12 000 bayt/sn). */
    private fun timeoutMs(ctx: Context, uri: Uri): Long {
        val bytes = try {
            ctx.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: 0L
        } catch (_: Exception) {
            0L
        }
        return (30L + bytes.coerceAtLeast(0L) / 12_000L / 30L).coerceIn(30L, 60L) * 1000L
    }
}
