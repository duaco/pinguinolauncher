package com.duaco.pinguino

import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.app.ActivityManager
import android.provider.CalendarContract
import android.view.MotionEvent
import android.view.View
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt

/** Lo que un módulo puede pedirle al launcher. */
interface Desk {
    val signals: Signals
    /** kind: variación de InputType (dirección, contraseña…); 0 = texto normal. */
    fun ask(title: String, initial: String, kind: Int = 0, done: (String) -> Unit)
    fun menu(title: String, items: List<Sheets.Item>)
    fun stage(v: android.view.View)
    fun back()
    /** Avisa lo que se quitó y ofrece deshacerlo. gone: cuando ya no hay vuelta atrás. */
    fun undoable(text: String, gone: () -> Unit = {}, back: () -> Unit)
    fun page(title: String, build: (android.widget.LinearLayout, redraw: () -> Unit) -> Unit)
}

/**
 * Widgets propios. Para crear uno: hereda de [Module], dibuja en [paint] y regístralo en [Modules.all].
 * heightDp es el alto a ancho completo; refresh() se llama cada minuto y al volver al inicio.
 */
abstract class Module(protected val ui: Ui, protected val desk: Desk, val heightDp: Int) : View(ui.ctx) {
    protected val ink = ui.paint(ui.t.ink); protected val dim = ui.paint(ui.t.dim)
    protected val faint = ui.paint(ui.t.faint); protected val accent = ui.paint(ui.t.accent)
    protected val pad = ui.dp(18f)
    private var tx = 0f; private var ty = 0f

    init { isClickable = true; setOnClickListener { tap(tx, ty) } }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean { tx = e.x; ty = e.y; return super.onTouchEvent(e) }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), ui.dp(heightDp))
    override fun onDraw(c: Canvas) = paint(c, width.toFloat(), height.toFloat())

    abstract fun paint(c: Canvas, w: Float, h: Float)
    open fun tap(x: Float, y: Float) = Unit
    open fun refresh() = invalidate()

    protected fun Canvas.txt(s: String, x: Float, y: Float, size: Float, p: Paint = ink, align: Paint.Align = Paint.Align.LEFT) {
        p.textSize = ui.sp(size); p.textAlign = align; drawText(s, x, y, p); p.textAlign = Paint.Align.LEFT
    }
    protected fun Canvas.fit(s: String, x: Float, y: Float, size: Float, room: Float, p: Paint = ink) {
        p.textSize = ui.sp(size)
        val cut = if (p.measureText(s) <= room) s else s.take(p.breakText(s, true, (room - p.measureText("…")).coerceAtLeast(0f), null)).trimEnd() + "…"
        txt(cut, x, y, size, p)
    }
}

object Modules {
    class Def(val id: String, val about: String, val make: (Ui, Desk) -> Module)
    /** Los de funciones apagadas ni se ofrecen ni se muestran. */
    val all get() = listOf(
        Def("ventas", tr("tu punto de venta, en vivo", "your point of sale, live"), ::VentasModule),
        Def("sudoku", tr("el de hoy, con tu avance", "today's, with your progress"), ::SudokuModule),
        Def("notas", tr("una hoja para escribir a mano", "a sheet to write on by hand"), ::NotasModule),
        Def("calendario", tr("el mes en curso", "this month"), ::MonthModule),
        Def("casa", "home assistant", ::CasaModule),
        Def("nido", tr("un guijarro al día", "a pebble a day"), ::NestModule),
        Def("luna", tr("fase de esta noche", "tonight's phase"), ::MoonModule),
        Def("sistema", tr("batería, memoria y disco", "battery, memory and storage"), ::SystemModule),
        Def("memo", tr("notas rápidas", "quick notes"), ::MemoModule),
        Def("bitacora", tr("tus aperturas de hoy", "apps you opened today"), ::LogModule),
        Def("colonia", tr("autómata de Conway", "Conway's automaton"), ::ColonyModule),
        Def("credo", tr("la filosofía del día", "philosophy of the day"), ::CreedModule),
    ).filter { Extras.on(it.id) }
    fun of(id: String) = all.firstOrNull { it.id == id }
}

