package com.duaco.pinguino

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.provider.AlarmClock
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.IsoFields
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/** Pantalla principal: hora, día, música y tus apps como texto. */
@SuppressLint("ViewConstructor")
class HomePage(private val ui: Ui, private val sig: Signals, private val cb: Callback) : LinearLayout(ui.ctx) {
    interface Callback {
        fun open(e: Entry, v: View)
        fun favMenu(e: Entry, v: View)
        fun prompt()
        fun askAi()
        fun focusMenu()
        fun stopFocus(); fun clock(); fun profile()
        fun update()
    }

    private val date = ui.label("", ui.t.ink); private val batt = ui.label("")
    private val clock = ClockView(ui, App.store.clock)
    private val status = ui.tv("", 13f, ui.t.dim)
    val strip = DayStrip(ui)
    private val music = ui.tv("", 14f)
    private val favs = Favs()
    private var pulled = 0f; private var grab = 0f; private var notch = 0
    private var spring: ValueAnimator? = null
    private var speech: String? = null; private var says = 0
    private var focusing = false
    private var statusKind = 0 // 0 nada, 1 alarma, 2 evento, 3 versión nueva, 4 mensaje de otra app
    private val hush = Runnable { speech = null; refreshStatus() }

    init {
        orientation = VERTICAL; clipChildren = false; clipToPadding = false; setPadding(ui.dp(24), ui.dp(12), ui.dp(24), ui.dp(10))
        addView(ui.row(date, View(context), batt).apply { getChildAt(1).layoutParams = lp(0, 1, 1f) }, lp(MATCH, WRAP))
        clock.setOnClickListener { if (App.store.focusUntil > System.currentTimeMillis()) cb.stopFocus() else cb.clock() }
        clock.setOnLongClickListener { ui.tick(clock, true); cb.focusMenu(); true }
        addView(clock, lp(MATCH, ui.dp(118), t = ui.dp(18)))
        status.maxLines = 2; status.gravity = Gravity.CENTER_VERTICAL
        addView(status, lp(MATCH, ui.dp(38), t = ui.dp(12)))
        strip.setOnClickListener {
            speech = Wisdom.say(says++, sig); strip.hop(); ui.tick(strip, true); refreshStatus()
            removeCallbacks(hush); postDelayed(hush, 7000)
        }
        addView(strip, lp(MATCH, ui.dp(88), t = ui.dp(10)))
        music.setPadding(0, ui.dp(12), 0, ui.dp(4)); music.visibility = GONE
        addView(music, lp(MATCH, WRAP))
        addView(favs, lp(MATCH, 0, 1f, t = ui.dp(6), b = ui.dp(8)))
        val cursor = View(context).apply { background = ui.box(ui.t.accent, 0f) }; favs.clipChildren = false
        addView(ui.row(ui.tv("❯", 15f, ui.t.accent, ui.pixel), ui.tv(tr("buscar, calcular, preguntar", "search, calculate, ask"), 14f, ui.t.dim).apply { setPadding(ui.dp(10), 0, ui.dp(4), 0) }).apply {
            addView(cursor, lp(ui.dp(8), ui.dp(16)))
            contentDescription = tr("Buscar o preguntar", "Search or ask")
            setOnClickListener { cb.prompt() }; setOnLongClickListener { ui.tick(this, true); cb.askAi(); true }
        }, lp(MATCH, ui.dp(44)))
    }

    private fun start(i: Intent) { runCatching { context.startActivity(i) } }

