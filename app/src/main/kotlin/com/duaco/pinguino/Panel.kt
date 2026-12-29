package com.duaco.pinguino

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityOptions
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import kotlin.math.abs

/** Página de módulos propios y widgets de Android (incluidos los que se crean con Claude). */
@SuppressLint("ViewConstructor")
class Panel(private val ui: Ui, private val desk: Desk, private val onAdd: () -> Unit, private val onMenu: (Int) -> Unit) : ScrollView(ui.ctx) {
    private val flow = Flow()
    private val modules = ArrayList<Module>()

    init {
        isVerticalScrollBarEnabled = false; overScrollMode = OVER_SCROLL_NEVER; isFillViewport = true
        addView(ui.col().apply {
            setPadding(ui.dp(16), ui.dp(12) + lowered(this), ui.dp(16), ui.dp(24))
            addView(ui.row(ui.tv("PANEL", 40f, ui.t.ink, ui.pixel).apply { layoutParams = lp(0, WRAP, 1f) }, ui.block(tr("+ agregar", "+ add")) { onAdd() }),
                lp(MATCH, WRAP, l = ui.dp(6), b = ui.dp(16)))
            addView(flow, lp(MATCH, WRAP))
            addView(ui.label(tr("mantén presionado para mover o quitar", "hold to move or remove")).apply { gravity = android.view.Gravity.CENTER }, lp(MATCH, WRAP, t = ui.dp(18)))
        })
    }

    fun rebuild() {
        flow.removeAllViews(); modules.clear()
        val mgr = AppWidgetManager.getInstance(context)
        // un widget cuya app se desinstaló desaparece solo
        val items = App.store.panel.filter { it.type == "m" && Modules.of(it.id) != null || it.type == "w" && mgr.getAppWidgetInfo(it.id.toInt()) != null }
        if (items.size != App.store.panel.size) App.store.panel = items
        items.forEachIndexed { i, item ->
            val child = if (item.type == "m") Modules.of(item.id)!!.make(ui, desk).also { modules += it; it.background = ui.box(ui.t.panel, 16f) }
            else App.host.createView(context.applicationContext, item.id.toInt(), mgr.getAppWidgetInfo(item.id.toInt())).apply { setPadding(0, 0, 0, 0) }
            flow.addView(Cell(child, item) { onMenu(i) })
        }
    }
    fun refresh() = modules.forEach { it.refresh() }

    /** Celda con pulsación larga propia: los widgets se comen los toques, así que hay que interceptarla. */
    private inner class Cell(child: View, val item: Store.Item, val menu: () -> Unit) : FrameLayout(context) {
        private var x0 = 0f; private var y0 = 0f; private var fired = false
        private val long = Runnable { fired = true; ui.tick(this, true); menu() }
        init {
            addView(child, LayoutParams(MATCH, if (item.type == "w") ui.dp(item.height.coerceAtLeast(60)) else WRAP))
            if (item.type == "w") { clipToOutline = true; background = ui.box(0, 20f); outlineProvider = android.view.ViewOutlineProvider.BACKGROUND }
        }
        override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) {
            super.onLayout(ch, l, t, r, b)
            val v = getChildAt(0) as? AppWidgetHostView ?: return
            if (ch) { val d = resources.displayMetrics.density; post { v.updateAppWidgetSize(Bundle(), listOf(SizeF((r - l) / d, (b - t) / d))) } }
        }
        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { fired = false; x0 = e.x; y0 = e.y; if (!((item.id == "notas") && Pen.writes(e))) postDelayed(long, ViewConfiguration.getLongPressTimeout().toLong()) }
                MotionEvent.ACTION_MOVE -> if (abs(e.x - x0) + abs(e.y - y0) > ui.dp(10)) removeCallbacks(long)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> removeCallbacks(long)
            }
            if (fired) { // cancela el toque en el widget
                val c = MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }; super.dispatchTouchEvent(c); c.recycle(); return true
            }
            super.dispatchTouchEvent(e); return true
        }
    }

    /** Filas de ancho completo; dos celdas "½" seguidas comparten fila. */
    private inner class Flow : ViewGroup(context) {
        private val gap = ui.dp(12)
        private inline fun place(w: Int, each: (View, Int, Int, Int) -> Unit): Int {
            var y = 0; var i = 0
            while (i < childCount) {
                val a = getChildAt(i) as Cell; val b = getChildAt(i + 1) as? Cell
                if (a.item.half) {
                    val cw = (w - gap) / 2
                    each(a, 0, y, cw); var h = a.measuredHeight
                    if (b?.item?.half == true) { each(b, cw + gap, y, cw); h = maxOf(h, b.measuredHeight); i++ }
                    y += h + gap
                } else { each(a, 0, y, w); y += a.measuredHeight + gap }
                i++
            }
            return maxOf(0, y - gap)
        }
        override fun onMeasure(ws: Int, hs: Int) {
            val w = MeasureSpec.getSize(ws)
            setMeasuredDimension(w, place(w) { v, _, _, cw -> v.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)) })
        }
        override fun onLayout(c: Boolean, l: Int, t: Int, r: Int, b: Int) { place(r - l) { v, x, y, cw -> v.layout(x, y, x + cw, y + v.measuredHeight) } }
    }
}