class MonthModule(ui: Ui, d: Desk) : Module(ui, d, 246) {
    override fun paint(c: Canvas, w: Float, h: Float) {
        val today = LocalDate.now(); val first = today.withDayOfMonth(1)
        c.txt(today.month.getDisplayName(TextStyle.FULL_STANDALONE, uiLocale).replaceFirstChar { it.uppercase() }, pad, ui.dp(32f), 18f)
        c.txt(today.year.toString(), w - pad, ui.dp(32f), 11f, dim, Paint.Align.RIGHT)
        val cw = (w - pad * 2) / 7; val y0 = ui.dp(60f); 
        val start = java.time.temporal.WeekFields.of(Locale.getDefault()).firstDayOfWeek
        for (i in 0..6) c.txt(start.plus(i.toLong()).getDisplayName(TextStyle.NARROW, uiLocale).uppercase(), pad + cw * (i + .5f), y0, 11f, dim, Paint.Align.CENTER)
        val shift = (first.dayOfWeek.value - start.value + 7) % 7
        val rh = (h - y0 - ui.dp(14f)) / ((shift + today.lengthOfMonth() + 6) / 7)
        for (d in 1..today.lengthOfMonth()) {
            val p = d - 1 + shift; val x = pad + cw * (p % 7 + .5f); val y = y0 + rh * (p / 7 + 1)
            val on = d == today.dayOfMonth
            if (on) { val r = ui.dp(12f); c.drawRoundRect(x - r, y - ui.dp(16f), x + r, y + ui.dp(7f), ui.dp(4f), ui.dp(4f), accent) }
            val p2 = if (on) ui.paint(ui.t.bg) else if (d < today.dayOfMonth) dim else ink
            c.txt(d.toString(), x, y, 13f, p2, Paint.Align.CENTER)
        }
    }
    override fun tap(x: Float, y: Float) {
        val u = ContentUris.withAppendedId(CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build(), System.currentTimeMillis())
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, u)) }
    }
}

/** Los pingüinos papúa construyen el nido guijarro a guijarro. Aquí, uno por cada día que cumples. */
class NestModule(ui: Ui, d: Desk) : Module(ui, d, 158) {
    override fun paint(c: Canvas, w: Float, h: Float) {
        val today = LocalDate.now(); val done = App.store.habitDays
        val n = streak(done, today.toEpochDay())
        c.txt(n.toString(), pad, ui.dp(58f), 46f); val nw = ink.measureText(n.toString())
        c.txt(if (n == 1) tr("guijarro", "pebble") else tr("guijarros", "pebbles"), pad + nw + ui.dp(8f), ui.dp(58f), 18f)
        c.fit(App.store.habit.uppercase() + tr(" · RENOMBRAR", " · RENAME"), pad, ui.dp(80f), 11f, w - pad * 2, dim)
        val cw = (w - pad * 2) / 7; val y = ui.dp(112f); val r = minOf(cw * .36f, ui.dp(15f))
        for (i in 0..6) {
            val day = today.minusDays(6L - i); val x = pad + cw * (i + .5f); val ok = day.toEpochDay() in done
            // cada guijarro es un poco distinto
            val k = r * (.86f + (day.toEpochDay() * 7 % 5) * .035f)
            c.drawOval(x - r, y - k, x + r, y + k, if (ok) accent else faint)
            if (ok) { val p = ui.paint(ui.t.bg).apply { style = Paint.Style.STROKE; strokeWidth = ui.dp(1.8f) }
                c.drawPath(Path().apply { moveTo(x - r * .35f, y + r * .02f); lineTo(x - r * .08f, y + r * .28f); lineTo(x + r * .4f, y - r * .26f) }, p) }
            else if (i == 6) c.drawOval(x - r, y - k, x + r, y + k, ui.paint(ui.t.ink).apply { style = Paint.Style.STROKE; strokeWidth = ui.dp(1.4f) })
            c.txt(day.dayOfWeek.getDisplayName(TextStyle.NARROW, uiLocale).uppercase(), x, h - ui.dp(12f), 11f, if (i == 6) ink else dim, Paint.Align.CENTER)
        }
    }
    override fun tap(x: Float, y: Float) {
        if (y < ui.dp(88f)) { desk.ask(tr("¿Qué quieres cumplir cada día?", "What do you want to do every day?"), App.store.habit) { if (it.isNotBlank()) { App.store.habit = it.trim(); invalidate() } }; return }
        val i = ((x - pad) / ((width - pad * 2) / 7)).toInt().coerceIn(0, 6)
        val day = LocalDate.now().minusDays(6L - i).toEpochDay()
        App.store.habitDays = App.store.habitDays.let { if (day in it) it - day else it + day }
        ui.tick(this, true); invalidate()
    }
}

