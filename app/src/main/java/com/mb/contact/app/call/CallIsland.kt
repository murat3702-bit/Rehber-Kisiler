package com.mb.contact.app.call

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.Chronometer
import android.widget.ImageView
import android.widget.TextView
import com.mb.contact.app.R
import com.mb.contact.app.str
import com.mb.contact.app.uiLocale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * "Dynamic Island" tarzı arama adası: üst ortada noktadan kapsüle genişler; çağrı açılınca küçük
 * aktif arama kapsülüne daralır. "Diğer uygulamaların üzerinde göster" izni gerekir.
 * Ne zaman gösterileceğine [CallNotifier] karar verir. Yalnızca ana iş parçacığında kullanılır.
 */
object CallIsland {

    private var view: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var animator: ValueAnimator? = null
    private var ringing = true
    /** Kapanış animasyonundakiler dahil ekrandaki tüm pencereler. */
    private val attached = HashSet<View>()

    private const val DOT = 28
    private const val RING_HEIGHT = 76
    private const val ACTIVE_WIDTH = 150
    private const val ACTIVE_HEIGHT = 40

    val isShowing get() = view != null

    fun showRinging(context: Context, ui: CallUiState, photo: Bitmap?): Boolean = show(context, true) { card ->
        val name = ui.party.name.ifBlank { str(R.string.unknown_number) }
        card.findViewById<TextView>(R.id.island_label).text = str(R.string.incoming_call)
        card.findViewById<TextView>(R.id.island_name).text = name
        val image = card.findViewById<ImageView>(R.id.island_photo)
        val initial = card.findViewById<TextView>(R.id.island_initial)
        image.setImageBitmap(photo)
        image.visibility = if (photo != null) View.VISIBLE else View.GONE
        // Fotoğraf yoksa baş harf; numara arayanlarda "#".
        initial.text = name.trim().take(1).let { if (it.firstOrNull()?.isLetter() == true) it.uppercase(uiLocale()) else "#" }
        initial.visibility = if (photo == null) View.VISIBLE else View.GONE
    }

    fun showActive(context: Context, ui: CallUiState): Boolean = show(context, false) { card ->
        val timer = card.findViewById<Chronometer>(R.id.island_timer)
        val status = card.findViewById<TextView>(R.id.island_status)
        val running = ui.phase == CallPhase.ACTIVE && ui.connectTimeMillis > 0L
        timer.stop()
        if (running) {
            timer.base = SystemClock.elapsedRealtime() - (System.currentTimeMillis() - ui.connectTimeMillis)
            timer.start()
        }
        timer.visibility = if (running) View.VISIBLE else View.GONE
        status.text = if (ui.phase == CallPhase.HOLDING) str(R.string.on_hold) else str(R.string.call_in_progress)
        status.visibility = if (running) View.GONE else View.VISIBLE
    }

    /** [animate] false: pencereler hemen kaldırılır (servis kapanışı). */
    fun dismiss(animate: Boolean = true) {
        animator?.cancel()
        animator = null
        val card = view
        val lp = params
        view = null
        params = null
        if (!animate) {
            attached.toList().forEach(::remove)
            return
        }
        if (card == null || lp == null) return
        card.findViewById<View>(R.id.island_ringing).apply { animate().cancel(); alpha = 0f }
        card.findViewById<View>(R.id.island_active).apply { animate().cancel(); alpha = 0f }
        val dot = px(card.context, DOT)
        resize(card, lp, dot, dot) { remove(card) }
    }

