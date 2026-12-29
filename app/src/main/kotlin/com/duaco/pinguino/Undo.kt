package com.duaco.pinguino

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.view.Gravity
import android.view.accessibility.AccessibilityManager
import android.widget.LinearLayout

/** Lo último que quitaste. Se puede recuperar con el aviso o, más tarde, con /deshacer; al quitar otra cosa, la anterior ya no vuelve. */
class Undo {
    class Step(val text: String, val gone: () -> Unit, val back: () -> Unit)
    var last: Step? = null; private set
    fun put(s: Step) { drop(); last = s }
    /** Ya no hay vuelta atrás: gone suelta lo que se guardaba por si acaso. */
    fun drop() { val s = last; last = null; s?.gone?.invoke() }
    fun run(): Boolean { val s = last ?: return false; last = null; s.back(); return true }
}

/** El aviso: qué se fue, "deshacer" y una línea que se acaba. */
@SuppressLint("ViewConstructor")
class UndoBar(private val ui: Ui, text: String, undo: () -> Unit, private val end: (UndoBar) -> Unit) : LinearLayout(ui.ctx) {
    private var left = STEPS; private var each = 0L; private val hot = ui.paint(ui.t.accent)
    /** La línea se acaba a pasos, como en un reloj digital. */
    private val step = object : Runnable { override fun run() { if (--left > 0) { invalidate(); postDelayed(this, each) } else end(this@UndoBar) } }
    init {
        background = ui.box(ui.t.ink, 14f); gravity = Gravity.CENTER_VERTICAL; isClickable = true; setWillNotDraw(false); setPadding(ui.dp(18), 0, 0, 0)
        addView(ui.tv(text, 15f, ui.t.bg), lp(0, WRAP, 1f)); (getChildAt(0) as android.widget.TextView).maxLines = 2
        addView(ui.tv(tr("deshacer", "undo"), 14f, ui.t.accent, ui.pixel).apply { gravity = Gravity.CENTER; minHeight = ui.dp(52); setPadding(ui.dp(18), 0, ui.dp(18), 0); setOnClickListener { ui.tick(it, true); undo(); end(this@UndoBar) } }, lp(WRAP, WRAP))
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); each = maxOf(6000, context.getSystemService(AccessibilityManager::class.java).getRecommendedTimeoutMillis(6000, AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS)) / STEPS.toLong(); postDelayed(step, each) }
    override fun onDetachedFromWindow() { removeCallbacks(step); super.onDetachedFromWindow() }
    override fun onDraw(c: Canvas) { val m = ui.dp(18f); val w = (width - 2 * m) / STEPS; for (i in 0 until left) c.drawRect(m + w * i, height - ui.dp(4f), m + w * (i + 1) - ui.dp(1.5f), height - ui.dp(1.5f), hot) }
    private companion object { const val STEPS = 40 }
}
