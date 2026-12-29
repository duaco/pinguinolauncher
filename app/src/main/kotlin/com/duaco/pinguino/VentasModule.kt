package com.duaco.pinguino

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.text.InputType
import android.view.View
import android.widget.LinearLayout
import java.time.LocalDate
import java.time.format.TextStyle

/** Cuánto llevas hoy, contra el mismo día de la semana pasada a esta misma hora. */
class VentasModule(ui: Ui, d: Desk) : Module(ui, d, 0) {
    private val v = App.ventas
    private val bars = Bars(ui)
    private val changed: () -> Unit = { requestLayout(); invalidate(); describe() }
    private val poll = object : Runnable { override fun run() { v.refresh(); invalidate(); postDelayed(this, 30_000) } } // pregunta "¿ya toca?"; la frecuencia la pones tú

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), ui.dp(if (v.ready) 206 else 84))
    override fun onAttachedToWindow() { super.onAttachedToWindow(); v.listen(changed); describe() }
    override fun onDetachedFromWindow() { v.unlisten(changed); removeCallbacks(poll); super.onDetachedFromWindow() }
    override fun onVisibilityAggregated(on: Boolean) { super.onVisibilityAggregated(on); removeCallbacks(poll); if (on) poll.run() }

    private fun describe() {
        val t = v.today
        contentDescription = tr("Ventas", "Sales") + ": " + when { !v.ready -> tr("conectar", "connect"); t == null -> v.problem ?: tr("consultando", "loading"); v.hidden -> tr("montos ocultos", "amounts hidden"); else -> Ventas.money(t.total) + ", ${t.orders} tickets" }
    }

    override fun paint(c: Canvas, w: Float, h: Float) {
        val name = tr("Ventas", "Sales"); c.txt(name, pad, ui.dp(32f), 18f)
        if (!v.ready) { c.txt("►", w - pad, ui.dp(33f), 14f, accent, Paint.Align.RIGHT); c.fit(tr("conectar con tu punto de venta", "connect to your point of sale"), pad, ui.dp(62f), 14f, w - pad * 2, dim); return }
        val x0 = pad + ink.measureText(name) + ui.dp(12f)
        val status = v.problem ?: if (v.loading) "…" else if (v.today != null) ago() else ""
        val p = if (v.problem != null) accent else dim
        p.textSize = ui.sp(11f); val sw = minOf(p.measureText(status), w - x0 - pad)
        c.fit(status, w - pad - sw, ui.dp(31f), 11f, sw + 1, p)
        val t = v.today
        c.fit(if (t == null) "$ —" else if (v.hidden) "$ •••••" else Ventas.money(t.total), pad, ui.dp(74f), 32f, w - pad * 2, if (t == null || v.problem != null) dim else ink)
        if (t == null) return
        c.fit(tr("${t.orders} tickets", "${t.orders} tickets") + if (v.hidden) "" else " · " + Ventas.money(t.average) + tr(" c/u", " each"), pad, ui.dp(97f), 13f, w - pad * 2, dim)
        change(t, v.before)?.let { n ->
            val up = n >= 0; val s = ui.dp(4.5f); val y = ui.dp(113f)
            c.drawPath(Path().apply { if (up) { moveTo(pad, y + s); lineTo(pad + s * 2, y + s); lineTo(pad + s, y - s) } else { moveTo(pad, y - s); lineTo(pad + s * 2, y - s); lineTo(pad + s, y + s) }; close() }, if (up) accent else ink)
            c.fit("${Math.abs(n)}% ${versus()}", pad + ui.dp(15f), ui.dp(118f), 13f, w - pad * 2 - ui.dp(15f), if (up) accent else ink)
        }
        c.save(); c.translate(pad, ui.dp(130f)); bars.draw(c, w - pad * 2, h - ui.dp(130f) - ui.dp(12f), t.hours, v.before?.hours.orEmpty(), Ventas.time().hour); c.restore()
    }

    private fun ago() = ((System.currentTimeMillis() - v.at) / 60_000).coerceAtLeast(0).let { m -> if (m < 1) tr("ahora", "now") else if (m < 60) tr("hace $m min", "$m min ago") else tr("hace ${m / 60} h", "${m / 60} h ago") }

    override fun tap(x: Float, y: Float) { ui.tick(this); VentasUi(ui, desk).open() }

    companion object {
        /** Cambio en % a esta misma hora, o null si no hay con qué comparar. */
        fun change(t: Sales, b: Sales?): Int? = b?.until(Ventas.time())?.takeIf { it > 0 }?.let { Math.round((t.total / it - 1) * 100).toInt() }
        fun versus() = Ventas.day().dayOfWeek.getDisplayName(TextStyle.FULL, uiLocale).let { tr("vs $it pasado a esta hora", "vs last $it at this time") }
    }
}

