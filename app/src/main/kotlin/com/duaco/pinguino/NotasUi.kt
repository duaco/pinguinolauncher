package com.duaco.pinguino

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Escribe sobre una hoja. Lo usan la pantalla de la nota y el widget; por eso no es una vista. */
class Writer(private val ui: Ui, private val v: View, val sheet: () -> Sheet, private val done: () -> Unit) {
    var color = 0; var width = .006f; var rubber = false
    var scroll = 0f; private set
    private val paint = InkPaint.of(ui.t)
    private var cache: Bitmap? = null; private var stale = true
    private var pts = FloatArray(0); private var n = 0; private var on = false; private var wiping = false; private var hit = false
    private val past = ArrayList<List<Stroke>>()

    fun stale() { stale = true; v.invalidate() }
    fun undo() { if (past.isEmpty()) return; sheet().strokes.run { clear(); addAll(past.removeAt(past.size - 1)) }; stale(); done() }
    private fun remember() { past += sheet().strokes.toList(); if (past.size > 60) past.removeAt(0) }
    /** Se puede recorrer hasta una pantalla después de lo último escrito. */
    fun pan(dy: Float, h: Float) { scroll = (scroll + dy).coerceIn(0f, maxOf(0f, sheet().bottom * v.width - h * .3f)); stale() }

    fun draw(c: Canvas, w: Float, h: Float) {
        if (w < 1 || h < 1) return
        val b = cache?.takeIf { it.width == w.toInt() && it.height == h.toInt() } ?: Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888).also { cache = it; stale = true }
        if (stale) { b.eraseColor(0); Canvas(b).let { paint.paper(it, sheet().paper, w, h, scroll); paint.strokes(it, sheet().strokes, w, h, scroll) }; if (on && !wiping) trace(0); stale = false }
        c.drawBitmap(b, 0f, 0f, null)
    }
    private fun trace(from: Int) { cache?.let { if (n > 3) paint.stroke(Canvas(it), color, width, pts, n, v.width.toFloat(), scroll, from) } }

    private fun add(x: Float, y: Float, p: Float) {
        if (n > 0 && Math.abs(pts[n - 3] - x) + Math.abs(pts[n - 2] - y) < .0012f) return // el pulso, no el trazo
        if (n + 3 > pts.size) pts = pts.copyOf(maxOf(300, pts.size * 2)); pts[n++] = x; pts[n++] = y; pts[n++] = p
    }
    private fun wipe(x: Float, y: Float) { val l = sheet().strokes; val gone = l.filter { it.near(x, y, .018f) }; if (gone.isNotEmpty()) { if (!hit) { hit = true; remember() }; l.removeAll(gone.toSet()); ui.tick(v); stale() } }

    /** dy: dónde empieza la hoja dentro de la vista. */
    fun touch(e: MotionEvent, dy: Float): Boolean {
        val w = v.width.toFloat(); val finger = e.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER
        fun p(raw: Float) = if (finger) .5f else raw.coerceIn(.05f, 1f)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { v.parent.requestDisallowInterceptTouchEvent(true); v.requestUnbufferedDispatch(e); on = true; hit = false; n = 0; wiping = rubber || Pen.erases(e); val y = (e.y - dy + scroll) / w; if (wiping) wipe(e.x / w, y) else add(e.x / w, y, p(e.pressure)) }
            MotionEvent.ACTION_MOVE -> if (on) {
                val from = maxOf(0, n - 3)
                for (i in 0 until e.historySize) { val x = e.getHistoricalX(i) / w; val y = (e.getHistoricalY(i) - dy + scroll) / w; if (wiping) wipe(x, y) else add(x, y, p(e.getHistoricalPressure(i))) }
                val y = (e.y - dy + scroll) / w; if (wiping) wipe(e.x / w, y) else { add(e.x / w, y, p(e.pressure)); if (!stale) trace(from); v.invalidate() }
            }
            MotionEvent.ACTION_UP -> if (on) { on = false; if (!wiping) { remember(); sheet().strokes += Stroke(color, width, pts.copyOf(n)); stale() }; if (!wiping || hit) done() }
            MotionEvent.ACTION_CANCEL -> { if (on) { on = false; stale(); if (wiping && hit) done() } }
        }
        return true
    }
}

