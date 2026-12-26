package com.duaco.pinguino

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import kotlin.math.abs
import kotlin.math.max

/**
 * EL DIAL. Un sintonizador de radio con el abecedario:
 *  · deslizar en horizontal sintoniza una letra,
 *  · subir el dedo elige una app de esa letra,
 *  · soltar la abre. Todo en un solo gesto.
 * Al tocarlo crece y una lupa separa las letras junto a la aguja, por encima del dedo.
 * Despacio, la aguja avanza menos que el dedo (sintonía fina); deprisa, lo sigue.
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
    private var lastX = 0f; private var lastT = 0L
    private var grow = 0f // 0 en reposo, 1 con la lupa abierta
    private var anim: ValueAnimator? = null
    private val rise = ui.dp(RISE)
    private val plate = ui.paint(ui.t.panel); private val rim = ui.paint(ui.t.bg)
    private var tuned = false
    private var downX = 0f; private var downY = 0f
    private var locked = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val txt = ui.paint(ui.t.ink, 12f)
    private val line = ui.paint(ui.t.dim); private val accent = ui.paint(ui.t.accent)
    private val pad = ui.dp(20f)

    init {
        contentDescription = tr("Dial de apps. Toca para abrir el cajón.", "App dial. Tap to open the drawer.")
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
                lastX = e.x; lastT = e.eventTime; lens(true)
                move(e.x)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!tuned && (abs(e.x - downX) > slop || downY - e.y > slop)) { tuned = true; cb.onTuneStart(); cb.onTune(sections[index]) }
                val up = -e.y
                // al subir hacia las apps la letra se frena y luego queda fija, aunque el pulgar vaya en diagonal
                if (up > ui.dp(LOCK)) locked = true else if (up < ui.dp(2f)) locked = false
                val dx = e.x - lastX; val v = abs(dx) / maxOf(1L, e.eventTime - lastT)
                lastX = e.x; lastT = e.eventTime
                if (!locked && dx != 0f) move(follow(e.x, dx, v) * (1f - (up / ui.dp(LOCK)).coerceIn(0f, 1f)) + needle * (up / ui.dp(LOCK)).coerceIn(0f, 1f))
                if (tuned) cb.onAim(up)
            }
            MotionEvent.ACTION_UP -> { active = false; lens(false); cb.onRelease(sections[index], !tuned) }
            MotionEvent.ACTION_CANCEL -> { active = false; lens(false); cb.onCancel() }
        }
        return true
    }

    // S Pen (S23 Ultra): la aguja sigue al lápiz antes de tocar
    override fun onHoverEvent(e: MotionEvent): Boolean {
        if (e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS && !active) { move(e.x); return true }
        return super.onHoverEvent(e)
    }

    /** Sintonía fina: ganancia según la velocidad, sin alejarse del dedo más de lo que permite el borde. */
    private fun follow(x: Float, dx: Float, v: Float): Float {
        val d = resources.displayMetrics.density
        val k = ((v / d - SLOW) / (FAST - SLOW)).coerceIn(0f, 1f) // dp por ms
        var off = needle + dx * (FINE + (1 - FINE) * k) - x
        off *= 1 - k * .5f // deprisa, la aguja vuelve bajo el dedo
        // el margen se cierra hacia los bordes: la primera y la última letra siempre se alcanzan
        val max = minOf(ui.dp(30f), minOf(x - pad, width - pad - x).coerceAtLeast(0f) * .5f)
        return x + off.coerceIn(-max, max)
    }

    private fun lens(open: Boolean) {
        anim?.cancel()
        anim = ValueAnimator.ofFloat(grow, if (open) 1f else 0f).setDuration(if (open) 130 else 170).apply {
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { grow = it.animatedValue as Float; if (!active) needle += (xOf(index) - needle) * .3f; invalidate() }
            start()
        }
    }

    /**
     * La lupa reparte el ancho: cada letra ocupa más cuanto más cerca está de la aguja, y el total no cambia.
     * Así ninguna se encima ni desaparece, y junto a los bordes también se separan.
     */
    private fun warp(x: Float): Float {
        val n = sections.size - 1f; val room = width - pad * 2
        val peak = ui.dp(34f) * (Hand.dialWidth / .85f).coerceAtMost(1f)
        if (grow == 0f || n < 1f || step >= peak) return x
        val at = (needle - pad) / step; val u = (x - pad) / step
        val from = bump(-at / SPAN); val k = SPAN * (bump((n - at) / SPAN) - from)
        val far = (room - peak * k) / (n - k)
        val wide = pad + far * u + (peak - far) * SPAN * (bump((u - at) / SPAN) - from)
        return x + (wide - x) * grow
    }
    /** Integral de (1 − t²)², una campana suave entre −1 y 1. */
    private fun bump(v: Float): Float { val t = v.coerceIn(-1f, 1f); return t - 2 * t * t * t / 3 + t * t * t * t * t / 5 }

    private fun move(x: Float) {
        needle = x.coerceIn(pad, width - pad)
        val i = Math.round((needle - pad) / step).coerceIn(0, sections.size - 1)
        if (i != index) { index = i; ui.tick(this); if (tuned) cb.onTune(sections[i]) }
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        // al crecer se dibuja por encima de su propio borde: no mueve nada más de la pantalla
        val h = height.toFloat(); val top = -rise * grow; val s1 = ui.dp(1.3f); val r = ui.dp(16f)
        if (grow > 0f) { val b = ui.dp(6f) * grow; c.drawRoundRect(-b, top - b, width + b, h, r + b, r + b, rim) }
        c.drawRoundRect(0f, top, width.toFloat(), h, r, r, plate)
        val reach = ui.dp(46f) + ui.dp(14f) * grow; val glow = .35f + .65f * grow
        val nx = warp(needle)
        // escala: una marca alta por letra y otras cortas entre letras
        val minor = if (step > ui.dp(16f) || grow > .5f) 4 else 2
        for (i in 0..(sections.size - 1) * minor) {
            val x = warp(pad + i * step / minor)
            val near = (1 - abs(x - nx) / reach).coerceIn(0f, 1f) * glow
            val len = (if (i % minor == 0) ui.dp(12f) else ui.dp(6f)) + near * ui.dp(9f)
            line.color = Ui.mix(ui.t.dim, ui.t.ink, near)
            c.drawRect(x - s1 / 2, top, x + s1 / 2, top + len, line)
        }
        val base = (h - ui.dp(13f)) * (1 - grow) + ui.dp(2f) * grow
        for ((i, s) in sections.withIndex()) {
            val x = warp(xOf(i))
            val near = (1 - abs(x - nx) / reach).coerceIn(0f, 1f) * grow
            txt.textSize = minOf(ui.sp(12f), step * 1.35f) + near * near * ui.dp(30f)
            // en un dial angosto, las letras lejanas se encogen con su hueco
            if (Hand.dialWidth < 1f && near == 0f) txt.textSize = minOf(txt.textSize, (warp(xOf(i) + step / 2) - warp(xOf(i) - step / 2)) * 1.6f)
            txt.color = if (i == index) ui.t.accent else if (s == Repo.STAR) ui.t.ink else Ui.mix(ui.t.dim, ui.t.ink, near)
            val t = s.toString()
            c.drawText(t, (x - txt.measureText(t) / 2).coerceIn(ui.dp(4f), width - ui.dp(4f) - txt.measureText(t)), base, txt)
        }
        val tall = ui.dp(27f)
        c.drawRect(nx - ui.dp(1.2f), top, nx + ui.dp(1.2f), top + tall, accent)
        c.drawPath(Path().apply { val k = ui.dp(4.5f) + ui.dp(2f) * grow; moveTo(nx - k, top); lineTo(nx + k, top); lineTo(nx, top + k * 1.5f); close() }, accent)
    }

    companion object {
        const val RISE = 58f          // cuánto crece hacia arriba
        private const val SPAN = 3.2f // letras a cada lado que abarca la lupa
        private const val LOCK = 22f  // altura a la que la letra queda fija
        private const val FINE = .42f // avance de la aguja al ir despacio
        private const val SLOW = .06f; private const val FAST = .55f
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
    private val deadZone = ui.dp(DialView.RISE + 10f) // las apps empiezan sobre la lupa
    private val right = Hand.tuneRight

    fun show(s: Char) {
        section = s
        val all = App.repo.ofSection(s); total = all.size
        val room = minOf(ui.dp(430f), height * .74f)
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
        val head = if (section == Repo.STAR) tr("frecuentes", "most used") else "$total ${if (total == 1) "app" else "apps"}"
        c.drawText(head.uppercase(), width - x - small.measureText(head.uppercase()), ui.dp(30f), small)
        txt.textSize = minOf(ui.sp(25f), rowH * .66f)
        for ((i, e) in list.withIndex()) {
            val y = height - deadZone - i * rowH
            val on = i == selected
            txt.color = if (on) ui.t.ink else if (selected < 0) Ui.mix(ui.t.dim, ui.t.ink, .45f) else Ui.mix(ui.t.dim, ui.t.bg, .35f)
            val b = y - rowH / 2 - (txt.ascent() + txt.descent()) / 2
            val sq = if (right) width - x - ui.dp(10f) else x
            if (on) c.drawRect(sq, y - rowH / 2 - ui.dp(5f), sq + ui.dp(10f), y - rowH / 2 + ui.dp(5f), accent)
            val left = x + if (on) ui.dp(20f) else 0f
            val fit = android.text.TextUtils.ellipsize(e.label, android.text.TextPaint(txt), width - left - x, android.text.TextUtils.TruncateAt.END)
            c.drawText(fit, 0, fit.length, if (right) width - left - txt.measureText(fit, 0, fit.length) else left, b, txt)
        }
        if (total > list.size) {
            val y = height - deadZone - list.size * rowH - ui.dp(8f)
            val s2 = tr("+${total - list.size} · SUELTA AQUÍ PARA VER TODAS", "+${total - list.size} · DROP HERE TO SEE ALL")
            c.drawText(s2, if (right) width - x - small.measureText(s2) else x, y, small)
        }
    }
}
