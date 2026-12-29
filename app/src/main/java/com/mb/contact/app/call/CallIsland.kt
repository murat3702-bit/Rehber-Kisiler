package com.mb.contact.app.call

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RenderEffect
import android.graphics.Shader
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.telecom.CallAudioState
import android.view.ContextThemeWrapper
import android.view.Display
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import com.mb.contact.app.R
import com.mb.contact.app.str
import com.mb.contact.app.uiLocale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * "Dynamic Island" tarzı arama adası. Akış:
 * nokta → (yaylanarak) gelen arama kapsülü → yanıtlanınca geniş aktif arama → 3 sn sonra küçük ada;
 * kapanışta ters yönde daralır. "Diğer uygulamaların üzerinde göster" izni gerekir.
 * Ne zaman gösterileceğine [CallNotifier] karar verir. Yalnızca ana iş parçacığında kullanılır.
 */
object CallIsland {

    private enum class Mode { RINGING, EXPANDED, COMPACT }

    private var view: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var animator: ValueAnimator? = null
    private var mode = Mode.RINGING
    /** Kapanış animasyonundakiler dahil ekrandaki tüm pencereler. */
    private val attached = HashSet<View>()
    private val handler = Handler(Looper.getMainLooper())
    private var collapse: Runnable? = null
    private var lastUi: CallUiState? = null

    private const val DOT = 28
    /** Durum çubuğunun altında kalan, içeriğin ve dokunmanın bulunduğu satır yükseklikleri. */
    private const val TALL_ROW = 54
    private const val COMPACT_ROW = 28
    private const val COMPACT_WIDTH = 200
    private const val MAX_WIDTH = 320
    private const val TOP = 4
    /** Her iki yandan bırakılan en az boşluk ve kamera ile ada arasındaki pay. */
    private const val MIN_SIDE = 48
    private const val CAMERA_GAP = 6
    private const val OPEN_MS = 650L
    private const val OPEN_FADE_MS = 180L
    private const val START_WIDTH = 110
    private const val START_HEIGHT = 34
    private const val MORPH_MS = 300L
    private const val CLOSE_MS = 260L
    private const val EXPANDED_HOLD_MS = 3_000L
    private const val BLUR_DP = 8

    /** Açılış: hızlı büyür, hedefi hafifçe aşıp oturur (videodaki yaylanma). */
    private val openCurve = PathInterpolator(0.35f, 0.1f, 0.15f, 1f)
    private val morphCurve = PathInterpolator(0.4f, 0f, 0.2f, 1f)
    private val closeCurve = PathInterpolator(0.4f, 0f, 0.6f, 1f)

    val isShowing get() = view != null

    fun showRinging(context: Context, ui: CallUiState, photo: Bitmap?): Boolean = show(context, ui, Mode.RINGING) { card ->
        val name = displayName(ui)
        card.tag = name
        val image = card.findViewById<ImageView>(R.id.island_photo)
        val initial = card.findViewById<TextView>(R.id.island_initial)
        image.setImageBitmap(photo)
        image.visibility = if (photo != null) View.VISIBLE else View.GONE
        initial.text = initialOf(name)
        initial.visibility = if (photo == null) View.VISIBLE else View.GONE
    }

    private fun displayName(ui: CallUiState) = ui.party.name.ifBlank { str(R.string.unknown_number) }

    /** Fotoğraf yoksa baş harf; numara arayanlarda "#". */
    private fun initialOf(name: String) =
        name.trim().take(1).let { if (it.firstOrNull()?.isLetter() == true) it.uppercase(uiLocale()) else "#" }

    /** Yanıtlanır yanıtlanmaz geniş aktif arama; süre dolunca veya yeniden açılışta küçük ada. */
    fun showActive(context: Context, ui: CallUiState): Boolean {
        val target = when {
            view == null -> Mode.COMPACT
            mode == Mode.RINGING -> Mode.EXPANDED
            else -> mode
        }
        val shown = show(context, ui, target) {}
        if (shown && target == Mode.EXPANDED && collapse == null) {
            val task = Runnable {
                collapse = null
                val latest = lastUi
                if (view != null && latest != null && mode == Mode.EXPANDED) show(context, latest, Mode.COMPACT) {}
            }
            collapse = task
            handler.postDelayed(task, EXPANDED_HOLD_MS)
        }
        return shown
    }