/** La hoja a pantalla completa. Con lápiz, el dedo solo mueve la hoja; sin lápiz, el dedo dibuja y dos dedos la mueven. */
@SuppressLint("ViewConstructor")
class InkView(ui: Ui, val sheet: Sheet, private val closed: () -> Unit) : View(ui.ctx) {
    var finger = !Pen.here
    private var pen = 0L; private var last = 0f; private var panning = false
    val writer = Writer(ui, this, { sheet }) { if (sheet.strokes.isEmpty()) App.notas.drop(sheet) else App.notas.keep(sheet) }
    init { contentDescription = tr("Hoja para escribir a mano", "Handwriting sheet") }
    override fun onDraw(c: Canvas) = writer.draw(c, width.toFloat(), height.toFloat())
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); if (sheet.strokes.isEmpty()) App.notas.drop(sheet); closed() }

    private fun mid(e: MotionEvent) = (0 until e.pointerCount).sumOf { e.getY(it).toDouble() }.toFloat() / e.pointerCount
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (Pen.writes(e)) { pen = e.eventTime; finger = false; panning = false; return writer.touch(e, 0f) }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { panning = !finger; last = e.y; if (panning && e.eventTime - pen < 700) return false } // la palma, mientras escribes
            MotionEvent.ACTION_POINTER_DOWN -> { if (!panning) { panning = true; MotionEvent.obtain(e).run { action = MotionEvent.ACTION_CANCEL; writer.touch(this, 0f); recycle() } }; last = mid(e); return true }
            MotionEvent.ACTION_POINTER_UP -> { last = Float.NaN; return true }
            MotionEvent.ACTION_MOVE -> if (panning) { val y = mid(e); if (!last.isNaN()) writer.pan(last - y, height.toFloat()); last = y; return true }
        }
        return if (panning) true else writer.touch(e, 0f)
    }
}

/** Miniatura del principio de una hoja. */
@SuppressLint("ViewConstructor")
class Thumb(private val ui: Ui, private val s: Sheet) : View(ui.ctx) {
    private val p = InkPaint.of(ui.t)
    init { background = ui.box(ui.t.panel, 10f); clipToOutline = true }
    override fun onDraw(c: Canvas) = p.strokes(c, s.strokes, width.toFloat(), height.toFloat(), 0f)
}

class NotasUi(private val ui: Ui, private val desk: Desk) {
    private val store = App.notas

    fun list() {
        desk.page(tr("Notas", "Notes")) { c, redraw ->
            c.addView(ui.block(tr("+ nueva", "+ new")) { edit(store.fresh(), redraw) }, lp(WRAP, WRAP, b = ui.dp(16)))
            val l = store.all
            if (l.isEmpty()) c.addView(ui.tv(tr("aquí van tus notas a mano.", "your handwritten notes go here."), 15f, ui.t.dim).apply { maxLines = 3 }, lp(MATCH, WRAP))
            for (pair in l.chunked(2)) c.addView(LinearLayout(ui.ctx).apply { for (k in 0..1) {
                val s = pair.getOrNull(k); if (s == null) { addView(View(ui.ctx), lp(0, 1, 1f, l = ui.dp(12))); continue }
                addView(ui.col().apply {
                    addView(Thumb(ui, s), lp(MATCH, ui.dp(170))); addView(ui.tv((if (store.pinned == s.id) "● " else "") + date(s.edited), 11f, ui.t.dim, ui.pixel), lp(MATCH, WRAP, t = ui.dp(6), b = ui.dp(16)))
                    contentDescription = tr("Nota del ", "Note from ") + date(s.edited); setOnClickListener { edit(s, redraw) }; setOnLongClickListener { ui.tick(it, true); more(s, redraw) {}; true }
                }, lp(0, WRAP, 1f, l = if (k == 1) ui.dp(12) else 0))
            } }, lp(MATCH, WRAP))
            fun line(a: String, v: String, f: () -> Unit) = c.addView(ui.row(ui.tv(a, 16f).apply { layoutParams = lp(0, WRAP, 1f) }, ui.tv(v, 13f, ui.t.dim, ui.pixel)).apply { minimumHeight = ui.dp(48); setOnClickListener { ui.tick(it); f() } }, lp(MATCH, WRAP))
            c.addView(View(ui.ctx), lp(MATCH, ui.dp(10)))
            line(tr("papel nuevo", "new paper"), shown(store.paper)) { papers { store.paper = it; redraw() } }
            if (Pen.here) line(tr("al sacar el s pen", "when s pen comes out"), shown(store.pull)) { desk.menu(tr("al sacarlo, con el inicio abierto", "when pulled out, with home open"), listOf("no", "nota", "sudoku").map { o -> Sheets.Item(shown(o), hot = o == store.pull) { store.pull = o; redraw() } }) }
        }
    }
    private fun papers(set: (String) -> Unit) = desk.menu(tr("papel", "paper"), listOf("puntos", "líneas", "cuadros", "liso").map { p -> Sheets.Item(shown(p)) { set(p) } })

