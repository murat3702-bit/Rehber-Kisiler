package com.mb.contact.app.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.mb.contact.app.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class CallRecordingService : Service() {

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.IO + serviceJob)
    private var startJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val enabled = intent.getBooleanExtra(EXTRA_ENABLED, false)
                val number = intent.getStringExtra(EXTRA_NUMBER).orEmpty()
                promoteToForeground()

                startJob?.cancel()
                startJob = serviceScope.launch {
                    delay(600L)
                    CallRecorder.startIfNeeded(applicationContext, enabled, number)
                }
            }

            ACTION_STOP -> {
                val folderUri = intent.getStringExtra(EXTRA_FOLDER_URI).orEmpty()
                startJob?.cancel()
                serviceScope.launch {
                    try {
                        val settingsRepo = SettingsRepository(applicationContext)
                        CallRecorder.stopAndSave(applicationContext, settingsRepo, folderUri)
                    } finally {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun promoteToForeground() {
        ensureChannel()
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Arama Kaydı Aktif")
            .setContentText("Ses kanalı test ediliyor")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Arama Kayıt Servisi",
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        startJob?.cancel()
        serviceJob.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.mb.contact.app.call.action.START_RECORDING"
        const val ACTION_STOP = "com.mb.contact.app.call.action.STOP_RECORDING"
        const val EXTRA_ENABLED = "extra_enabled"
        const val EXTRA_NUMBER = "extra_number"
        const val EXTRA_FOLDER_URI = "extra_folder_uri"

        private const val CHANNEL_ID = "call_recording_service_channel"
        private const val NOTIFICATION_ID = 4102

        fun startRecordingService(context: Context, enabled: Boolean, partyNumber: String) {
            val intent = Intent(context, CallRecordingService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_ENABLED, enabled)
                putExtra(EXTRA_NUMBER, partyNumber)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopRecordingService(context: Context, folderUriString: String) {
            val intent = Intent(context, CallRecordingService::class.java).apply {
                action = ACTION_STOP
                putExtra(EXTRA_FOLDER_URI, folderUriString)
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
