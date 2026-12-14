package com.mb.contact.app.call

import com.mb.contact.app.str
import com.mb.contact.app.R
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder

/**
 * Kayıt sürerken mikrofonun arka planda da açık kalması için "microphone" türünde ön plan servisi.
 * Asıl kayıt [CallRecorder]'dadır; servis yalnızca süreci ön planda tutar ve bildirim gösterir.
 */
class CallRecordService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, str(R.string.call_recording), NotificationManager.IMPORTANCE_LOW)
            )
            val open = PendingIntent.getActivity(
                this, 7, CallNotifier.callActivityIntent(this),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val n = Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle(str(R.string.recording_call))
                .setContentIntent(open)
                .setOngoing(true)
                .build()
            startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } catch (e: Exception) {
            // Ön plan servisi açılamazsa kayıt yine de ekran açıkken sürer; servis kapanır.
            stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL = "call_recording"
        private const val ID = 4711

        fun start(ctx: Context) {
            try {
                ctx.startForegroundService(Intent(ctx, CallRecordService::class.java))
            } catch (_: Exception) {
            }
        }

        /** Kayıt bittikten sonraki dengeleme sırasında bildirimin metnini günceller. */
        fun showBalancing(ctx: Context) {
            try {
                val n = Notification.Builder(ctx, CHANNEL)
                    .setSmallIcon(android.R.drawable.ic_popup_sync)
                    .setContentTitle(str(R.string.balancing_recording_audio))
                    .setOngoing(true)
                    .build()
                ctx.getSystemService(NotificationManager::class.java).notify(ID, n)
            } catch (_: Exception) {
            }
        }

        fun stop(ctx: Context) {
            try {
                ctx.stopService(Intent(ctx, CallRecordService::class.java))
                // Servis açılamadıysa da dengeleme bildirimi ekranda kalmasın.
                ctx.getSystemService(NotificationManager::class.java)?.cancel(ID)
            } catch (_: Exception) {
            }
        }
    }
}
