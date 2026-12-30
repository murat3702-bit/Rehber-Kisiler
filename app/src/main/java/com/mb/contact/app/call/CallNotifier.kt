package com.mb.contact.app.call

import com.mb.contact.app.str
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.app.KeyguardManager
import android.content.Intent
import android.widget.RemoteViews
import com.mb.contact.app.R
import android.os.PowerManager
import android.graphics.Bitmap
import android.graphics.Color
import android.telecom.TelecomManager
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.graphics.Typeface
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.net.Uri
import android.provider.Settings
import com.mb.contact.app.MainActivity
import com.mb.contact.app.data.RecentsTarget

/**
 * Gelen çağrıda tam ekran bildirim (kilit ekranı / arka plan için), konuşmada kalıcı bildirim.
 * Çağrı zili ve titreşimini [CallRinger] çalar; kanallar sessizdir.
 */
object CallNotifier {

    private const val CH_INCOMING = "calls_incoming"
    /** Ekran kapalı/kilitliyken gelen arama: kayar bildirim (heads-up) çıkarmayan kanal. */
    private const val CH_INCOMING_LOCKED = "calls_incoming_locked"
    private const val CH_ONGOING = "calls_ongoing"
    private const val CH_MISSED = "calls_missed"
    private const val ID = 4201
    private const val MISSED_BASE_ID = 4300
    private const val MISSED_SUMMARY_ID = 4299
    private const val MISSED_GROUP = "missed_calls"

    const val ACTION_ANSWER = "com.mb.contact.app.call.ANSWER"
    const val ACTION_DECLINE = "com.mb.contact.app.call.DECLINE"
    const val ACTION_HANGUP = "com.mb.contact.app.call.HANGUP"
    const val ACTION_DISMISSED = "com.mb.contact.app.call.DISMISSED"

