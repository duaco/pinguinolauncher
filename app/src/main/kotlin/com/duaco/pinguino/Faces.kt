package com.duaco.pinguino

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Lo que una carátula necesita saber. text ya respeta 12/24 h; h va de 0 a 23. */
class Moment(val text: String, val h: Int, val m: Int)

/** Carátula de reloj. Para crear una: esta clase y una línea en [Clocks.all]. */
abstract class Face(protected val ui: Ui) {
    /** Sabe mostrar una cuenta atrás "31:59"; si no, durante la inmersión se usa el lcd. */
    open val digits = true
    open val animated = false
    protected val ink = ui.paint(ui.t.ink); protected val dim = ui.paint(ui.t.dim); protected val faint = ui.paint(ui.t.faint); protected val accent = ui.paint(ui.t.accent)
    /** k: avance de la animación desde old (1 = quieto). */
    abstract fun draw(c: Canvas, w: Float, h: Float, now: Moment, old: Moment, k: Float, hot: Boolean)

    /** Tamaño en px para que s quepa en room, sin pasar de max. */
    protected fun fit(p: Paint, s: String, max: Float, room: Float): Float { p.textSize = max; val m = p.measureText(s); if (m > room) p.textSize = max * room / m; return p.textSize }
    /** Alto real de los números con la letra actual del pincel. */
    protected fun tall(p: Paint): Float { val r = android.graphics.Rect(); p.getTextBounds("0", 0, 1, r); return r.height().toFloat() }
}

object Clocks {
    class Def(val id: String, val about: String, val make: (Ui) -> Face)
    val all get() = listOf(
        Def("lcd", tr("casio, 7 segmentos", "casio, 7 segments"), ::LcdFace),
        Def("flip", tr("de paletas, aeropuerto", "split-flap, airport"), ::FlipFace),
        Def("matriz", tr("puntos de led", "led dots"), ::DotFace),
        Def("nixie", tr("tubos de neón", "neon tubes"), ::NixieFace),
        Def("agujas", tr("análogo y digital", "analog and digital"), ::HandsFace),
        Def("cinta", tr("sintonía de radio", "radio tuning"), ::TapeFace),
        Def("palabras", tr("la hora hablada", "time in words"), ::WordFace),
        Def("binario", tr("bcd: suma cada columna", "bcd: add up each column"), ::BinaryFace),
    )
    fun of(id: String) = all.firstOrNull { it.id == id } ?: all[0]
}

class ClockView(private val ui: Ui, id: String) : View(ui.ctx) {
    private val face = Clocks.of(id).make(ui)
    private val lcd by lazy { if (face is LcdFace) face else LcdFace(ui) }
    private var now = Moment("00:00", 0, 0); private var old = now; private var k = 1f
    private var anim: ValueAnimator? = null
    var hot = false; set(v) { if (field != v) { field = v; invalidate() } }

    fun show(text: String, h: Int = now.h, m: Int = now.m) {
        if (text == now.text && h == now.h) return
        old = now; now = Moment(text, h, m); contentDescription = text; anim?.cancel(); k = 1f
        if (face.animated && !hot && isShown) anim = ValueAnimator.ofFloat(0f, 1f).setDuration(420).apply { addUpdateListener { k = it.animatedValue as Float; invalidate() }; start() }
        invalidate()
    }
    override fun onDetachedFromWindow() { anim?.end(); super.onDetachedFromWindow() }
    override fun onDraw(c: Canvas) = (if (hot && !face.digits) lcd else face).draw(c, width.toFloat(), height.toFloat(), now, old, k, hot)
}

/** Siete segmentos, con los apagados visibles como en un Casio. */
class LcdFace(ui: Ui) : Face(ui) {
    private val on = ui.paint(ui.t.ink)
    private val segs = Array(7) { Path() }
    private var dw = 0f; private var dh = 0f; private var gap = 0f; private var colon = 0f; private var size = 0f to 0f

