package com.mb.contact.app.call

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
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
import android.view.ViewOutlineProvider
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
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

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

    /* Oranlar referans videodan ölçüldü: genişlikler ekran genişliğine, boylar dp'ye çevrildi. */
    private const val EXPANDED_WIDTH = 0.92f
    private const val SMALL_WIDTH = 0.60f
    private const val START_WIDTH = 0.31f
    private const val TALL = 75
    private const val SHORT = 32
    private const val MAX_WIDTH = 380
    private const val GAP = 2
    private const val OPEN_MS = 950L
    /** Pencere ilk kez çizilirken geçen kareler sayılmaz. */
    private const val OPEN_SKIP_FRAMES = 2
    /** Takılan bir karede animasyon ileri atlamasın diye tek karede en çok bu kadar ilerlenir. */
    private const val OPEN_MAX_STEP_MS = 20L
    /** Açılış yayının sönüm oranı ve açısal frekansı (rad/sn): referans videoya uydurulmuştur. */
    private const val SPRING_DAMPING = 0.765f
    private const val SPRING_FREQUENCY = 8.13f
    private const val OPEN_HEADROOM = 1.03f
    private const val CORNER = 38
    private const val OPENING_TIMEOUT_MS = 2_000L
    private const val OPEN_FADE_MS = 60L
    private const val MORPH_MS = 550L
    private const val CLOSE_MS = 450L
    private const val EXPANDED_HOLD_MS = 3_000L
    private const val BLUR_DP = 8

    /**
     * Açılış eğrisi: referans videodaki büyümeye uyan sönümlü yay (hedefi %2 aşıp oturur).
     * Tek formül olduğu için hız kareden kareye dalgalanmaz. [time] milisaniyedir.
     */
    private fun openProgress(time: Float): Float {
        if (time >= OPEN_MS) return 1f
        val t = time / 1000f
        val damped = SPRING_FREQUENCY * sqrt(1f - SPRING_DAMPING * SPRING_DAMPING)
        val decay = exp(-SPRING_DAMPING * SPRING_FREQUENCY * t)
        return 1f - decay * (cos(damped * t) + SPRING_DAMPING * SPRING_FREQUENCY / damped * sin(damped * t))
    }

    private val morphCurve = PathInterpolator(0.4f, 0f, 0.2f, 1f)
    private val closeCurve = PathInterpolator(0.4f, 0f, 0.6f, 1f)

    val isShowing get() = view != null

    /** Açılış animasyonu sürerken ana iş parçacığına ağır iş binmemeli (takılma yapar). */
    val isOpening get() = openingSince != 0L && SystemClock.uptimeMillis() - openingSince < OPENING_TIMEOUT_MS
    private var openingSince = 0L
    /** Açılış bittikten sonra görünen kapsülün boyutu (henüz yerleşime işlenmemişse). */
    private var openSize: Pair<Int, Int>? = null
    private var pending: (() -> Unit)? = null
    private val flushPending = Runnable {
        val task = pending
        pending = null
        task?.invoke()
    }

    /** [block] açılış bitince çalışır; yalnızca son verilen iş tutulur. */
    fun runAfterOpen(block: () -> Unit) {
        pending = block
        handler.removeCallbacks(flushPending)
        handler.postDelayed(flushPending, OPENING_TIMEOUT_MS)
    }

    /** Geç yüklenen kişi fotoğrafı: yalnızca görseli koyar, başka hiçbir şeyi yenilemez. */
    fun setPhoto(photo: Bitmap) {
        val card = view ?: return
        val image = card.findViewById<ImageView>(R.id.island_photo)
        if (image.visibility == View.VISIBLE) return
        image.setImageBitmap(photo)
        image.visibility = View.VISIBLE
        card.findViewById<View>(R.id.island_initial).visibility = View.GONE
    }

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
        pending = null
        handler.removeCallbacks(flushPending)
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
        val screen = card.context.resources.displayMetrics.widthPixels
        animator = resize(card, lp, (screen * START_WIDTH).roundToInt(), px(card.context, SHORT), CLOSE_MS, morphCurve,
            { t -> card.alpha = min(1f, (1f - t) * 3f) }) {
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
            val screen = app.resources.displayMetrics.widthPixels
            val startWidth = (screen * START_WIDTH).roundToInt()
            val width = if (target == Mode.COMPACT) (screen * SMALL_WIDTH).roundToInt()
            else min((screen * EXPANDED_WIDTH).roundToInt(), px(app, MAX_WIDTH))
            val height = px(app, if (target == Mode.COMPACT) SHORT else TALL)
            val lp = params ?: layoutParams(startWidth, px(app, SHORT), top(app))
            if (opening) {
                // Pencere ve kapsül baştan son boyutundadır; açılış yalnızca kırpma alanını büyütür.
                lp.width = (width * OPEN_HEADROOM).roundToInt()
                lp.height = (height * OPEN_HEADROOM).roundToInt()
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
            panels(card).forEach {
                it.animate().cancel()
                unpin(it)
            }
            // Küçülürken eski içerik bulanıp solar, yenisi sonradan netleşir.
            val old = panels(card).firstOrNull { it !== panel && !opening && it.visibility == View.VISIBLE }
            panels(card).filter { it !== panel && it !== old }.forEach { it.visibility = View.GONE }
            panel.visibility = View.VISIBLE
            reveal(panel, 0f)
            animator = if (opening) {
                open(card, panel, lp, startWidth, px(app, SHORT), width, height)
            } else {
                resize(card, lp, width, height, MORPH_MS, morphCurve, { t ->
                    // Küçülürken yeni içerik ikinci yarıda belirir.
                    reveal(panel, ((t - 0.5f) / 0.5f).coerceIn(0f, 1f))
                    old?.let { reveal(it, (1f - t / 0.4f).coerceIn(0f, 1f)) }
                }) {
                    reveal(panel, 1f)
                    old?.visibility = View.GONE
                }
            }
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

    /**
     * Gelen arama açılışı. Her karede yeniden ölçüm/yerleşim yapılmaz (telefonda kare atlatıyordu);
     * yalnızca kapsülün yuvarlak kırpma alanı ve içeriğin ölçeği değişir.
     */
    private fun open(
        card: View,
        panel: View,
        lp: WindowManager.LayoutParams,
        fromW: Int,
        fromH: Int,
        width: Int,
        height: Int
    ): ValueAnimator {
        var w = fromW
        var h = fromH
        val corner = px(card.context, CORNER).toFloat()
        // İçerik son boyutunda, üst ortaya sabit durur.
        panel.layoutParams = FrameLayout.LayoutParams(width, height, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        panel.pivotX = width / 2f
        panel.pivotY = 0f
        card.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val left = (view.width - w) / 2
                outline.setRoundRect(left, 0, left + w, h, min(corner, h / 2f))
            }
        }
        unveil(panel, 0f)
        openingSince = SystemClock.uptimeMillis()
        openSize = null
        var frames = 0
        var elapsed = 0L
        return TimeAnimator().apply {
            setTimeListener { animation, _, delta ->
                if (card !in attached) {
                    animation.cancel()
                    return@setTimeListener
                }
                if (frames++ < OPEN_SKIP_FRAMES) return@setTimeListener
                elapsed += min(delta, OPEN_MAX_STEP_MS)
                val progress = openProgress(min(elapsed, OPEN_MS).toFloat())
                w = (fromW + (width - fromW) * progress).roundToInt()
                h = (fromH + (height - fromH) * progress).roundToInt()
                card.invalidateOutline()
                unveil(panel, progress)
                if (elapsed >= OPEN_MS) animation.end()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    // Açılış biterken pencere ve yerleşim DEĞİŞTİRİLMEZ: pencereyi burada yeniden
                    // boyutlandırmak sistemin adayı yana kaydırıp geri getirmesine (atlamaya) yol açıyordu.
                    // Boyut, sonraki küçülme/kapanış başlarken [settle] ile sabitlenir.
                    openSize = w to h
                    reveal(panel, 1f)
                    openingSince = 0L
                    if (pending != null) handler.post(flushPending)
                }
            })
            start()
        }
    }

    /** Açılıştaki içerik: kapsülden biraz taşar, bulanık başlar; kapsülle birlikte yerine oturur. */
    private fun unveil(panel: View, progress: Float) {
        panel.alpha = ((progress - 0.05f) / 0.75f).coerceIn(0f, 1f)
        val scale = min(1f, 0.65f + 0.38f * progress)
        panel.scaleX = scale
        panel.scaleY = scale
        val sharp = ((progress - 0.3f) / 0.58f).coerceIn(0f, 1f)
        val radius = (1f - sharp) * px(panel.context, BLUR_DP)
        panel.setRenderEffect(
            if (radius >= 0.5f) RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL) else null
        )
    }

    /** Açılışın kırpma alanını gerçek görünüm boyutuna çevirir (pencereye dokunmaz). */
    private fun settle(card: View) {
        val (w, h) = openSize ?: return
        openSize = null
        card.outlineProvider = ViewOutlineProvider.BACKGROUND
        val size = card.layoutParams
        size.width = w
        size.height = h
        card.layoutParams = size
        panels(card).forEach { unpin(it) }
    }

    private fun unpin(panel: View) {
        val size = panel.layoutParams
        if (size.width != FrameLayout.LayoutParams.MATCH_PARENT) {
            size.width = FrameLayout.LayoutParams.MATCH_PARENT
            size.height = FrameLayout.LayoutParams.MATCH_PARENT
            panel.layoutParams = size
            panel.resetPivot()
        }
    }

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
        settle(card)
        val fromW = card.layoutParams.width
        val fromH = card.layoutParams.height
        resizeWindow(card, lp, maxOf(lp.width, width), maxOf(lp.height, height))
        return ValueAnimator.ofFloat(0f, 1f).apply {
            duration = millis
            interpolator = curve
            addUpdateListener {
                if (card !in attached) return@addUpdateListener
                val t = it.animatedValue as Float
                val size = card.layoutParams
                size.width = (fromW + (width - fromW) * t).roundToInt()
                size.height = (fromH + (height - fromH) * t).roundToInt()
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

    /**
     * Ada durum çubuğunun ve kamera deliğinin hemen altında, ortada durur: videodaki genişlik ve
     * şekil korunur, kamera adanın içine girmez, düğmelerin tamamı dokunulabilir kalır.
     */
    private fun top(app: Context): Int {
        val cutout = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)?.cutout
        val id = app.resources.getIdentifier("status_bar_height", "dimen", "android")
        val statusBar = if (id > 0) app.resources.getDimensionPixelSize(id) else 0
        return maxOf(statusBar, cutout?.safeInsetTop ?: 0) + px(app, GAP)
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
            val bars = 14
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