/** Alta de un widget: reservar id → permiso → configuración → listo. La usan el inicio y PinActivity. */
class WidgetFlow(private val act: Activity) {
    private val mgr = AppWidgetManager.getInstance(act)
    private var id = -1
    private var configure = true
    private var done: (Int?) -> Unit = {}

    fun start(p: AppWidgetProviderInfo, configure: Boolean, done: (Int?) -> Unit) {
        this.done = done; this.configure = configure
        id = App.host.allocateAppWidgetId()
        if (mgr.bindAppWidgetIdIfAllowed(id, p.profile, p.provider, null)) configure()
        else act.startActivityForResult(Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, p.provider)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, p.profile), BIND)
    }

    private fun configure() {
        val info = mgr.getAppWidgetInfo(id)
        val optional = info != null && info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
        if (!configure || info?.configure == null || optional) return finish(true)
        try { App.host.startAppWidgetConfigureActivityForResult(act, id, 0, CONF, visibleStart()) } catch (e: Exception) { finish(true) }
    }

    /** Desde Android 14 hay que autorizar que el sistema abra la configuración en nuestro nombre; sin esto se cancela en silencio. */
    private fun visibleStart(): Bundle? = if (Build.VERSION.SDK_INT < 34) null else ActivityOptions.makeBasic()
        .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle()

    private fun finish(ok: Boolean) {
        if (id < 0) return
        if (!ok) App.host.deleteAppWidgetId(id)
        val r = if (ok) id else null; id = -1; done(r)
    }

    fun onResult(req: Int, res: Int) {
        if (req == BIND) { if (res == Activity.RESULT_OK) configure() else finish(false) }
        if (req == CONF) finish(res == Activity.RESULT_OK)
    }

    companion object {
        /** Suelta los widgets de Android que ya no están en ningún panel, ni en el de otro perfil. */
        fun sweep() = free(runCatching { App.host.appWidgetIds.map { "$it" } }.getOrDefault(emptyList()))
        /** Solo estos: otro recién quitado todavía se puede recuperar. */
        fun free(ids: List<String>) { val used = widgets(App.store.panel) + Profiles.list.flatMap(::widgets); for (id in ids) if (id !in used) runCatching { App.host.deleteAppWidgetId(id.toInt()) } }
        fun widgets(l: List<Store.Item>) = l.filter { it.type == "w" }.map { it.id }
        fun widgets(p: Profile) = if (p.data.isNull("panel")) emptyList() else widgets(Store.items(p.data.getString("panel")))
        const val BIND = 71; const val CONF = 72
        /** Alto inicial en dp según lo que pide el widget. */
        fun save(act: Activity, id: Int) {
            val i = AppWidgetManager.getInstance(act).getAppWidgetInfo(id)
            val d = act.resources.displayMetrics.density
            val h = i?.let { maxOf(it.minHeight, 0) / d } ?: 0f
            val small = i != null && i.minWidth / d < 190 && i.minHeight / d < 210
            App.store.panel = listOf(Store.Item("w", id.toString(), h.toInt().coerceIn(if (small) 170 else 100, 420), false)) + App.store.panel
        }
    }
}
