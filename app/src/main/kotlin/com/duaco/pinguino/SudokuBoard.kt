package com.duaco.pinguino

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/** El tablero. Con el dedo eliges casilla; con el lápiz escribes el número encima. Chiquito es una anotación; un garabato borra. */
@SuppressLint("ViewConstructor")
class SudokuBoard(private val ui: Ui, val game: Game, private val changed: () -> Unit) : View(ui.ctx) {
    var sel = -1; private set
    /** Modo anotar: todo lo que pongas es anotación. */
    var pencil = false
    private val ink = ui.paint(ui.t.ink).apply { textAlign = Paint.Align.CENTER }; private val mine = ui.paint(ui.t.accent).apply { textAlign = Paint.Align.CENTER }
    private val soft = ui.paint(ui.t.dim).apply { textAlign = Paint.Align.CENTER }; private val back = ui.paint(ui.t.bg).apply { textAlign = Paint.Align.CENTER }
    private val fill = Paint(); private val line = Paint()
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ui.t.accent; style = Paint.Style.STROKE; strokeWidth = ui.dp(2.6f); strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val head = ui.dp(26f); private var s = 1f
    private var touched = System.currentTimeMillis()
    private var pop = -1; private var popped = 1f; private var wave = -1f

    init { isHapticFeedbackEnabled = true; describe() }
    override fun onMeasure(w: Int, h: Int) { val n = MeasureSpec.getSize(w); s = (n - ui.dp(2f)) / 9; setMeasuredDimension(n, (head + n).toInt()) }

    // ── reloj: corre solo mientras lo ves y sigues jugando ──
    private val tick = object : Runnable { override fun run() {
        val awake = System.currentTimeMillis() - touched < 180_000
        keepScreenOn = awake && !game.done
        if (awake && !game.done) { game.seconds++; if (game.seconds % 15 == 0) App.sudoku.keep(game) }
        invalidate(0, 0, width, head.toInt()); postDelayed(this, 1000)
    } }
    override fun onVisibilityAggregated(on: Boolean) { super.onVisibilityAggregated(on); removeCallbacks(tick); if (on) postDelayed(tick, 1000) else App.sudoku.keep(game) }
    override fun onDetachedFromWindow() { removeCallbacks(tick); removeCallbacks(read); super.onDetachedFromWindow() }

    // ── jugadas ──
    private var guess: Triple<Int, Int, FloatArray>? = null // casilla, lo que leí, tu trazo
    private fun moved(ok: Boolean, i: Int) {
        if (!ok) return
        touched = System.currentTimeMillis(); App.sudoku.keep(game); describe(); changed()
        pop = i; ValueAnimator.ofFloat(0f, 1f).setDuration(170).apply { addUpdateListener { popped = it.animatedValue as Float; invalidate() }; start() }
        ui.tick(this, game.done)
        if (game.done) { sel = -1; val r = App.sudoku.won(game); if (r) App.repo.toast(tr("Tu mejor tiempo", "Your best time")); celebrate() }
    }
    private fun celebrate() { ValueAnimator.ofFloat(0f, 1.3f).setDuration(1100).apply { addUpdateListener { wave = it.animatedValue as Float; invalidate() }; start() } }

    /** Desde el teclado. Si corrige lo que acabo de leer mal, aprendo cómo lo escribes. */
    fun type(d: Int) {
        if (sel < 0) return
        if (d > 0 && pencil) return moved(game.mark(sel, d), sel)
        guess?.let { (i, was, shape) -> if (i == sel && d > 0 && d != was) { App.sudoku.learn(d, shape); App.repo.toast(tr("Anotado: así escribes el $d", "Got it: that's how you write $d")) } }; guess = null
        moved(game.put(sel, d), sel)
    }
    fun undo() { game.undo(); guess = null; App.sudoku.keep(game); changed(); invalidate() }
    fun hint() { val i = game.hint(sel); if (i >= 0) { if (!game.done) sel = i; moved(true, i) } }
    fun pick(i: Int) { sel = i; touched = System.currentTimeMillis(); describe(); changed(); invalidate() }