    fun callActivityIntent(ctx: Context): Intent =
        Intent(ctx, CallActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    private fun ensureChannels(nm: NotificationManager) {
        run {
            nm.createNotificationChannel(
                NotificationChannel(CH_INCOMING, str(R.string.incoming_calls), NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
            )
        }
        run {
            nm.createNotificationChannel(
                NotificationChannel(CH_INCOMING_LOCKED, str(R.string.incoming_calls_lock_screen), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
            )
        }
        run {
            nm.createNotificationChannel(
                NotificationChannel(CH_ONGOING, str(R.string.ongoing_calls), NotificationManager.IMPORTANCE_LOW).apply {
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
            )
        }
    }

    // ---- Gelen arama bildirimi görseli (largeIcon): rehber kartındaki kişi fotoğrafı ----

    private const val PHOTO_MAX_PX = 256

    /** Son yüklenen fotoğraf: (uri, bitmap). bitmap null = yüklenemedi (görsel eklenmez, tekrar denenmez). */
    @Volatile private var photoCache: Pair<String, Bitmap?>? = null
    @Volatile private var photoLoadingUri: String? = null
    @Volatile private var latestUi: CallUiState? = null

    /**
     * Çağrı çalmaya başladığı anda karar verilir ve çağrı bitene kadar sabit kalır:
     * true = ekran açık ve kilit açık → yalnızca üstten kayar bildirim, tam ekran zorlanmaz;
     * false = ekran kapalı/kilitli → kayar bildirim yok, tam ekran gelen arama arayüzü açılır.
     */
    @Volatile private var ringOnActiveScreen: Boolean? = null

    /** Ayarlar: açıksa ekran durumuna bakılmaz, kayan bildirim yok, her zaman tam ekran arama. */
    @Volatile var alwaysFullScreen: Boolean = false

    /** Kullanıcı kartı/bildirimi elle gizledi (çağrı sürer). */
    private var hidden = false
    /** Tam ekran arama ([CallActivity]) görünüyor: üstüne kart veya kayan bildirim konmaz. */
    private var callScreenVisible = false
    /** Son gönderilen arama bildirimi ekranda sabit kalan (heads-up) türdendi. */
    private var headsUpPosted = false

    /** Ayarlar: "Dynamic Island arama adası". */
    private var dynamicIsland = false
    /** Bu çağrı adada karşılandı: açılınca aktif arama kapsülü gösterilir. */
    private var islandSession = false

    fun setDynamicIsland(ctx: Context, enabled: Boolean) {
        if (dynamicIsland == enabled) return
        dynamicIsland = enabled
        if (!enabled) {
            islandSession = false
            CallIsland.dismiss()
        }
        latestUi?.let { update(ctx.applicationContext, it) }
    }

    /** Ada yukarı kaydırıldı: çalarken bildirime döner, görüşmede bu çağrı için kapanır. */
    fun hideIsland(ctx: Context) {
        if (latestUi?.phase == CallPhase.RINGING) hideCard(ctx)
        else {
            islandSession = false
            CallIsland.dismiss()
        }
    }

    fun setCallScreenVisible(ctx: Context, visible: Boolean) {
        callScreenVisible = visible
        if (islandSession) latestUi?.let { update(ctx.applicationContext, it) } else repostRinging(ctx)
    }

    /** Kartı gizler; çağrıyı reddetmez, bildirim çubukta kalır. */
    fun hideCard(ctx: Context) {
        hidden = true
        repostRinging(ctx)
    }

    /** Bildirim çubuktan silindi: geri konur. Açık kart varsa kalır; yoksa yeniden üste çıkmaz. */
    fun onDismissed(ctx: Context) {
        if (!CallOverlay.isShowing && !CallIsland.isShowing) hidden = true
        repostRinging(ctx)
    }

    fun restoreCard(ctx: Context) {
        hidden = false
        repostRinging(ctx)
    }

    /** "Her zaman tam ekran" ayarı çağrı çalmaya başladıktan sonra okunduysa. */
    fun forceFullScreen(ctx: Context) {
        ringOnActiveScreen = false
        islandSession = false
        ctx.getSystemService(NotificationManager::class.java)?.cancel(ID)
        repostRinging(ctx)
    }

    /** Servis kapanırken: kart ve çağrı bildirimi kesin olarak kaldırılır. */
    fun clear(ctx: Context) {
        CallOverlay.dismiss()
        CallIsland.dismiss(animate = false)
        islandSession = false
        latestUi = null
        ringOnActiveScreen = null
        hidden = false
        headsUpPosted = false
        ctx.getSystemService(NotificationManager::class.java)?.cancel(ID)
    }

    private fun repostRinging(ctx: Context) {
        latestUi?.takeIf { it.phase == CallPhase.RINGING }?.let { update(ctx.applicationContext, it) }
    }

    /** Şu an çalan çağrı, ekran açıkken (kayar bildirimle) mi karşılanıyor? */
    fun ringingOnActiveScreen(): Boolean = ringOnActiveScreen == true

    private fun isScreenInUse(ctx: Context): Boolean = try {
        val pm = ctx.getSystemService(PowerManager::class.java)
        val km = ctx.getSystemService(KeyguardManager::class.java)
        (pm?.isInteractive ?: false) && !(km?.isKeyguardLocked ?: false)
    } catch (e: Exception) {
        false
    }

    private fun cachedPhoto(uri: String): Bitmap? =
        photoCache?.takeIf { it.first == uri }?.second

    /** Fotoğraf arka planda okunur; hazır olunca bildirim (sessizce, onlyAlertOnce ile) güncellenir. */
    private fun loadPhotoAsync(ctx: Context, uri: String) {
        if (photoCache?.first == uri || photoLoadingUri == uri) return
        photoLoadingUri = uri
        Thread {
            val bmp = try {
                decodePhoto(ctx, uri)
            } catch (e: Exception) {
                null
            }
            photoCache = uri to bmp
            photoLoadingUri = null
            val ui = latestUi
            if (bmp != null && ui != null && ui.phase == CallPhase.RINGING && ui.party.photoUri == uri) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    val current = latestUi
                    if (current != null && current.phase == CallPhase.RINGING && current.party.photoUri == uri) {
                        update(ctx, current)
                    }
                }
            }
        }.apply { isDaemon = true }.start()
    }

    private fun decodePhoto(ctx: Context, uri: String): Bitmap? {
        val parsed = Uri.parse(uri)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= PHOTO_MAX_PX && bounds.outHeight / (sample * 2) >= PHOTO_MAX_PX) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return ctx.contentResolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }

    /** Kayar bildirim düğmeleri: karanlık ekranda / düşük parlaklıkta net seçilen canlı renkler. */
    private val DECLINE_COLOR = Color.parseColor("#FF3B30") // belirgin kırmızı
    private val ANSWER_COLOR = Color.parseColor("#00E676")  // belirgin yeşil

    private fun actionIntent(ctx: Context, code: Int, act: String): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, code,
            Intent(ctx, CallActionReceiver::class.java).setAction(act),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    /**
     * Gelen arama bildirimi özel düzeni (kayan/açılır ve genişlemiş görünüm): Reddet kırmızı, Cevapla yeşil,
     * beyaz yazı + ikon. Standart aksiyon düğmeleri bazı arayüzlerde (ColorOS) düşük kontrastlı kaldığı için
     * düğmeler RemoteViews içinde çizilir.
     */
    private fun incomingRemoteViews(ctx: Context, title: String): RemoteViews =
        RemoteViews(ctx.packageName, R.layout.notification_incoming_call).apply {
            setTextViewText(R.id.notif_title, title)
            setTextViewText(R.id.notif_text, str(R.string.incoming_call))
            setTextViewText(R.id.btn_decline, str(R.string.decline))
            setTextViewText(R.id.btn_answer, str(R.string.answer))
            setOnClickPendingIntent(R.id.btn_decline, actionIntent(ctx, 1, ACTION_DECLINE))
            setOnClickPendingIntent(R.id.btn_answer, actionIntent(ctx, 2, ACTION_ANSWER))
        }

    private fun action(
        ctx: Context, code: Int, act: String, title: String, icon: Int,
        titleColor: Int? = null
    ): Notification.Action {
        val pi = actionIntent(ctx, code, act)
        // Yüksek kontrast: renkli + kalın yazı (renk verilmezse sistem varsayılanı).
        val label: CharSequence = if (titleColor == null) title else SpannableString(title).apply {
            setSpan(ForegroundColorSpan(titleColor), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(StyleSpan(Typeface.BOLD), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return Notification.Action.Builder(Icon.createWithResource(ctx, icon), label, pi).build()
    }

    /**
     * Sistem (Telecom) kendi cevapsız arama bildirimini de gösterir; varsayılan telefon uygulaması
     * olarak onu kaldırırız ki kilit ekranında aynı çağrı için çift bildirim oluşmasın.
     * Telecom bildirimi çağrı kaydı yazıldıktan sonra yayınladığı için birkaç kez denenir.
     */
    private fun cancelSystemMissed(ctx: Context) {
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        longArrayOf(0L, 800L, 2000L, 4500L).forEach { delayMs ->
            handler.postDelayed({
                try {
                    ctx.getSystemService(TelecomManager::class.java)?.cancelMissedCallsNotification()
                } catch (e: Exception) {
                    // varsayılan telefon uygulaması değilsek / ROM kısıtı: sessizce geç
                }
            }, delayMs)
        }
    }

    /**
     * Cevapsız arama bildirimlerini kesin olarak temizler: uygulamanın kendi bildirimleri (numara başına
     * kimlikler), grup özeti, kanalı cevapsız aramalar olan her bildirim ve sistemin (Telecom) bildirimi.
     * Uygulama açıldığında / Aramalar sekmesi görününce / cevapsız bildirimine dokunulunca çağrılır.
     */
    fun clearMissed(ctx: Context) {
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            try {
                nm.activeNotifications.forEach { sbn ->
                    val inRange = sbn.id in MISSED_BASE_ID until MISSED_BASE_ID + 0x1000
                    if (inRange || sbn.notification.channelId == CH_MISSED || sbn.id == MISSED_SUMMARY_ID) {
                        nm.cancel(sbn.tag, sbn.id)
                    }
                }
            } catch (e: Exception) {
            }
            nm.cancel(MISSED_SUMMARY_ID)
            try {
                ctx.getSystemService(TelecomManager::class.java)?.cancelMissedCallsNotification()
            } catch (e: Exception) {
                // varsayılan telefon uygulaması değilsek: sessizce geç
            }
        } catch (e: Exception) {
        }
    }

    /**
     * Kilit ekranında içerik gizliyken (ColorOS gibi arayüzlerde "1 bildirim" yazısının çıktığı durum)
     * gösterilecek herkese açık sürüm: "X cevapsız".
     */
    private fun missedPublic(ctx: Context, countText: String): Notification =
        Notification.Builder(ctx, CH_MISSED)
            .setSmallIcon(android.R.drawable.sym_call_missed)
            .setContentTitle(countText)
            .setContentText(str(R.string.missed_call))
            .build()

    /**
     * Cevapsız arama bildirimi. Dokunulunca MainActivity açılır; PendingIntent'teki Intent,
     * Aramalar sekmesine geçme bilgisini ve arayan numara / çağrı zamanını taşır.
     */
    fun showMissed(ctx: Context, number: String, name: String, time: Long) {
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            run {
                nm.createNotificationChannel(
                    NotificationChannel(CH_MISSED, str(R.string.missed_calls), NotificationManager.IMPORTANCE_DEFAULT).apply {
                        lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    }
                )
            }
            val id = MISSED_BASE_ID + (number.hashCode() and 0x0FFF)
            // Birikmiş cevapsız bildirimler (bu numaranınki yerine geçeceği için sayılmaz) + yenisi.
            val others = try {
                nm.activeNotifications.filter { it.id != id && it.id in MISSED_BASE_ID until MISSED_BASE_ID + 0x1000 }
            } catch (e: Exception) {
                emptyList()
            }
            val total = others.size + 1
            val countText = str(R.string.missed_calls_x, total)
            val intent = Intent(ctx, MainActivity::class.java)
                .setAction(RecentsTarget.ACTION_OPEN_RECENTS)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                .putExtra(RecentsTarget.EXTRA_OPEN_RECENTS, true)
                .putExtra(RecentsTarget.EXTRA_NUMBER, number)
                .putExtra(RecentsTarget.EXTRA_TIME, time)
            val pi = PendingIntent.getActivity(
                ctx, id, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val title = name.ifBlank { number }.ifBlank { str(R.string.unknown_number) }
            val clock = java.text.SimpleDateFormat("HH:mm", com.mb.contact.app.uiLocale()).format(java.util.Date(time))
            val n = Notification.Builder(ctx, CH_MISSED)
                .setSmallIcon(android.R.drawable.sym_call_missed)
                .setContentTitle(title)
                .setContentText(str(R.string.missed_call_x, clock))
                // Kilit ekranında "1 bildirim" yerine "X cevapsız" görünsün.
                .setSubText(countText)
                .setPublicVersion(missedPublic(ctx, countText))
                .setGroup(MISSED_GROUP)
                .setWhen(time)
                .setShowWhen(true)
                .setAutoCancel(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(pi)
                .build()
            nm.notify(id, n)
            // Diğer birikmiş cevapsız bildirimlerin sayacını güncelle (yeniden uyarmadan).
            others.forEach { sbn ->
                try {
                    nm.notify(
                        sbn.id,
                        Notification.Builder.recoverBuilder(ctx, sbn.notification)
                            .setSubText(countText)
                            .setPublicVersion(missedPublic(ctx, countText))
                            .setOnlyAlertOnce(true)
                            .build()
                    )
                } catch (e: Exception) {
                }
            }
            // Birden fazlaysa grup özeti de "X cevapsız" yazar; tek bildirimde özet kaldırılır.
            if (total > 1) {
                val openAll = PendingIntent.getActivity(
                    ctx, MISSED_SUMMARY_ID,
                    Intent(ctx, MainActivity::class.java)
                        .setAction(RecentsTarget.ACTION_OPEN_RECENTS)
                        .addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP
                        )
                        .putExtra(RecentsTarget.EXTRA_OPEN_RECENTS, true),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                nm.notify(
                    MISSED_SUMMARY_ID,
                    Notification.Builder(ctx, CH_MISSED)
                        .setSmallIcon(android.R.drawable.sym_call_missed)
                        .setContentTitle(countText)
                        .setContentText(str(R.string.missed_calls))
                        .setGroup(MISSED_GROUP)
                        .setPublicVersion(missedPublic(ctx, countText))
                        .setGroupSummary(true)
                        .setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
                        .setAutoCancel(true)
                        .setVisibility(Notification.VISIBILITY_PUBLIC)
                        .setContentIntent(openAll)
                        .build()
                )
            } else {
                nm.cancel(MISSED_SUMMARY_ID)
            }
            cancelSystemMissed(ctx.applicationContext)
        } catch (e: Exception) {
            // bildirim izni yok / ROM kısıtı: sessizce geç
        }
    }

    fun update(ctx: Context, ui: CallUiState) {
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            latestUi = ui
            // Ada açılırken gelen yinelenen güncellemeler (fotoğraf, ayrıntı değişimi) animasyonu
            // takıyordu: yalnızca fotoğraf konur, gerisi açılış bitince yapılır.
            if (ui.phase == CallPhase.RINGING && CallIsland.isOpening && ringOnActiveScreen == true &&
                !hidden && !callScreenVisible
            ) {
                ui.party.photoUri?.let { cachedPhoto(it) }?.let { CallIsland.setPhoto(it) }
                val app = ctx.applicationContext
                CallIsland.runAfterOpen { latestUi?.let { update(app, it) } }
                return
            }
            if (ui.phase != CallPhase.RINGING) {
                CallOverlay.dismiss()
                // Sabit duran çalma bildirimi güncellenmez, kaldırılır; görüşme bildirimi ayrıca gönderilir.
                if (ringOnActiveScreen != null) nm.cancel(ID)
                ringOnActiveScreen = null
                hidden = false
                headsUpPosted = false
                val inCall = ui.phase == CallPhase.ACTIVE || ui.phase == CallPhase.HOLDING
                val capsule = inCall && islandSession && !callScreenVisible && Settings.canDrawOverlays(ctx) &&
                    CallIsland.showActive(ctx, ui)
                if (!capsule) CallIsland.dismiss()
                if (ui.phase == CallPhase.NONE || ui.phase == CallPhase.ENDING) islandSession = false
            } else if (ringOnActiveScreen == null) ringOnActiveScreen = !alwaysFullScreen && isScreenInUse(ctx)
            if (ui.phase == CallPhase.NONE) {
                nm.cancel(ID)
                return
            }
            ensureChannels(nm)

            val open = PendingIntent.getActivity(
                ctx, 0, callActivityIntent(ctx),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val title = ui.party.name.ifBlank { str(R.string.call) }

            val n = if (ui.phase == CallPhase.RINGING) {
                // Kişi kartında fotoğraf varsa largeIcon; yoksa / yüklenemezse görsel eklenmez.
                val photoUri = ui.party.photoUri?.takeIf { it.isNotBlank() }
                val photo = photoUri?.let { u ->
                    cachedPhoto(u).also { if (it == null) loadPhotoAsync(ctx.applicationContext, u) }
                }
                val onScreen = ringOnActiveScreen == true
                val canOverlay = Settings.canDrawOverlays(ctx)
                val cardWanted = onScreen && canOverlay && !hidden && !callScreenVisible
                // Ada açıksa kayan kartın yerini alır; ada açılamazsa karta, o da olmazsa bildirime düşülür.
                val island = cardWanted && dynamicIsland && CallIsland.showRinging(ctx, ui, photo)
                if (island) islandSession = true else CallIsland.dismiss()
                val overlay = island || (cardWanted && CallOverlay.show(ctx, ui))
                if (island || !overlay) CallOverlay.dismiss()
                // Kart yoksa bildirim ekranda sabit kalmalı.
                val headsUp = onScreen && !overlay && !hidden && !callScreenVisible
                if (headsUpPosted && !headsUp) nm.cancel(ID)
                headsUpPosted = headsUp
                val content = if (onScreen && hidden && canOverlay) {
                    PendingIntent.getActivity(
                        ctx, 6,
                        Intent(ctx, ShowCallCardActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                } else open
                Notification.Builder(ctx, if (headsUp) CH_INCOMING else CH_INCOMING_LOCKED)
                    .apply { if (photo != null) setLargeIcon(photo) }
                    .setSmallIcon(android.R.drawable.sym_action_call)
                    .setContentTitle(title)
                    .setContentText(str(R.string.incoming_call))
                    .setCategory(Notification.CATEGORY_CALL)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setContentIntent(content)
                    // Kullanıcı bildirimi silerse sessizce geri konur; çağrı reddedilmez.
                    .setDeleteIntent(actionIntent(ctx, 4, ACTION_DISMISSED))
                    // Kapalı/kilitliyken tam ekran arama açılır. Ekran açıkken aynı niyet sistemin kayan
                    // bildirimi birkaç saniye sonra kapatmayıp ekranda tutmasını sağlar.
                    .apply { if (!onScreen || headsUp) setFullScreenIntent(open, true) }
                    // Düğmeler standart aksiyon yerine özel düzende (kırmızı / yeşil, beyaz yazı).
                    .setStyle(Notification.DecoratedCustomViewStyle())
                    .setCustomContentView(incomingRemoteViews(ctx, title))
                    .setCustomHeadsUpContentView(incomingRemoteViews(ctx, title))
                    .build()
            } else {
                val text = when (ui.phase) {
                    CallPhase.DIALING, CallPhase.SELECT_ACCOUNT -> str(R.string.calling)
                    CallPhase.HOLDING -> str(R.string.on_hold)
                    CallPhase.ENDING -> str(R.string.call_ended)
                    else -> str(R.string.call_in_progress)
                }
                Notification.Builder(ctx, CH_ONGOING)
                    .setSmallIcon(android.R.drawable.stat_sys_phone_call)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setCategory(Notification.CATEGORY_CALL)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setContentIntent(open)
                    .apply {
                        if (ui.phase == CallPhase.ACTIVE && ui.connectTimeMillis > 0L) {
                            setShowWhen(true)
                            setWhen(ui.connectTimeMillis)
                            setUsesChronometer(true)
                        }
                    }
                    .addAction(action(ctx, 3, ACTION_HANGUP, str(R.string.hang_up), android.R.drawable.ic_menu_close_clear_cancel))
                    .build()
            }
            nm.notify(ID, n)
        } catch (e: Exception) {
            // bildirim izni yok / ROM kısıtı: sessizce geç
        }
    }
}