/** Barras por hora (o por día): lo de hoy en tinta, la hora en curso en acento y, detrás, lo de la semana pasada. */
class Bars(private val ui: Ui) {
    private val ink = ui.paint(ui.t.ink); private val old = ui.paint(ui.t.faint); private val hot = ui.paint(ui.t.accent); private val txt = ui.paint(ui.t.dim, 10f)
    fun draw(c: Canvas, w: Float, h: Float, now: Map<Int, Double>, before: Map<Int, Double>, current: Int) {
        val keys = now.keys + before.keys
        val from = minOf(keys.minOrNull() ?: 9, 9); val to = maxOf(keys.maxOrNull() ?: 20, 20)
        row(c, w, h, (from..to).map { k -> Bar(if (k % 3 == 0) "%02d".format(k) else "", now[k] ?: 0.0, before[k] ?: 0.0, k == current) })
    }
    class Bar(val label: String, val now: Double, val before: Double, val hot: Boolean)
    fun row(c: Canvas, w: Float, h: Float, l: List<Bar>) {
        if (l.isEmpty()) return
        val max = l.maxOf { maxOf(it.now, it.before) }.coerceAtLeast(1.0); val base = h - ui.dp(14f); val step = w / l.size; val bw = minOf(step * .7f, ui.dp(26f))
        for ((i, b) in l.withIndex()) {
            val x = i * step + (step - bw) / 2
            fun top(v: Double) = base - (v / max * (base - ui.dp(2f))).toFloat()
            if (b.before > 0) c.drawRect(x, top(b.before), x + bw, base, old)
            if (b.now > 0) c.drawRect(x + bw * .18f, top(b.now), x + bw * .82f, base, if (b.hot) hot else ink)
            c.drawRect(x, base, x + bw, base + ui.dp(1f), old)
            c.drawText(b.label, x + bw / 2 - txt.measureText(b.label) / 2, h - ui.dp(1f), txt)
        }
    }
}

/** Todo lo de ventas que no cabe en el panel: conexión, detalle y preguntas. */
class VentasUi(private val ui: Ui, private val desk: Desk) {
    private val v = App.ventas
    private fun toast(s: String) = App.repo.toast(s)
    fun open() = if (v.ready && !v.expired) detail() else connect()

    // ── conexión ──
    fun connect() = desk.ask(tr("Dirección de tu punto de venta", "Your point of sale's address"), v.url, InputType.TYPE_TEXT_VARIATION_URI) { raw ->
        val url = Casa.address(raw, "")
        if (url == null) { if (raw.isNotBlank()) toast(tr("Dirección no válida. Fuera de tu red debe ser https", "Invalid address. Outside your network it must be https")) }
        else desk.ask(tr("Usuario (el mismo del punto de venta)", "User (same as the point of sale)"), "", InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS) { user ->
            if (user.isNotBlank()) desk.ask(tr("Contraseña: se usa una vez y no se guarda", "Password: used once, never stored"), "", InputType.TYPE_TEXT_VARIATION_PASSWORD) { pass ->
                if (pass.isNotEmpty()) { toast(tr("Conectando…", "Connecting…")); v.connect(url, user.trim(), pass) { e -> toast(if (e == null) tr("Listo", "Done") + if (v.who.isEmpty()) "" else ": ${v.who}" else tr("No se conectó: $e", "Couldn't connect: $e")) } }
            }
        }
    }

    // ── detalle ──
    private var period = 0
    private var shown: Sales? = v.today
    private var error: String? = null
    private var issues: List<Pair<String, String>>? = null

    fun detail() {
        lateinit var again: () -> Unit
        desk.page(tr("Ventas", "Sales")) { c, redraw -> again = redraw; page(c, redraw) }
        if (shown == null) load(again)
        v.health { issues = it; again() }
    }

    private fun load(redraw: () -> Unit) {
        val d = Ventas.day(); val want = period
        val from = when (want) { 1 -> d.minusDays(1); 2 -> d.minusDays(6); 3 -> d.withDayOfMonth(1); else -> d }
        shown = null; error = null; redraw()
        v.range(from, if (want == 1) from else d) { s, e -> if (want == period) { shown = s; error = e; redraw() } }
    }