    // ── lápiz ──
    private val strokes = ArrayList<FloatArray>(); private var now: ArrayList<Float>? = null; private var wipe = false; private val path = Path()
    private val read = Runnable { readInk() }
    private fun cell(x: Float, y: Float) = if (x < 0 || y < head || x >= s * 9 || y >= head + s * 9) -1 else ((y - head) / s).toInt() * 9 + (x / s).toInt()
    private fun home(): Int { val b = Digits.box(strokes); return cell((b[0] + b[2]) / 2, (b[1] + b[3]) / 2) }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (game.done) return true
        if (!Pen.writes(e)) { if (e.actionMasked == MotionEvent.ACTION_UP) cell(e.x, e.y).let { if (it >= 0) { ui.tick(this); pick(it) } }; return true }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true); requestUnbufferedDispatch(e); removeCallbacks(read)
                // ya estás en otra casilla: lo anterior se lee de una vez
                if (strokes.isNotEmpty()) { val h = home(); if (h < 0 || abs(e.x - (h % 9 + .5f) * s) > s * .8f || abs(e.y - head - (h / 9 + .5f) * s) > s * .8f) readInk() }
                wipe = Pen.erases(e); now = arrayListOf(e.x, e.y); if (!wipe) path.moveTo(e.x, e.y)
            }
            MotionEvent.ACTION_MOVE -> now?.let { n ->
                for (i in 0 until e.historySize) { n += e.getHistoricalX(i); n += e.getHistoricalY(i) }; n += e.x; n += e.y
                if (!wipe) { path.lineTo(e.x, e.y); invalidate() } else cell(e.x, e.y).let { if (it >= 0 && (game.cells[it] > 0 || game.marks[it] != 0)) { sel = it; moved(game.put(it, 0), it) } }
            }
            MotionEvent.ACTION_UP -> { now?.let { n -> if (!wipe) { strokes += n.toFloatArray(); postDelayed(read, 480) } else cell(e.x, e.y).let { if (it >= 0) { sel = it; moved(game.put(it, 0), it); invalidate() } } }; now = null }
            MotionEvent.ACTION_CANCEL -> { now = null; strokes.clear(); path.rewind(); invalidate() }
        }
        return true
    }

    fun readInk() {
        removeCallbacks(read); if (strokes.isEmpty()) return
        val l = strokes.toList(); val i = home(); strokes.clear(); path.rewind(); invalidate()
        if (i < 0) return
        val b = Digits.box(l); val size = maxOf(b[2] - b[0], b[3] - b[1])
        sel = i; touched = System.currentTimeMillis()
        if (Digits.length(l) < s * .16f) return pick(i) // un toque
        if (Digits.scribble(l)) { guess = null; return if (game.put(i, 0)) moved(true, i) else pick(i) }
        val d = Digits.read(l)
        if (pencil || size < s * .42f) { guess = null; return if (game.mark(i, d)) moved(true, i) else pick(i) }
        if (game.put(i, d)) { guess = Triple(i, d, Digits.shape(l)); moved(true, i) } else pick(i)
    }

    private fun describe() {
        contentDescription = "Sudoku ${App.sudoku.levels[game.level]}, ${game.filled}/81" + if (sel >= 0) tr(". fila ${sel / 9 + 1}, columna ${sel % 9 + 1}: ", ". row ${sel / 9 + 1}, column ${sel % 9 + 1}: ") + (game.cells[sel].takeIf { it > 0 } ?: tr("vacía", "empty")) else ""
    }

    // ── dibujo ──
    override fun onDraw(c: Canvas) {
        val n = s * 9; soft.textSize = ui.sp(13f); ink.textSize = ui.sp(13f)
        soft.textAlign = Paint.Align.LEFT; c.drawText((if (game.day > 0) tr("el de hoy", "today's") + " · " else "") + App.sudoku.levels[game.level] + if (game.hints > 0) tr(" · ${game.hints} pistas", " · ${game.hints} hints") else "", 0f, ui.dp(15f), soft); soft.textAlign = Paint.Align.CENTER
        ink.textAlign = Paint.Align.RIGHT; c.drawText(Sudoku.clock(game.seconds), n, ui.dp(15f), ink); ink.textAlign = Paint.Align.CENTER
        c.save(); c.translate(0f, head)
        val same = if (sel >= 0) game.cells[sel] else 0
        for (i in 0..80) {
            val x = i % 9 * s; val y = i / 9 * s; val v = game.cells[i]
            val lit = wave in 0f..1.29f && abs((i % 9 + i / 9) / 16f - wave) < .12f
            val bad = v > 0 && game.given[i] == 0 && (game.clash(i) || App.sudoku.strict && v != game.solution[i])
            val f = when { lit || bad -> ui.t.accent; i == sel -> Ui.mix(ui.t.bg, ui.t.accent, .35f); same > 0 && v == same -> ui.t.faint; sel >= 0 && i in SudokuRules.peers[sel] -> ui.t.panel; else -> 0 }
            if (f != 0) { fill.color = f; c.drawRect(x, y, x + s, y + s, fill) }
            if (v > 0) {
                val p = if (lit || bad) back else if (game.given[i] > 0) ink else mine
                p.textSize = s * .62f * if (i == pop) 1.5f - .5f * popped else 1f; c.drawText("$v", x + s / 2, y + s / 2 - (p.ascent() + p.descent()) / 2, p)
            } else if (game.marks[i] != 0) {
                soft.textSize = s * .27f
                for (d in 1..9) if (game.marks[i] shr d and 1 == 1) c.drawText("$d", x + s * (.2f + (d - 1) % 3 * .3f), y + s * (.3f + (d - 1) / 3 * .3f), if (d == same) mine.apply { textSize = s * .27f } else soft)
            }
        }
        for (k in 0..9) { val big = k % 3 == 0; line.color = if (big) ui.t.ink else ui.t.faint; line.strokeWidth = ui.dp(if (big) 1.6f else 1f); if (!big) { c.drawLine(k * s, 0f, k * s, n, line); c.drawLine(0f, k * s, n, k * s, line) } }
        for (k in 0..9 step 3) { line.color = ui.t.ink; line.strokeWidth = ui.dp(1.6f); c.drawLine(k * s, 0f, k * s, n, line); c.drawLine(0f, k * s, n, k * s, line) }
        c.restore(); c.drawPath(path, pen)
    }
}