    private fun shape(w: Float, h: Float) {
        size = w to h
        // 4 dígitos + 4 huecos + dos puntos + inclinación
        dh = minOf(h, w / (4 * .54f + 4 * .11f + .17f + .08f))
        dw = dh * .54f; gap = dh * .11f; colon = dh * .17f
        val t = dh * .125f; val k = t / 2; val s = dh * .012f
        val l = k; val r = dw - k; val top = k; val mid = dh / 2; val bot = dh - k
        fun hz(p: Path, y: Float) = p.run { reset(); moveTo(l + s, y); lineTo(l + k + s, y - k); lineTo(r - k - s, y - k); lineTo(r - s, y); lineTo(r - k - s, y + k); lineTo(l + k + s, y + k); close() }
        fun vt(p: Path, x: Float, a: Float, b: Float) = p.run { reset(); moveTo(x, a + s); lineTo(x + k, a + k + s); lineTo(x + k, b - k - s); lineTo(x, b - s); lineTo(x - k, b - k - s); lineTo(x - k, a + k + s); close() }
        hz(segs[0], top); vt(segs[1], r, top, mid); vt(segs[2], r, mid, bot); hz(segs[3], bot)
        vt(segs[4], l, mid, bot); vt(segs[5], l, top, mid); hz(segs[6], mid)
    }

    override fun draw(c: Canvas, w: Float, h: Float, now: Moment, old: Moment, k: Float, hot: Boolean) {
        if (size.first != w || size.second != h) shape(w, h)
        on.color = if (hot) ui.t.accent else ui.t.ink
        c.save()
        c.translate(dh * .07f, (h - dh) / 2); c.skew(-.07f, 0f)
        for (ch in now.text) {
            if (ch == ':') {
                val s = dh * .105f
                for (y in floatArrayOf(.3f, .64f)) c.drawRect(colon / 2 - s / 2, dh * y, colon / 2 + s / 2, dh * y + s, accent)
                c.translate(colon + gap, 0f)
            } else {
                val m = MASK.getOrElse(ch - '0') { 0 }
                for (i in 0..6) if (m shr i and 1 == 0) c.drawPath(segs[i], faint)
                for (i in 0..6) if (m shr i and 1 == 1) c.drawPath(segs[i], on)
                c.translate(dw + gap, 0f)
            }
        }
        c.restore()
    }
    private companion object { val MASK = intArrayOf(0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F) }
}

/** Paletas que caen, como en los aeropuertos. */
class FlipFace(ui: Ui) : Face(ui) {
    override val animated = true
    private val card = ui.paint(if (ui.t.dark) Ui.mix(ui.t.panel, ui.t.ink, .1f) else ui.t.ink)
    private val num = ui.paint(if (ui.t.dark) ui.t.ink else ui.t.bg, 0f, Typeface.create("sans-serif-condensed", Typeface.BOLD)).apply { textAlign = Paint.Align.CENTER }
    private val slit = ui.paint(ui.t.bg)

    override fun draw(c: Canvas, w: Float, h: Float, now: Moment, old: Moment, k: Float, hot: Boolean) {
        val gap = ui.dp(12f); val cw = (w - gap) / 2; val r = ui.dp(12f); val mid = h / 2
        num.color = if (hot) ui.t.accent else if (ui.t.dark) ui.t.ink else ui.t.bg
        fit(num, "00", h * 1.12f, cw * .86f); val base = mid + tall(num) / 2
        val a = now.text.split(':'); val b = old.text.split(':')
        for (i in 0..1) {
            c.save(); c.translate(i * (cw + gap), 0f)
            fun half(s: String, top: Boolean, scale: Float = 1f) {
                c.save(); c.scale(1f, scale, 0f, mid)
                if (top) c.clipRect(0f, 0f, cw, mid) else c.clipRect(0f, mid, cw, h)
                c.drawRoundRect(0f, 0f, cw, h, r, r, card); c.drawText(s, cw / 2, base, num); c.restore()
            }
            val new = a[i]; val was = if (k < 1f) b.getOrElse(i) { new } else new
            half(new, true); half(was, false)
            if (was != new) { if (k < .5f) half(was, true, 1 - k * 2) else half(new, false, k * 2 - 1) }
            c.drawRect(0f, mid - ui.dp(1f), cw, mid + ui.dp(1f), slit)
            for (x in floatArrayOf(0f, cw - ui.dp(5f))) c.drawRect(x, mid - ui.dp(7f), x + ui.dp(5f), mid + ui.dp(7f), slit)
            c.restore()
        }
        for (y in floatArrayOf(.36f, .64f)) c.drawRect(w / 2 - ui.dp(2.5f), h * y - ui.dp(2.5f), w / 2 + ui.dp(2.5f), h * y + ui.dp(2.5f), accent)
    }
}

