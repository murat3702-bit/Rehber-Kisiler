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
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.tanh

/**
 * Görüşme kaydı motoru: AudioRecord (PCM 16-bit, 44.1 kHz, mono) → seviye dengeleyici (yalnızca
 * YUKARI yönlü kazanç) → yumuşak tepe sınırlayıcı → AAC-LC (96 kbps) → .m4a (MediaMuxer).
 *
 * Karşı tarafın sesi mikrofona ahizeden sızarak gelir ve kendi sesinden çok daha kısıktır. Tek kanallı
 * karışımda iki kaynak ayrıştırılamadığı için şu kurallar uygulanır:
 *  - Kazanç hiçbir zaman 1'in altına inmez: ön plan konuşurken arka plan ne ducking ile ne de genel
 *    kazanç düşürmeyle kısılır; yüksek sesler olduğu gibi (kazanç 1) geçer.
 *  - Kısık seviyeler, seçilen üst sınıra ([maxGain]) kadar yumuşak eğriyle yükseltilir. Gürültü tabanının
 *    üstüne çıkılmadıkça kazanç 1'e yakın kalır (dip gürültüsü büyümez).
 *  - Kazanç artışı hızlı, azalışı yavaştır: ön plan sesi başlarken arka plan aniden çökmez, ön plan
 *    biter bitmez arka plan hemen geri gelir.
 *  - Tepe noktalarını yalnızca bellekten bağımsız yumuşak sınırlayıcı (tanh dizi) tutar; kırpma olmaz,
 *    kazanç düşürülerek bastırma yapılmaz.
 */
class CallAudioEngine private constructor(
    private val record: AudioRecord,
    private val codec: MediaCodec,
    private val muxer: MediaMuxer,
    private val maxGain: Float,
    /** Zarf bu seviyenin altındaysa kısık sesler yükseltilir (ayarlardan: 1500 / 1800 / 2200). */
    private val target: Float
) {

    @Volatile private var running = true
    @Volatile private var muxerStarted = false
    @Volatile private var wroteSamples = false

    /** Son okumadan bu yana ham (kazanç öncesi) en yüksek genlik; amp0 denetimi için. */
    @Volatile private var peak = 0

    private val thread = Thread({ loop() }, "CallAudioEngine").apply { priority = Thread.MAX_PRIORITY }

    /** Eğri sertliği: Yüksek seviyede kısık sesler biraz daha öne çıkar (0 = etkisiz, 1 = tam seviyeleme). */
    private val curve: Float = if (maxGain >= 8f) CURVE_HIGH else CURVE_MEDIUM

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
     * Seviye dengeleme (yalnızca yukarı yönlü kazanç) + yumuşak tepe sınırlama.
     * 1) Kısa süreli genlik zarfı izlenir (yavaş yükselir, daha yavaş söner).
     * 2) Zarfa göre istenen kazanç: ([target] / zarf)^[curve] (kısmi, yumuşak eğri; tam
     *    seviyeleme değil), en çok [maxGain]. Hedefin üstünde kazanç 1'dir (asla düşürülmez).
     *    Gürültü tabanında kazanç sert kapı olmadan yumuşakça 1'e iner.
     * 3) Kazanç yükselirken hızlı, alçalırken yavaş izlenir (arka planı bastırma / pompalama yok).
     * 4) Tepeler [KNEE] üstünde tanh ile yumuşakça sınırlanır; çıkış hiçbir zaman ±32767'yi aşmaz.
     */
    private fun process(pcm: ShortArray, n: Int) {
        var p = peak
        if (maxGain <= 1f) {
            for (i in 0 until n) p = max(p, abs(pcm[i].toInt()))
            peak = p
            return
        }
        var e = env
        var g = gain
        for (i in 0 until n) {
            val x = pcm[i].toFloat()
            val a = abs(x)
            if (a.toInt() > p) p = a.toInt()

            e += (a - e) * (if (a > e) ENV_ATTACK else ENV_RELEASE)

            val boost = min(maxGain, max(1f, (target / max(e, 1f)).pow(curve)))
            val want = 1f + (boost - 1f) * noiseWeight(e)
            g += (want - g) * (if (want > g) GAIN_UP else GAIN_DOWN)

            var y = x * g
            val ay = abs(y)
            if (ay > KNEE) {
                val over = (ay - KNEE) / (LIMIT - KNEE)
                y = Math.copySign(KNEE + (LIMIT - KNEE) * tanh(over), y)
            }
            pcm[i] = y.coerceIn(-LIMIT, LIMIT).toInt().toShort()
        }
        env = e
        gain = g
        peak = p
    }

    /** Gürültü tabanı altında 0, [NOISE_HI] üstünde 1; arası yumuşak geçiş (smoothstep). */
    private fun noiseWeight(e: Float): Float {
        val t = ((e - NOISE_LO) / (NOISE_HI - NOISE_LO)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    companion object {
        private const val RATE = 44_100
        private const val BIT_RATE = 96_000
        private const val FRAME = 2048
        /**
         * Zarf bu seviyenin altındaysa yükseltilir; üstünde kazanç 1. Gerçek bir kayıtta ön plan
         * konuşması zarfta ~1500-2500, kısık arka plan ~150-600, dip gürültüsü ~50-70 civarındadır.
         */
        /** Varsayılan hedef (ayarlar ekranındaki "Varsayılan (1800)"). */
        const val DEFAULT_TARGET = 1_800f
        /** Kısmi seviyeleme üssü: Orta ≈ +4 dB, Yüksek ≈ +5 dB kısık seslerde; ön planda ≈ +1 dB. */
        private const val CURVE_MEDIUM = 0.4f
        private const val CURVE_HIGH = 0.5f
        /** Zarf bu değerin altında kazanç 1; NOISE_HI'da tam eğriye ulaşır (dip gürültüsü büyümesin). */
        private const val NOISE_LO = 120f
        private const val NOISE_HI = 400f
        /** Yumuşak sınırlayıcı dizi başlangıcı (≈ -2.8 dBFS) ve mutlak üst sınır. */
        private const val KNEE = 24_000f
        private const val LIMIT = 32_767f

        private fun coef(seconds: Float): Float = 1f - exp(-1f / (seconds * RATE))
        private val ENV_ATTACK = coef(0.020f)
        private val ENV_RELEASE = coef(0.060f)
        /** Kazanç artışı hızlı (arka plan hemen gelir), azalışı yavaş (arka plan çökmez). */
        private val GAIN_UP = coef(0.015f)
        private val GAIN_DOWN = coef(0.040f)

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
        fun start(fd: FileDescriptor, gainLevel: Int, targetLevel: Float = DEFAULT_TARGET): CallAudioEngine? {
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

                    val engine = CallAudioEngine(rec, codec, muxer, gainFor(gainLevel), targetLevel.coerceIn(500f, 6_000f))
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