/** La página del sudoku. */
class SudokuUi(private val ui: Ui, private val desk: Desk) {
    private val store = App.sudoku
    private var daily = true
    private lateinit var again: () -> Unit

    /** level null = el de hoy; -1 = el libre que dejaste; si no, uno nuevo. */
    fun open(level: Int? = null) {
        daily = level == null
        var first = true
        desk.page("Sudoku") { c, redraw -> again = redraw; if (first && level != null && level >= 0) { first = false; build(c, null) } else build(c, store.game(daily)) }
        if (level != null && level >= 0) fresh(level) else if (store.game(daily) == null) fresh(1)
    }
    private fun fresh(level: Int) = store.start(daily, level) { again() }
    private fun levels() = desk.menu(tr("uno nuevo", "a new one"), store.levels.mapIndexed { i, n -> Sheets.Item(n, store.best(i).let { if (it > 0) tr("récord ", "best ") + Sudoku.clock(it) else "" }) { daily = false; fresh(i) } })

    private fun build(c: LinearLayout, g: Game?) {
        fun chip(s: String, on: Boolean, f: (TextView) -> Unit) = ui.tv(s, 13f, if (on) ui.t.bg else ui.t.dim, ui.pixel).apply { setBackgroundColor(if (on) ui.t.ink else ui.t.panel); gravity = android.view.Gravity.CENTER; minHeight = ui.dp(44); isSelected = on; setOnClickListener { ui.tick(it); f(this) }; layoutParams = lp(0, WRAP, 1f) }
        c.addView(ui.row(chip(tr("el de hoy", "today's"), daily) { daily = true; again(); if (store.game(true) == null) fresh(0) }, chip(tr("libre", "free play"), !daily) { daily = false; if (store.game(false) == null) levels() else again() }), lp(MATCH, WRAP, b = ui.dp(14)))
        if (g == null) { c.addView(ui.tv(tr("armando…", "making one…"), 15f, ui.t.dim), lp(MATCH, WRAP, b = ui.dp(14))); return }
        val keys = ArrayList<TextView>(); val foot = ui.col(); lateinit var b: SudokuBoard; var told = g.done
        fun sync() {
            keys.forEachIndexed { i, k -> k.alpha = if (g.cells.count { it == i + 1 } >= 9) .25f else 1f }
            if (g.done && !told) { told = true; again() }
        }
        b = SudokuBoard(ui, g) { sync() }
        c.addView(b, lp(MATCH, WRAP, b = ui.dp(10)))
        if (g.done) won(c, g) else {
            c.addView(ui.row().apply { for (d in 1..9) addView(ui.tv("$d", 26f, ui.t.ink, ui.pixel).apply { gravity = android.view.Gravity.CENTER; minHeight = ui.dp(54); keys += this; setOnClickListener { b.type(d) }; layoutParams = lp(0, WRAP, 1f) }) }, lp(MATCH, WRAP))
            c.addView(ui.row(chip(tr("anotar", "notes"), false) { b.pencil = !b.pencil; it.isSelected = b.pencil; it.setBackgroundColor(if (b.pencil) ui.t.ink else ui.t.panel); it.setTextColor(if (b.pencil) ui.t.bg else ui.t.dim) },
                chip(tr("borrar", "erase"), false) { b.type(0) }, chip(tr("deshacer", "undo"), false) { b.undo() }, chip(tr("pista", "hint"), false) { b.hint() }), lp(MATCH, WRAP, t = ui.dp(4)))
            c.addView(ui.tv(if (Pen.here) tr("con el s pen, escribe el número en la casilla. chiquito es una anotación; un garabato, o el botón del lápiz, borra. si leo mal, corrígeme con el teclado y aprendo tu letra.", "with the s pen, write the digit in the cell. tiny means a note; a scribble, or the pen's button, erases. if I misread, fix it with the keypad and I learn your handwriting.")
                else tr("toca una casilla y luego un número. con anotar, apuntas candidatos.", "tap a cell, then a number. with notes on, you jot down candidates."), 13f, ui.t.dim).apply { maxLines = 7 }, lp(MATCH, WRAP, t = ui.dp(14)))
            sync()
        }
        fun line(a: String, v: String, f: () -> Unit) = foot.addView(ui.row(ui.tv(a, 16f).apply { layoutParams = lp(0, WRAP, 1f) }, ui.tv(v, 13f, ui.t.dim, ui.pixel)).apply { minimumHeight = ui.dp(48); setOnClickListener { ui.tick(it); f() } }, lp(MATCH, WRAP))
        line(tr("uno nuevo", "a new one"), "→") { levels() }
        line(tr("avisar errores", "flag mistakes"), if (store.strict) tr("todos", "all") else tr("si chocan", "if they clash")) { store.strict = !store.strict; again() }
        if (!g.done) line(tr("empezar de cero", "start over"), "×") { desk.menu(tr("¿borrar lo que llevas?", "erase your progress?"), listOf(Sheets.Item(tr("sí, de cero", "yes, start over"), hot = true) { g.restart(); store.keep(g); again() }, Sheets.Item(tr("cancelar", "cancel")) {})) }
        if (store.letters.isNotEmpty()) line(tr("olvidar mi letra", "forget my handwriting"), "${store.letters.size}") { store.forget(); again() }
        c.addView(foot, lp(MATCH, WRAP, t = ui.dp(10)))
    }