/** Marcador de puntos de 25×9. */
class DotFace(ui: Ui) : Face(ui) {
    override fun draw(c: Canvas, w: Float, h: Float, now: Moment, old: Moment, k: Float, hot: Boolean) {
        val p = minOf(w / 25, h / 9); val x0 = (w - p * 25) / 2; val y0 = (h - p * 9) / 2; val r = p * .4f
        val on = HashMap<Int, Paint>(); var col = 0
        for (ch in now.text) {
            if (ch == ':') { on[col + 3 * 25] = accent; on[col + 5 * 25] = accent; col += 2; continue }
            val g = FONT.getOrNull(ch - '0') ?: continue
            for (y in 0..6) for (x in 0..4) if (g[y] shr (4 - x) and 1 == 1) on[col + x + (y + 1) * 25] = if (hot) accent else ink
            col += 6
        }
        for (i in 0 until 225) c.drawCircle(x0 + (i % 25 + .5f) * p, y0 + (i / 25 + .5f) * p, r, on[i] ?: faint)
    }
    private companion object {
        val FONT = listOf(
            intArrayOf(14, 17, 19, 21, 25, 17, 14), intArrayOf(4, 12, 4, 4, 4, 4, 14), intArrayOf(14, 17, 1, 2, 4, 8, 31), intArrayOf(31, 2, 4, 2, 1, 17, 14), intArrayOf(2, 6, 10, 18, 31, 2, 2),
            intArrayOf(31, 16, 30, 1, 1, 17, 14), intArrayOf(6, 8, 16, 30, 17, 17, 14), intArrayOf(31, 1, 2, 4, 8, 8, 8), intArrayOf(14, 17, 17, 14, 17, 17, 14), intArrayOf(14, 17, 17, 15, 1, 2, 12))
    }
}

/** Tubos de neón: el vidrio siempre es oscuro para que brillen también de día. */
class NixieFace(ui: Ui) : Face(ui) {
    private val glass = ui.paint(if (ui.t.dark) ui.t.panel else ui.t.ink)
    private val rim = ui.paint(ui.t.dim).apply { style = Paint.Style.STROKE; strokeWidth = ui.dp(1.2f) }
    private val hotC = Ui.mix(ui.t.accent, Color.WHITE, .45f)
    private val num = ui.paint(hotC, 0f, Typeface.create("sans-serif-light", Typeface.NORMAL)).apply { textAlign = Paint.Align.CENTER }
    private val glow = Paint(num).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
    private val off = Paint(num).apply { style = Paint.Style.STROKE; strokeWidth = ui.dp(.7f); color = Ui.mix(glass.color, ui.t.accent, .22f) }