    /** Cada minuto y al volver. */
    fun refresh() {
        val today = LocalDate.now(); val loc = uiLocale
        date.text = today.format(DateTimeFormatter.ofPattern("EEE d MMM", loc)).replace(".", "").uppercase(loc) + " · S" + today.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) + (Profiles.badge?.let { " · " + it.uppercase(loc) } ?: "")
        if (Profiles.on) date.setOnClickListener { ui.tick(it); cb.profile() } else { date.setOnClickListener(null); date.isClickable = false }
        val b = sig.battery
        batt.text = (if (sig.charging) "+" else "") + "$b%"; batt.setTextColor(if (b < 20 && !sig.charging) ui.t.accent else ui.t.dim)
        refreshClock(); refreshStrip(); refreshStatus(); refreshMusic(); favs.refresh()
    }

    /** true si está en foco (y necesita latido por segundo). */
    fun refreshClock(): Boolean {
        val left = App.store.focusUntil - System.currentTimeMillis()
        val on = left > 0
        if (on != focusing) { focusing = on; strip.diving = on; favs.alpha = if (on) .35f else 1f; post { refreshStatus() } }
        clock.hot = on
        if (on) { val s = left / 1000; clock.show(if (s < 6000) "%02d:%02d".format(s / 60, s % 60) else "%02d:%02d".format(s / 3600, s / 60 % 60)) }
        else {
            val c = Calendar.getInstance(); val h24 = c.get(Calendar.HOUR_OF_DAY); var h = h24
            if (!DateFormat.is24HourFormat(context)) h = (h + 11) % 12 + 1
            clock.show("%02d:%02d".format(h, c.get(Calendar.MINUTE)), h24, c.get(Calendar.MINUTE))
        }
        return on
    }

    private fun refreshStrip() {
        val now = System.currentTimeMillis()
        val c = Calendar.getInstance(); strip.sleepy = c.get(Calendar.HOUR_OF_DAY).let { it >= 23 || it < 6 }
        c.set(Calendar.HOUR_OF_DAY, 23); c.set(Calendar.MINUTE, 59); val end = c.timeInMillis
        strip.marks = sig.events(now, end).map { DayStrip.Mark(it.at, false) } + listOfNotNull(sig.nextAlarm?.takeIf { it <= end }?.let { DayStrip.Mark(it, true) })
    }

    private fun refreshStatus() {
        val now = System.currentTimeMillis()
        val ev = sig.events(now, now + 6 * 3_600_000L).firstOrNull(); val al = sig.nextAlarm
        statusKind = 0
        status.text = when {
            speech != null -> speech
            App.store.message.isNotEmpty() -> { statusKind = 4; App.store.message }
            focusing -> tr("bajo el agua. toca el reloj para salir a respirar.", "underwater. tap the clock to come up for air.")
            ev != null && (al == null || ev.at < al) -> { statusKind = 2; tr("${ev.title} en ${duration(ev.at - now)}", "${ev.title} in ${duration(ev.at - now)}") }
            al != null && al - now < 24 * 3_600_000L -> { statusKind = 1; tr("próxima alarma en ${duration(al - now)}", "next alarm in ${duration(al - now)}") }
            App.updates.found?.let { it.code != App.store.updateSkipped } == true -> { statusKind = 3; tr("hay una versión nueva. toca para actualizar.", "there's a new version. tap to update.") }
            else -> Wisdom.creedOfDay()
        }
        status.setTextColor(if (speech != null) ui.t.ink else if (statusKind >= 3) ui.t.accent else ui.t.dim)
        if (statusKind == 0) { status.setOnClickListener(null); status.isClickable = false }
        else status.setOnClickListener {
            if (statusKind == 4) { App.store.message = ""; refreshStatus() } else if (statusKind == 3) cb.update() else start(if (statusKind == 1) Intent(AlarmClock.ACTION_SHOW_ALARMS) else Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR))
        }
    }

    fun refreshMusic() {
        val m = sig.media()
        music.visibility = if (m == null) GONE else VISIBLE
        if (m == null) return
        music.text = (if (m.playing) "■ " else "► ") + m.title + if (m.artist.isNotEmpty()) " · ${m.artist}" else ""
        music.setTextColor(if (m.playing) ui.t.ink else ui.t.dim)
        music.setOnClickListener {
            ui.tick(music); m.ctl.transportControls.run { if (m.playing) pause() else play() }; postDelayed({ refreshMusic() }, 400)
        }
        music.setOnLongClickListener { context.packageManager.getLaunchIntentForPackage(m.ctl.packageName)?.let(::start); true }
    }

    // ── lámina elástica: fija arriba y abajo, agarrada donde pusiste el dedo ──
    fun pull(dy: Float, tension: Float, x: Float, y0: Float) {
        spring?.cancel()
        grab = y0.coerceIn(height * .42f, height * .72f); fingerX = x; tense = tension
        val max = minOf(ui.dp(230f), grab * .6f) // con este tope nada se voltea
        stretch(Math.signum(dy) * max * (1 - exp(-abs(dy) / max))) // cada vez cuesta más
        val n = (tension * 10).toInt(); if (n != notch) { if (n > notch) ui.tick(this); notch = n }
    }

    /** Suelta la lámina: vibra hasta quedarse quieta, o vuelve de golpe si ya no se ve. */
    fun relax(bounce: Boolean) {
        spring?.cancel(); notch = 0
        val from = pulled; val was = tense
        if (!bounce || from == 0f) { tense = 0f; return stretch(0f) }
        spring = ValueAnimator.ofFloat(0f, 1f).setDuration(640).apply {
            interpolator = null
            addUpdateListener { val t = it.animatedValue as Float; tense = was * (1 - t); stretch(if (t >= 1f) 0f else from * exp(-5.5f * t) * cos(t * 5 * PI.toFloat())) }
            start()
        }
    }

    // ── la tensión se ve: líneas de osciloscopio detrás del texto, que se curvan hacia el dedo ──
    private var tense = 0f; private var fingerX = 0f
    private val wire = ui.paint(ui.t.faint).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
    private val curve = Path()
    override fun dispatchDraw(c: Canvas) {
        if (pulled != 0f && tense > 0f) wires(c)
        super.dispatchDraw(c)
    }
    private fun wires(c: Canvas) {
        val w = width.toFloat(); val gap = ui.dp(17f); val n = (height / gap).toInt()
        val shake = ((tense - .55f) / .45f).coerceIn(0f, 1f).let { it * it } * ui.dp(3f)
        val time = SystemClock.uptimeMillis() % 100_000 / 1000f
        val show = (tense * 2.5f).coerceAtMost(1f)
        for (i in 1..n) {
            val y = i * gap
            val near = (1 - abs(y - grab) / (height * (.12f + .3f * tense))).coerceIn(0f, 1f) // el calor se extiende desde el dedo
            val lift = warp(y) - y
            wire.color = Ui.mix(Ui.mix(ui.t.bg, ui.t.faint, show), ui.t.accent, near * near * tense)
            wire.strokeWidth = ui.dp(1f + near * tense * 1.1f)
            curve.rewind()
            for (k in 0..STEPS) {
                val x = w * k / STEPS; val q = (x - fingerX) / (w * .3f); val bell = exp(-q * q)
                val v = y + lift * (.25f + 1.05f * bell) + shake * near * bell * sin(x * .045f / ui.dp(1f) * 3 + time * 46 + i * 1.7f)
                if (k == 0) curve.moveTo(x, v) else curve.lineTo(x, v)
            }
            c.drawPath(curve, wire)
        }
        if (shake > 0f) postInvalidateOnAnimation() // tiembla aunque el dedo no se mueva
    }

    /** Dónde queda la altura y al deformar la lámina. */
    private fun warp(y: Float): Float {
        val t = (if (y < grab) y / grab else (height - y) / (height - grab)).coerceIn(0f, 1f)
        return y + pulled * t * t * (3 - 2 * t)
    }
    private fun stretch(d: Float) {
        pulled = d; invalidate()
        fun set(v: View, top: Float) {
            if (d == 0f || v.height == 0) { v.translationY = 0f; v.scaleY = 1f; v.scaleX = 1f; return }
            val a = warp(top); val k = (warp(top + v.height) - a) / v.height
            v.pivotX = if (Hand.favsRight && v.parent === favs) v.width.toFloat() else 0f; v.pivotY = 0f; v.translationY = a - top; v.scaleY = k; v.scaleX = 1 - (k - 1).coerceAtLeast(0f) * .16f // se adelgaza al estirarse
        }
        for (i in 0 until childCount) getChildAt(i).let { v ->
            if (v === favs) for (j in 0 until favs.childCount) favs.getChildAt(j).let { set(it, favs.top + it.top.toFloat()) } else set(v, v.top.toFloat())
        }
    }

    fun refreshFavs() = favs.refresh()
    /** Cuántos favoritos se ven aquí; los demás continúan en la consola. */
    val favsShown get() = favs.fits

    /** Reparte el alto disponible: igual de cómodo en un S23 que en un S23 Ultra. */
    private inner class Favs : ViewGroup(context) {
        private var shown: List<Any> = listOf(0)
        fun refresh() {
            val list = App.repo.favs().take(Hand.favs); val now = list.map { listOf(it.key, it.label, NotifService.counts[it.pkg] ?: 0) }
            if (now == shown) return
            shown = now; removeAllViews()
            list.forEachIndexed { i, e ->
                val n = NotifService.counts[e.pkg] ?: 0
                addView(ui.row(ui.tv("%02d".format(i), 11f, ui.t.dim, ui.pixel), ui.tv(e.label, 25f)).apply {
                    getChildAt(0).layoutParams = lp(ui.dp(30), WRAP)
                    getChildAt(1).layoutParams = lp(WRAP, WRAP, 0f).apply { weight = 0f }
                    if (n > 0) addView(ui.tv(" ${minOf(n, 99)} ", 12f, ui.t.bg, ui.pixel).apply {
                        background = ui.box(ui.t.accent, 4f); setPadding(ui.dp(2), ui.dp(3), ui.dp(2), ui.dp(3)); minWidth = ui.dp(20); gravity = Gravity.CENTER
                    }, lp(WRAP, WRAP, l = ui.dp(10)))
                    if (Hand.favsRight) { // espejo: número al borde derecho y el globo hacia adentro
                        val v = List(childCount) { getChildAt(it) }.reversed(); removeAllViews(); v.forEach(::addView); gravity = Gravity.END or Gravity.CENTER_VERTICAL
                        (v.last() as android.widget.TextView).gravity = Gravity.END
                        if (v.size > 2) (v[0].layoutParams as LinearLayout.LayoutParams).setMargins(0, 0, ui.dp(10), 0)
                    }
                    contentDescription = e.label + if (n > 0) tr(", $n notificaciones", ", $n notifications") else ""
                    Touch.on(ui, this)
                    setOnClickListener { Touch.burst(this); postDelayed({ cb.open(e, this) }, 70) } // que alcance a verse la onda
                    setOnLongClickListener { ui.tick(this, true); Touch.burst(this); cb.favMenu(e, this); true }
                })
            }
        }
        private val minH = maxOf(ui.dp(28), ui.sp(26f).toInt())
        var fits = Hand.favs; private set
        private fun rowH(h: Int) = if (fits == 0) 0 else (h / fits).coerceAtMost(ui.dp(58))
        override fun onMeasure(ws: Int, hs: Int) {
            val w = MeasureSpec.getSize(ws); val h = MeasureSpec.getSize(hs); setMeasuredDimension(w, h)
            fits = minOf(childCount, h / minH)
            for (i in 0 until childCount) {
                val r = getChildAt(i) as LinearLayout
                (r.getChildAt(if (Hand.favsRight) r.childCount - 2 else 1) as android.widget.TextView).maxWidth = w - ui.dp(80)
                r.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(rowH(h), MeasureSpec.EXACTLY))
            }
        }
        override fun onLayout(c: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val rh = rowH(b - t); val top = maxOf(0, b - t - rh * fits) // apoyadas abajo, cerca del pulgar
            for (i in 0 until childCount) getChildAt(i).run {
                val at = if (Hand.firstBelow) fits - 1 - i else i
                if (i < fits) layout(0, top + at * rh, r - l, top + (at + 1) * rh) else layout(0, 0, 0, 0)
            }
        }
    }
}

private const val STEPS = 36
