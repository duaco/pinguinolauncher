package com.duaco.pinguino

import android.annotation.SuppressLint
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import kotlin.math.abs

/** Cajón de apps + consola. La búsqueda vive abajo, donde llega el pulgar. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class Drawer(private val ui: Ui, private val console: Console, private val cb: Callback) : LinearLayout(ui.ctx) {
    interface Callback {
        fun open(e: Entry, v: View)
        fun menu(e: Entry, v: View)
        fun close()
        fun section(s: Char)
        fun favsAtHome(): Int
    }

    private val icons = Icons(ui)
    /** Rótulo entre grupos. */
    private class Head(val text: String)
    private var rows: List<Any> = emptyList()
    private var letters = 0 // dónde empieza A–Z; antes van los favoritos que siguen
    private var number = 0 // número del primero de ellos
    private var onlyHidden = false
    private val count = ui.label("")
    /** Con "bajar listas", la primera fila empieza más abajo; al deslizar se usa toda la pantalla. */
    private val list = object : ListView(context) {
        override fun onMeasure(w: Int, h: Int) {
            val t = (MeasureSpec.getSize(h) * Hand.top).toInt(); val moved = t != paddingTop
            if (moved) setPadding(0, t, 0, paddingBottom)
            super.onMeasure(w, h)
            if (moved && aim >= 0 && aim < count) setSelection(aim) // la letra pedida se acomoda al margen nuevo
        }
        var aim = -1
        /** La fila donde empieza la lectura: las que pasan por el espacio libre no cuentan. */
        val reading: Int get() { for (i in 0 until childCount) if (getChildAt(i).bottom > paddingTop) return firstVisiblePosition + i; return firstVisiblePosition }
    }
    /** Teclas con los símbolos que abren cada menú. */
    private val keys = ui.row()
    val input = EditText(context)
    private val adapter = Rows()

    init {
        orientation = VERTICAL; setBackgroundColor(ui.t.bg); isClickable = true
        val close = ui.label(tr("cerrar ×", "close ×"), ui.t.ink).apply { setOnClickListener { cb.close() } }
        val flip = Hand.closeBelow && Hand.left // el botón, del lado del pulgar
        close.setPadding(ui.dp(if (flip) 24 else 16), ui.dp(16), ui.dp(if (flip) 16 else 24), ui.dp(16))
        count.layoutParams = lp(WRAP, WRAP, l = if (flip) 0 else ui.dp(24), r = if (flip) ui.dp(24) else 0)
        val gap = View(context).apply { layoutParams = lp(0, 1, 1f) }
        val bar = if (flip) ui.row(close, gap, count) else ui.row(count, gap, close)
        if (!Hand.closeBelow) addView(bar, lp(MATCH, WRAP))
        list.apply {
            adapter = this@Drawer.adapter; divider = null; dividerHeight = 0; isVerticalScrollBarEnabled = false
            selector = android.graphics.drawable.ColorDrawable(0); overScrollMode = OVER_SCROLL_NEVER
            clipToPadding = false; setPadding(0, 0, 0, ui.dp(10))
            setOnItemClickListener { _, v, i, _ -> Touch.burst(v); activate(rows[i], v) }
            setOnItemLongClickListener { _, v, i, _ -> (rows[i] as? Entry)?.let { ui.tick(this, true); Touch.burst(v); cb.menu(it, v) }; true }
            setOnScrollListener(object : AbsListView.OnScrollListener {
                override fun onScrollStateChanged(v: AbsListView, s: Int) { if (s == 1) { list.aim = -1; hideKeys() } }
                override fun onScroll(v: AbsListView, first: Int, n: Int, total: Int) {
                    val at = list.reading
                    if (input.text.isEmpty()) if (at < letters) cb.section(Repo.STAR) else (rows.getOrNull(at) as? Entry)?.let { cb.section(it.section) }
                }
            })
        }
        addView(list, lp(MATCH, 0, 1f))
        if (Hand.closeBelow) addView(bar, lp(MATCH, WRAP))
        input.apply {
            background = null; typeface = ui.text; setTextSize(0, ui.sp(17f)); setTextColor(ui.t.ink); setHintTextColor(ui.t.dim)
            hint = tr("app, 15*4, / para comandos", "app, 15*4, / for commands"); isSingleLine = true; includeFontPadding = false; highlightColor = ui.t.faint
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            textCursorDrawable = ui.box(ui.t.accent, 0f).apply { setSize(ui.dp(9), ui.dp(20)) }
            setPadding(ui.dp(10), 0, ui.dp(8), 0)
            setOnEditorActionListener { v, a, ev ->
                if (a == EditorInfo.IME_ACTION_GO || ev?.keyCode == KeyEvent.KEYCODE_ENTER && ev.action == KeyEvent.ACTION_DOWN) {
                    if (text.isNotBlank()) rows.lastOrNull()?.let { activate(it, v) }
                }
                true
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable) = refresh(true)
            })
        }
        for ((k, name) in listOf("/" to tr("comandos", "commands"), "@" to tr("enviar a", "send to"), "#" to tr("ajustes", "settings"), "?" to Ai.main().id, "+" to "memo")) keys.addView(ui.col(
            ui.tv(k, 18f, ui.t.accent, ui.pixel).apply { gravity = Gravity.CENTER }, ui.tv(name, 10f, ui.t.dim, ui.pixel).apply { gravity = Gravity.CENTER; setPadding(0, ui.dp(5), 0, 0) }
        ).apply {
            gravity = Gravity.CENTER_HORIZONTAL; background = ui.box(ui.t.panel, 8f); setPadding(0, ui.dp(8), 0, ui.dp(8))
            contentDescription = "$name: $k"; setOnClickListener { ui.tick(it); type(k) }
        }, lp(0, WRAP, 1f, l = ui.dp(2), r = ui.dp(2)))
        addView(keys, lp(MATCH, WRAP, l = ui.dp(14), r = ui.dp(14), t = ui.dp(4), b = ui.dp(8)))
        addView(ui.row(ui.tv("❯", 17f, ui.t.accent, ui.pixel), input).apply {
            background = ui.box(ui.t.bg, 12f, ui.t.dim); setPadding(ui.dp(14), 0, ui.dp(6), 0)
            input.layoutParams = lp(0, MATCH, 1f)
        }, lp(MATCH, ui.dp(50), l = ui.dp(16), r = ui.dp(16), b = ui.dp(10)))
    }

    private fun activate(r: Any, v: View) = when (r) {
        is Entry -> cb.open(r, v)
        is Action -> if (r.fill != null) type(r.fill) else { r.run(); if (visibility == VISIBLE && !stay) cb.close() else stay = false }
        else -> Unit
    }
    /** Escribe en la consola, como al elegir una sugerencia. */
    private fun type(t: String) { input.setText(t); input.setSelection(t.length); showKeys() }
    /** Un comando que muestra algo dentro del cajón lo marca para que no se cierre. */
    var stay = false

    fun refresh(typed: Boolean = false) {
        val q = input.text.toString()
        val searching = q.isNotBlank()
        if (searching) onlyHidden = false
        letters = 0
        rows = when {
            onlyHidden -> App.repo.all.filter { it.key in App.store.hidden }
            !searching -> home()
            else -> { // el mejor resultado queda abajo, pegado al teclado
                val apps = App.repo.search(q)
                if (typed && App.store.autoLaunch == "sí" && apps.size == 1 && q.trim().length > 2 && console.exact(q).isEmpty()) {
                    input.setText(""); cb.open(apps[0], this); return
                }
                (console.exact(q) + apps + console.fallback(q)).asReversed()
            }
        }
        list.isStackFromBottom = searching; keys.visibility = if (searching) GONE else VISIBLE
        count.text = when {
            onlyHidden -> tr("${rows.size} OCULTAS", "${rows.size} HIDDEN")
            searching -> console.menuName(q)?.uppercase() ?: "${rows.count { it is Entry }} APPS"
            else -> "${App.repo.visible.size} APPS"
        }
        if (searching) list.aim = -1
        adapter.notifyDataSetChanged()
        list.setSelection(if (searching) rows.size - 1 else if (typed) 0 else list.reading)
    }

    /** La lista sigue donde terminó el inicio: favoritos 08, 09… y después todas. */
    private fun home(): List<Any> {
        val all = App.repo.favs(); number = minOf(cb.favsAtHome(), all.size)
        val more = all.drop(number)
        val top = if (more.isEmpty()) listOf(Head(tr("mantén una app para hacerla favorita", "hold an app to make it a favorite"))) else listOf(Head(tr("siguen tus favoritos", "more favorites"))) + more + Head(tr("todas", "all apps"))
        letters = top.size
        return top + App.repo.visible
    }

    fun open(section: Char, keys: Boolean) {
        stay = false
        onlyHidden = false; if (input.text.isNotEmpty()) input.setText("") else refresh()
        jump(section)
        if (keys) showKeys()
    }
    fun showHidden() { onlyHidden = true; stay = true; if (input.text.isNotEmpty()) { input.setText(""); onlyHidden = true }; refresh(); hideKeys() }
    fun jump(section: Char) {
        if (input.text.isNotEmpty()) input.setText("")
        val i = if (section == Repo.STAR) 0 else rows.withIndex().firstOrNull { (i, r) -> i >= letters && r is Entry && r.section == section }?.index ?: 0
        list.aim = i; list.setSelection(i)
    }
    /** La letra que se está leyendo. */
    val at get() = (rows.getOrNull(list.reading) as? Entry)?.section
    fun showKeys() { input.requestFocus(); input.post { imm().showSoftInput(input, 0) } }
    fun hideKeys() { imm().hideSoftInputFromWindow(windowToken, 0); input.clearFocus() }
    private fun imm() = context.getSystemService(InputMethodManager::class.java)

    // tirar hacia abajo desde el principio de la lista cierra el cajón
    private var y0 = 0f; private var x0 = 0f; private var fromTop = false
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { y0 = e.y; x0 = e.x; fromTop = input.text.isEmpty() && !list.canScrollVertically(-1) }
            MotionEvent.ACTION_MOVE -> if (fromTop && e.y - y0 > ui.dp(90) && abs(e.x - x0) < e.y - y0) {
                fromTop = false
                val c = MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }; super.dispatchTouchEvent(c); c.recycle()
                cb.close(); return true
            }
        }
        return super.dispatchTouchEvent(e)
    }

    /** Entra como una liga que se soltó: estirada y rebotando. */
    fun snap() {
        list.pivotY = height.toFloat(); list.scaleY = 1.35f
        list.animate().scaleY(1f).setDuration(420).setInterpolator(android.view.animation.OvershootInterpolator(2.4f)).start()
    }

    private inner class Row : LinearLayout(context) {
        val mark = ui.tv("", 13f, ui.t.accent, ui.pixel)
        val icon = ImageView(context)
        val name = ui.tv("", 20f)
        val side: TextView = ui.tv("", 12f, ui.t.accent, ui.pixel)
        init {
            gravity = Gravity.CENTER_VERTICAL; setPadding(ui.dp(24), 0, ui.dp(24), 0); minimumHeight = ui.dp(Hand.rowHeight); Touch.on(ui, this)
            icon.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; side.maxWidth = ui.dp(196)
            if (Hand.listRight) {
                name.gravity = Gravity.END; mark.gravity = Gravity.END
                addView(side, lp(WRAP, WRAP, r = ui.dp(10))); addView(name, lp(0, WRAP, 1f))
                addView(icon, lp(ui.dp(32), ui.dp(32), l = ui.dp(14))); addView(mark, lp(ui.dp(26), WRAP))
            } else {
                addView(mark, lp(ui.dp(26), WRAP)); addView(icon, lp(ui.dp(32), ui.dp(32), r = ui.dp(14)))
                addView(name, lp(0, WRAP, 1f)); addView(side, lp(WRAP, WRAP, l = ui.dp(10)))
            }
        }
    }

    private inner class Rows : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(i: Int) = rows[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun areAllItemsEnabled() = false
        override fun isEnabled(i: Int) = rows[i] !is Head
        override fun getView(i: Int, old: View?, parent: ViewGroup): View {
            val r = old as? Row ?: Row().apply { layoutParams = AbsListView.LayoutParams(MATCH, ui.dp(Hand.rowHeight)) }
            val item = rows[i]
            val searching = input.text.isNotBlank()
            val best = searching && i == rows.size - 1
            r.name.setTextColor(if (searching && !best) Ui.mix(ui.t.dim, ui.t.ink, .4f) else ui.t.ink)
            r.name.setTextSize(0, ui.sp(if (item is Head) 11f else 20f)); r.name.typeface = if (item is Head) ui.pixel else ui.text
            r.mark.setTextColor(if (i < letters) ui.t.dim else ui.t.accent)
            when (item) {
                is Head -> { r.mark.text = ""; r.side.text = ""; r.icon.visibility = GONE; r.icon.tag = null; r.name.text = item.text.uppercase(); r.name.setTextColor(ui.t.dim) }
                is Entry -> {
                    val prev = rows.getOrNull(i - 1) as? Entry
                    r.mark.text = if (searching) (if (best) "■" else "") else if (i < letters) "%02d".format(number + i - 1) else if (prev?.section != item.section) item.section.toString() else ""
                    r.icon.visibility = if (icons.enabled) VISIBLE else GONE
                    if (icons.enabled) icons.into(r.icon, item)
                    r.name.text = item.label
                    val n = NotifService.counts[item.pkg] ?: 0
                    r.side.text = if (n > 0) n.toString() else ""; r.side.setTextColor(ui.t.accent)
                }
                is Action -> {
                    r.mark.text = if (best) "■" else ""
                    r.icon.visibility = GONE; r.icon.tag = null
                    r.name.text = item.title
                    r.side.text = item.hint.uppercase(); r.side.setTextColor(ui.t.dim)
                }
            }
            return r
        }
    }
}