    override fun draw(c: Canvas, w: Float, h: Float, now: Moment, old: Moment, k: Float, hot: Boolean) {
        val mid = ui.dp(16f); val g = ui.dp(6f); val tw = (w - mid - g * 4) / 4; val foot = ui.dp(9f); val r = minOf(tw / 2, ui.dp(26f))
        num.textSize = h * .66f; val m = num.measureText("0"); if (m > tw * .62f) num.textSize *= tw * .62f / m
        glow.textSize = num.textSize; off.textSize = num.textSize
        val base = (h - foot) / 2 + ui.dp(4f) + tall(num) / 2; var x = 0f
        for (ch in now.text) {
            if (ch == ':') {
                for (y in floatArrayOf(.38f, .62f)) c.drawCircle(x + mid / 2, h * y, ui.dp(2.6f), accent)
                x += mid + g; continue
            }
            c.drawRoundRect(x, 0f, x + tw, h - foot + ui.dp(4f), r, r, glass); c.drawRect(x, h / 2, x + tw, h - foot, glass)
            c.drawRect(x + tw * .12f, h - foot, x + tw * .88f, h - ui.dp(4f), dim) // casquillo y patas
            for (i in 0..4) c.drawRect(x + tw * (.2f + i * .15f) - ui.dp(.7f), h - ui.dp(4f), x + tw * (.2f + i * .15f) + ui.dp(.7f), h, dim)
            val cx = x + tw / 2; val s = ch.toString()
            for (o in arrayOf("8", "3")) c.drawText(o, cx, base, off) // los cátodos apagados detrás
            for ((sw, a) in arrayOf(14f to 22, 8f to 40, 4f to 90)) { glow.strokeWidth = ui.dp(sw); glow.color = ui.t.accent; glow.alpha = a; c.drawText(s, cx, base, glow) }
            c.drawText(s, cx, base, num)
            c.drawLine(x + tw * .16f, r, x + tw * .16f, h * .55f, rim.apply { alpha = 90 }) // reflejo
            x += tw + g
        }
    }
}

/** Reloj de estación con la hora digital al lado. */
class HandsFace(ui: Ui) : Face(ui) {
    override val digits = false
    private val hand = ui.paint(ui.t.ink).apply { strokeCap = Paint.Cap.BUTT }
    private val txt = ui.paint(ui.t.ink); private val plate = ui.paint(ui.t.panel)
    override fun draw(c: Canvas, w: Float, h: Float, now: Moment, old: Moment, k: Float, hot: Boolean) {
        val r = minOf(h, w * .45f) / 2; val cy = h / 2
        fun ray(deg: Float, a: Float, b: Float, wide: Float, p: Paint) { val q = deg * PI.toFloat() / 180; p.strokeWidth = ui.dp(wide); c.drawLine(r + sin(q) * a, cy - cos(q) * a, r + sin(q) * b, cy - cos(q) * b, p) }
        c.drawCircle(r, cy, r, plate)
        for (i in 0 until 60) if (i % 5 == 0) ray(i * 6f, r * .76f, r * .93f, if (i % 15 == 0) 4f else 2.2f, hand) else ray(i * 6f, r * .88f, r * .93f, 1f, dim)
        ray((now.h % 12 + now.m / 60f) * 30, -r * .14f, r * .5f, 6f, hand)
        ray(now.m * 6f, -r * .14f, r * .78f, 3.4f, hand)
        c.drawCircle(r, cy, ui.dp(5f), accent)
        val x = r * 2 + ui.dp(20f)
        fit(txt, now.text, h * .5f, w - x); c.drawText(now.text, x, cy + tall(txt) / 2, txt)
        accent.strokeWidth = 1f; c.drawRect(x, cy + tall(txt) / 2 + ui.dp(12f), x + ui.dp(24f), cy + tall(txt) / 2 + ui.dp(15f), accent)
    }
}