    private fun page(c: LinearLayout, redraw: () -> Unit) {
        fun head(t: String) = c.addView(ui.label(t, ui.t.accent), lp(MATCH, WRAP, t = ui.dp(22), b = ui.dp(6)))
        fun line(a: String, b: String, hint: String = "", click: (() -> Unit)? = null) = c.addView(ui.row(ui.tv(a, 15f).apply { layoutParams = lp(0, WRAP, 1f, r = ui.dp(10)) },
            ui.tv(hint, 12f, ui.t.dim, ui.pixel).apply { layoutParams = lp(WRAP, WRAP, r = ui.dp(10)) }, ui.tv(b, 14f, ui.t.ink, ui.pixel)).apply { minimumHeight = ui.dp(if (click == null) 34 else 48); if (click != null) setOnClickListener { ui.tick(it); click() } }, lp(MATCH, WRAP))
        fun chips(opts: List<String>, now: Int, pick: (Int) -> Unit) = ui.row().apply { opts.forEachIndexed { i, o -> addView(ui.tv(o, 13f, if (i == now) ui.t.bg else ui.t.dim, ui.pixel).apply {
            setBackgroundColor(if (i == now) ui.t.ink else ui.t.panel); gravity = android.view.Gravity.CENTER; minHeight = ui.dp(44); isSelected = i == now; setOnClickListener { ui.tick(it); pick(i) } }, lp(0, WRAP, 1f)) } }

        c.addView(chips(listOf(tr("hoy", "today"), tr("ayer", "yesterday"), tr("7 días", "7 days"), tr("mes", "month")), period) { period = it; load(redraw) }, lp(MATCH, WRAP, b = ui.dp(18)))
        val s = shown
        if (s == null) c.addView(ui.tv(error ?: tr("consultando…", "loading…"), 15f, if (error != null) ui.t.accent else ui.t.dim), lp(MATCH, WRAP, b = ui.dp(10)))
        else {
            c.addView(ui.tv(Ventas.money(s.total), 44f, ui.t.ink, ui.pixel), lp(MATCH, WRAP))
            if (period == 0) VentasModule.change(s, v.before)?.let { n -> c.addView(ui.tv((if (n >= 0) "+" else "−") + "${Math.abs(n)}% " + VentasModule.versus(), 13f, if (n >= 0) ui.t.accent else ui.t.dim), lp(MATCH, WRAP, t = ui.dp(2))) }
            c.addView(chart(s), lp(MATCH, ui.dp(130), t = ui.dp(14), b = ui.dp(10)))
            line("tickets", Ventas.count(s.orders.toDouble())); line(tr("ticket promedio", "average ticket"), Ventas.money(s.average)); line(tr("piezas", "items"), Ventas.count(s.items))
            line(tr("gastos registrados", "recorded expenses"), Ventas.money(s.spent), if (s.spentCount > 0) "${s.spentCount}" else "")
            if (s.payments.isNotEmpty()) { head(tr("cómo pagaron", "how they paid")); val sum = s.payments.sumOf { it.amount }.coerceAtLeast(1.0); for (l in s.payments) line(l.name, Ventas.money(l.amount), "${Math.round(l.amount / sum * 100)}%") }
            if (s.top.isNotEmpty()) { head(tr("lo más vendido, en dinero", "best sellers, by revenue")); for (l in s.top.take(10)) line(l.name, Ventas.money(l.amount), "×" + Ventas.count(l.count)) }
        }
        issues?.let { l -> head(tr("revisión del sistema", "system check"))
            if (l.isEmpty()) c.addView(ui.tv(tr("todo en orden", "all good"), 14f, ui.t.dim), lp(MATCH, WRAP))
            for ((t, d) in l) { c.addView(ui.tv(t, 15f), lp(MATCH, WRAP, t = ui.dp(6))); c.addView(ui.tv(d, 12f, ui.t.dim).apply { maxLines = 5 }, lp(MATCH, WRAP, t = ui.dp(2))) } }
        head(tr("preguntar", "ask"))
        for (q in questions()) line(q, "→") { chat(q) }
        line(tr("otra cosa…", "something else…"), "→") { desk.ask(tr("Pregunta sobre tu tienda", "Ask about your store"), "") { if (it.isNotBlank()) chat(it.trim()) } }
        head(tr("ajustes", "settings"))
        c.addView(ui.tv(tr("consultar cada, en minutos", "check every, in minutes"), 15f), lp(MATCH, WRAP, b = ui.dp(6)))
        val times = listOf(2, 5, 15, 30); c.addView(chips(times.map { "$it" }, times.indexOf(v.every)) { v.every = times[it]; redraw() }, lp(MATCH, WRAP, b = ui.dp(6)))
        line(tr("montos en el panel", "amounts on the panel"), if (v.hidden) tr("ocultos", "hidden") else tr("a la vista", "visible")) { v.hidden = !v.hidden; redraw() }
        line(tr("actualizar ahora", "refresh now"), "→") { v.refresh(true); load(redraw) }
        line(tr("conexión", "connection"), v.url.substringAfter("://"), v.who.take(14)) { connect() }
        line(tr("desconectar", "disconnect"), "×") { desk.menu(tr("¿borrar la conexión de este teléfono?", "remove the connection from this phone?"), listOf(Sheets.Item(tr("sí, desconectar", "yes, disconnect"), hot = true) { v.forget(); shown = null; error = tr("desconectado", "disconnected"); issues = null; redraw() }, Sheets.Item(tr("cancelar", "cancel")) {})) }
    }