class MoonModule(ui: Ui, d: Desk) : Module(ui, d, 158) {
    override fun paint(c: Canvas, w: Float, h: Float) {
        val m = Moon(System.currentTimeMillis())
        val r = ui.dp(41f); val wide = w > ui.dp(260f)
        val cx = if (wide) pad + r else w / 2; val cy = if (wide) h / 2 else ui.dp(60f)
        c.drawCircle(cx, cy, r, ui.paint(ui.t.dim).apply { style = Paint.Style.STROKE; strokeWidth = ui.dp(1f) })
        // tramado: solo se imprime la parte iluminada (hemisferio sur la vería al revés)
        val s = ui.dp(3f); val n = (r / s).toInt(); val k = cos(2 * PI * m.phase)
        for (gy in -n..n) for (gx in -n..n) {
            val x = gx * s + if (gy % 2 == 0) 0f else s / 2; val y = gy * s
            if (x * x + y * y > (r - ui.dp(2f)).let { it * it }) continue
            val edge = sqrt((r * r - y * y).toDouble()) * k
            if (if (m.phase < .5) x > edge else x < -edge) c.drawCircle(cx + x, cy + y, ui.dp(1.05f), ink)
        }
        if (wide) { c.txt(m.name, cx + r + ui.dp(20f), cy, 18f); c.txt(tr("${m.lit}% iluminada", "${m.lit}% lit"), cx + r + ui.dp(20f), cy + ui.dp(20f), 11f, dim) }
        else { c.txt(m.name, w / 2, h - ui.dp(28f), 12f, ink, Paint.Align.CENTER); c.txt("${m.lit}%", w / 2, h - ui.dp(12f), 11f, dim, Paint.Align.CENTER) }
    }
}

class SystemModule(ui: Ui, d: Desk) : Module(ui, d, 158) {
    override fun paint(c: Canvas, w: Float, h: Float) {
        val b = desk.signals.battery
        val temp = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val ram = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        val fs = StatFs(Environment.getDataDirectory().path)
        c.txt("$b", pad, ui.dp(44f), 32f); val tw = ink.measureText("$b")
        c.txt("%" + if (desk.signals.charging) " +" else "", pad + tw + ui.dp(4f), ui.dp(44f), 16f, if (desk.signals.charging) accent else dim)
        if (!desk.signals.charging || w > ui.dp(220f)) c.txt("%.0f°C".format(temp / 10f), w - pad, ui.dp(44f), 11f, dim, Paint.Align.RIGHT)
        val cols = 10; val step = (w - pad * 2) / cols; val r = minOf(step * .28f, ui.dp(3.6f))
        for (i in 0 until cols * 3) {
            val on = (i % cols * 3 + i / cols) < b * cols * 3 / 100
            c.drawCircle(pad + step * (i % cols + .5f), ui.dp(62f) + i / cols * ui.dp(11f), r, if (!on) faint else if (b < 20) accent else ink)
        }
        fun bar(y: Float, name: String, free: Long, total: Long) {
            c.txt(name, pad, y, 11f, dim); c.txt("%.0f/%.0f GB".format((total - free) / 1e9, total / 1e9), w - pad, y, 11f, ink, Paint.Align.RIGHT)
        }
        bar(ui.dp(120f), "RAM", ram.availMem, ram.totalMem); bar(ui.dp(140f), tr("DISCO", "DISK"), fs.availableBytes, fs.totalBytes)
    }
    override fun tap(x: Float, y: Float) { runCatching { context.startActivity(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) } }
}

class MemoModule(ui: Ui, d: Desk) : Module(ui, d, 0) {
    private val rowH = ui.dp(34f); private val top = ui.dp(48f)
    override fun onMeasure(w: Int, h: Int) =
        setMeasuredDimension(MeasureSpec.getSize(w), (top + rowH * App.store.notes.size.coerceIn(1, 8) + ui.dp(10f)).toInt())
    override fun refresh() { requestLayout(); invalidate() }
    override fun paint(c: Canvas, w: Float, h: Float) {
        val notes = App.store.notes
        c.txt("Memo", pad, ui.dp(32f), 18f)
        if (notes.any { it.done }) c.txt(tr("LIMPIAR", "CLEAR"), w - pad - ui.dp(34f), ui.dp(31f), 11f, dim, Paint.Align.RIGHT)
        c.txt("+", w - pad, ui.dp(33f), 22f, accent, Paint.Align.RIGHT)
        if (notes.isEmpty()) c.txt(tr("nada pendiente", "nothing pending"), pad, top + ui.dp(20f), 14f, dim)
        for ((i, n) in notes.take(8).withIndex()) {
            val y = top + rowH * i + rowH / 2; val s = ui.dp(5.5f)
            c.drawRect(pad, y - s, pad + s * 2, y + s, if (n.done) accent else ui.paint(ui.t.ink).apply { style = Paint.Style.STROKE; strokeWidth = ui.dp(1.4f) })
            val p = if (n.done) dim else ink
            p.isStrikeThruText = n.done; c.fit(n.text, pad + ui.dp(24f), y + ui.dp(5f), 14f, w - pad * 2 - ui.dp(24f), p); p.isStrikeThruText = false
        }
    }
    override fun tap(x: Float, y: Float) {
        val notes = App.store.notes
        if (y < top) {
            if (x > width - pad - ui.dp(28f)) desk.ask(tr("Nuevo memo", "New memo"), "") { if (it.isNotBlank()) { App.store.addNote(it.trim()); refresh() } }
            else if (x > width / 2 && notes.any { it.done }) { val done = notes.filter { it.done }; App.store.notes = notes - done.toSet(); refresh(); desk.undoable(tr("limpiaste el memo", "cleared the memo")) { App.store.notes += done; refresh() } }
            return
        }
        val i = ((y - top) / rowH).toInt()
        if (i in notes.indices) { App.store.notes = notes.mapIndexed { k, n -> if (k == i) Store.Note(n.text, !n.done) else n }; ui.tick(this, true); refresh() }
        else if (notes.isEmpty()) desk.ask(tr("Nuevo memo", "New memo"), "") { if (it.isNotBlank()) { App.store.addNote(it.trim()); refresh() } }
    }
}

