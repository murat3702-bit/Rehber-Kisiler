package com.mb.contact.app.call

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.core.content.ContextCompat
import com.mb.contact.app.data.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CallRecorder {

    private val lock = Any()

    @Volatile
    private var recorder: MediaRecorder? = null

    @Volatile
    private var tempFile: File? = null

    @Volatile
    private var activeNumber: String = ""

    @Volatile
    private var recordingActive: Boolean = false

    fun isRecording(): Boolean = recordingActive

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
            val outFile = File(tempDir, "tmp_${System.currentTimeMillis()}.m4a")

            val sources = listOf(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                MediaRecorder.AudioSource.MIC,
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                MediaRecorder.AudioSource.CAMCORDER
            )

            for (source in sources) {
                val mr = createMediaRecorder(context)
                try {
                    configureAndStart(mr, source, outFile)
                    recorder = mr
                    tempFile = outFile
                    activeNumber = sanitizedNumber
                    recordingActive = true
                    return true
                } catch (_: Exception) {
                    releaseRecorder(mr)
                    safeDelete(outFile)
                }
            }

            recorder = null
            tempFile = null
            activeNumber = ""
            recordingActive = false
            return false
        }
    }

    private fun configureAndStart(mr: MediaRecorder, audioSource: Int, outFile: File) {
        mr.setAudioSource(audioSource)
        mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        mr.setAudioChannels(1)
        mr.setAudioEncodingBitRate(128_000)
        mr.setAudioSamplingRate(44_100)
        mr.setOutputFile(outFile.absolutePath)
        mr.prepare()
        mr.start()
    }

    suspend fun stopAndSave(
        context: Context,
        settingsRepo: SettingsRepository,
        folderUriString: String
    ): Uri? = withContext(Dispatchers.IO) {
        val mr: MediaRecorder?
        val srcFile: File?
        val numberTag: String

        synchronized(lock) {
            if (!recordingActive && recorder == null) return@withContext null
            mr = recorder
            srcFile = tempFile
            numberTag = activeNumber.ifBlank { "bilinmeyen" }

            recorder = null
            tempFile = null
            activeNumber = ""
            recordingActive = false
        }

        try {
            mr?.stop()
        } catch (_: Exception) {
            safeDelete(srcFile)
            releaseRecorder(mr)
            return@withContext null
        } finally {
            releaseRecorder(mr)
        }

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

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val baseName = "Goruse_${timestamp}_${numberTag}_p$partIndex"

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
                    "audio/mp4",
                    baseName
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
            val destFile = File(fallbackDir, "$baseName.m4a")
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

    @Suppress("UNUSED_PARAMETER")
    private fun createMediaRecorder(context: Context): MediaRecorder {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
    }

    private fun releaseRecorder(mr: MediaRecorder?) {
        try {
            mr?.reset()
        } catch (_: Exception) {
        }
        try {
            mr?.release()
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
