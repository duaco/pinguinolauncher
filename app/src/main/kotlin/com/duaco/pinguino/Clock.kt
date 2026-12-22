package com.duaco.pinguino

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import java.util.Calendar

/** Reloj LCD de siete segmentos, con los segmentos apagados visibles como en un Casio. */
class SegmentClock(private val ui: Ui) : View(ui.ctx) {
    var text = "00:00"; set(v) { if (field != v) { field = v; contentDescription = v; invalidate() } }
    var hot = false; set(v) { if (field != v) { field = v; invalidate() } }
    private val on = Paint(Paint.ANTI_ALIAS_FLAG)
    private val off = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ui.t.faint }
    private val accent = ui.paint(ui.t.accent)
    private val segs = Array(7) { Path() }
    private var dw = 0f; private var dh = 0f; private var gap = 0f; private var colon = 0f

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        // 4 dígitos + 4 huecos + dos puntos + inclinación
        dh = minOf(h.toFloat(), w / (4 * .54f + 4 * .11f + .17f + .08f))
        dw = dh * .54f; gap = dh * .11f; colon = dh * .17f
        val t = dh * .125f; val k = t / 2; val s = dh * .012f
        val l = k; val r = dw - k; val top = k; val mid = dh / 2; val bot = dh - k
        fun hz(p: Path, y: Float) = p.run { reset(); moveTo(l + s, y); lineTo(l + k + s, y - k); lineTo(r - k - s, y - k); lineTo(r - s, y); lineTo(r - k - s, y + k); lineTo(l + k + s, y + k); close() }
        fun vt(p: Path, x: Float, a: Float, b: Float) = p.run { reset(); moveTo(x, a + s); lineTo(x + k, a + k + s); lineTo(x + k, b - k - s); lineTo(x, b - s); lineTo(x - k, b - k - s); lineTo(x - k, a + k + s); close() }
        hz(segs[0], top); vt(segs[1], r, top, mid); vt(segs[2], r, mid, bot); hz(segs[3], bot)
        vt(segs[4], l, mid, bot); vt(segs[5], l, top, mid); hz(segs[6], mid)
    }

    override fun onDraw(c: Canvas) {
        on.color = if (hot) ui.t.accent else ui.t.ink
        c.save()
        c.translate(dh * .07f, (height - dh) / 2); c.skew(-.07f, 0f)
        for (ch in text) {
            if (ch == ':') {
                val s = dh * .105f
                for (y in floatArrayOf(.3f, .64f)) c.drawRect(colon / 2 - s / 2, dh * y, colon / 2 + s / 2, dh * y + s, accent)
                c.translate(colon + gap, 0f)
            } else {
                val m = MASK.getOrElse(ch - '0') { 0 }
                for (i in 0..6) if (m shr i and 1 == 0) c.drawPath(segs[i], off)
                for (i in 0..6) if (m shr i and 1 == 1) c.drawPath(segs[i], on)
                c.translate(dw + gap, 0f)
            }
        }
        c.restore()
    }

    private companion object {
        val MASK = intArrayOf(0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F)
    }
}

/** Pingüino de 10×11 píxeles. */
object Penguin {
    private val BODY = """
...KKKK...
..KKKKKK..
..KWKKWK..
..KKOOKK..
.KKWWWWKK.
.KWWWWWWK.
KKWWWWWWKK
K.WWWWWW.K
..WWWWWW..
..KWWWWK..
..OO..OO.."""
    private fun grid(s: String) = s.trim('\n').split('\n')
    val stand = grid(BODY)
    val sleep = stand.toMutableList().also { it[2] = "..KKKKKK.." }.toList()
    val hop = stand.toMutableList().also { it[5] = "KKWWWWWWKK"; it[6] = "K.WWWWWW.K"; it[7] = "..WWWWWW.."; it[10] = ".OO....OO." }.toList()

    val swim = grid("""
.......KKK..
.KKKKKKKWKOO
KKKKKKKKKKK.
OKWWWWWWWK..
O...KKK.....""")

