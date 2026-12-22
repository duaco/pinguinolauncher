package com.duaco.pinguino

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.max

/**
 * EL DIAL. Un sintonizador de radio con el abecedario:
 *  · deslizar en horizontal sintoniza una letra,
 *  · subir el dedo elige una app de esa letra,
 *  · soltar la abre. Todo en un solo gesto.
 * Tocar una letra abre el cajón ahí; tocar ★ abre el cajón completo.
 */
@SuppressLint("ClickableViewAccessibility")
class DialView(private val ui: Ui, private val cb: Callback) : View(ui.ctx) {
    interface Callback {
        fun onTuneStart()
        fun onTune(section: Char)
        /** up = px por encima del dial; negativo mientras el dedo está dentro. */
        fun onAim(up: Float)
        fun onRelease(section: Char, tapped: Boolean)
        fun onCancel()
    }

    var sections: List<Char> = listOf(Repo.STAR); set(v) { field = listOf(Repo.STAR) + v; index = index.coerceIn(0, field.size - 1); invalidate() }
    private var index = 0
    private var needle = -1f
    private var active = false
    private var tuned = false
    private var downX = 0f; private var downY = 0f
    private var locked = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val txt = ui.paint(ui.t.ink, 12f)
    private val line = ui.paint(ui.t.dim); private val accent = ui.paint(ui.t.accent)
    private val pad = ui.dp(20f)

    init {
        background = ui.box(ui.t.panel, 16f)
        contentDescription = "Dial de apps. Toca para abrir el cajón."
        setOnClickListener { cb.onRelease(Repo.STAR, true) } // TalkBack
    }

    private val step get() = (width - pad * 2) / max(1, sections.size - 1)
    private fun xOf(i: Int) = pad + i * step

    fun point(s: Char) { val i = sections.indexOf(s); if (i >= 0 && !active) { index = i; needle = xOf(i); invalidate() } }

    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) {
        needle = xOf(index)
        // que el gesto "atrás" de los bordes no se robe la A ni la Z
        systemGestureExclusionRects = listOf(Rect(0, 0, r - l, b - t))
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true)
                downX = e.x; downY = e.y; active = true; tuned = false; locked = false
                move(e.x)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!tuned && (abs(e.x - downX) > slop || downY - e.y > slop)) { tuned = true; cb.onTuneStart(); cb.onTune(sections[index]) }
                val up = -e.y
                // al salir del dial la letra queda fija: el pulgar puede subir en diagonal sin cambiarla
                if (up > ui.dp(14f)) locked = true else if (up < ui.dp(2f)) locked = false
                if (!locked) move(e.x)
                if (tuned) cb.onAim(up)
            }
            MotionEvent.ACTION_UP -> { active = false; cb.onRelease(sections[index], !tuned); invalidate() }
            MotionEvent.ACTION_CANCEL -> { active = false; cb.onCancel(); invalidate() }
        }
        return true
    }

    // S Pen (S23 Ultra): la aguja sigue al lápiz antes de tocar
    override fun onHoverEvent(e: MotionEvent): Boolean {
        if (e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS && !active) { move(e.x); return true }
        return super.onHoverEvent(e)
    }

    private fun move(x: Float) {
        needle = x.coerceIn(pad, width - pad)
        val i = Math.round((needle - pad) / step).coerceIn(0, sections.size - 1)
        if (i != index) { index = i; ui.tick(this); if (tuned) cb.onTune(sections[i]) }
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val h = height.toFloat(); val s1 = ui.dp(1.3f)
        // escala: una marca alta por letra, tres cortas entre letras
        val minor = if (step > ui.dp(16f)) 4 else 2
        for (i in 0..(sections.size - 1) * minor) {
            val x = pad + i * step / minor
            val near = (1 - abs(x - needle) / ui.dp(46f)).coerceIn(0f, 1f) * if (active) 1f else .35f
            val len = (if (i % minor == 0) ui.dp(12f) else ui.dp(6f)) + near * ui.dp(9f)
            line.color = Ui.mix(ui.t.dim, ui.t.ink, near)
            c.drawRect(x - s1 / 2, 0f, x + s1 / 2, len, line)
        }
        val base = h - ui.dp(13f)
        for ((i, s) in sections.withIndex()) {
            val x = xOf(i)
            val near = (1 - abs(x - needle) / ui.dp(40f)).coerceIn(0f, 1f) * if (active) 1f else 0f
            txt.textSize = minOf(ui.sp(12f), step * 1.35f) * (1 + near * .9f)
            txt.color = if (i == index) ui.t.accent else if (s == Repo.STAR) ui.t.ink else Ui.mix(ui.t.dim, ui.t.ink, near)
            c.drawText(s.toString(), x - txt.measureText(s.toString()) / 2, base - near * ui.dp(4f), txt)
        }
        c.drawRect(needle - ui.dp(1.2f), 0f, needle + ui.dp(1.2f), ui.dp(27f), accent)
        c.drawPath(Path().apply { val k = ui.dp(4.5f); moveTo(needle - k, 0f); lineTo(needle + k, 0f); lineTo(needle, k * 1.5f); close() }, accent)
    }
}

