package com.mb.contact.app.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import com.mb.contact.app.R
import com.mb.contact.app.str

/**
 * [RecordingBalanceQueue] çalışırken süreci ön planda tutar. Bildirim kimliği kayıt bildiriminden
 * ayrıdır ve bildirim yalnızca bu servis yaşarken gösterilir.
 */
class RecordingBalanceService : Service() {

    private var lastStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        try {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, str(R.string.balancing_recording_audio), NotificationManager.IMPORTANCE_LOW)
            )
            startForeground(ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            instance = this
            // Kuyruk servis açılmadan bitmiş olabilir.
            if (RecordingBalanceQueue.isIdle) close()
        } catch (e: Exception) {
            Log.w(RecordingBalanceQueue.TAG, "ön plan servisi açılamadı", e)
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val (current, total) = RecordingBalanceQueue.position
        val title = if (RecordingBalanceQueue.paused) str(R.string.balancing_paused_during_call)
        else str(R.string.balancing_recording_audio)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_sync)
            .setContentTitle(title)
            .setContentText(if (total > 1) "$current / $total" else null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun close() {
        instance = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java)?.cancel(ID)
        stopSelf(lastStartId) // bu arada yeni bir başlatma geldiyse servis kapanmaz
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java)?.cancel(ID)
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "recording_balance"
        private const val ID = 4712
        private var instance: RecordingBalanceService? = null

        fun start(ctx: Context) {
            try {
                ctx.startForegroundService(Intent(ctx, RecordingBalanceService::class.java))
            } catch (e: Exception) {
                // Arka planda izin verilmezse kuyruk bildirimsiz çalışır.
                Log.w(RecordingBalanceQueue.TAG, "servis başlatılamadı", e)
            }
        }

        fun refresh() {
            val s = instance ?: return
            if (RecordingBalanceQueue.isIdle) return
            try {
                s.getSystemService(NotificationManager::class.java).notify(ID, s.notification())
            } catch (_: Exception) {
            }
        }

        fun finish() {
            try {
                instance?.close()
            } catch (_: Exception) {
            }
        }

        fun clearStale(ctx: Context) {
            if (instance == null) ctx.getSystemService(NotificationManager::class.java)?.cancel(ID)
        }
    }
}
