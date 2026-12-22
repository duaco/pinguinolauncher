package com.duaco.pinguino

import android.annotation.SuppressLint
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView

/** Capa superior: menús de texto, preguntas y pantallas completas. Una pila; "atrás" quita la última. */
@SuppressLint("ViewConstructor")
class Sheets(private val ui: Ui) : FrameLayout(ui.ctx) {
    class Item(val text: String, val hint: String = "", val hot: Boolean = false, val run: () -> Unit)

    var insetTop = 0; var insetBottom = 0
    fun insets(top: Int, bottom: Int) { insetTop = top; insetBottom = bottom; for (i in 0 until childCount) (getChildAt(i).tag as? () -> Unit)?.invoke() }

    fun back(): Boolean { if (childCount == 0) return false; val v = getChildAt(childCount - 1); hideKeys(); removeView(v); return true }
    fun clear() { if (childCount > 0) { hideKeys(); removeAllViews() } }
    private fun hideKeys() = context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)

    private fun bottom(content: View): FrameLayout {
        val scrim = FrameLayout(context).apply { setBackgroundColor(ui.t.bg and 0xFFFFFF or (0xB8 shl 24)); isClickable = true; setOnClickListener { back() } }
        val panel = FrameLayout(context).apply { background = ui.box(ui.t.ink, 20f); isClickable = true; addView(content) }
        scrim.addView(panel, LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
        val fit = { (panel.layoutParams as LayoutParams).setMargins(ui.dp(12), insetTop + ui.dp(40), ui.dp(12), insetBottom + ui.dp(12)); panel.requestLayout() }
        scrim.tag = fit; fit()
        addView(scrim, LayoutParams(MATCH, MATCH))
        panel.translationY = ui.dp(40f); panel.alpha = 0f; panel.animate().translationY(0f).alpha(1f).setDuration(140).start()
        return scrim
    }

    /** Menú en tinta invertida. */
    fun menu(title: String, items: List<Item>) {
        val col = ui.col().apply { setPadding(0, ui.dp(20), 0, ui.dp(12)) }
        col.addView(ui.label(title, Ui.mix(ui.t.ink, ui.t.bg, .6f)).apply { setPadding(ui.dp(24), 0, ui.dp(24), ui.dp(10)) })
        var sheet: View? = null
        for (it in items) col.addView(ui.row(
            ui.tv(it.text, 19f, if (it.hot) ui.t.accent else ui.t.bg).apply { layoutParams = lp(0, WRAP, 1f) },
            ui.tv(it.hint, 11f, Ui.mix(ui.t.ink, ui.t.bg, .6f), ui.pixel).apply { maxWidth = ui.dp(170) },
        ).apply {
            setPadding(ui.dp(24), 0, ui.dp(24), 0); minimumHeight = ui.dp(48)
            setOnClickListener { _ -> this@Sheets.removeView(sheet); it.run() } // ojo: aquí "this" es la fila
        }, lp(MATCH, WRAP))
        sheet = bottom(ScrollView(context).apply { isVerticalScrollBarEnabled = false; addView(col) })
    }

    fun ask(title: String, initial: String, kind: Int = 0, done: (String) -> Unit) {
        val e = EditText(context).apply {
            background = null; typeface = ui.text; setTextSize(0, ui.sp(20f)); setTextColor(ui.t.bg); setText(initial); setSelection(text.length)
            isSingleLine = true; imeOptions = EditorInfo.IME_ACTION_DONE; setPadding(0, ui.dp(14), 0, ui.dp(14))
            inputType = InputType.TYPE_CLASS_TEXT or if (kind == 0) InputType.TYPE_TEXT_FLAG_CAP_SENTENCES else kind
            typeface = ui.text // el modo contraseña la cambia
            textCursorDrawable = ui.box(ui.t.accent, 0f).apply { setSize(ui.dp(9), ui.dp(22)) }
        }
        var sheet: View? = null
        val ok = { val s = e.text.toString(); hideKeys(); removeView(sheet); done(s) }
        e.setOnEditorActionListener { _, _, _ -> ok(); true }
        sheet = bottom(ui.col(ui.label(title, Ui.mix(ui.t.ink, ui.t.bg, .6f)), e,
            ui.tv(tr("guardar", "save"), 15f, ui.t.accent, ui.pixel).apply { setPadding(0, ui.dp(10), ui.dp(20), ui.dp(6)); setOnClickListener { ok() } }
        ).apply { setPadding(ui.dp(24), ui.dp(20), ui.dp(24), ui.dp(16)) })
        e.requestFocus(); e.postDelayed({ context.getSystemService(InputMethodManager::class.java).showSoftInput(e, 0) }, 120)
    }

    /** Pantalla completa con título gigante. build recibe la columna; llamar redraw() la vuelve a armar. */
    fun page(title: String, build: (LinearLayout, redraw: () -> Unit) -> Unit) {
        val scroll = ScrollView(context).apply { setBackgroundColor(ui.t.bg); isClickable = true; isVerticalScrollBarEnabled = false; isFillViewport = true }
        val col = ui.col()
        lateinit var draw: () -> Unit
        draw = {
            col.removeAllViews()
            col.addView(ui.row(ui.tv(title.uppercase(), 40f, ui.t.ink, ui.pixel).apply { layoutParams = lp(0, WRAP, 1f) },
                ui.label(tr("cerrar ×", "close ×"), ui.t.ink).apply { setPadding(ui.dp(16), ui.dp(16), 0, ui.dp(16)); setOnClickListener { back() } }), lp(MATCH, WRAP, b = ui.dp(14)))
            build(col) { draw() }
        }
        val fit = { col.setPadding(ui.dp(24), insetTop + ui.dp(12), ui.dp(24), insetBottom + ui.dp(24)) }
        draw(); fit(); scroll.tag = fit; scroll.addView(col); addView(scroll, LayoutParams(MATCH, MATCH))
    }
}