/** Lo que se ve mientras sintonizas: la letra gigante y sus apps apiladas sobre el pulgar. */
class TuneView(private val ui: Ui) : View(ui.ctx) {
    var section = ' '
    var list: List<Entry> = emptyList(); private set
    var selected = -1; private set
    private var total = 0
    private var rowH = 0f
    private val big = ui.paint(ui.t.faint, 150f); private val txt = ui.paint(ui.t.ink, 24f, ui.text); private val small = ui.paint(ui.t.dim, 11f)
    private val accent = ui.paint(ui.t.accent)
    private val deadZone = ui.dp(20f)

    fun show(s: Char) {
        section = s
        val all = App.repo.ofSection(s); total = all.size
        val room = minOf(ui.dp(440f), height * .78f)
        rowH = (room / max(1, all.size)).coerceIn(ui.dp(25f), ui.dp(46f))
        list = all.take((room / rowH).toInt().coerceAtLeast(1))
        selected = -1; invalidate()
    }

    fun aim(up: Float) {
        val i = if (up < deadZone) -1 else ((up - deadZone) / rowH).toInt().let { if (it < list.size) it else -1 }
        if (i != selected) { selected = i; if (i >= 0) ui.tick(this); invalidate() }
    }

    fun picked(): Entry? = list.getOrNull(selected)

    override fun onDraw(c: Canvas) {
        c.drawColor(ui.t.bg)
        val x = ui.dp(24f)
        val s = section.toString()
        c.drawText(s, x - ui.dp(6f), ui.dp(16f) + big.textSize * .72f, big)
        val head = if (section == Repo.STAR) "frecuentes" else "$total ${if (total == 1) "app" else "apps"}"
        c.drawText(head.uppercase(), width - x - small.measureText(head.uppercase()), ui.dp(30f), small)
        txt.textSize = minOf(ui.sp(25f), rowH * .66f)
        for ((i, e) in list.withIndex()) {
            val y = height - deadZone - i * rowH
            val on = i == selected
            txt.color = if (on) ui.t.ink else if (selected < 0) Ui.mix(ui.t.dim, ui.t.ink, .45f) else Ui.mix(ui.t.dim, ui.t.bg, .35f)
            val b = y - rowH / 2 - (txt.ascent() + txt.descent()) / 2
            if (on) c.drawRect(x, y - rowH / 2 - ui.dp(5f), x + ui.dp(10f), y - rowH / 2 + ui.dp(5f), accent)
            val left = x + if (on) ui.dp(20f) else 0f
            val fit = android.text.TextUtils.ellipsize(e.label, android.text.TextPaint(txt), width - left - x, android.text.TextUtils.TruncateAt.END)
            c.drawText(fit, 0, fit.length, left, b, txt)
        }
        if (total > list.size) {
            val y = height - deadZone - list.size * rowH - ui.dp(8f)
            c.drawText("+${total - list.size} · SUELTA AQUÍ PARA VER TODAS", x, y, small)
        }
    }
}