    fun edit(s: Sheet = store.fresh(), closed: () -> Unit = {}) {
        val ink = InkView(ui, s, closed); val w = ink.writer; val bar = ui.row(); val all = ArrayList<() -> Unit>()
        fun key(t: String, about: String, on: () -> Boolean, c: Int = ui.t.ink, f: (TextView) -> Unit) = bar.addView(ui.tv(t, 17f, c, ui.pixel).apply {
            gravity = android.view.Gravity.CENTER; minHeight = ui.dp(48); contentDescription = about
            all += { isSelected = on(); setBackgroundColor(if (on()) ui.t.faint else 0) }; setOnClickListener { ui.tick(it); f(this); all.forEach { a -> a() } } }, lp(0, WRAP, 1f))
        for ((i, c) in listOf(ui.t.ink, ui.t.accent, ui.t.dim).withIndex()) key("●", listOf(tr("tinta", "ink"), tr("naranja", "orange"), tr("gris", "gray"))[i], { w.color == i && !w.rubber }, c) { w.color = i; w.rubber = false }
        val sizes = listOf(.0035f, .006f, .011f)
        key("–", tr("grosor", "thickness"), { false }) { w.width = sizes[(sizes.indexOf(w.width) + 1) % 3]; it.text = listOf("·", "–", "━")[sizes.indexOf(w.width)] }
        key("×", tr("borrador", "eraser"), { w.rubber }) { w.rubber = !w.rubber }
        key("←", tr("deshacer", "undo"), { false }) { w.undo() }
        key("…", tr("más", "more"), { false }) { more(s, { w.stale() }, ink, closed) { closeEditor(ink) } }
        all.forEach { it() }
        val box = ui.col().apply {
            addView(ui.label(date(s.id)), lp(WRAP, WRAP, l = ui.dp(24), t = ui.dp(16), b = ui.dp(14))); addView(ink, lp(MATCH, 0, 1f))
            addView(bar, lp(MATCH, WRAP, l = ui.dp(12), r = ui.dp(12), t = ui.dp(4), b = ui.dp(if (Hand.closeBelow) 48 else 4)))
        }
        desk.stage(box)
    }
    private fun closeEditor(v: View) { if (v.isAttachedToWindow) desk.back() }

