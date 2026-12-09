package com.mb.contact.app.call

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import java.io.FileDescriptor
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tanh

/**
 * Görüşme kaydı motoru: AudioRecord (PCM 16-bit, 44.1 kHz, mono) → yazılımsal otomatik kazanç
 * (gelen/uzak sesi güçlendiren kompresör + yumuşak sınırlayıcı) → AAC-LC (96 kbps) → .m4a (MediaMuxer).
 *
 * Neden: Karşı tarafın sesi mikrofona ahizeden sızarak gelir ve kendi sesinden çok daha kısıktır.
 * VOICE_RECOGNITION kaynağında donanım kazancı (AGC) yoktur; burada sessiz kısımlar [maxGain] katına
 * kadar yükseltilir, yüksek kısımlar (kendi sesin) bastırılmadan sınırlanır, böylece iki taraf dengelenir.
 */
class CallAudioEngine private constructor(
    private val record: AudioRecord,
    private val codec: MediaCodec,
    private val muxer: MediaMuxer,
    private val maxGain: Float
) {

    @Volatile private var running = true
    @Volatile private var muxerStarted = false
    @Volatile private var wroteSamples = false

    /** Son okumadan bu yana ham (kazanç öncesi) en yüksek genlik; amp0 denetimi için. */
    @Volatile private var peak = 0

    private val thread = Thread({ loop() }, "CallAudioEngine").apply { priority = Thread.MAX_PRIORITY }

    // Kompresör durumu (yalnızca kayıt iş parçacığında)
    private var env = 0f
    private var gain = 1f

    fun takePeak(): Int {
        val p = peak
        peak = 0
        return p
    }

    /** Kaydı bitirir; dosya geçerli ve en az bir ses örneği yazıldıysa true. */
    fun stop(): Boolean {
        running = false
        try { thread.join(4000L) } catch (_: Exception) {}
        try { record.stop() } catch (_: Exception) {}
        try { record.release() } catch (_: Exception) {}
        try { codec.stop() } catch (_: Exception) {}
        try { codec.release() } catch (_: Exception) {}
        var ok = false
        if (muxerStarted && wroteSamples) {
            ok = try { muxer.stop(); true } catch (e: Exception) { false }
        }
        try { muxer.release() } catch (_: Exception) {}
        return ok
    }

    private fun loop() {
        val pcm = ShortArray(FRAME)
        var samples = 0L
        val info = MediaCodec.BufferInfo()
        try {
            while (running) {
                val n = record.read(pcm, 0, pcm.size)
                if (n < 0) break
                if (n == 0) continue
                process(pcm, n)
                val inIdx = codec.dequeueInputBuffer(20_000L)
                if (inIdx >= 0) {
                    val buf = codec.getInputBuffer(inIdx) ?: continue
                    buf.clear()
                    buf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(pcm, 0, n)
                    codec.queueInputBuffer(inIdx, 0, n * 2, samples * 1_000_000L / RATE, 0)
                    samples += n
                }
                drain(info, endOfStream = false)
            }
            // Akış sonu: kodlayıcıyı boşalt ki dosya bozulmadan kapansın.
            val inIdx = codec.dequeueInputBuffer(50_000L)
            if (inIdx >= 0) {
                codec.queueInputBuffer(
                    inIdx, 0, 0, samples * 1_000_000L / RATE, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                )
                drain(info, endOfStream = true)
            }
        } catch (_: Exception) {
            // Kayıt iş parçacığı hiçbir koşulda uygulamayı düşürmemeli.
        }
    }

    private fun drain(info: MediaCodec.BufferInfo, endOfStream: Boolean) {
        var idle = 0
        while (true) {
            val out = codec.dequeueOutputBuffer(info, if (endOfStream) 10_000L else 0L)
            when {
                out == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream || ++idle > 100) return
                }
                out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        track = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                }
                out >= 0 -> {
                    val buf = codec.getOutputBuffer(out)
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                    if (buf != null && info.size > 0 && muxerStarted) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        muxer.writeSampleData(track, buf, info)
                        wroteSamples = true
                    }
                    codec.releaseOutputBuffer(out, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }

    private var track = -1

    /**
     * Otomatik kazanç: zarf takibi (hızlı yükseliş, yavaş sönüm) ile hedef seviyeye göre kazanç hesaplanır.
     * Gürültü eşiğinin altındaki sessizlik yükseltilmez (cızırtı artmasın). Sonda yumuşak sınırlayıcı
     * kırpılmayı (cızırtılı patlama) önler.
     */
    private fun process(pcm: ShortArray, n: Int) {
        var p = peak
        if (maxGain <= 1f) {
            for (i in 0 until n) p = max(p, abs(pcm[i].toInt()))
            peak = p
            return
        }
        for (i in 0 until n) {
            val x = pcm[i].toFloat()
            val a = abs(x)
            if (a.toInt() > p) p = a.toInt()
            env = if (a > env) env + (a - env) * 0.02f else env * 0.9997f
            val desired = if (env < NOISE_GATE) 1f else min(maxGain, TARGET / env).coerceAtLeast(1f)
            // Kazanç düşerken hızlı (patlama olmasın), yükselirken yavaş (pompalama olmasın).
            gain += (desired - gain) * (if (desired < gain) 0.01f else 0.0005f)
            var y = x * gain
            val ay = abs(y)
            if (ay > KNEE) {
                val over = (ay - KNEE) / (32767f - KNEE)
                y = Math.copySign(KNEE + (32767f - KNEE) * tanh(over), y)
            }
            pcm[i] = y.coerceIn(-32767f, 32767f).toInt().toShort()
        }
        peak = p
    }

    companion object {
        private const val RATE = 44_100
        private const val BIT_RATE = 96_000
        private const val FRAME = 2048
        private const val TARGET = 16_000f   // ≈ -6 dBFS
        private const val NOISE_GATE = 250f  // bunun altı sessizlik/gürültü sayılır
        private const val KNEE = 26_000f

        /** Ayar seviyesi → en fazla kazanç: 0 = kapalı, 1 = orta (~+12 dB), 2 = yüksek (~+18 dB). */
        fun gainFor(level: Int): Float = when (level) {
            0 -> 1f
            1 -> 4f
            else -> 8f
        }

        /**
         * Kaynakları sırayla dener (VOICE_RECOGNITION → MIC). Başlatamazsa null döner;
         * hata hiçbir koşulda dışarı taşmaz.
         */
        @SuppressLint("MissingPermission")
        fun start(fd: FileDescriptor, gainLevel: Int): CallAudioEngine? {
            val minBuf = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val bufSize = max(if (minBuf > 0) minBuf * 4 else 0, FRAME * 8)
            val sources = intArrayOf(MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)
            for (src in sources) {
                var rec: AudioRecord? = null
                var codec: MediaCodec? = null
                var muxer: MediaMuxer? = null
                try {
                    rec = AudioRecord(src, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufSize)
                    if (rec.state != AudioRecord.STATE_INITIALIZED) throw IllegalStateException("init")

                    val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1).apply {
                        setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                        setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
                        setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, FRAME * 4)
                    }
                    codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
                    codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)

                    // Önceki başarısız denemenin yazdıklarını temizle.
                    try {
                        android.system.Os.lseek(fd, 0, android.system.OsConstants.SEEK_SET)
                        android.system.Os.ftruncate(fd, 0)
                    } catch (_: Exception) {}
                    muxer = MediaMuxer(fd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

                    codec.start()
                    rec.startRecording()
                    if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw IllegalStateException("rec")

                    val engine = CallAudioEngine(rec, codec, muxer, gainFor(gainLevel))
                    engine.thread.start()
                    return engine
                } catch (e: Exception) {
                    try { rec?.release() } catch (_: Exception) {}
                    try { codec?.release() } catch (_: Exception) {}
                    try { muxer?.release() } catch (_: Exception) {}
                }
            }
            return null
        }
    }
}