    fun draw(c: Canvas, g: List<String>, x: Float, y: Float, px: Float, k: Paint, w: Paint, o: Paint) {
        for ((r, line) in g.withIndex()) for ((i, ch) in line.withIndex()) {
            val p = when (ch) { 'K' -> k; 'W' -> w; 'O' -> o; else -> continue }
            c.drawRect(x + i * px, y + r * px, x + (i + 1) * px, y + (r + 1) * px, p)
        }
    }
}

/** El día como código de barras: lo vivido se apaga, el pingüino camina sobre el ahora, los puntos son lo que viene. */
class DayStrip(private val ui: Ui) : View(ui.ctx) {
    class Mark(val at: Long, val alarm: Boolean)
    var marks: List<Mark> = emptyList(); set(v) { field = v; invalidate() }
    var sleepy = false; set(v) { field = v; invalidate() }
    var diving = false; set(v) { field = v; invalidate() }
    private var hopping = 0f
    private val ink = ui.paint(ui.t.ink); private val past = ui.paint(ui.t.faint); private val dot = ui.paint(ui.t.dim)
    private val accent = ui.paint(ui.t.accent); private val belly = ui.paint(ui.t.panel)
    private val txt = ui.paint(ui.t.dim, 9.5f)

    init { contentDescription = "Tira del día" }

    fun hop() {
        android.animation.ValueAnimator.ofFloat(0f, 1f, 0f, .5f, 0f).setDuration(520).apply {
            addUpdateListener { hopping = it.animatedValue as Float; invalidate() }; start()
        }
    }

    private fun xOf(ms: Long, w: Float): Float {
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        return (c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)) / 1440f * w
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val px = ui.dp(2.2f)
        val base = height - ui.dp(16f); val top = px * 11 + ui.dp(8f)
        val now = xOf(System.currentTimeMillis(), w)
        val n = 73; val bw = ui.dp(1.6f)
        for (i in 0 until n) {
            val x = i * (w - bw) / (n - 1)
            c.drawRect(x, top + if (i % 3 == 0) 0f else ui.dp(5f), x + bw, base, if (x < now) past else ink)
        }
        for (m in marks) {
            val x = xOf(m.at, w).coerceIn(ui.dp(3f), w - ui.dp(3f)); val y = top - ui.dp(7f); val r = ui.dp(2.5f)
            if (m.alarm) c.drawRect(x - r, y - r, x + r, y + r, accent) else c.drawCircle(x, y, r, dot)
        }
        c.drawRect(now - ui.dp(1.2f), top - ui.dp(3f), now + ui.dp(1.2f), base + ui.dp(2f), accent)
        if (App.store.penguin == "sí") {
            val pw = px * if (diving) 12 else 10
            val g = if (diving) Penguin.swim else if (hopping > .1f) Penguin.hop else if (sleepy) Penguin.sleep else Penguin.stand
            val x = (now - pw / 2).coerceIn(0f, w - pw)
            Penguin.draw(c, g, x, top - ui.dp(3f) - px * g.size - hopping * ui.dp(5f), px, ink, belly, accent)
            if (diving) { // burbujas
                for ((i, q) in floatArrayOf(6f, 12f, 16f).withIndex()) c.drawCircle((x - ui.dp(q - 2)).let { if (it < 0) x + pw + ui.dp(q) else it }, top - ui.dp(9f + i * 5), ui.dp(1.6f - i * .3f), dot)
            } else if (sleepy && hopping == 0f) c.drawText("z z", if (x > w / 2) x - ui.dp(22f) else x + pw + ui.dp(4f), ui.dp(12f), txt)
        } else {
            val s = ui.dp(5f); val y = top - ui.dp(3f)
            c.drawPath(Path().apply { moveTo(now, y + s); lineTo(now - s, y - s * .6f); lineTo(now + s, y - s * .6f); close() }, accent)
        }
        for (h in 0..24 step 6) {
            val s = "%02d".format(h); val tw = txt.measureText(s)
            c.drawText(s, (h / 24f * w - tw / 2).coerceIn(0f, w - tw), height - ui.dp(2f), txt)
        }
    }
}