    /** [animate] false: pencereler hemen kaldırılır (servis kapanışı). */
    fun dismiss(animate: Boolean = true) {
        cancelCollapse()
        animator?.cancel()
        animator = null
        val card = view
        val lp = params
        view = null
        params = null
        lastUi = null
        if (!animate) {
            attached.toList().forEach(::remove)
            return
        }
        if (card == null || lp == null) return
        // Önce içerik bulanıp solar, sonra kapsül noktaya daralır.
        panels(card).forEach { it.animate().cancel(); it.animate().alpha(0f).setDuration(90).start() }
        val dot = px(card.context, DOT)
        animator = resize(card, lp, dot, dot, CLOSE_MS, closeCurve, { t -> card.alpha = min(1f, (1f - t) * 4f) }) {
            remove(card)
        }
        // Animasyon bitiş çağrısı gelmese bile pencere kalmasın.
        handler.postDelayed({ remove(card) }, CLOSE_MS * 3)
    }

    private fun cancelCollapse() {
        collapse?.let { handler.removeCallbacks(it) }
        collapse = null
    }

    private fun show(context: Context, ui: CallUiState, target: Mode, bind: (View) -> Unit): Boolean = try {
        val app = context.applicationContext
        val existing = view
        val card = existing ?: create(app)
        lastUi = ui
        if (target != Mode.EXPANDED) cancelCollapse()
        bind(card)
        render(card, ui, target)
        // Gelen arama ile geniş aktif arama aynı boyuttadır: içerik videodaki gibi anında değişir.
        if (existing != null && mode != Mode.COMPACT && target != Mode.COMPACT) mode = target
        if (existing == null || mode != target) {
            val opening = existing == null
            mode = target
            animator?.cancel()
            val place = placement(app)
            val width = min(place.width, if (target == Mode.COMPACT) px(app, COMPACT_WIDTH) else place.width)
            val height = place.contentTop + px(app, if (target == Mode.COMPACT) COMPACT_ROW else TALL_ROW)
            // İçerik durum çubuğunun altında durur: çubuk üstte çizilir ve oradaki dokunuşları alır.
            panels(card).forEach { it.setPadding(0, place.contentTop, 0, 0) }
            val lp = params ?: layoutParams(px(app, START_WIDTH), px(app, START_HEIGHT), place.y)
            if (opening) {
                // Videodaki gibi ortadaki küçük bir kapsülden, belirerek büyür.
                val host = FrameLayout(card.context)
                host.addView(card, FrameLayout.LayoutParams(lp.width, lp.height, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
                app.getSystemService(WindowManager::class.java).addView(host, lp)
                attached.add(card)
                view = card
                params = lp
                card.alpha = 0f
                card.animate().alpha(1f).setDuration(OPEN_FADE_MS).start()
            }
            val panel = card.findViewById<View>(if (target == Mode.COMPACT) R.id.island_active else R.id.island_ringing)
            panels(card).forEach { it.animate().cancel() }
            panel.visibility = View.VISIBLE
            panels(card).filter { it !== panel }.forEach { it.visibility = View.GONE }
            reveal(panel, 0f)
            animator = resize(
                card, lp, width, height,
                if (opening) OPEN_MS else MORPH_MS,
                if (opening) openCurve else morphCurve,
                // İçerik gecikmeli yerleşir: başta görünmez, kapsül genişlerken netleşerek gelir.
                { t -> reveal(panel, ((t - 0.2f) / 0.8f).coerceIn(0f, 1f)) }
            ) { reveal(panel, 1f) }
        }
        true
    } catch (e: Exception) {
        dismiss(animate = false)
        false
    }

    private fun panels(card: View) = listOf<View>(
        card.findViewById(R.id.island_ringing),
        card.findViewById(R.id.island_active)
    )

    private fun reveal(panel: View, p: Float) {
        panel.alpha = p
        panel.scaleX = 0.9f + 0.1f * p
        panel.scaleY = 0.9f + 0.1f * p
        val radius = (1f - p) * px(panel.context, BLUR_DP)
        panel.setRenderEffect(
            if (radius >= 0.5f) RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL) else null
        )
    }

    /** Ayrı durumdaki metin ve düğmeleri günceller (pencere boyutuna dokunmaz). */
    private fun render(card: View, ui: CallUiState, target: Mode) {
        val ringing = target == Mode.RINGING
        val running = ui.phase == CallPhase.ACTIVE && ui.connectTimeMillis > 0L
        val holding = ui.phase == CallPhase.HOLDING
        val base = SystemClock.elapsedRealtime() - (System.currentTimeMillis() - ui.connectTimeMillis)

        val name = displayName(ui)
        card.findViewById<TextView>(R.id.island_name).text = name
        if (!ringing && card.tag != name) {
            // Çağrı bekletmeden geri dönüldü: önceki arayanın fotoğrafı kalmasın.
            card.findViewById<View>(R.id.island_photo).visibility = View.GONE
            card.findViewById<TextView>(R.id.island_initial).apply {
                text = initialOf(name)
                visibility = View.VISIBLE
            }
        }

        val label = card.findViewById<TextView>(R.id.island_label)
        label.text = if (holding) str(R.string.on_hold) else str(R.string.incoming_call)
        label.visibility = if (ringing || holding) View.VISIBLE else View.GONE
        timer(card.findViewById(R.id.island_call_timer), !ringing && running, base)
        timer(card.findViewById(R.id.island_timer), target == Mode.COMPACT && running, base)

        card.findViewById<View>(R.id.island_answer).visibility = if (ringing) View.VISIBLE else View.GONE
        card.findViewById<View>(R.id.island_decline).contentDescription =
            str(if (ringing) R.string.decline else R.string.hang_up)
        val speaker = card.findViewById<ImageView>(R.id.island_speaker)
        val speakerOn = ui.route == CallAudioState.ROUTE_SPEAKER
        speaker.visibility = if (ringing) View.GONE else View.VISIBLE
        speaker.backgroundTintList = ColorStateList.valueOf(if (speakerOn) Color.WHITE else Color.TRANSPARENT)
        speaker.imageTintList = ColorStateList.valueOf(if (speakerOn) Color.BLACK else Color.WHITE)
        speaker.contentDescription = str(if (speakerOn) R.string.speaker_on else R.string.speaker_off)

        val status = card.findViewById<TextView>(R.id.island_status)
        status.text = if (holding) str(R.string.on_hold) else str(R.string.call_in_progress)
        status.visibility = if (running) View.GONE else View.VISIBLE
        val wave = card.findViewById<FrameLayout>(R.id.island_wave)
        wave.visibility = if (running) View.VISIBLE else View.GONE
        // Dalga yalnızca küçük ada görünürken çizilir.
        (wave.getChildAt(0) as? WaveView)?.running = running && target == Mode.COMPACT
    }

    private fun timer(view: Chronometer, show: Boolean, base: Long) {
        view.stop()
        view.visibility = if (show) View.VISIBLE else View.GONE
        if (show) {
            view.base = base
            view.start()
        }
    }

    private fun resize(
        card: View,
        lp: WindowManager.LayoutParams,
        width: Int,
        height: Int,
        millis: Long,
        curve: PathInterpolator,
        frame: (Float) -> Unit,
        end: () -> Unit
    ): ValueAnimator {
        // Pencere her karede yeniden boyutlanırsa kayma/titreme olur; bu yüzden pencere bir kez
        // büyük boyuta alınır, ortalanmış kapsül onun içinde büyür ya da küçülür.
        val fromW = card.layoutParams.width
        val fromH = card.layoutParams.height
        resizeWindow(card, lp, maxOf(fromW, width), maxOf(fromH, height))
        // Açılışta en ve boy birlikte büyür; küçülürken boy biraz daha erken oturur.
        val heightSpeed = if (millis == OPEN_MS) 1f else 1.5f
        return ValueAnimator.ofFloat(0f, 1f).apply {
            duration = millis
            interpolator = curve
            addUpdateListener {
                if (card !in attached) return@addUpdateListener
                val t = it.animatedValue as Float
                val size = card.layoutParams
                size.width = (fromW + (width - fromW) * t).roundToInt()
                size.height = (fromH + (height - fromH) * min(1f, t * heightSpeed)).roundToInt()
                card.layoutParams = size
                frame(t.coerceIn(0f, 1f))
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    // Boşta kalan şeffaf alan dokunuşları engellemesin.
                    if (card in attached) resizeWindow(card, lp, card.layoutParams.width, card.layoutParams.height)
                    end()
                }
            })
            start()
        }
    }

    private fun resizeWindow(card: View, lp: WindowManager.LayoutParams, width: Int, height: Int) {
        lp.width = width
        lp.height = height
        try {
            card.context.applicationContext.getSystemService(WindowManager::class.java)
                .updateViewLayout(card.parent as View, lp)
        } catch (e: Exception) {
        }
    }

    private fun remove(card: View) {
        if (!attached.remove(card)) return
        try {
            card.findViewById<Chronometer>(R.id.island_timer).stop()
            card.findViewById<Chronometer>(R.id.island_call_timer).stop()
            (card.findViewById<FrameLayout>(R.id.island_wave).getChildAt(0) as? WaveView)?.running = false
            card.context.applicationContext.getSystemService(WindowManager::class.java).removeViewImmediate(card.parent as View)
        } catch (e: Exception) {
        }
    }

    private class Placement(val width: Int, val y: Int, val contentTop: Int)

    /**
     * Ada ekranın en üstünde ve ortadadır; sağdan ve soldan eşit daraltılarak kamera deliğinin
     * dışında kalır. Kamera ortadaysa adanın tamamı kameranın altına iner.
     */
    private fun placement(app: Context): Placement {
        val screen = app.resources.displayMetrics.widthPixels
        val cutout = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)?.cutout
        var side = px(app, MIN_SIDE)
        var below = 0
        cutout?.boundingRects?.forEach { r ->
            if (r.top > px(app, 24)) return@forEach
            when {
                r.right <= screen / 2 -> side = maxOf(side, r.right + px(app, CAMERA_GAP))
                r.left >= screen / 2 -> side = maxOf(side, screen - r.left + px(app, CAMERA_GAP))
                else -> below = maxOf(below, r.bottom)
            }
        }
        val id = app.resources.getIdentifier("status_bar_height", "dimen", "android")
        val statusBar = maxOf(if (id > 0) app.resources.getDimensionPixelSize(id) else 0, cutout?.safeInsetTop ?: 0)
        val y = if (below > 0) below + px(app, TOP) else px(app, TOP)
        return Placement(min(screen - 2 * side, px(app, MAX_WIDTH)), y, maxOf(0, statusBar - y))
    }

    /** Pencere üst ortaya sabitlenir: genişleme tam ortadan iki yana eşit olur. */
    private fun layoutParams(width: Int, height: Int, top: Int) = WindowManager.LayoutParams(
        width,
        height,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        fitInsetsTypes = 0
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        y = top
    }

    private fun create(app: Context): View {
        val themed = ContextThemeWrapper(app, android.R.style.Theme_DeviceDefault)
        val root = LayoutInflater.from(themed).inflate(R.layout.overlay_call_island, null)
        root.clipToOutline = true
        root.findViewById<View>(R.id.island_photo).clipToOutline = true
        root.findViewById<FrameLayout>(R.id.island_wave).addView(
            WaveView(themed),
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        root.findViewById<View>(R.id.island_decline).setOnClickListener {
            if (mode == Mode.RINGING) CallManager.decline() else CallManager.hangUp()
        }
        root.findViewById<View>(R.id.island_answer).apply {
            contentDescription = str(R.string.answer)
            // Tam ekran açılmaz: ada aktif aramaya dönüşür.
            setOnClickListener { CallManager.answer() }
        }
        root.findViewById<View>(R.id.island_speaker).setOnClickListener { CallManager.toggleSpeaker() }
        // Dokunmak tam arama ekranını açar; yukarı kaydırmak gizler (çağrı sürer).
        val hideDistance = 24f * app.resources.displayMetrics.density
        var downY = 0f
        root.setOnClickListener { CallManager.launchCallUi() }
        root.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> downY = event.rawY
                MotionEvent.ACTION_UP -> {
                    val dy: Float = event.rawY - downY
                    if (dy < -hideDistance) CallNotifier.hideIsland(app)
                    else if (abs(dy) < hideDistance / 2) v.performClick()
                }
            }
            true
        }
        return root
    }

    private fun px(context: Context, dp: Int) = (dp * context.resources.displayMetrics.density).roundToInt()

    /** Süs amaçlı ses dalgası (gerçek ses düzeyini ölçmez). */
    private class WaveView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF9F0A") }

        var running = false
            set(value) {
                field = value
                invalidate()
            }

        override fun onDraw(canvas: Canvas) {
            val bars = 9
            val step = width / bars.toFloat()
            val time = SystemClock.uptimeMillis() / 130.0
            for (i in 0 until bars) {
                val level = if (running) 0.25f + 0.75f * abs(sin(time + i * 0.9)).toFloat() else 0.25f
                val half = height * level / 2f
                val left = i * step + step * 0.25f
                canvas.drawRoundRect(left, height / 2f - half, left + step * 0.5f, height / 2f + half, step, step, paint)
            }
            if (running) postInvalidateDelayed(50)
        }
    }
}
