package com.duaco.pinguino

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.hypot

/** Un trazo: x, y y presión (0–1) por punto. Las medidas son fracciones del ancho de la hoja, así se ve igual en cualquier tamaño. */
class Stroke(val color: Int, val width: Float, val pts: FloatArray) {
    val top: Float get() = (1 until pts.size step 3).minOf { pts[it] }
    val bottom: Float get() = (1 until pts.size step 3).maxOf { pts[it] }
    fun near(x: Float, y: Float, r: Float): Boolean {
        for (i in pts.indices step 3) {
            val j = minOf(i + 3, pts.size - 3); val dx = pts[j] - pts[i]; val dy = pts[j + 1] - pts[i + 1]; val l = dx * dx + dy * dy
            val t = if (l == 0f) 0f else (((x - pts[i]) * dx + (y - pts[i + 1]) * dy) / l).coerceIn(0f, 1f)
            if (hypot(pts[i] + dx * t - x, pts[i + 1] + dy * t - y) < r + width / 2) return true
        }
        return false
    }
}

/** Una hoja sin fondo: crece hacia abajo mientras escribes. */
class Sheet(val id: Long, var paper: String = "puntos", val strokes: ArrayList<Stroke> = ArrayList(), var edited: Long = id) {
    val bottom get() = strokes.maxOfOrNull { it.bottom } ?: 0f

    fun write() = buildString {
        append("pinguino 1 ").append(paper).append('\n')
        for (s in strokes) { append(s.color).append(' ').append(Math.round(s.width * 10000)); for (i in s.pts.indices) append(if (i % 3 == 0) ' ' else ',').append(Math.round(s.pts[i] * if (i % 3 == 2) 255 else 10000)); append('\n') }
    }
    companion object {
        fun read(id: Long, text: String, edited: Long): Sheet {
            val l = text.split('\n'); val s = Sheet(id, l[0].substringAfterLast(' '), edited = edited)
            for (r in l.drop(1)) runCatching { // un renglón dañado no se lleva la hoja entera
                val p = r.split(' '); if (p.size > 2) s.strokes += Stroke(p[0].toInt(), p[1].toInt() / 10000f, p.drop(2).flatMap { q -> q.split(',').mapIndexed { i, v -> v.toInt() / if (i == 2) 255f else 10000f } }.toFloatArray().also { require(it.size % 3 == 0) })
            }
            return s
        }
    }
}

/** Las hojas, un archivo de texto por cada una. */
class Notas(ctx: Context) {
    private val dir = File(ctx.filesDir, "notas").apply { mkdirs() }
    private val p = ctx.getSharedPreferences("notas", Context.MODE_PRIVATE)
    private val disk = Executors.newSingleThreadExecutor()
    private val open = LinkedHashMap<Long, Sheet>()

    /** La más reciente primero. */
    val all: List<Sheet> get() = open.values.filter { it.strokes.isNotEmpty() }.sortedByDescending { it.edited }
    init { for (f in dir.listFiles().orEmpty()) f.nameWithoutExtension.toLongOrNull()?.takeIf { f.extension == "txt" }?.let { id -> runCatching { open[id] = Sheet.read(id, f.readText(), f.lastModified()) } } }

    fun fresh() = Sheet(System.currentTimeMillis().let { var t = it; while (t in open) t++; t }, paper).also { open[it.id] = it }
    /** La del panel: la que fijaste o, si no, la última. */
    val front: Sheet? get() = open[pinned]?.takeIf { it.strokes.isNotEmpty() } ?: all.firstOrNull()
    var pinned: Long get() = p.getLong("pin", 0); set(v) { p.edit().putLong("pin", v).apply(); changed() }
    var paper: String get() = p.getString("paper", "puntos")!!; set(v) = p.edit().putString("paper", v).apply()
    /** Qué hacer al sacar el lápiz: "no", "nota" o "sudoku". */
    var pull: String get() = p.getString("pull", "no")!!; set(v) = p.edit().putString("pull", v).apply()

    fun keep(s: Sheet) {
        s.edited = System.currentTimeMillis(); open[s.id] = s
        val text = s.write(); val f = File(dir, "${s.id}.txt")
        disk.execute { runCatching { val t = File(dir, "${s.id}.tmp"); t.writeText(text); t.renameTo(f) } } // si se corta a la mitad, queda la anterior
        changed()
    }
    fun drop(s: Sheet) { open.remove(s.id); if (pinned == s.id) pinned = 0; disk.execute { File(dir, "${s.id}.txt").delete() }; changed() }
    fun flush() = disk.submit {}.get()

    private val listeners = LinkedHashSet<() -> Unit>()
    fun listen(l: () -> Unit) { listeners += l }
    fun unlisten(l: () -> Unit) { listeners -= l }
    private fun changed() = listeners.toList().forEach { it() }
}

