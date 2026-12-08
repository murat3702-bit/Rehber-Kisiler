package com.mb.contact.app.call

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.core.content.ContextCompat
import com.mb.contact.app.data.SettingsRepository
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CallRecorder {

    private var recorder: MediaRecorder? = null
    private var tempFile: File? = null
    private var activeNumber: String = ""
    private var isRecording: Boolean = false

    fun hasAudioPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun startIfNeeded(
        context: Context,
        enabled: Boolean,
        folderUriString: String,
        partyNumber: String
    ) {
        if (!enabled) return
        if (!hasAudioPermission(context)) return
        if (isRecording) return

        activeNumber = partyNumber.filter { it.isDigit() || it == '+' }.ifBlank { "bilinmeyen" }
        val tempDir = File(context.cacheDir, "call_recordings").apply { mkdirs() }
        val outFile = File(tempDir, "tmp_${System.currentTimeMillis()}.m4a")

        val mr = createMediaRecorder(context)
        try {
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioEncodingBitRate(64_000)
            mr.setAudioSamplingRate(22_050)
            mr.setOutputFile(outFile.absolutePath)
            mr.prepare()
            mr.start()

            recorder = mr
            tempFile = outFile
            isRecording = true
        } catch (_: Exception) {
            releaseRecorder(mr)
            safeDelete(outFile)
            tempFile = null
            isRecording = false
            // Seçili klasör URI'si geçersizse fallback klasör bilgisini korumak için yalnızca geçici dosyayı temizler.
            val _unused = folderUriString
        }
    }

    suspend fun stopAndSave(
        context: Context,
        settingsRepo: SettingsRepository,
        folderUriString: String
    ): Uri? {
        if (!isRecording && recorder == null) return null

        val mr = recorder
        val srcFile = tempFile
        val numberTag = activeNumber.ifBlank { "bilinmeyen" }

        recorder = null
        tempFile = null
        activeNumber = ""
        isRecording = false

        try {
            mr?.stop()
        } catch (_: Exception) {
            // Çok kısa çağrılarda stop() hata verebilir; dosyayı temizleyelim.
            safeDelete(srcFile)
            releaseRecorder(mr)
            return null
        } finally {
            releaseRecorder(mr)
        }

        val file = srcFile ?: return null
        if (!file.exists() || file.length() <= 0L) {
            safeDelete(file)
            return null
        }

        val partIndex = try {
            settingsRepo.incrementRecordPartCount()
        } catch (_: Exception) {
            1
        }

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val displayName = "Goruse_${timestamp}_${numberTag}_p$partIndex.m4a"

        val savedUri = persistRecording(context, file, folderUriString, displayName)
        safeDelete(file)
        return savedUri
    }

    private fun persistRecording(
        context: Context,
        srcFile: File,
        folderUriString: String,
        displayName: String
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
                    displayName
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
            val destFile = File(fallbackDir, displayName)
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
}
