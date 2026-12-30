package com.duaco.pinguino

import android.annotation.SuppressLint
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.animation.OvershootInterpolator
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

    fun back(): Boolean { if (childCount == 0) return false; val v = getChildAt(childCount - 1); hideKeys(); removeView(v); if (v === newsBox) { newsBox = null; newsSeen() }; return true }
    private var newsBox: View? = null; private var newsSeen = {}
    fun clear() { if (childCount > 0) { hideKeys(); removeAllViews() } }
    private fun hideKeys() = context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)

    private fun bottom(content: View, from: View? = null): FrameLayout {
        val scrim = FrameLayout(context).apply { setBackgroundColor(ui.t.bg and 0xFFFFFF or (0xB8 shl 24)); isClickable = true; setOnClickListener { back() } }
        val panel = FrameLayout(context).apply { background = ui.box(ui.t.ink, 20f); isClickable = true; addView(content) }
        scrim.addView(panel, LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
        val fit = { (panel.layoutParams as LayoutParams).setMargins(ui.dp(12), insetTop + ui.dp(40), ui.dp(12), insetBottom + ui.dp(12)); panel.requestLayout() }
        scrim.tag = fit; fit()
        addView(scrim, LayoutParams(MATCH, MATCH))
        if (from != null) unfold(scrim, panel, from)
        else { panel.translationY = ui.dp(40f); panel.alpha = 0f; panel.animate().translationY(0f).alpha(1f).setDuration(140).start() }
        return scrim
    }

    /** El menú nace en la fila que mantuviste: una franja de tinta que baja a su sitio y se abre. */
    private fun unfold(scrim: View, panel: View, from: View) {
        val at = IntArray(2); from.getLocationInWindow(at); val row = at[1] + from.height / 2f
        val veil = scrim.background.mutate(); veil.alpha = 0; panel.alpha = 0f // el menú es tinta sólida desde el primer cuadro; solo el velo aparece poco a poco
        scrim.doOnLayout {
            panel.alpha = 1f
            getLocationInWindow(at)
            panel.pivotX = ui.dp(60f); panel.pivotY = panel.height / 2f
            panel.translationY = row - at[1] - panel.top - panel.height / 2f
            panel.scaleY = (from.height.toFloat() / panel.height.coerceAtLeast(1)).coerceIn(.05f, 1f); panel.scaleX = .94f
            android.animation.ObjectAnimator.ofInt(veil, "alpha", 0, 255).setDuration(160).start()
            panel.animate().translationY(0f).scaleX(1f).scaleY(1f).setDuration(300).setInterpolator(OvershootInterpolator(.9f)).start()
        }
    }
    private fun View.doOnLayout(f: () -> Unit) = addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
        override fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int, l0: Int, t0: Int, r0: Int, b0: Int) { removeOnLayoutChangeListener(this); f() }
    })

    private fun closeAt() = if (!Hand.closeBelow) Gravity.END or Gravity.TOP else Gravity.BOTTOM or if (Hand.left) Gravity.START else Gravity.END

    /** Una sola cosa a pantalla completa. */
    fun stage(v: View) {
        val box = FrameLayout(context).apply { setBackgroundColor(ui.t.bg); isClickable = true; addView(v, LayoutParams(MATCH, MATCH)) }
        box.addView(ui.label(tr("cerrar ×", "close ×"), ui.t.ink).apply { setPadding(ui.dp(24), ui.dp(16), ui.dp(24), ui.dp(16)); setOnClickListener { back() } }, LayoutParams(WRAP, WRAP, closeAt()))
        val fit = { box.setPadding(0, insetTop + ui.dp(12), 0, insetBottom) }
        box.tag = fit; fit(); addView(box, LayoutParams(MATCH, MATCH)); box.alpha = 0f; box.animate().alpha(1f).setDuration(120).start()
    }

    /** Menú en tinta invertida. from: la fila de donde se despliega. */
    fun menu(title: String, items: List<Item>, from: View? = null) {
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
        sheet = bottom(ScrollView(context).apply { isVerticalScrollBarEnabled = false; addView(col) }, from)
        // las opciones se imprimen una tras otra
        if (from != null) for (i in 0 until col.childCount) col.getChildAt(i).run { alpha = 0f; translationX = ui.dp(-14f); animate().alpha(1f).translationX(0f).setStartDelay(90L + i * 26).setDuration(150).start() }
    }

    /** Las novedades. Solo cuentan como vistas si las cierras tú: el botón de inicio, no. */
    fun news(title: String, items: List<News>, seen: () -> Unit, go: (String) -> Unit) {
        val soft = Ui.mix(ui.t.ink, ui.t.bg, .75f)
        val col = ui.col().apply { setPadding(ui.dp(24), ui.dp(22), ui.dp(24), ui.dp(8)) }
        val top = ui.row(ui.label(title, Ui.mix(ui.t.ink, ui.t.bg, .6f)).apply { layoutParams = lp(0, WRAP, 1f) }, object : View(context) {
            private val px = ui.dp(2.4f); private val w = ui.paint(ui.t.bg); private val o = ui.paint(ui.t.accent); private val k = ui.paint(ui.t.ink)
            override fun onDraw(c: android.graphics.Canvas) = Penguin.draw(c, Penguin.hop, 0f, height - px * Penguin.hop.size, px, w, k, o)
        }.apply { layoutParams = lp(ui.dp(26), ui.dp(34)) })
        col.addView(top, lp(MATCH, WRAP))
        for (n in items) {
            col.addView(ui.tv(n.title, 22f, ui.t.bg, ui.pixel).apply { maxLines = 3 }, lp(MATCH, WRAP, t = ui.dp(12)))
            for (l in n.lines) col.addView(ui.row(ui.tv("+", 15f, ui.t.accent, ui.pixel).apply { layoutParams = lp(ui.dp(20), MATCH) },
                ui.tv(l, 15f, soft).apply { maxLines = 8; layoutParams = lp(0, WRAP, 1f) }), lp(MATCH, WRAP, t = ui.dp(8)))
        }
        fun button(s: String, hot: Boolean, go: () -> Unit) = ui.tv(s, 17f, if (hot) ui.t.accent else ui.t.bg, ui.pixel).apply { minHeight = ui.dp(56); gravity = Gravity.CENTER_VERTICAL; setOnClickListener { ui.tick(it); go() } }
        val foot = ui.row(button(tr("entendido", "got it"), true) { back() }.apply { layoutParams = lp(0, WRAP, 1f) }).apply { setPadding(ui.dp(24), 0, ui.dp(24), ui.dp(8)) }
        items.firstNotNullOfOrNull { it.go }?.let { to -> foot.addView(button(if (to == "auto") tr("modo auto →", "car mode →") else if (to == "gestos") tr("gestos →", "gestures →") else if (to == "ia") tr("tu ia →", "your ai →") else if (to == "tareas") tr("tareas →", "tasks →") else tr("funciones →", "features →"), false) { back(); go(to) }) }
        newsSeen = seen
        newsBox = bottom(ui.col().apply { addView(ScrollView(context).apply { isVerticalScrollBarEnabled = false; addView(col) }, lp(MATCH, WRAP, 1f)); addView(foot, lp(MATCH, WRAP)) })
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
    fun page(title: String, closed: () -> Unit = {}, build: (LinearLayout, redraw: () -> Unit) -> Unit) {
        val scroll = ScrollView(context).apply { setBackgroundColor(ui.t.bg); isClickable = true; isVerticalScrollBarEnabled = false; isFillViewport = true }
        val col = ui.col()
        val box = FrameLayout(context)
        val below = ui.block(tr("cerrar ×", "close ×")) { back() }
        var low = lowered(this)
        val place = {
            val now = lowered(this)
            col.setPadding(ui.dp(24), insetTop + ui.dp(12) + now, ui.dp(24), if (Hand.closeBelow) ui.dp(24) else insetBottom + ui.dp(24))
            scroll.layoutParams = LayoutParams(MATCH, MATCH).apply { bottomMargin = if (Hand.closeBelow) insetBottom + ui.dp(64) else 0 }
            if (now != low) { scroll.scrollBy(0, now - low); low = now } // lo que estás tocando no se mueve de su lugar
            below.visibility = if (Hand.closeBelow) VISIBLE else GONE
            below.layoutParams = LayoutParams(WRAP, WRAP, closeAt()).apply { setMargins(ui.dp(20), 0, ui.dp(20), insetBottom + ui.dp(12)) }
        }
        lateinit var draw: () -> Unit
        draw = {
            box.setBackgroundColor(ui.t.bg); col.removeAllViews()
            col.addView(ui.row(ui.tv(title.uppercase(), 40f, ui.t.ink, ui.pixel).apply { layoutParams = lp(0, WRAP, 1f) },
                ui.label(tr("cerrar ×", "close ×"), ui.t.ink).apply { setPadding(ui.dp(16), ui.dp(16), 0, ui.dp(16)); setOnClickListener { back() }; if (Hand.closeBelow) visibility = GONE }), lp(MATCH, WRAP, b = ui.dp(14)))
            build(col) { draw() }
            place()
        }
        scroll.addView(col); box.addView(scroll, LayoutParams(MATCH, MATCH)); box.addView(below, LayoutParams(WRAP, WRAP))
        draw(); box.tag = place; addView(box, LayoutParams(MATCH, MATCH))
        box.addOnAttachStateChangeListener(object : OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) = closed()
        })
    }
}
