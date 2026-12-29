package com.mb.contact.app.call

import android.content.Context
import android.graphics.PixelFormat
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import com.mb.contact.app.R
import com.mb.contact.app.str
import kotlin.math.abs

/**
 * Çağrı çalarken diğer uygulamaların üstünde sabit duran kompakt arama kartı
 * ("Diğer uygulamaların üzerinde göster" izni gerekir). Ne zaman gösterileceğine [CallNotifier] karar verir.
 * Kartı gizlemek (✕ veya yukarı kaydırma) çağrıyı reddetmez. Yalnızca ana iş parçacığında kullanılır.
 */
object CallOverlay {

    private var view: View? = null
    val isShowing get() = view != null

    /** Kartı açar veya açık kartı günceller. false = açılamadı (bildirime dönülür). */
    fun show(context: Context, ui: CallUiState): Boolean = try {
        val app = context.applicationContext
        val card = view ?: create(app).also { created ->
            app.getSystemService(WindowManager::class.java).addView(created, layoutParams())
            view = created
        }
        card.findViewById<TextView>(R.id.overlay_title).text = ui.party.name.ifBlank { str(R.string.call) }
        card.findViewById<TextView>(R.id.overlay_text).text =
            listOf(str(R.string.incoming_call), ui.party.number).filter { it.isNotBlank() }.joinToString(" · ")
        true
    } catch (e: Exception) {
        dismiss()
        false
    }

    fun dismiss() {
        val card = view ?: return
        view = null
        try {
            card.context.applicationContext.getSystemService(WindowManager::class.java).removeViewImmediate(card)
        } catch (e: Exception) {
            // pencere zaten kaldırılmış
        }
    }

    private fun layoutParams() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        // Odak almaz: kartın dışındaki dokunuşlar ve klavye alttaki uygulamada kalır.
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP }

    private fun create(app: Context): View {
        val themed = ContextThemeWrapper(app, android.R.style.Theme_DeviceDefault)
        val root = LayoutInflater.from(themed).inflate(R.layout.overlay_incoming_call, null)
        root.findViewById<TextView>(R.id.overlay_decline).apply {
            text = str(R.string.decline)
            setOnClickListener { CallManager.decline() }
        }
        root.findViewById<TextView>(R.id.overlay_answer).apply {
            text = str(R.string.answer)
            setOnClickListener {
                CallManager.answer()
                CallManager.launchCallUi()
            }
        }
        root.findViewById<View>(R.id.overlay_hide).apply {
            contentDescription = str(R.string.hide_call_card)
            setOnClickListener { CallNotifier.hideCard(app) }
        }
        // Karta dokunmak tam ekranı açar; yukarı kaydırmak yalnızca gizler.
        val hideDistance = 40f * app.resources.displayMetrics.density
        var downY = 0f
        root.findViewById<View>(R.id.overlay_card).apply {
            setOnClickListener { CallManager.launchCallUi() }
            setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> downY = event.rawY
                    MotionEvent.ACTION_UP -> {
                        val dy = event.rawY - downY
                        if (dy < -hideDistance) CallNotifier.hideCard(app)
                        else if (abs(dy) < hideDistance / 4) v.performClick()
                    }
                }
                true
            }
        }
        return root
    }
}
