package com.duaco.pinguino

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import kotlin.math.hypot

/**
 * Fondo de una fila que reacciona al dedo como una pantalla de puntos. Va detrás del texto, que siempre se lee.
 * Presionar: la fila se asoma y se carga de tinta desde el dedo; termina justo cuando sale el menú.
 * Tocar o completar la carga: una onda naranja sale del dedo ([burst]).
 */
class Touch private constructor(private val ui: Ui, private val v: View) : Drawable() {
    private val cell = ui.dp(5f)
    private val ink = dots(ui.t.faint); private val hot = dots(Ui.mix(ui.t.bg, ui.t.accent, if (ui.t.dark) .6f else .5f))
    private var hx = -1f; private var hy = -1f
    private var charge = 0f; private var wave = 1f
    private var charging: ValueAnimator? = null; private var waving: ValueAnimator? = null
    private var pressed = false
    private var pts = FloatArray(0); private var pts2 = FloatArray(0)

    private fun dots(c: Int) = Paint().apply { color = c; strokeWidth = cell - ui.dp(1f); strokeCap = Paint.Cap.SQUARE }

    override fun isStateful() = true
    override fun setHotspot(x: Float, y: Float) { hx = x; hy = y }
    override fun onStateChange(s: IntArray): Boolean {
        val now = android.R.attr.state_pressed in s
        if (now == pressed) return false
        pressed = now
        if (now) {
            // Android ya esperó un poco antes de marcarla como presionada
            run(1f, (ViewConfiguration.getLongPressTimeout() - ViewConfiguration.getTapTimeout()).coerceIn(200, 1500).toLong())
            v.animate().translationX(ui.dp(7f)).setDuration(90).setInterpolator(DecelerateInterpolator()).start()
        } else {
            run(0f, 160)
            v.animate().translationX(0f).setDuration(320).setInterpolator(OvershootInterpolator(3f)).start()
        }
        return true
    }
    private fun run(to: Float, ms: Long) {
        charging?.cancel()
        charging = ValueAnimator.ofFloat(charge, to).setDuration(ms).apply { interpolator = null; addUpdateListener { charge = it.animatedValue as Float; invalidateSelf() }; start() }
    }
    private fun burst() {
        waving?.cancel()
        waving = ValueAnimator.ofFloat(0f, 1f).setDuration(420).apply { interpolator = DecelerateInterpolator(1.3f); addUpdateListener { wave = it.animatedValue as Float; invalidateSelf() }; start() }
    }

    override fun draw(c: Canvas) {
        if (charge <= 0f && wave >= 1f) return
        val w = bounds.width().toFloat(); val h = bounds.height().toFloat(); if (w <= 0 || h <= 0) return
        val x0 = if (hx < 0) w * .3f else hx; val y0 = if (hy < 0) h / 2 else hy
        val far = hypot(maxOf(x0, w - x0), h); val band = far * .34f
        val cols = (w / cell).toInt(); val rows = (h / cell).toInt()
        if (pts.size < cols * rows * 2) { pts = FloatArray(cols * rows * 2); pts2 = FloatArray(cols * rows * 2) }
        var n = 0; var m = 0
        val edge = charge * (far + band); val front = wave * (far + band)
        for (r in 0 until rows) for (k in 0 until cols) {
            val x = (k + .5f) * cell; val y = (r + .5f) * cell + (h - rows * cell) / 2
            val d = hypot(x - x0, y - y0); val grain = BAYER[(r and 3) * 4 + (k and 3)]
            val ring = if (wave >= 1f || d > front) 0f else (1 - (front - d) / band) * (1 - wave * .6f) // densa al frente, se deshace detrás
            if (ring > grain) { pts2[m++] = x; pts2[m++] = y }
            else if (charge > 0f && minOf(1f, (edge - d) / band) * (1 - .8f * (x / w) * (x / w)) > grain) { pts[n++] = x; pts[n++] = y }
        }
        c.drawPoints(pts, 0, n, ink); c.drawPoints(pts2, 0, m, hot)
    }
    override fun setAlpha(a: Int) = Unit
    override fun setColorFilter(f: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT

    companion object {
        /** Tramado ordenado: el mismo aire de los iconos de 1 bit. */
        private val BAYER = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5).map { (it + .5f) / 16 }.toFloatArray()
        fun on(ui: Ui, v: View) { v.background = Touch(ui, v) }
        fun burst(v: View) { (v.background as? Touch)?.burst() }
    }
}
