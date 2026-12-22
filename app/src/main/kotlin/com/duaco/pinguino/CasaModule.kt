package com.duaco.pinguino

import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.widget.EditText

/** Tu casa en una lista: tocar el nombre acciona, tocar el valor abre lo demás (brillo, temperatura, volumen…). */
class CasaModule(ui: Ui, d: Desk) : Module(ui, d, 0) {
    private val casa = App.casa
    private val rowH = ui.dp(42f); private val top = ui.dp(48f)
    private val outline = ui.paint(ui.t.ink).apply { style = Paint.Style.STROKE; strokeWidth = ui.dp(1.4f) }
    private val ids get() = casa.chosen
    private val changed: () -> Unit = { requestLayout(); invalidate() }
    private val poll = object : Runnable { override fun run() { casa.refresh(); postDelayed(this, 15_000) } }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (top + rowH * maxOf(1, ids.size) + ui.dp(10f)).toInt())

    override fun onAttachedToWindow() { super.onAttachedToWindow(); casa.listen(changed) }
    override fun onDetachedFromWindow() { casa.unlisten(changed); removeCallbacks(poll); super.onDetachedFromWindow() }
    /** Consulta solo mientras el panel está a la vista. */
    override fun onVisibilityAggregated(v: Boolean) { super.onVisibilityAggregated(v); removeCallbacks(poll); if (v) poll.run() }

    override fun paint(c: Canvas, w: Float, h: Float) {
        c.txt(tr("Casa", "Home"), pad, ui.dp(32f), 18f)
        if (!casa.ready) { c.txt("►", w - pad, ui.dp(33f), 14f, accent, Paint.Align.RIGHT); c.fit(tr("conectar con home assistant", "connect to home assistant"), pad, top + ui.dp(20f), 14f, w - pad * 2, dim); return }
        val x0 = pad + ink.measureText(tr("Casa", "Home")) + ui.dp(12f)
        casa.problem?.let { c.fit(it, x0, ui.dp(31f), 11f, w - x0 - pad - ui.dp(62f), accent) }
        c.txt(tr("AJUSTAR", "EDIT"), w - pad, ui.dp(31f), 11f, dim, Paint.Align.RIGHT)
        if (ids.isEmpty()) { c.txt(tr("elige qué quieres ver aquí", "choose what to show here"), pad, top + ui.dp(20f), 14f, dim); return }
        for ((i, id) in ids.withIndex()) {
            val y = top + rowH * i + rowH / 2; val s = ui.dp(5.5f)
            val t = casa.states[id]
            val old = t == null || t.offline || casa.problem != null // lo que no está confirmado se ve apagado
            val value = if (id in casa.busy) "…" else t?.value ?: "…"
            val more = t?.options?.isNotEmpty() == true
            dim.textSize = ui.sp(12f)
            val vw = minOf(dim.measureText(value), w * .4f); val right = w - pad - if (more) ui.dp(12f) else 0f
            if (t?.tap != null) c.drawRect(pad, y - s, pad + s * 2, y + s, if (t.on && !old) accent else if (old) ui.paint(ui.t.dim).apply { style = Paint.Style.STROKE; strokeWidth = ui.dp(1.4f) } else outline)
            else c.drawCircle(pad + s, y, ui.dp(2.2f), if (t?.on == true && !old) accent else dim)
            c.fit(t?.name ?: id.substringAfter('.').replace('_', ' '), pad + ui.dp(24f), y + ui.dp(5f), 15f, right - vw - pad - ui.dp(36f), if (old) dim else ink)
            c.fit(value, right - vw, y + ui.dp(5f), 12f, vw + 1, if (t?.on == true && !old) ink else dim)
            if (more) c.txt("›", w - pad, y + ui.dp(5f), 14f, dim, Paint.Align.RIGHT)
        }
    }

    override fun tap(x: Float, y: Float) {
        if (!casa.ready) return askAddress()
        if (y < top) { if (x > width / 2) settings() else casa.refresh(); return }
        if (ids.isEmpty()) return choose()
        val t = ids.getOrNull(((y - top) / rowH).toInt())?.let { casa.states[it] } ?: return
        if (t.options.isNotEmpty() && (x > width * .66f || t.tap == null)) desk.menu(t.name, t.options.map { o -> Sheets.Item(o.text, o.hint) { act(desk, t, o) } })
        else t.tap?.let { ui.tick(this, true); act(desk, t, it) }
    }

    private fun settings() = desk.menu(casa.url.substringAfter("://"), listOf(
        Sheets.Item(tr("elegir dispositivos", "choose devices"), "${ids.size}/${Casa.MAX}") { choose() },
        Sheets.Item(tr("abrir home assistant", "open home assistant")) { open(casa.url) },
        Sheets.Item(tr("cambiar conexión", "change connection")) { askAddress() },
        Sheets.Item(tr("desconectar", "disconnect"), tr("borra el token", "deletes the token"), hot = true) { casa.forget() },
    ))

    private fun open(url: String) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.onFailure { App.repo.toast(tr("No hay navegador", "No browser found")) } }

    private fun askAddress() = desk.ask(tr("Dirección, ej. 192.168.1.10 o tu-casa.ui.nabu.casa", "Address, e.g. 192.168.1.10 or your-home.ui.nabu.casa"), casa.url, InputType.TYPE_TEXT_VARIATION_URI) { raw ->
        val url = Casa.address(raw)
        if (url == null) { if (raw.isNotBlank()) App.repo.toast(tr("Dirección no válida. Fuera de tu red debe ser https", "Invalid address. Outside your network it must be https")) }
        else desk.menu(tr("token de acceso de larga duración", "long-lived access token"), listOf(
            Sheets.Item(tr("pegar token", "paste token"), tr("ya lo tengo", "I have one"), hot = true) { askToken(url) },
            Sheets.Item(tr("crear uno", "create one"), tr("perfil → seguridad, al final", "profile → security, at the bottom")) { open("$url/profile/security"); askToken(url) },
        ))
    }

    private fun askToken(url: String) = desk.ask(tr("Pega el token", "Paste the token"), "", InputType.TYPE_TEXT_VARIATION_PASSWORD) { t ->
        if (t.isNotBlank()) casa.connect(url, t.filterNot { it.isWhitespace() }) { e -> if (e == null) choose() else App.repo.toast(tr("No se conectó: $e", "Couldn't connect: $e")) }
    }

    private fun choose() {
        App.repo.toast(tr("Buscando dispositivos…", "Looking for devices…"))
        casa.all { list, e -> if (list == null) App.repo.toast(tr("No se pudo: $e", "Failed: $e")) else if (isAttachedToWindow) picker(list) }
    }

    private fun picker(all: List<Thing>) = desk.page(tr("Casa", "Home")) { col, _ ->
        val results = ui.col()
        val count = ui.label("")
        val input = EditText(context).apply {
            background = ui.box(ui.t.bg, 12f, ui.t.dim); setPadding(ui.dp(14), 0, ui.dp(14), 0); isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            typeface = ui.text; setTextSize(0, ui.sp(16f)); setTextColor(ui.t.ink); setHintTextColor(ui.t.dim); hint = tr("filtrar: luz, sala, temperatura", "filter: light, kitchen, temperature")
        }
        fun draw() {
            val words = normalize(input.text.toString()).split(' ').filter { it.isNotEmpty() }
            val now = casa.chosen
            count.text = tr("${now.size} DE ${Casa.MAX} · ${all.size} DISPONIBLES", "${now.size} OF ${Casa.MAX} · ${all.size} AVAILABLE")
            results.removeAllViews()
            // los elegidos primero; el resto se filtra
            val found = all.filter { t -> words.all { it in normalize("${t.name} ${t.id} ${Thing.KIND[t.domain]}") } }
            val shown = (found.filter { it.id in now } + found.filter { it.id !in now }).take(LIMIT)
            for (t in shown) {
                val on = t.id in now
                results.addView(ui.row(
                    View(context).apply { background = ui.box(if (on) ui.t.accent else 0, 0f, if (on) ui.t.accent else ui.t.ink); layoutParams = lp(ui.dp(12), ui.dp(12), r = ui.dp(14)) },
                    ui.tv(t.name, 16f).apply { layoutParams = lp(0, WRAP, 1f) },
                    ui.tv(Thing.KIND[t.domain] ?: t.domain, 11f, ui.t.dim, ui.pixel).apply { layoutParams = lp(WRAP, WRAP, l = ui.dp(10)) },
                ).apply {
                    minimumHeight = ui.dp(46); contentDescription = t.name + if (on) tr(", elegido", ", selected") else ""
                    setOnClickListener {
                        if (!on && now.size >= Casa.MAX) App.repo.toast(tr("Máximo ${Casa.MAX}: quita uno primero", "${Casa.MAX} at most: remove one first"))
                        else { casa.chosen = if (on) now - t.id else now + t.id; if (!on) casa.states[t.id] = t; ui.tick(it); draw() }
                    }
                }, lp(MATCH, WRAP))
            }
            if (found.size > LIMIT) results.addView(ui.label(tr("y ${found.size - LIMIT} más: escribe para filtrar", "and ${found.size - LIMIT} more: type to filter")), lp(MATCH, WRAP, t = ui.dp(10)))
            if (found.isEmpty()) results.addView(ui.label(tr("nada con ese nombre", "nothing by that name")), lp(MATCH, WRAP, t = ui.dp(10)))
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable) = draw()
        })
        col.addView(count, lp(MATCH, WRAP, b = ui.dp(10))); col.addView(input, lp(MATCH, ui.dp(48), b = ui.dp(10))); col.addView(results, lp(MATCH, WRAP))
        draw()
    }

    companion object {
        private const val LIMIT = 60
        /** Ejecuta; si puede abrir tu casa, pregunta antes. */
        fun act(desk: Desk, t: Thing, o: Thing.Option) {
            val go = { App.casa.run(t.id, o.call) { App.repo.toast("${t.name}: $it") } }
            if (!o.risky) go() else desk.menu(tr("¿seguro? ${t.name}", "are you sure? ${t.name}"), listOf(Sheets.Item(tr("sí, ${o.text}", "yes, ${o.text}"), hot = true) { go() }, Sheets.Item(tr("cancelar", "cancel")) {}))
        }
    }
}
