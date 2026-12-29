package com.duaco.pinguino

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.input.InputManager
import android.util.Base64
import android.view.InputDevice
import android.view.MotionEvent
import kotlin.math.hypot
import kotlin.math.sqrt

/** El S Pen (o cualquier lápiz). Nada aquí depende de Samsung, salvo el botón y el aviso de que lo sacaste. */
object Pen {
    /** ¿Este teléfono tiene lápiz? */
    val here: Boolean get() = forced ?: App.me.getSystemService(InputManager::class.java).run { inputDeviceIds.any { getInputDevice(it)?.supportsSource(InputDevice.SOURCE_STYLUS) == true } }
    var forced: Boolean? = null

    private var button = false
    /** Con el botón presionado, algunos Samsung mandan acciones propias (211–213) que Android no reparte: aquí se vuelven normales. null = no hacía falta. */
    fun fix(e: MotionEvent): MotionEvent? {
        val a = when (e.actionMasked) { 211 -> MotionEvent.ACTION_DOWN; 212 -> MotionEvent.ACTION_UP; 213 -> MotionEvent.ACTION_MOVE; 214 -> MotionEvent.ACTION_CANCEL; else -> { if (e.actionMasked == MotionEvent.ACTION_DOWN) button = false; return null } }
        button = true
        return MotionEvent.obtain(e).apply { action = a }
    }
    fun writes(e: MotionEvent) = e.getToolType(0).let { it == MotionEvent.TOOL_TYPE_STYLUS || it == MotionEvent.TOOL_TYPE_ERASER }
    fun erases(e: MotionEvent) = e.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER || writes(e) && (button || e.buttonState and (MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_SECONDARY) != 0)

    /** Samsung avisa cuando sacas el S Pen, solo a las apps abiertas en ese momento. */
    class Pulled(private val then: () -> Unit) : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { if (!isInitialStickyBroadcast && !i.getBooleanExtra("penInsert", true)) then() }
        companion object { val filter get() = IntentFilter("com.samsung.pen.INSERT") }
    }
}

/**
 * Lee un número del 1 al 9 escrito a mano, sin red ni librerías. El trazo se resume en 8 puntos y pasa por una red de 40 neuronas (1 KB)
 * entrenada con "Pen-Based Recognition of Handwritten Digits" (Alpaydin y Alimoglu, UCI, CC BY 4.0). Además aprende tu letra cuando la corriges.
 */
object Digits {
    private const val HIDDEN = 40
    private const val S1 = 2.297442f // la escala de la segunda capa no cambia quién gana
    private val net by lazy { Base64.decode(NET, Base64.DEFAULT) }

    fun length(ink: List<FloatArray>) = ink.sumOf { s -> (2 until s.size step 2).sumOf { hypot(s[it] - s[it - 2], s[it + 1] - s[it - 1]).toDouble() } }.toFloat()
    /** izquierda, arriba, derecha, abajo */
    fun box(ink: List<FloatArray>): FloatArray {
        val b = floatArrayOf(1e9f, 1e9f, -1e9f, -1e9f)
        for (s in ink) for (i in s.indices step 2) { b[0] = minOf(b[0], s[i]); b[1] = minOf(b[1], s[i + 1]); b[2] = maxOf(b[2], s[i]); b[3] = maxOf(b[3], s[i + 1]) }
        return b
    }
    /** Un garabato de ida y vuelta, no un número. */
    fun scribble(ink: List<FloatArray>): Boolean { val b = box(ink); return length(ink) > 5f * hypot(b[2] - b[0], b[3] - b[1]) }

    /** ink: un arreglo x,y,x,y… por trazo, en el orden en que se escribió. */
    fun shape(ink: List<FloatArray>): FloatArray {
        val p = ArrayList<FloatArray>()
        for (s in ink) for (i in s.indices step 2) if (p.isEmpty() || p.last()[0] != s[i] || p.last()[1] != s[i + 1]) p += floatArrayOf(s[i], s[i + 1])
        val at = FloatArray(p.size); for (i in 1 until p.size) at[i] = at[i - 1] + hypot(p[i][0] - p[i - 1][0], p[i][1] - p[i - 1][1])
        val b = box(ink); val w = maxOf(b[2] - b[0], 1e-3f); val h = maxOf(b[3] - b[1], 1e-3f); val out = FloatArray(16); var j = 1
        for (k in 0..7) {
            val d = at.last() * k / 7; while (j < p.size - 1 && at[j] < d) j++
            val a = p[maxOf(j - 1, 0)]; val z = p[minOf(j, p.size - 1)]; val from = at[maxOf(j - 1, 0)]; val gap = at[minOf(j, p.size - 1)] - from
            val f = if (gap > 0) ((d - from) / gap).coerceIn(0f, 1f) else 0f
            out[k * 2] = (a[0] + (z[0] - a[0]) * f - b[0]) / w * 2 - 1; out[k * 2 + 1] = 1 - (a[1] + (z[1] - a[1]) * f - b[1]) / h * 2
        }
        return out
    }