/** Las horas pasan como estaciones bajo una aguja fija. */
class TapeFace(ui: Ui) : Face(ui) {
    override val digits = false
    private val txt = ui.paint(ui.t.ink); private val num = ui.paint(ui.t.dim, 15f).apply { textAlign = Paint.Align.CENTER }
    override fun draw(c: Canvas, w: Float, h: Float, now: Moment, old: Moment, k: Float, hot: Boolean) {
        fit(txt, now.text, h * .5f, w * .6f); txt.textAlign = Paint.Align.CENTER
        c.drawText(now.text, w / 2, tall(txt), txt)
        val top = tall(txt) + ui.dp(12f); val per = w / 200 // px por minuto: algo más de tres horas a la vista
        val t = now.h * 60 + now.m; val half = now.text.take(2).toInt() != now.h // reloj de 12 h
        c.save(); c.clipRect(0f, top, w, h)
        for (q in Math.floorDiv(t - 110, 10) * 10..t + 110 step 10) {
            val x = w / 2 + (q - t) * per; val hour = q.mod(60) == 0; val edge = 1 - Math.abs(x - w / 2) / (w / 2)
            val col = Ui.mix(ui.t.faint, ui.t.ink, (edge * 1.6f).coerceIn(0f, 1f)); hourP.color = col
            c.drawRect(x - ui.dp(if (hour) 1.2f else .7f), top, x + ui.dp(if (hour) 1.2f else .7f), top + ui.dp(if (hour) 20f else if (q.mod(30) == 0) 14f else 9f), hourP)
            if (hour) { val n = q.mod(1440) / 60; num.color = col; c.drawText("%02d".format(if (half) (n + 11) % 12 + 1 else n), x, h - ui.dp(3f), num) }
        }
        c.restore()
        c.drawRect(w / 2 - ui.dp(1.3f), top - ui.dp(4f), w / 2 + ui.dp(1.3f), top + ui.dp(27f), accent)
    }
    private val hourP = ui.paint(ui.t.ink)
}

/** "son las tres / y veintidós / de la tarde". */
class WordFace(ui: Ui) : Face(ui) {
    override val digits = false
    private val a = ui.paint(ui.t.ink)
    override fun draw(c: Canvas, w: Float, h: Float, now: Moment, old: Moment, k: Float, hot: Boolean) {
        val (one, two, three) = spoken(now.h, now.m)
        a.color = ui.t.ink; val s1 = fit(a, one, h * .34f, w); c.drawText(one, 0f, h * .28f, a)
        a.color = ui.t.accent; fit(a, two, s1, w); c.drawText(two, 0f, h * .66f, a)
        a.color = ui.t.dim; fit(a, three, h * .16f, w); c.drawText(three, 0f, h * .93f, a)
    }
}

/** BCD: en cada columna se suman los pesos encendidos. */
class BinaryFace(ui: Ui) : Face(ui) {
    override val digits = false
    private val lab = ui.paint(ui.t.dim, 11f).apply { textAlign = Paint.Align.CENTER }
    override fun draw(c: Canvas, w: Float, h: Float, now: Moment, old: Moment, k: Float, hot: Boolean) {
        val foot = ui.dp(18f); val side = ui.dp(22f); val ph = (h - foot) / 4; val g = ui.dp(4f); val mid = ui.dp(12f); val pw = (w - side - mid) / 4
        val need = intArrayOf(2, 4, 3, 4) // bits que cada columna puede usar
        val n = now.text.filter { it.isDigit() }
        for (r in 0..3) {
            val bit = 3 - r
            c.drawText((1 shl bit).toString(), side / 2 - ui.dp(4f), ph * r + ph / 2 + tall(lab) / 2, lab)
            for (i in 0..3) if (bit < need[i]) {
                val x = side + pw * i + if (i > 1) mid else 0f; val on = n[i] - '0' shr bit and 1 == 1
                c.drawRoundRect(x, ph * r, x + pw - g, ph * (r + 1) - g, ui.dp(4f), ui.dp(4f), if (!on) faint else if (i > 1) accent else ink)
            }
        }
        for (i in 0..3) c.drawText(n[i].toString(), side + pw * i + (if (i > 1) mid else 0f) + (pw - g) / 2, h - ui.dp(3f), lab)
    }
}