    private fun more(s: Sheet, redraw: () -> Unit, ink: InkView? = null, list: () -> Unit = redraw, gone: () -> Unit) {
        val ai = Ai.main(); val full = s.strokes.isNotEmpty()
        desk.menu(tr("esta nota", "this note"), buildList {
            if (full) {
                add(Sheets.Item(tr("pasar a texto", "turn into text"), ai.name, hot = true) { ShareProvider.send(ui.ctx, s, tr("Transcribe esta nota escrita a mano, tal cual, sin agregar nada.", "Transcribe this handwritten note exactly, adding nothing."), ai.pkg) })
                add(Sheets.Item(tr("preguntar sobre ella", "ask about it"), ai.name) { desk.ask(tr("¿qué quieres saber?", "what do you want to know?"), "") { if (it.isNotBlank()) ShareProvider.send(ui.ctx, s, it.trim(), ai.pkg) } })
                add(Sheets.Item(tr("compartir imagen", "share image"), "png") { ShareProvider.send(ui.ctx, s) })
                val on = store.pinned == s.id
                add(Sheets.Item(if (on) tr("soltar del panel", "unpin from panel") else tr("fijar en el panel", "pin to panel")) { store.pinned = if (on) 0 else s.id; if (!on && App.store.panel.none { it.type == "m" && it.id == "notas" }) App.store.panel = listOf(Store.Item("m", "notas")) + App.store.panel; redraw() })
            }
            add(Sheets.Item(tr("papel", "paper"), shown(s.paper)) { papers { s.paper = it; if (full) store.keep(s); redraw() } })
            if (ink != null) add(Sheets.Item(if (ink.finger) tr("el dedo mueve la hoja", "finger moves the sheet") else tr("escribir con el dedo", "write with your finger")) { ink.finger = !ink.finger })
            if (full) add(Sheets.Item(tr("borrar", "delete")) {
                val was = s.strokes.toList(); val pin = store.pinned == s.id
                s.strokes.clear(); store.drop(s); gone(); redraw()
                desk.undoable(tr("borraste una nota", "deleted a note")) { s.strokes += was; if (pin) store.pinned = s.id; store.keep(s); list() }
            })
        })
    }
    private fun date(t: Long): String = DateTimeFormatter.ofPattern("d MMM · H:mm", uiLocale).format(Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()))
}

/** Una hoja pegada en el panel. Con el lápiz escribes directo en ella; con el dedo se abre. */
class NotasModule(ui: Ui, d: Desk) : Module(ui, d, 250) {
    private val top = ui.dp(46f); private var now: Sheet? = null
    private val writer: Writer = Writer(ui, this, { now!! }) { now!!.let { if (it.strokes.isEmpty()) App.notas.drop(it) else App.notas.keep(it) } }
    private var writing = false
    private val changed: () -> Unit = { if (!writing) load() }
    init { clipToOutline = true; load() }
    private fun load() { now = App.notas.front ?: now?.takeIf { it.strokes.isEmpty() } ?: App.notas.fresh(); writer.stale(); contentDescription = tr("Notas a mano", "Handwritten notes") }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); App.notas.listen(changed) }
    override fun onDetachedFromWindow() { App.notas.unlisten(changed); super.onDetachedFromWindow() }

    override fun paint(c: Canvas, w: Float, h: Float) {
        c.txt(tr("Notas", "Notes"), pad, ui.dp(32f), 18f)
        c.txt("+", w - pad, ui.dp(33f), 22f, accent, Paint.Align.RIGHT); c.txt(tr("TODAS", "ALL"), w - pad - ui.dp(34f), ui.dp(31f), 11f, dim, Paint.Align.RIGHT)
        c.save(); c.translate(0f, top); writer.draw(c, w, h - top); c.restore()
        if (now!!.strokes.isEmpty() && !writing) c.fit(if (Pen.here) tr("escribe aquí con el s pen", "write here with the s pen") else tr("toca para dibujar", "tap to draw"), pad, top + ui.dp(34f), 14f, w - pad * 2, dim)
    }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) writing = Pen.writes(e) && e.y > top
        if (!writing) return super.onTouchEvent(e)
        writer.touch(e, top); if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) writing = false
        return true
    }
    override fun tap(x: Float, y: Float) {
        ui.tick(this); val n = NotasUi(ui, desk)
        if (y < top && x > width - pad - ui.dp(28f)) n.edit() else if (y < top && x > width / 2) n.list() else n.edit(now!!)
    }
}