    fun read(ink: List<FloatArray>, learned: List<Pair<Int, FloatArray>> = App.sudoku.letters): Int {
        val b = box(ink); if (b[2] - b[0] < .2f * (b[3] - b[1])) return 1 // un palito
        val v = shape(ink)
        learned.minByOrNull { far(it.second, v) }?.let { if (far(it.second, v) < .2f) return it.first }
        val mid = FloatArray(HIDDEN) { n -> maxOf(0f, (0..15).sumOf { (v[it] * net[it * HIDDEN + n]).toDouble() }.toFloat() + net[16 * HIDDEN + n]) * S1 / 127 }
        val o = 17 * HIDDEN
        return (0..8).maxByOrNull { k -> (0 until HIDDEN).sumOf { (mid[it] * net[o + it * 9 + k]).toDouble() } + net[o + HIDDEN * 9 + k] }!! + 1
    }
    private fun far(a: FloatArray, b: FloatArray) = sqrt(a.indices.sumOf { ((a[it] - b[it]) * (a[it] - b[it])).toDouble() } / a.size).toFloat()

    private const val NET = "AcgUAyUh4u/56FTbvPbm7ykI9NUQxx6oEgHYsOv52/Eg4xwXEzHBLCH5KjoWx+zZ/D0f4ANS+grz9v4HSTP50AQe/+hI1wrvoBr6TcnpPRoEpgTzwTPaUv7nyd3ZIfnZ+yPaMRSz+SPoxCVAF8YRLSPNIA0J9xbIJxcD4vHJyAAlwukFxx72" +
        "GB869rMoDz7AExXT5QUsDtb7Jv4P2hgA+jEi9dUgA+u6GPnfDRrk8iLgBiFWCl0YSQVfABG88RYR1jat3kO9DTb6/AGpyyP+VSwdDyjE5wniGfjhAwDPCx7frAr/Ozgi7AvWGx8ROwjt2Br3AxDs9bEgD98yc/MK8ePIGxbXMAnH1wgZBNMA" +
        "9I8CSOH19RwQPxjrLuVDJMgSARX1EAP2C9jm6d4dy+7yKRjqGbSwMhT/Idj7LgQUC/LmEBZQ/ufy998l6ufx/A4l2uKoKeLT18PkuC0t+xMq1DMEQwcJQijnMf0y7v0KktQRDdwYGhXU8efjGg+5xQktnMotuL5iCRB//9kVIcbjBhsCLA0M" +
        "0zoP8Rfy5dAH2SfrKtX87v4dHB33AAfXGfgwFwUnLFX09Mzc/SI+wAHtAdscvwJIJQQnCuAUMuL67AbI/x7m7uP8Mwv+xTb61xsjXx4w00PnN/Yw/Q/wuR/fC/oh1BkJ2RoAPxjxL/cQ4QAdEQhFBvDWANXW5zD11SXyyw8F83YO1w/ezgkq" +
        "FSrWERcyBvggu+kO7dIV7Of9FTLoLunp2wGfIQAgBBJPACjhUd04Bd8I3NMd/xPr6NbxEw8j+rzKDfTFCc7m7yvMD/Ul7kflP/q+76fD5OobP8YZ7xb1BQcYJuIm7fzTDTTYSNwGFSIIE/kGEQ4bEx4SEhnt7A0GBRvwNfghBgoI4g8eEggB" +
        "BRomHRvAJSHmJwH99PQOGRb+x+T55fT62eoBENDw5R3C2e0sJDrL/sQfp97JvxTsK1AwD6fl5xzBERYzGKyc2w4hMtQcxLkqGRnsEhDrHArKCgQJJeQZ/OgcuPcP4Av6AN3vLhrHJ6YFEgYE/fgU89rGsQTqLyCa0ELd+ewZ/OEj7u8hC/Xt" +
        "39cI/OgC3ioV2AHl/vopEA7+4OHBBhAM/B8KBR/NztXZHi/8Ev/exTpE+sYYAvbQE/Xv+RD8ARodE5y33sjfEesz6+z5Iw/lBgvrzQADgt7TGuS/OAH+HMYt2AsI7BCtHPbzGN4tHgYcGu4d6/wU6dwt0RDQ5O0DEtwg4O/88SseEL/iCRXS" +
        "HrgXHQn96w33EMkYJwCp4/4J5ccCI1EkCcy5gfs+Ix30FxgEw8/93vO81+ISCyLi/RUF0+wZF+IFsBkK8xTeAuC+OCLr3dvj+9r/Jy4X8gwY6PMS1/0lrcA3/v6+QLr7+gEO6/kIAgc="
}
