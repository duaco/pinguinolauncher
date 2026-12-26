package com.duaco.pinguino

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

/** Para crear un tema: una línea en [all]. */
class Theme(
    val id: String, val dark: Boolean,
    bg: Long, ink: Long, dim: Long, faint: Long, panel: Long, accent: Long,
) {
    val bg = bg.toInt(); val ink = ink.toInt(); val dim = dim.toInt()
    val faint = faint.toInt(); val panel = panel.toInt(); val accent = accent.toInt()

    companion object {
        val all = listOf(
            //         id        oscuro  fondo       tinta       tenue       fantasma    placa       acento
            Theme("papel",   false, 0xFFF0ECE2, 0xFF1D1C1A, 0xFF6F6A60, 0xFFDAD4C6, 0xFFE5DFD2, 0xFFE2490B),
            Theme("lcd",     false, 0xFFA9B597, 0xFF171C14, 0xFF48533D, 0xFF98A486, 0xFF9CA88A, 0xFFB83200),
            Theme("hielo",   false, 0xFFE4EBEE, 0xFF15202B, 0xFF5A6873, 0xFFC9D4D9, 0xFFD6E0E4, 0xFFE2490B),
            Theme("humo",    false, 0xFFDDDDDB, 0xFF262827, 0xFF666866, 0xFFC7C7C5, 0xFFCFCFCD, 0xFFE2490B),
            Theme("emperador", true, 0xFF0B0B0A, 0xFFEDE7DA, 0xFF928C7F, 0xFF272522, 0xFF171614, 0xFFFF6A1A),
            Theme("fosforo", true,  0xFF040704, 0xFFA3D18C, 0xFF668A58, 0xFF162013, 0xFF0D140B, 0xFFFF6A1A),
            Theme("ambar",   true,  0xFF0C0703, 0xFFFFB866, 0xFFA87840, 0xFF2A1B0C, 0xFF180F06, 0xFFFF5A1F),
        )
        fun of(id: String) = all.firstOrNull { it.id == id } ?: all[0]
    }
}

/** Contexto visual compartido por todas las vistas; se recrea al cambiar de tema. */
class Ui(val ctx: Context, val t: Theme) {
    private val d = ctx.resources.displayMetrics.density
    private val scale = when (App.store.size) { "S" -> .88f; "L" -> 1.15f; else -> 1f }
    val pixel: Typeface = face(ctx, "pixel")
    val text: Typeface = face(ctx, App.store.font)

    fun dp(v: Float) = v * d
    fun dp(v: Int) = Math.round(v * d)
    /** Tamaño de texto en px: respeta el ajuste del launcher y el del sistema. */
    fun sp(v: Float) = v * scale * d * ctx.resources.configuration.fontScale.coerceIn(.85f, 1.3f)

    fun paint(color: Int, size: Float = 0f, face: Typeface = pixel) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color; typeface = face; if (size > 0) textSize = sp(size)
    }

    fun tv(s: CharSequence, size: Float, color: Int = t.ink, face: Typeface = text) = TextView(ctx).apply {
        text = s; typeface = face; setTextColor(color); setTextSize(0, sp(size))
        maxLines = 1; ellipsize = TextUtils.TruncateAt.END; includeFontPadding = false
    }

    /** Etiqueta pequeña en mayúsculas, siempre en pixel. */
    fun label(s: String, color: Int = t.dim) = tv(s.uppercase(), 11f, color, pixel).apply { letterSpacing = .04f }

    /** Botón de bloque invertido. */
    fun block(s: String, on: Boolean = true, click: (View) -> Unit) = tv(s, 13f, if (on) t.bg else t.ink, pixel).apply {
        background = box(if (on) t.ink else t.panel, 6f)
        setPadding(dp(14), dp(11), dp(14), dp(11)); setOnClickListener(click)
    }

    fun box(fill: Int, r: Float = 14f, stroke: Int = 0) = GradientDrawable().apply {
        setColor(fill); cornerRadius = dp(r); if (stroke != 0) setStroke(dp(1), stroke)
    }

    fun row(vararg v: View) = LinearLayout(ctx).apply { gravity = android.view.Gravity.CENTER_VERTICAL; v.forEach(::addView) }
    fun col(vararg v: View) = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; v.forEach(::addView) }

    fun tick(v: View, strong: Boolean = false) {
        if (App.store.haptics == "sí") v.performHapticFeedback(
            if (strong) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CLOCK_TICK)
    }

    companion object {
        private val faces = HashMap<String, Typeface>()
        private fun face(c: Context, id: String) = faces.getOrPut(id) {
            Typeface.createFromAsset(c.assets, if (id == "pixel") "pixel.otf" else "mono.ttf")
        }
        fun mix(a: Int, b: Int, k: Float) = Color.argb(
            (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * k).toInt(), (Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt(), (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt())
    }
}

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
fun lp(w: Int, h: Int, weight: Float = 0f, l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0) =
    LinearLayout.LayoutParams(w, h, weight).apply { setMargins(l, t, r, b) }
/** Espacio libre arriba de las pantallas que se deslizan. */
fun lowered(v: View) = (v.resources.displayMetrics.heightPixels * Hand.top).toInt()