/** Dibuja hojas. Colores: 0 tinta, 1 acento, 2 tenue. */
class InkPaint(private val ink: Int, private val hot: Int, private val dim: Int, private val rule: Int) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }

    /** w: ancho de la hoja en px; y0: lo ya recorrido, en px. */
    fun paper(c: Canvas, kind: String, w: Float, h: Float, y0: Float) {
        val g = w / 15; p.color = rule; val first = -(y0 % g) + g
        when (kind) {
            "puntos" -> { p.strokeWidth = w / 180; var y = first; while (y < h) { for (i in 1..14) c.drawPoint(i * g, y, p); y += g } }
            "líneas", "cuadros" -> { p.strokeWidth = w / 700; val step = if (kind == "líneas") 2 else 1; var y = if (step == 2) -(y0 % (g * 2)) + g * 2 else first; while (y < h) { c.drawLine(0f, y, w, y, p); y += g * step }
                if (step == 1) for (i in 1..14) c.drawLine(i * g, 0f, i * g, h, p) }
        }
    }
    fun strokes(c: Canvas, l: List<Stroke>, w: Float, h: Float, y0: Float) { for (s in l) if (s.bottom * w >= y0 - w * .02f && s.top * w <= y0 + h + w * .02f) stroke(c, s.color, s.width, s.pts, s.pts.size, w, y0) }
    fun stroke(c: Canvas, color: Int, width: Float, pts: FloatArray, size: Int, w: Float, y0: Float, from: Int = 0) {
        p.color = when (color) { 1 -> hot; 2 -> dim; else -> ink }
        if (size == 3) { p.strokeWidth = width * w; c.drawPoint(pts[0] * w, pts[1] * w - y0, p); return }
        for (i in from until size - 3 step 3) { p.strokeWidth = width * w * (.45f + (pts[i + 2] + pts[i + 5]) * .55f); c.drawLine(pts[i] * w, pts[i + 1] * w - y0, pts[i + 3] * w, pts[i + 4] * w - y0, p) }
    }
    companion object {
        fun of(t: Theme) = InkPaint(t.ink, t.accent, t.dim, t.faint)
        /** La hoja entera sobre papel claro, para mandarla fuera. */
        fun image(s: Sheet, w: Int = 1440): Bitmap {
            val t = Theme.of("papel"); val h = ((s.bottom + .08f) * w).toInt().coerceIn(w / 2, w * 6)
            return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b -> val c = Canvas(b); c.drawColor(t.bg); of(t).run { paper(c, s.paper, w.toFloat(), h.toFloat(), 0f); strokes(c, s.strokes, w.toFloat(), h.toFloat(), 0f) } }
        }
    }
}

/** Presta a otra app la imagen de una nota, y solo esa imagen. */
class ShareProvider : ContentProvider() {
    override fun onCreate() = true
    private fun file(u: Uri) = File(folder(context!!), u.lastPathSegment!!.also { require(it.matches(Regex("nota-\\d+\\.png"))) })
    override fun openFile(u: Uri, mode: String): ParcelFileDescriptor = ParcelFileDescriptor.open(file(u), ParcelFileDescriptor.MODE_READ_ONLY)
    override fun getType(u: Uri) = "image/png"
    override fun query(u: Uri, cols: Array<String>?, s: String?, a: Array<String>?, o: String?) = MatrixCursor(cols ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply {
        val f = file(u); addRow(columnNames.map { when (it) { OpenableColumns.DISPLAY_NAME -> f.name; OpenableColumns.SIZE -> f.length(); else -> null } })
    }
    override fun insert(u: Uri, v: ContentValues?): Uri? = null
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
    override fun delete(u: Uri, s: String?, a: Array<String>?) = 0

    companion object {
        private fun folder(c: Context) = File(c.cacheDir, "compartir").apply { mkdirs() }
        /** to: el paquete que la recibe; null = que elija el usuario. */
        fun send(c: Context, s: Sheet, text: String = "", to: String? = null) = App.repo.io.execute {
            val r = runCatching {
                val dir = folder(c); dir.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86_400_000 }?.forEach { it.delete() }
                val f = File(dir, "nota-${System.currentTimeMillis()}.png"); f.outputStream().use { InkPaint.image(s).compress(Bitmap.CompressFormat.PNG, 100, it) }
                Uri.parse("content://${c.packageName}.compartir/${f.name}")
            }
            App.main.post { r.onSuccess { u ->
                val i = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                i.clipData = android.content.ClipData.newRawUri(null, u); if (text.isNotEmpty()) i.putExtra(Intent.EXTRA_TEXT, text)
                if (to == null || runCatching { c.startActivity(Intent(i).setPackage(to).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure)
                    runCatching { c.startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
            }.onFailure { App.repo.toast(tr("No pude crear la imagen", "Couldn't create the image")) } }
        }
    }
}