    private fun won(c: LinearLayout, g: Game) {
        val s = store.streak
        c.addView(ui.tv(tr("resuelto en ", "solved in ") + Sudoku.clock(g.seconds), 24f, ui.t.accent, ui.pixel), lp(MATCH, WRAP, t = ui.dp(6)))
        c.addView(ui.tv(if (g.day > 0) (if (s > 1) tr("$s días seguidos. ", "$s days in a row. ") else "") + tr("mañana hay otro, el mismo para todos los pingüinos.", "there's another one tomorrow, the same for every penguin.") else tr("sin prisa, como debe ser.", "no rush, as it should be."), 14f, ui.t.dim).apply { maxLines = 3 }, lp(MATCH, WRAP, t = ui.dp(6), b = ui.dp(12)))
        c.addView(ui.block(tr("compartir", "share")) {
            val text = "Sudoku " + (if (g.day > 0) java.time.LocalDate.ofEpochDay(g.day).toString() + " · " else "") + store.levels[g.level] + "\n" + Sudoku.clock(g.seconds) + (if (g.hints > 0) tr(" · ${g.hints} pistas", " · ${g.hints} hints") else tr(" · sin pistas", " · no hints")) + "\n" + "🐧".repeat((s).coerceIn(1, 10))
            runCatching { ui.ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)) }
        }, lp(WRAP, WRAP))
    }
}

/** El de hoy, en miniatura. */
class SudokuModule(ui: Ui, d: Desk) : Module(ui, d, 128) {
    private val p = Paint()
    override fun onAttachedToWindow() { super.onAttachedToWindow(); App.sudoku.watch = { invalidate() } }
    override fun paint(c: Canvas, w: Float, h: Float) {
        val g = App.sudoku.game(true); val side = h - pad * 2; val s = side / 9; val x0 = w - pad - side; val room = x0 - pad * 2
        c.fit("Sudoku", pad, ui.dp(32f), 18f, room)
        c.fit(App.sudoku.levels[App.sudoku.levelOf(App.sudoku.today())], pad, ui.dp(54f), 13f, room, dim)
        c.fit(when { g == null -> tr("el de hoy te espera", "today's is waiting"); g.done -> tr("resuelto · ", "solved · ") + Sudoku.clock(g.seconds); else -> "${g.filled}/81 · " + Sudoku.clock(g.seconds) }, pad, ui.dp(78f), 13f, room, if (g?.done == true) accent else ink)
        App.sudoku.streak.let { if (it > 0) c.fit(if (it == 1) tr("1 día", "1 day") else tr("$it días seguidos", "$it days in a row"), pad, ui.dp(100f), 12f, room, dim) }
        for (i in 0..80) {
            val x = x0 + i % 9 * s + i % 9 / 3 * ui.dp(1f); val y = pad + i / 9 * s + i / 27 * ui.dp(1f)
            p.color = if (g == null || g.cells[i] == 0) ui.t.faint else if (g.given[i] > 0) ui.t.ink else ui.t.accent
            c.drawRect(x, y, x + s - ui.dp(1.5f), y + s - ui.dp(1.5f), p)
        }
        contentDescription = tr("Sudoku de hoy", "Today's sudoku")
    }
    override fun tap(x: Float, y: Float) { ui.tick(this); SudokuUi(ui, desk).open() }
}