class LogModule(ui: Ui, d: Desk) : Module(ui, d, 158) {
    override fun paint(c: Canvas, w: Float, h: Float) {
        val hours = App.store.launchesByHour(); val total = hours.sum(); val now = java.time.LocalTime.now().hour
        c.txt("$total", pad, ui.dp(44f), 32f); val tw = ink.measureText("$total")
        c.txt(tr("aperturas hoy", "opens today"), pad + tw + ui.dp(8f), ui.dp(44f), 13f, dim)
        val top = App.store.topToday().mapNotNull { (k, n) -> App.repo.byKey(k)?.let { "${it.label} $n" } }.take(3).joinToString(" · ")
        c.fit(top.ifEmpty { tr("el día empieza en blanco", "the day starts blank") }, pad, ui.dp(66f), 12f, w - pad * 2, dim)
        val step = (w - pad * 2) / 24; val base = h - ui.dp(28f); val max = maxOf(4, hours.max()); val room = ui.dp(48f)
        for (i in 0..23) {
            val x = pad + i * step; val bh = maxOf(ui.dp(2f), room * hours[i] / max)
            c.drawRect(x, base - bh, x + step * .6f, base, if (hours[i] == 0) faint else if (i == now) accent else ink)
        }
        for (i in 0..18 step 6) c.txt("%02d".format(i), pad + i * step, h - ui.dp(12f), 9.5f, dim)
    }
}

/** Una colonia que se agrupa, se dispersa y sobrevive. Solo late mientras la miras. */
class ColonyModule(ui: Ui, d: Desk) : Module(ui, d, 168) {
    private val life = Life(36, 14).apply { seed(LocalDate.now().toEpochDay()) }
    private var left = 0; private var age = 0
    private val beat = object : Runnable { override fun run() { life.step(); age++; invalidate(); if (--left > 0 && isShown) postDelayed(this, 220) else left = 0 } }
    override fun paint(c: Canvas, w: Float, h: Float) {
        val s = (w - pad * 2) / life.cols; val top = ui.dp(16f); val sy = minOf(s, (h - top - ui.dp(34f)) / life.rows)
        for (i in life.cells.indices) c.drawCircle(pad + s * (i % life.cols + .5f), top + sy * (i / life.cols + .5f), minOf(s, sy) * .36f, if (life.cells[i]) ink else faint)
        c.txt(tr("${life.cells.count { it }} pingüinos · día $age", "${life.cells.count { it }} penguins · day $age"), pad, h - ui.dp(12f), 11f, dim)
        c.txt(if (left > 0) tr("NUEVA", "NEW") else tr("DAR CALOR", "WARM UP"), w - pad, h - ui.dp(12f), 11f, accent, Paint.Align.RIGHT)
    }
    override fun tap(x: Float, y: Float) {
        if (left > 0) { life.seed(System.nanoTime()); age = 0; left = 150; invalidate() } else { left = 150; post(beat) }
    }
    override fun onDetachedFromWindow() { removeCallbacks(beat); left = 0; super.onDetachedFromWindow() }
}

class CreedModule(ui: Ui, d: Desk) : Module(ui, d, 104) {
    override fun paint(c: Canvas, w: Float, h: Float) {
        val px = ui.dp(4f)
        Penguin.draw(c, Penguin.stand, pad, (h - px * 11) / 2, px, ink, ui.paint(ui.t.bg), accent)
        val x = pad + px * 10 + ui.dp(18f)
        val p = android.text.TextPaint(ink).apply { textSize = ui.sp(14f); typeface = ui.text }
        val s = Wisdom.creedOfDay()
        val l = android.text.StaticLayout.Builder.obtain(s, 0, s.length, p, (w - x - pad).toInt()).setLineSpacing(ui.dp(3f), 1f).setMaxLines(4).build()
        c.save(); c.translate(x, (h - l.height) / 2); l.draw(c); c.restore()
    }
}
