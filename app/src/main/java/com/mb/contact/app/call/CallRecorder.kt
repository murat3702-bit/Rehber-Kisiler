package com.mb.contact.app.call

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.ContextCompat
import com.mb.contact.app.data.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

object CallRecorder {

    private const val SAMPLE_RATE = 44_100
    private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
    private const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
    private const val PROBE_MS = 450L

    private val lock = Any()

    @Volatile
    private var audioRecord: AudioRecord? = null

    @Volatile
    private var readThread: Thread? = null

    @Volatile
    private var tempPcmFile: File? = null

    @Volatile
    private var activeNumber: String = ""

    @Volatile
    private var activeSourceName: String = "NONE"

    @Volatile
    private var recordingActive: Boolean = false

    private val peakAmplitude = AtomicInteger(0)

    fun isRecording(): Boolean = recordingActive

    fun lastPeakAmplitude(): Int = peakAmplitude.get()

    fun hasAudioPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun startIfNeeded(
        context: Context,
        enabled: Boolean,
        partyNumber: String
    ): Boolean {
        if (!enabled) return false
        if (!hasAudioPermission(context)) return false

        synchronized(lock) {
            if (recordingActive) return true

            val sanitizedNumber = partyNumber.filter { it.isDigit() || it == '+' }.ifBlank { "bilinmeyen" }
            val tempDir = File(context.cacheDir, "call_recordings").apply { mkdirs() }
            val outFile = File(tempDir, "tmp_${System.currentTimeMillis()}.pcm")

            val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT)
            if (minBuf <= 0) return false
            val bufferSize = minBuf * 2

            val sources = listOf(
                "MIC" to MediaRecorder.AudioSource.MIC,
                "VOICE_RECOGNITION" to MediaRecorder.AudioSource.VOICE_RECOGNITION,
                "CAMCORDER" to MediaRecorder.AudioSource.CAMCORDER,
                "VOICE_COMMUNICATION" to MediaRecorder.AudioSource.VOICE_COMMUNICATION
            )

            var fallbackRecord: AudioRecord? = null
            var fallbackSourceName = "NONE"

            for ((index, pair) in sources.withIndex()) {
                val (sourceName, source) = pair
                val record = createAudioRecord(source, bufferSize) ?: continue
                if (record.state != AudioRecord.STATE_INITIALIZED) {
                    releaseAudioRecord(record)
                    continue
                }

                peakAmplitude.set(0)
                val started = try {
                    record.startRecording()
                    record.recordingState == AudioRecord.RECORDSTATE_RECORDING
                } catch (_: Exception) {
                    false
                }

                if (!started) {
                    releaseAudioRecord(record)
                    continue
                }

                val isLastSource = index == sources.lastIndex
                if (!isLastSource && hasZeroAmplitudeDuringProbe(record, bufferSize)) {
                    releaseAudioRecord(record)
                    continue
                }

                fallbackRecord = record
                fallbackSourceName = sourceName
                break
            }

            val chosenRecord = fallbackRecord
            if (chosenRecord == null) {
                safeDelete(outFile)
                return false
            }

            recordingActive = true
            val worker = Thread({
                readPcmLoop(chosenRecord, outFile, bufferSize)
            }, "CallAudioRecordWorker").apply {
                isDaemon = true
                start()
            }

            audioRecord = chosenRecord
            readThread = worker
            tempPcmFile = outFile
            activeNumber = sanitizedNumber
            activeSourceName = fallbackSourceName
            return true
        }
    }

    private fun hasZeroAmplitudeDuringProbe(record: AudioRecord, bufferSize: Int): Boolean {
        val byteBuffer = ByteArray(bufferSize)
        val shortBuffer = ShortArray(bufferSize / 2)
        val deadline = System.currentTimeMillis() + PROBE_MS

        while (System.currentTimeMillis() < deadline) {
            val readBytes = try {
                record.read(byteBuffer, 0, byteBuffer.size)
            } catch (_: Exception) {
                -1
            }
            if (readBytes < 0) return true
            if (readBytes > 0) {
                updatePeakAmplitude(byteBuffer, readBytes, shortBuffer)
                if (peakAmplitude.get() > 0) {
                    return false
                }
            }
        }
        return peakAmplitude.get() == 0
    }

    private fun createAudioRecord(audioSource: Int, bufferSize: Int): AudioRecord? {
        return try {
            AudioRecord(
                audioSource,
                SAMPLE_RATE,
                CHANNEL_CONFIG,
                AUDIO_FORMAT,
                bufferSize
            )
        } catch (_: SecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun readPcmLoop(record: AudioRecord, outFile: File, bufferSize: Int) {
        val byteBuffer = ByteArray(bufferSize)
        val shortBuffer = ShortArray(bufferSize / 2)

        try {
            BufferedOutputStream(FileOutputStream(outFile)).use { bos ->
                while (!Thread.currentThread().isInterrupted &&
                    recordingActive &&
                    record.recordingState == AudioRecord.RECORDSTATE_RECORDING
                ) {
                    val readBytes = record.read(byteBuffer, 0, byteBuffer.size)
                    if (readBytes > 0) {
                        bos.write(byteBuffer, 0, readBytes)
                        updatePeakAmplitude(byteBuffer, readBytes, shortBuffer)
                    } else if (readBytes < 0) {
                        break
                    }
                }
                bos.flush()
            }
        } catch (_: Exception) {
            // Kayıt durdurulurken okuma döngüsü kesilebilir.
        }
    }

    private fun updatePeakAmplitude(
        byteBuffer: ByteArray,
        readBytes: Int,
        shortBuffer: ShortArray
    ) {
        val sampleCount = readBytes / 2
        if (sampleCount <= 0) return

        ByteBuffer.wrap(byteBuffer, 0, sampleCount * 2)
            .order(ByteOrder.LITTLE_ENDIAN)
            .asShortBuffer()
            .get(shortBuffer, 0, sampleCount)

        var localMax = 0
        for (i in 0 until sampleCount) {
            val s = shortBuffer[i].toInt()
            val absVal = if (s == Short.MIN_VALUE.toInt()) 32767 else abs(s)
            if (absVal > localMax) {
                localMax = absVal
            }
        }

        if (localMax > 0) {
            peakAmplitude.accumulateAndGet(localMax) { prev, next -> maxOf(prev, next) }
        }
    }

    suspend fun stopAndSave(
        context: Context,
        settingsRepo: SettingsRepository,
        folderUriString: String
    ): Uri? = withContext(Dispatchers.IO) {
        val record: AudioRecord?
        val worker: Thread?
        val srcFile: File?
        val numberTag: String
        val sourceTag: String

        synchronized(lock) {
            if (!recordingActive && audioRecord == null) return@withContext null
            recordingActive = false

            record = audioRecord
            worker = readThread
            srcFile = tempPcmFile
            numberTag = activeNumber.ifBlank { "bilinmeyen" }
            sourceTag = activeSourceName

            audioRecord = null
            readThread = null
            tempPcmFile = null
            activeNumber = ""
            activeSourceName = "NONE"
        }

        try {
            record?.stop()
        } catch (_: Exception) {
        }

        try {
            worker?.interrupt()
            worker?.join(500L)
        } catch (_: Exception) {
        }

        releaseAudioRecord(record)

        val file = srcFile ?: return@withContext null
        if (!file.exists() || file.length() <= 0L) {
            safeDelete(file)
            return@withContext null
        }

        val partIndex = try {
            settingsRepo.incrementRecordPartCount()
        } catch (_: Exception) {
            1
        }

        val amp = peakAmplitude.get()
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val baseName = "Goruse_${timestamp}_${numberTag}_${sourceTag}_amp${amp}_p$partIndex"

        val savedUri = persistRecording(context, file, folderUriString, baseName)
        safeDelete(file)
        savedUri
    }

    private fun persistRecording(
        context: Context,
        srcFile: File,
        folderUriString: String,
        baseName: String
    ): Uri? {
        if (folderUriString.isNotBlank()) {
            try {
                val treeUri = Uri.parse(folderUriString)
                val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
                val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
                val docUri = DocumentsContract.createDocument(
                    context.contentResolver,
                    parentUri,
                    "application/octet-stream",
                    "$baseName.pcm"
                )
                if (docUri != null) {
                    context.contentResolver.openOutputStream(docUri)?.use { out ->
                        FileInputStream(srcFile).use { input ->
                            input.copyTo(out)
                        }
                    }
                    return docUri
                }
            } catch (_: Exception) {
                // SAF yazımı başarısız olursa dahili yedek klasöre düşer.
            }
        }

        return try {
            val fallbackDir = File(context.filesDir, "call_recordings").apply { mkdirs() }
            val destFile = File(fallbackDir, "$baseName.pcm")
            FileInputStream(srcFile).use { input ->
                destFile.outputStream().use { out ->
                    input.copyTo(out)
                }
            }
            Uri.fromFile(destFile)
        } catch (_: Exception) {
            null
        }
    }

    private fun releaseAudioRecord(record: AudioRecord?) {
        if (record == null) return
        try {
            if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                record.stop()
            }
        } catch (_: Exception) {
        }
        try {
            record.release()
        } catch (_: Exception) {
        }
    }

    private fun safeDelete(file: File?) {
        try {
            if (file != null && file.exists()) {
                file.delete()
            }
        } catch (_: Exception) {
        }
    }

    fun isInCallAudioMode(context: Context): Boolean {
        val am = context.getSystemService(AudioManager::class.java) ?: return false
        return am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION
    }
}
