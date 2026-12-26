package com.duaco.pinguino

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Ajustes para usarlo con una mano. Los valores de [base] son el diseño original; nada cambia hasta que tú lo cambias. */
object Hand {
    val base = mapOf(
        "handDial" to "100%", "handSide" to "derecha", "handLift" to "0", "handTall" to "normal", "handTune" to "izquierda",
        "handFavs" to "izquierda", "handCount" to "8", "handFirst" to "arriba", "handPull" to "normal",
        "handList" to "izquierda", "handRows" to "normal", "handTop" to "0%", "handClose" to "arriba")
    /** A la izquierda el texto queda libre del pulgar derecho; para el zurdo, al revés. Las filas responden en todo su ancho. */
    val presets = mapOf(
        "normal" to base,
        "diestro" to base + mapOf("handDial" to "85%", "handLift" to "20", "handTop" to "30%", "handClose" to "abajo"),
        "zurdo" to base + mapOf("handDial" to "85%", "handLift" to "20", "handTop" to "30%", "handClose" to "abajo",
            "handSide" to "izquierda", "handTune" to "derecha", "handFavs" to "derecha", "handList" to "derecha"))

    operator fun get(k: String) = App.store.hand(k)
    fun apply(preset: String) = presets.getValue(preset).forEach { (k, v) -> App.store.setHand(k, v) }
    /** null = a tu medida */
    val preset get() = presets.entries.firstOrNull { (_, p) -> p.all { this[it.key] == it.value } }?.key

    private fun pct(k: String) = (this[k].removeSuffix("%").toIntOrNull() ?: 0) / 100f
    val dialWidth get() = pct("handDial").coerceIn(.5f, 1f)
    val left get() = this["handSide"] == "izquierda"
    val lift get() = (this["handLift"].toIntOrNull() ?: 0).coerceIn(0, 120)
    val dialHeight get() = when (this["handTall"]) { "alto" -> 78; "extra" -> 92; else -> 64 }
    val tuneRight get() = this["handTune"] == "derecha"
    val favsRight get() = this["handFavs"] == "derecha"
    val listRight get() = this["handList"] == "derecha"
    val favs get() = (this["handCount"].toIntOrNull() ?: 8).coerceIn(1, 8)
    val firstBelow get() = this["handFirst"] == "abajo"
    val pull get() = when (this["handPull"]) { "corto" -> 140f; "largo" -> 270f; else -> Pager.UP }
    val rowHeight get() = when (this["handRows"]) { "compacta" -> 42; "amplia" -> 60; else -> 50 }
    /** Parte de la pantalla que queda libre arriba para que las listas empiecen más cerca del pulgar. */
    val top get() = pct("handTop").coerceIn(0f, .5f)
    val closeBelow get() = this["handClose"] == "abajo"
}

/** Maqueta del inicio y del cajón con los ajustes actuales, y hasta dónde llega el pulgar. */
@SuppressLint("ViewConstructor")
class HandPreview(private val ui: Ui) : View(ui.ctx) {
    private val ink = ui.paint(ui.t.ink); private val faint = ui.paint(ui.t.faint); private val dim = ui.paint(ui.t.dim); private val hot = ui.paint(ui.t.accent)
    private val plate = ui.paint(ui.t.panel); private val edge = ui.paint(ui.t.dim).apply { style = android.graphics.Paint.Style.STROKE; strokeWidth = ui.dp(1f) }

    override fun onDraw(c: Canvas) {
        val h = height - ui.dp(4f); val w = h * .47f; val gap = ui.dp(28f)
        phone(c, width / 2 - gap / 2 - w, ui.dp(2f), w, h, false); phone(c, width / 2 + gap / 2, ui.dp(2f), w, h, true)
    }

    private fun phone(c: Canvas, x: Float, y: Float, w: Float, h: Float, drawer: Boolean) {
        val u = h / 800f; val m = 24 * u // una unidad = 1 dp en el teléfono
        val save = c.save(); c.clipRect(x, y, x + w, y + h)
        // alcance del pulgar: arcos de puntos desde la esquina de esa mano
        for (r in listOf(300f, 400f, 500f)) for (i in 0..(r / 14).toInt()) {
            val a = PI.toFloat() / 2 * i / (r / 14).toInt(); val s = 6 * u
            val px = if (Hand.left) x + cos(a) * r * u else x + w - cos(a) * r * u; val py = y + h - sin(a) * r * u
            c.drawRect(px - s / 2, py - s / 2, px + s / 2, py + s / 2, faint)
        }
        fun bar(top: Float, len: Float, tall: Float, right: Boolean, p: android.graphics.Paint) {
            val l = if (right) x + w - m - len * u else x + m; c.drawRect(l, y + top * u, l + len * u, y + (top + tall) * u, p)
        }
        val dh = Hand.dialHeight; val dialTop = 790f - Hand.lift - dh
        val dw = (w - m) * Hand.dialWidth; val dx = if (Hand.left) x + m / 2 else x + w - m / 2 - dw
        if (drawer) {
            val end = dialTop - if (Hand.closeBelow) 116 else 76; val rh = Hand.rowHeight.toFloat(); var t = 60 + (end - 60) * Hand.top; var i = 0
            while (t + rh <= end) { bar(t + rh * .3f, LENGTHS[i++ % LENGTHS.size], 16f, Hand.listRight, ink); t += rh }
            c.drawRoundRect(x + m * .7f, y + (dialTop - 62) * u, x + w - m * .7f, y + (dialTop - 14) * u, 10 * u, 10 * u, edge)
            bar(if (Hand.closeBelow) end + 14 else 32f, 60f, 12f, !(Hand.closeBelow && Hand.left), hot)
        } else {
            bar(50f, 270f, 90f, false, ink); bar(190f, 330f, 34f, false, dim)
            val n = Hand.favs; val room = dialTop - 60 - 250; val rh = minOf(58f, room / n)
            for (i in 0 until n) bar(dialTop - 60 - rh * (if (Hand.firstBelow) i + 1 else n - i) + rh * .3f, LENGTHS[i % LENGTHS.size], 16f, Hand.favsRight, if (i == 0) hot else ink)
        }
        c.drawRoundRect(dx, y + dialTop * u, dx + dw, y + (dialTop + dh) * u, 12 * u, 12 * u, plate)
        for (i in 0..24) { val tx = dx + dw * (i + 1) / 26; c.drawRect(tx, y + dialTop * u, tx + 2 * u, y + (dialTop + if (i % 4 == 0) 22 else 12) * u, dim) }
        c.restoreToCount(save)
        c.drawRoundRect(x, y, x + w, y + h, 26 * u, 26 * u, edge)
    }
    private companion object { val LENGTHS = floatArrayOf(130f, 180f, 110f, 150f, 200f, 90f, 160f, 120f) }
}