    private fun show(context: Context, isRinging: Boolean, bind: (View) -> Unit): Boolean = try {
        val app = context.applicationContext
        val wm = app.getSystemService(WindowManager::class.java)
        val existing = view
        val card = existing ?: create(app)
        bind(card)
        val screen = app.resources.displayMetrics.widthPixels
        val width = if (isRinging) min(screen - px(app, 24), px(app, 380)) else px(app, ACTIVE_WIDTH)
        val height = px(app, if (isRinging) RING_HEIGHT else ACTIVE_HEIGHT)
        if (existing == null || ringing != isRinging) {
            ringing = isRinging
            val ringPanel = card.findViewById<View>(R.id.island_ringing)
            val activePanel = card.findViewById<View>(R.id.island_active)
            // İçerik hedef genişlikte sabit kalır; pencere genişlerken yeniden dizilmez.
            ringPanel.layoutParams = ringPanel.layoutParams.apply { this.width = min(screen - px(app, 24), px(app, 380)) }
            ringPanel.visibility = if (isRinging) View.VISIBLE else View.GONE
            activePanel.visibility = if (isRinging) View.GONE else View.VISIBLE
            val panel = if (isRinging) ringPanel else activePanel
            panel.alpha = 0f
            val lp = params ?: layoutParams(px(app, DOT), px(app, 6))
            if (existing == null) {
                wm.addView(card, lp)
                attached.add(card)
                view = card
                params = lp
            }
            animator?.cancel()
            animator = resize(card, lp, width, height) { panel.alpha = 1f }
            panel.animate().alpha(1f).setStartDelay(180).setDuration(140).start()
        }
        true
    } catch (e: Exception) {
        dismiss(animate = false)
        false
    }

    private fun resize(card: View, lp: WindowManager.LayoutParams, width: Int, height: Int, end: () -> Unit): ValueAnimator {
        val wm = card.context.applicationContext.getSystemService(WindowManager::class.java)
        val fromW = lp.width
        val fromH = lp.height
        return ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 320L
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener {
                if (card !in attached) return@addUpdateListener
                val t = it.animatedValue as Float
                lp.width = (fromW + (width - fromW) * t).roundToInt()
                // Yükseklik daha erken oturur: görünen hareket yatay genişleme/daralmadır.
                lp.height = (fromH + (height - fromH) * min(1f, t * 2f)).roundToInt()
                try {
                    wm.updateViewLayout(card, lp)
                } catch (e: Exception) {
                }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) = end()
            })
            start()
        }
    }

    private fun remove(card: View) {
        if (!attached.remove(card)) return
        try {
            card.findViewById<Chronometer>(R.id.island_timer).stop()
            card.context.applicationContext.getSystemService(WindowManager::class.java).removeViewImmediate(card)
        } catch (e: Exception) {
        }
    }

    private fun layoutParams(dot: Int, top: Int) = WindowManager.LayoutParams(
        dot,
        dot,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        // Ada, durum çubuğunun ve kamera çentiğinin ALTINDAN başlar (ör. sol üstteki delik kamera).
        fitInsetsTypes = WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()
        y = top
    }

    private fun create(app: Context): View {
        val themed = ContextThemeWrapper(app, android.R.style.Theme_DeviceDefault)
        val root = LayoutInflater.from(themed).inflate(R.layout.overlay_call_island, null)
        root.clipToOutline = true
        root.findViewById<View>(R.id.island_photo).clipToOutline = true
        root.findViewById<View>(R.id.island_decline).apply {
            contentDescription = str(R.string.decline)
            setOnClickListener { CallManager.decline() }
        }
        root.findViewById<View>(R.id.island_answer).apply {
            contentDescription = str(R.string.answer)
            // Tam ekran açılmaz: ada aktif arama kapsülüne küçülür.
            setOnClickListener { CallManager.answer() }
        }
        // Dokunmak tam arama ekranını açar; yukarı kaydırmak gizler (çağrı sürer).
        val hideDistance = 24f * app.resources.displayMetrics.density
        var downY = 0f
        root.setOnClickListener { CallManager.launchCallUi() }
        root.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> downY = event.rawY
                MotionEvent.ACTION_UP -> {
                    val dy = event.rawY - downY
                    if (dy < -hideDistance) CallNotifier.hideIsland(app)
                    else if (abs(dy) < hideDistance / 2) v.performClick()
                }
            }
            true
        }
        return root
    }

    private fun px(context: Context, dp: Int) = (dp * context.resources.displayMetrics.density).roundToInt()
}
