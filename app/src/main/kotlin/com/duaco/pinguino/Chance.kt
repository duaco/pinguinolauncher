package com.duaco.pinguino

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Un dado o una moneda que de verdad se lanzan. El resultado se decide al soltar; la animación solo lo cuenta. Tocar = otra vez. */
@SuppressLint("ViewConstructor")
class Chance(private val ui: Ui, private val coin: Boolean) : View(ui.ctx) {
    var result = 0; private set // dado: 1–6. moneda: 0 cara, 1 cruz
    var rolling = false; private set
    private var thrown = false
    private var t = 1f; private var bounces = 0; private var from = 1; private var drift = 1f
    private var run: ValueAnimator? = null
    private val ink = ui.paint(ui.t.ink); private val bg = ui.paint(ui.t.bg); private val hot = ui.paint(ui.t.accent); private val faint = ui.paint(ui.t.faint)
    private val rim = ui.paint(ui.t.accent).apply { style = Paint.Style.STROKE }
    private val big = ui.paint(ui.t.ink, 44f).apply { textAlign = Paint.Align.CENTER }
    private val small = ui.paint(ui.t.dim, 12f).apply { textAlign = Paint.Align.CENTER }

    init { setOnClickListener { if (!rolling) roll() }; post { roll() } }

    val word get() = if (coin) (if (result == 0) tr("cara", "heads") else tr("cruz", "tails"))
        else tr("uno,dos,tres,cuatro,cinco,seis", "one,two,three,four,five,six").split(",")[result - 1]

