package com.mb.contact.app.call

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Kayıt SONRASI ses dengeleme: kapatılmış .m4a çözülür, incelenir, dengelenir ve yeniden kodlanır.
 * Canlı ses hattına dokunmaz.
 *
 * - 1. geçiş: 20 ms'lik blokların seviyesi ve tepesi ölçülür, gürültü tabanı kestirilir.
 * - 2. geçiş: yalnızca zayıf konuşma yükseltilir (kazanç asla 1'in altında değil); gürültü tabanında
 *   kazanç 1 kalır; tepeler yumuşak sınırlayıcıyla tutulur.
 * - Orijinalin üstüne yalnızca doğrulanmış çıktı yazılır. Yazma süresince yedek tutulur; hata veya
 *   süreç kapanması durumunda orijinal geri yüklenir ([recover]).
 */
object RecordingBalancer {

    enum class Result { BALANCED, NOT_NEEDED, FAILED }

    /** Bloklayıcıdır; yalnızca [RecordingBalanceQueue] iş parçacığından, kapatılmış dosya için çağrılır. */
    fun balance(
        ctx: Context,
        uri: Uri,
        gainLevel: Int,
        targetLevel: Int,
        ticket: RecordingBalanceQueue.Ticket
    ): Result {
        if (gainLevel <= 0) return Result.NOT_NEEDED // "Gelen sesi güçlendir: Kapalı"
        val temp = File(ctx.cacheDir, "balance-${ticket.id}-${System.nanoTime()}.m4a.tmp")
        try {
            val analysis = analyze(ctx, uri, ticket)
            val gains = gains(
                analysis,
                maxGain = if (gainLevel == 1) 2f else 2.8f,   // ≈ +6 dB / +9 dB
                target = targetLevel * 1.5f                   // "Kısık sesleri öne çıkarma" ayarı
            )
            if (gains.none { it > 1.08f }) return Result.NOT_NEEDED
            val written = render(ctx, uri, temp, analysis, gains, ticket)
            check(written == analysis.samples && temp.length() > 0L)
            val expectedUs = written / analysis.channels * 1_000_000L / analysis.rate
            check(abs(durationUs(temp) - expectedUs) < 1_000_000L)
            ticket.checkpoint()
            ticket.beginCommit() // bundan sonra iptal edilemez
            replace(ctx, uri, temp)
            return Result.BALANCED
        } finally {
            temp.delete()
        }
    }

    /** Yarıda kalmış bir değiştirme varsa orijinali geri yükler. Kuyruk ilk işe başlamadan çağırır. */
    fun recover(ctx: Context) {
        val files = backupDir(ctx).listFiles().orEmpty()
        files.filter { it.extension == "uri" }.forEach { marker ->
            val backup = File(marker.parentFile, marker.nameWithoutExtension + ".bak")
            try {
                if (backup.exists()) write(ctx, backup, Uri.parse(marker.readText()))
                backup.delete()
                marker.delete()
            } catch (e: FileNotFoundException) {
                backup.delete() // kayıt kullanıcı tarafından silinmiş
                marker.delete()
            } catch (_: Exception) {
                // sonraki açılışta yeniden denenir
            }
        }
        // İşareti olmayan yedek yarım kopyadır; orijinale henüz dokunulmamıştır.
        backupDir(ctx).listFiles().orEmpty()
            .filter { it.extension == "bak" && !File(it.parentFile, it.nameWithoutExtension + ".uri").exists() }
            .forEach { it.delete() }
        // Süreç kapanınca kalan geçici çıktılar.
        ctx.cacheDir.listFiles().orEmpty()
            .filter { it.name.startsWith("balance") && (it.extension == "tmp" || it.extension == "m4a") }
            .forEach { it.delete() }
    }

    // ------------------------------------------------------------------ çözümleme

    private class Analysis(
        val rate: Int,
        val channels: Int,
        val blockSize: Int,
        val rms: List<Float>,
        val peaks: List<Int>,
        val samples: Long
    )

    private fun analyze(ctx: Context, uri: Uri, ticket: RecordingBalanceQueue.Ticket): Analysis {
        val rms = ArrayList<Float>()
        val peaks = ArrayList<Int>()
        var rate = 0
        var channels = 0
        var block = 0
        var count = 0
        var sum = 0.0
        var peak = 0
        var total = 0L
        decode(ctx, uri, ticket, "çözümleme") { pcm, r, c ->
            if (block == 0) {
                rate = r
                channels = c
                block = max(1, r / 50) * c
            }
            for (s in pcm) {
                val v = s.toInt()
                sum += v.toDouble() * v
                peak = max(peak, abs(v))
                if (++count == block) {
                    rms.add(sqrt(sum / count).toFloat())
                    peaks.add(peak)
                    count = 0
                    sum = 0.0
                    peak = 0
                }
            }
            total += pcm.size
        }
        if (count > 0) {
            rms.add(sqrt(sum / count).toFloat())
            peaks.add(peak)
        }
        check(total > 0L)
        return Analysis(rate, channels, block, rms, peaks, total)
    }

    /** Blok başına kazanç (1..maxGain). */
    private fun gains(a: Analysis, maxGain: Float, target: Float): FloatArray {
        val floor = a.rms.sorted()[a.rms.size / 10]
        val gate = (floor * 2.5f).coerceIn(80f, 400f)
        val g = FloatArray(a.rms.size) { i ->
            val level = a.rms[i]
            // Kapı ile iki katı arasında yumuşak geçiş: dip gürültüsü büyümez.
            val t = ((level - gate) / gate).coerceIn(0f, 1f)
            val weight = t * t * (3f - 2f * t)
            val boost = sqrt(target / max(level, 1f)).coerceIn(1f, maxGain)
            val headroom = max(1f, CEILING / max(a.peaks[i], 1))
            min(1f + (boost - 1f) * weight, headroom)
        }
        // Ani sıçrama olmasın: komşu bloklar arasında en çok ≈ 1 dB (iki yönde).
        for (i in 1 until g.size) g[i] = min(g[i], g[i - 1] * STEP)
        for (i in g.size - 2 downTo 0) g[i] = min(g[i], g[i + 1] * STEP)
        return g
    }

    // ------------------------------------------------------------------ yeniden kodlama

    private fun render(
        ctx: Context,
        uri: Uri,
        out: File,
        a: Analysis,
        gains: FloatArray,
        ticket: RecordingBalanceQueue.Ticket
    ): Long {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, a.rate, a.channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 96_000 * a.channels)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        var muxer: MediaMuxer? = null
        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            val mux = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = mux
            val info = MediaCodec.BufferInfo()
            var track = -1
            var finished = false
            var index = 0L
            var queued = 0L

            fun drain(waitUs: Long) {
                while (!finished) {
                    ticket.checkpoint()
                    val o = encoder.dequeueOutputBuffer(info, waitUs)
                    if (o == MediaCodec.INFO_TRY_AGAIN_LATER) return
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        track = mux.addTrack(encoder.outputFormat)
                        mux.start()
                    } else if (o >= 0) {
                        val buf = encoder.getOutputBuffer(o)!!
                        val config = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                        if (!config && info.size > 0) {
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            mux.writeSampleData(track, buf, info)
                        }
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) finished = true
                        encoder.releaseOutputBuffer(o, false)
                    }
                }
            }

            fun inputBuffer(): Int {
                repeat(500) {
                    ticket.checkpoint()
                    val i = encoder.dequeueInputBuffer(10_000L)
                    if (i >= 0) return i
                    drain(0L)
                }
                error("encoder stalled")
            }

            fun time(samples: Long) = samples / a.channels * 1_000_000L / a.rate

            decode(ctx, uri, ticket, "kodlama") { pcm, _, _ ->
                for (n in pcm.indices) {
                    val b = min((index / a.blockSize).toInt(), gains.lastIndex)
                    val from = gains[max(b - 1, 0)]
                    val frac = (index % a.blockSize).toFloat() / a.blockSize
                    pcm[n] = limit(pcm[n] * (from + (gains[b] - from) * frac))
                    index++
                }
                var offset = 0
                while (offset < pcm.size) {
                    val i = inputBuffer()
                    val buf = encoder.getInputBuffer(i)!!
                    buf.clear()
                    val len = min(pcm.size - offset, buf.capacity() / 2 / a.channels * a.channels)
                    buf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(pcm, offset, len)
                    encoder.queueInputBuffer(i, 0, len * 2, time(queued), 0)
                    offset += len
                    queued += len
                    drain(0L)
                }
            }
            encoder.queueInputBuffer(inputBuffer(), 0, 0, time(queued), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            repeat(200) { if (!finished) { ticket.checkpoint(); drain(10_000L) } }
            check(finished && track >= 0)
            mux.stop()
            return queued
        } finally {
            try { encoder.stop() } catch (_: Exception) {}
            encoder.release()
            try { muxer?.release() } catch (_: Exception) {}
        }
    }

    /** KNEE altı aynen geçer; üstü tanh ile yumuşakça CEILING'e yaklaşır. */
    private fun limit(y: Float): Short {
        val ay = abs(y)
        val v = if (ay <= KNEE) y else Math.copySign(KNEE + (CEILING - KNEE) * tanh((ay - KNEE) / (CEILING - KNEE)), y)
        return v.toInt().toShort()
    }

    // ------------------------------------------------------------------ çözücü

    private fun selectAudio(ex: MediaExtractor): MediaFormat {
        for (i in 0 until ex.trackCount) {
            val f = ex.getTrackFormat(i)
            if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                ex.selectTrack(i)
                return f
            }
        }
        error("no audio track")
    }

    private fun decode(
        ctx: Context,
        uri: Uri,
        ticket: RecordingBalanceQueue.Ticket,
        phase: String,
        onPcm: (ShortArray, Int, Int) -> Unit
    ) {
        val ex = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            ex.setDataSource(ctx, uri, null)
            val format = selectAudio(ex)
            val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            decoder = codec
            codec.configure(format, null, null, 0)
            codec.start()
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var idle = 0
            val totalUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            var nextPercent = 25
            while (true) {
                ticket.checkpoint()
                if (totalUs > 0L && nextPercent < 100 && ex.sampleTime * 100 >= totalUs * nextPercent) {
                    Log.i(RecordingBalanceQueue.TAG, "iş ${ticket.id} $phase %$nextPercent")
                    nextPercent += 25
                }
                if (!inputDone) {
                    val i = codec.dequeueInputBuffer(10_000L)
                    if (i >= 0) {
                        val size = ex.readSampleData(codec.getInputBuffer(i)!!, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(i, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(i, 0, size, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000L)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = codec.outputFormat
                    rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    if (f.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        check(f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_16BIT)
                    }
                } else if (o >= 0) {
                    idle = 0
                    if (info.size > 0) {
                        val buf = codec.getOutputBuffer(o)!!
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        val shorts = buf.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val pcm = ShortArray(shorts.remaining())
                        shorts.get(pcm)
                        onPcm(pcm, rate, channels)
                    }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                } else {
                    check(++idle < 500) { "decoder stalled" }
                }
            }
        } finally {
            try { decoder?.stop() } catch (_: Exception) {}
            decoder?.release()
            ex.release()
        }
    }

    private fun durationUs(file: File): Long {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(file.absolutePath)
            return selectAudio(ex).getLong(MediaFormat.KEY_DURATION)
        } finally {
            ex.release()
        }
    }

    // ------------------------------------------------------------------ güvenli değiştirme

    private fun backupDir(ctx: Context) = File(ctx.noBackupFilesDir, "rec_backup").apply { mkdirs() }

    private fun replace(ctx: Context, uri: Uri, fresh: File) {
        if (uri.scheme == "file") {
            replaceFile(File(uri.path!!), fresh)
            return
        }
        // content:// hedeflerde atomik taşıma yok: yedek + işaret dosyası ile korunur.
        val id = System.nanoTime().toString()
        val backup = File(backupDir(ctx), "$id.bak")
        val marker = File(backupDir(ctx), "$id.uri")
        try {
            ctx.contentResolver.openInputStream(uri)!!.use { input ->
                FileOutputStream(backup).use { output ->
                    input.copyTo(output)
                    output.fd.sync()
                }
            }
            marker.writeText(uri.toString()) // yedek tamam; bundan sonra geri yüklenebilir
        } catch (e: Exception) {
            backup.delete()
            marker.delete()
            throw e
        }
        try {
            write(ctx, fresh, uri)
        } catch (e: Exception) {
            write(ctx, backup, uri) // bu da başarısız olursa yedek kalır, [recover] yeniden dener
            backup.delete()
            marker.delete()
            throw e
        }
        marker.delete()
        backup.delete()
    }

    /** Gerçek dosya: aynı klasörde .tmp'ye yazıp tek adımda (atomik) orijinalin yerine taşır. */
    private fun replaceFile(target: File, fresh: File) {
        check(target.exists())
        val staged = File(target.parentFile, target.name + ".tmp")
        try {
            FileOutputStream(staged).use { output ->
                FileInputStream(fresh).use { it.copyTo(output) }
                output.fd.sync()
            }
            Files.move(staged.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            staged.delete()
        }
    }

    private fun write(ctx: Context, source: File, target: Uri) {
        val pfd = ctx.contentResolver.openFileDescriptor(target, "rw") ?: throw FileNotFoundException()
        pfd.use {
            FileOutputStream(it.fileDescriptor).channel.use { out ->
                out.truncate(0L)
                out.position(0L)
                FileInputStream(source).channel.use { input ->
                    var done = 0L
                    while (done < input.size()) {
                        val n = input.transferTo(done, input.size() - done, out)
                        check(n > 0L)
                        done += n
                    }
                }
                out.force(true)
            }
        }
    }

    private const val KNEE = 24_000f
    private const val CEILING = 31_000f
    private const val STEP = 1.12f
}