    @SuppressLint("ViewConstructor")
    private fun chart(s: Sales): View = object : View(ui.ctx) {
        private val bars = Bars(ui)
        init { contentDescription = tr("Gráfica de ventas", "Sales chart") }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            if (s.from == s.to) return bars.draw(c, w, h, s.hours, if (period == 0) v.before?.hours.orEmpty() else emptyMap(), if (period == 0) Ventas.time().hour else -1)
            val sold = s.days.toMap(); val last = LocalDate.parse(s.to); val all = generateSequence(LocalDate.parse(s.from)) { it.plusDays(1) }.takeWhile { !it.isAfter(last) }.toList()
            bars.row(c, w, h, all.map { d -> Bars.Bar(if (all.size <= 7) d.dayOfWeek.getDisplayName(TextStyle.SHORT, uiLocale).take(3) else if (d.dayOfMonth % 5 == 0) "${d.dayOfMonth}" else "", sold[d.toString()] ?: 0.0, 0.0, d == last) })
        }
    }

    // ── preguntas ──
    fun chat(first: String) {
        if (!v.ready) return connect()
        val talk = ArrayList<Pair<String, String>>(); var waiting = false; var failed: String? = null
        lateinit var again: () -> Unit
        fun send(q: String) {
            talk += "user" to q; waiting = true; failed = null; again()
            v.ask(talk.toList()) { reply, e -> waiting = false; if (reply != null) talk += "assistant" to reply else failed = e; again() }
        }
        desk.page(tr("Tu tienda", "Your store")) { c, redraw ->
            again = redraw
            for ((who, text) in talk) if (who == "user") c.addView(ui.tv("> $text", 15f, ui.t.accent).apply { maxLines = 12 }, lp(MATCH, WRAP, t = ui.dp(14), b = ui.dp(8)))
                else c.addView(ui.tv(text, 16f).apply { maxLines = 400; isSingleLine = false; setTextIsSelectable(true) }, lp(MATCH, WRAP, b = ui.dp(8)))
            if (waiting) c.addView(ui.tv(tr("consultando tu punto de venta… puede tardar un minuto", "asking your point of sale… it may take a minute"), 13f, ui.t.dim).apply { maxLines = 3 }, lp(MATCH, WRAP))
            failed?.let { c.addView(ui.tv(tr("no se pudo: $it", "failed: $it"), 14f, ui.t.accent).apply { maxLines = 3 }, lp(MATCH, WRAP)) }
            if (!waiting) c.addView(ui.block(if (failed != null) tr("reintentar", "try again") else tr("preguntar otra cosa", "ask something else")) {
                if (failed != null) { val q = talk.removeAt(talk.size - 1).second; send(q) } else desk.ask(tr("Pregunta sobre tu tienda", "Ask about your store"), "") { if (it.isNotBlank()) send(it.trim()) }
            }, lp(WRAP, WRAP, t = ui.dp(12)))
        }
        send(first)
    }

    companion object {
        fun questions() = listOf(tr("¿cómo vamos hoy contra ayer?", "how are we doing vs yesterday?"), tr("¿qué se vendió más esta semana?", "what sold the most this week?"), tr("¿a qué hora se vende más?", "what are our busiest hours?"))
    }
}