    fun roll() {
        from = if (result == 0) 3 else result; result = if (coin) (0..1).random() else (1..6).random()
        thrown = true; t = 0f; rolling = true; bounces = 0; drift = if (Math.random() < .5) -1f else 1f
        contentDescription = null; ui.tick(this)
        run?.cancel()
        run = ValueAnimator.ofFloat(0f, 1f).setDuration(if (coin) 1700 else 1500).apply {
            interpolator = null
            addUpdateListener { t = it.animatedValue as Float; val b = HITS.count { h -> t >= h }; if (b > bounces) { bounces = b; ui.tick(this@Chance, b == 1) }; invalidate() }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: Animator) { rolling = false; contentDescription = word + ". " + again; sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED); invalidate() }
            })
            start()
        }
    }
    override fun onDetachedFromWindow() { run?.cancel(); super.onDetachedFromWindow() }
    private val again get() = tr("toca para lanzar otra vez", "tap to throw again")

    /** Altura 0..1: un vuelo alto y tres rebotes cada vez más bajos. */
    private fun height(t: Float): Float {
        var a = 0f
        for ((i, b) in HITS.withIndex()) { if (t < b) { val k = (t - a) / (b - a); return PEAKS[i] * 4 * k * (1 - k) }; a = b }
        return 0f
    }

    override fun onDraw(c: Canvas) {
        if (!thrown) return // Android dibuja una vez antes del primer lanzamiento
        val w = width.toFloat(); val h = height.toFloat(); val cx = w / 2
        val size = minOf(w * .42f, h * .26f); val floor = h * .6f
        val up = height(t) * (floor - size * 1.1f).coerceAtMost(h * .42f)
        val slow = 1 - (1 - (t / ROLL).coerceAtMost(1f)).let { it * it } // el giro se va frenando
        val x = cx + drift * w * .2f * (1 - slow)
        ground(c, x, floor, size, up)
        if (t > LAND) spark(c, cx, floor - size / 2, size, (t - LAND) / (1 - LAND))
        c.save(); c.translate(x, floor - size / 2 - up)
        if (coin) coin(c, size, slow) else die(c, size, slow)
        c.restore()
        if (t > LAND) {
            val k = ((t - LAND) / (1 - LAND)).coerceAtMost(1f)
            big.alpha = (k * 255).toInt(); small.alpha = (k * 255).toInt()
            c.drawText(word, cx, floor + ui.dp(96f) + (1 - k) * ui.dp(16f), big)
            if (!rolling) c.drawText(again, cx, floor + ui.dp(128f), small)
        }
    }

    /** Sombra de puntos: chica y rala cuando está en el aire, llena al tocar el piso. */
    private fun ground(c: Canvas, x: Float, y: Float, size: Float, up: Float) {
        val s = ui.dp(6f); val near = 1 - (up / (size * 3)).coerceAtMost(.85f); val rx = size * .72f * near; val n = (rx / s).toInt() + 1
        for (r in 0..2) for (i in -n..n) { val d = abs(i * s) / rx; if (d < 1 - r * .22f && (near > .5f || (i + r) % 2 == 0)) c.drawRect(x + i * s, y + ui.dp(8f) + r * s, x + i * s + s * .72f, y + ui.dp(8f) + r * s + s * .72f, faint) }
    }

    /** Anillo de píxeles que estalla cuando se queda quieto. */
    private fun spark(c: Canvas, x: Float, y: Float, size: Float, k: Float) {
        if (k >= 1f) return
        val s = ui.dp(7f) * (1 - k); val r = size * (.72f + .75f * (1 - (1 - k) * (1 - k)))
        for (i in 0 until 28) { val a = i * 2 * PI.toFloat() / 28; val q = r * if (i % 2 == 0) 1f else .84f; c.drawRect(x + cos(a) * q - s / 2, y + sin(a) * q - s / 2, x + cos(a) * q + s / 2, y + sin(a) * q + s / 2, hot) }
    }

    private fun die(c: Canvas, size: Float, slow: Float) {
        c.rotate(drift * 90 * TURNS * (slow - 1))
        // cada cuarto de vuelta enseña otra cara; la última ya es la buena
        val left = Math.round(TURNS * (1 - slow)); val face = if (left == 0) result else (from + left + result) % 6 + 1
        val s = size / 2; val r = size * .17f
        c.drawRoundRect(-s, -s, s, s, r, r, ink)
        val m = size * .05f; rim.strokeWidth = size * .012f; c.drawRoundRect(-s + m, -s + m, s - m, s - m, r * .75f, r * .75f, rim)
        val d = size * .25f; val p = size * .1f
        for ((px, py) in PIPS[face - 1]) pip(c, px * d, py * d, p, if (t > LAND) hot else bg)
    }
    /** Punto hecho de cuadritos, como en un panel de led. */
    private fun pip(c: Canvas, x: Float, y: Float, r: Float, p: Paint) {
        val s = r * 2 / 5
        for (i in -2..2) for (j in -2..2) if (hypot(i.toFloat(), j.toFloat()) < 2.6f) c.drawRect(x + i * s - s * .46f, y + j * s - s * .46f, x + i * s + s * .46f, y + j * s + s * .46f, p)
    }

    private fun coin(c: Canvas, size: Float, slow: Float) {
        val a = PI.toFloat() * (result + 2 * FLIPS) * slow // empieza en cara y termina en el lado que salió
        val k = cos(a); val r = size * .56f; val thick = size * .09f * abs(sin(a))
        c.save(); c.translate(0f, size / 2 - r)
        // canto: se ve cuando gira de lado
        c.drawOval(-r, -r * abs(k) + thick, r, r * abs(k) + thick, hot); c.drawRect(-r, 0f, r, thick, hot)
        c.scale(1f, abs(k).coerceAtLeast(.02f))
        c.drawCircle(0f, 0f, r, ink); c.drawCircle(0f, 0f, r * .93f, bg)
        rim.strokeWidth = r * .035f; c.drawCircle(0f, 0f, r * .82f, rim)
        val art = if (k >= 0) Penguin.stand else FISH; val px = r * if (k >= 0) .1f else .092f
        Penguin.draw(c, art, -art[0].length * px / 2, -art.size * px / 2, px, ink, bg, hot)
        c.restore()
    }

    private companion object {
        val HITS = floatArrayOf(.5f, .69f, .8f, .86f); val PEAKS = floatArrayOf(1f, .24f, .08f, .025f)
        const val ROLL = .8f; const val LAND = .86f; const val TURNS = 9; const val FLIPS = 4
        val PIPS = listOf(listOf(0 to 0), listOf(-1 to -1, 1 to 1), listOf(-1 to -1, 0 to 0, 1 to 1), listOf(-1 to -1, 1 to -1, -1 to 1, 1 to 1),
            listOf(-1 to -1, 1 to -1, 0 to 0, -1 to 1, 1 to 1), listOf(-1 to -1, 1 to -1, -1 to 0, 1 to 0, -1 to 1, 1 to 1))
        val FISH = listOf(
            ".....KKK......",
            "...KKKKKKK...K",
            "..KKKKKKKKK.KK",
            ".KKWKKKKOKKKKK",
            "KKKKKKKOKKKKK.",
            ".KKKKKKKOKKKKK",
            "..KKKKKKKKK.KK",
            "...KKKKKKK...K",
            ".....KKK......")
    }
}
