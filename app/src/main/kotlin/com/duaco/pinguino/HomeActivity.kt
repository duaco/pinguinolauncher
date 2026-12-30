package com.duaco.pinguino

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.role.RoleManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.LinearLayout

fun currentTheme(c: Context): Theme {
    val night = c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    return Theme.of(if (night) App.store.themeNight else App.store.themeDay)
}

fun paintBars(w: Window, t: Theme) {
    w.setDecorFitsSystemWindows(false)
    w.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(t.bg))
    val m = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
    w.decorView.windowInsetsController?.setSystemBarsAppearance(if (t.dark) 0 else m, m)
}

class HomeActivity : Activity(), Shell, Desk {
    override val ctx: Context get() = this
    override lateinit var signals: Signals
    private lateinit var ui: Ui
    private lateinit var console: Console
    private lateinit var widgets: WidgetFlow
    lateinit var pager: Pager; private set
    lateinit var home: HomePage; private set
    lateinit var panel: Panel; private set
    lateinit var drawer: Drawer; private set
    lateinit var dial: DialView; private set
    lateinit var tune: TuneView; private set
    lateinit var sheets: Sheets; private set
    private lateinit var main: LinearLayout
    private lateinit var root: FrameLayout
    private var panelStale = true
    private var torch = false

    private val minute = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = refresh() }
    private val second = object : Runnable { override fun run() { if (home.refreshClock()) home.postDelayed(this, 1000 - System.currentTimeMillis() % 1000) } }
    private val appsChanged: () -> Unit = {
        dial.sections = App.repo.sections; home.refreshFavs()
        if (drawer.visibility == View.VISIBLE) drawer.refresh()
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        lastConfig = Configuration(resources.configuration)
        signals = Signals(this); widgets = WidgetFlow(this)
        App.live = java.lang.ref.WeakReference(this)
        build()
        App.repo.listen(appsChanged)
        val v = App.store.lastVersion; App.store.lastVersion = BuildConfig.VERSION_CODE
        if (v in 1 until BuildConfig.VERSION_CODE) if (News.after(v).isNotEmpty()) { if (App.store.newsFrom == 0) App.store.newsFrom = v } else App.repo.toast(tr("Pingüino actualizado a ${BuildConfig.VERSION_NAME}", "Pingüino updated to ${BuildConfig.VERSION_NAME}"))
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun build() {
        handStale = false
        ui = Ui(this, currentTheme(this)); console = Console(this) // los comandos cambian de nombre con el idioma
        home = HomePage(ui, signals, object : HomePage.Callback {
            override fun open(e: Entry, v: View) = App.repo.launch(e, v)
            override fun favMenu(e: Entry, v: View) = appMenu(e, v)
            override fun prompt() = openDrawer(Repo.STAR, true)
            override fun askAi() = console.askAi("")
            override fun focusMenu() = this@HomeActivity.focusMenu()
            override fun update() = this@HomeActivity.update()
            override fun stopFocus() { FocusReceiver.stop(this@HomeActivity); refresh() }
            override fun clock() = act("gClock")
            override fun profile() = this@HomeActivity.profile(null)
        })
        panel = Panel(ui, this, ::addMenu, ::itemMenu); panelStale = true
        pager = Pager(ui, object : Pager.Callback {
            override fun up() { ui.tick(pager, true); openDrawer(Repo.STAR, App.store.swipeKeys == "sí"); drawer.snap(); home.relax(false) }
            override fun down() { ui.tick(pager, true); home.relax(true); act("gDown") }
            override fun two(up: Boolean) = act(if (up) "gTwoUp" else "gTwoDown", true)
            override fun right() = act("gRight", true)
            override fun pull(dy: Float, tension: Float, x: Float, y0: Float) = home.pull(dy, tension, x, y0)
            override fun let() = home.relax(true)
            override fun hold() = act("gHold", true)
            override fun doubleTap() = act("doubleTap")
            override fun page(i: Int) { dial.point(Repo.STAR); if (i == 1) panel.refresh() }
        }).apply { addView(home); addView(panel) }
        drawer = Drawer(ui, console, object : Drawer.Callback {
            override fun open(e: Entry, v: View) { App.repo.launch(e, v); drawer.postDelayed({ closeDrawer(false) }, 250) }
            override fun menu(e: Entry, v: View) = appMenu(e, v)
            override fun close() = closeDrawer(true)
            override fun section(s: Char) { if (drawer.visibility == View.VISIBLE) dial.point(s) }
            override fun favsAtHome() = home.favsShown
        }).apply { visibility = View.GONE }
        tune = TuneView(ui).apply { visibility = View.INVISIBLE }
        dial = DialView(ui, object : DialView.Callback {
            override fun onTuneStart() { tune.visibility = View.VISIBLE }
            override fun onTune(section: Char) = tune.show(section)
            override fun onAim(up: Float) = tune.aim(up - ui.dp(DIAL_GAP))
            override fun onRelease(section: Char, tapped: Boolean) {
                val e = if (tapped) null else tune.picked()
                if (e != null) {
                    ui.tick(dial, true); App.repo.launch(e, dial); dial.postDelayed({ tune.visibility = View.INVISIBLE; closeDrawer(false) }, 250)
                } else {
                    tune.visibility = View.INVISIBLE
                    if (drawer.visibility == View.VISIBLE) drawer.jump(section) else openDrawer(section, false)
                }
            }
            override fun onCancel() { tune.visibility = View.INVISIBLE }
        })
        sheets = Sheets(ui)
        val stage = FrameLayout(this).apply { addView(pager); addView(drawer); addView(tune) }
        main = ui.col().apply {
            clipChildren = false; clipToPadding = false // el dial crece por encima de su sitio
            addView(stage, lp(MATCH, 0, 1f))
            val side = ui.dp(12); val spare = ((resources.displayMetrics.widthPixels - side * 2) * (1 - Hand.dialWidth)).toInt()
            addView(dial, lp(MATCH, ui.dp(Hand.dialHeight), l = side + if (Hand.left) 0 else spare, r = side + if (Hand.left) spare else 0, t = ui.dp(DIAL_GAP), b = ui.dp(10 + Hand.lift)))
        }
        root = FrameLayout(this).apply {
            setBackgroundColor(ui.t.bg); addView(main); addView(sheets)
            setOnApplyWindowInsetsListener { _, i ->
                val bars = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                val ime = i.getInsets(WindowInsets.Type.ime()).bottom
                val bottom = maxOf(bars.bottom, ime)
                main.setPadding(bars.left, bars.top, bars.right, bottom)
                dial.visibility = if (ime > bars.bottom && sheets.childCount == 0) View.GONE else View.VISIBLE
                sheets.insets(bars.top, bottom)
                WindowInsets.CONSUMED
            }
        }
        setContentView(root)
        paintBars(window, ui.t)
        root.postDelayed({ paintBars(window, ui.t) }, 600) // el cambio de día a noche puede pisar el primer ajuste
        appsChanged()
    }

    internal fun rebuild(then: () -> Unit = {}) { val p = pager.page; build(); loadPanel(); pager.go(p, false); refresh(); then() }
    private fun loadPanel() { panel.rebuild(); panelStale = false; shownPanel = App.store.panel }

    fun refresh() {
        if (sheets.childCount == 0 && drawer.visibility != View.VISIBLE && tune.visibility != View.VISIBLE && Profiles.tick()) { App.repo.reload(); return rebuild() } // nunca mientras haces algo
        home.refresh()
        if (pager.page == 1) panel.refresh()
        home.removeCallbacks(second); second.run()
    }

    // ── ciclo de vida: con la pantalla apagada no corre nada ──
    override fun onStart() { super.onStart(); App.host.startListening(); if (panelStale || shownPanel != App.store.panel) loadPanel() }
    private var pulling = false
    private var shownPanel: List<Store.Item>? = null
    override fun onStop() { super.onStop(); runCatching { App.host.stopListening() } }
    override fun onResume() {
        super.onResume()
        if (Car.on) Car.show(this) // en el auto, el botón de inicio trae la pantalla del auto
        NotifService.listener = { home.refreshFavs(); home.refreshMusic() }
        registerReceiver(minute, IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK); addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_POWER_DISCONNECTED)
        })
        if (Extras.on("notas") && Pen.here) registerReceiver(pulled, Pen.Pulled.filter, RECEIVER_EXPORTED).also { pulling = true }
        paintBars(window, ui.t)
        refresh()
        App.updates.resumed(this); App.updates.daily { home.refresh() }
        App.pending?.let { p -> App.pending = null; pager.post { if (!isDestroyed) Acts.run(p, this) } }
        redrawCar?.invoke() // vuelves de dar un permiso
        if (App.store.newsFrom > 0 && !Car.on && sheets.childCount == 0) showNews(App.store.newsFrom)
    }
    override fun onPause() { super.onPause(); NotifService.listener = null; unregisterReceiver(minute); if (pulling) { pulling = false; unregisterReceiver(pulled) }; home.removeCallbacks(second) }
    override fun onDestroy() { App.repo.unlisten(appsChanged); super.onDestroy() }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); sheets.clear(); closeDrawer(false); tune.visibility = View.INVISIBLE; pager.go(0) }
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (sheets.back()) return; if (drawer.visibility == View.VISIBLE) closeDrawer(true) else if (pager.page > 0) pager.go(0) }
    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        // conectar un teclado (o el dock) no debe cerrar lo que estás haciendo
        val changed = lastConfig?.diff(c) ?: -1; lastConfig = Configuration(c)
        val look = ActivityInfo.CONFIG_UI_MODE or ActivityInfo.CONFIG_DENSITY or ActivityInfo.CONFIG_FONT_SCALE or ActivityInfo.CONFIG_SCREEN_SIZE
        if (changed and look != 0) rebuild()
    }
    private var lastConfig: Configuration? = null

    // ── cajón ──
    fun openDrawer(s: Char, keys: Boolean) {
        if (drawer.visibility != View.VISIBLE) {
            drawer.visibility = View.VISIBLE; drawer.alpha = 0f; drawer.translationY = ui.dp(28f)
            drawer.animate().alpha(1f).translationY(0f).setDuration(150).withEndAction(null).start()
            pager.visibility = View.INVISIBLE
        }
        drawer.open(s, keys)
    }
    fun closeDrawer(anim: Boolean) {
        if (drawer.visibility != View.VISIBLE) return
        drawer.hideKeys(); pager.visibility = View.VISIBLE; dial.point(Repo.STAR)
        if (anim) drawer.animate().alpha(0f).translationY(ui.dp(28f)).setDuration(110).withEndAction { drawer.visibility = View.GONE }.start()
        else { drawer.animate().cancel(); drawer.visibility = View.GONE }
    }

    // ── deshacer ──
    private var bar: UndoBar? = null
    override fun undoable(text: String, gone: () -> Unit, back: () -> Unit) {
        App.undo.put(Undo.Step(text, gone, back)); bar?.let(root::removeView)
        bar = UndoBar(ui, text, { undo() }) { root.removeView(it); if (bar === it) bar = null }
        root.addView(bar, FrameLayout.LayoutParams(MATCH, ui.dp(52), android.view.Gravity.BOTTOM).apply { setMargins(ui.dp(16), 0, ui.dp(16), sheets.insetBottom + ui.dp(Hand.dialHeight + Hand.lift + 24)) })
    }
    override fun undo() {
        bar?.let(root::removeView); bar = null
        if (!App.undo.run()) return App.repo.toast(tr("Nada que deshacer", "Nothing to undo"))
        if (shownPanel != App.store.panel) loadPanel(); App.repo.refilter(); refresh()
    }
    /** Un atajo tuyo vuelve a donde estaba. */
    internal fun putBack(m: Mine, at: Int, fav: Int) {
        App.store.mine = App.store.mine.toMutableList().apply { add(at.coerceIn(0, size), m) }; if (fav >= 0) putFav("a:${m.id}", fav); App.repo.reload()
    }
    private fun putFav(key: String, at: Int) { App.store.favs = App.store.favs.orEmpty().toMutableList().apply { remove(key); add(at.coerceAtMost(size), key) } }

    // ── ia y perfiles ──
    override fun chat(q: String) { drawer.stay = true; drawer.hideKeys(); ChatUi(ui, this).open(q) }
    fun askAi() = console.askAi("")
    fun openAi() { drawer.stay = true; drawer.hideKeys(); ChatUi(ui, this).settings() }
    fun preview(s: String) = console.exact(s).firstOrNull { it.fill == null }
    fun commands() = console.commands
    override fun profile(id: String?) { if (id != null) setProfile(id) else if (Profiles.on) { drawer.stay = true; drawer.hideKeys(); ProfilesUi(ui, this).pick() } }
    fun openProfiles() { drawer.stay = true; drawer.hideKeys(); ProfilesUi(ui, this).open() }
    fun setProfile(id: String, then: () -> Unit = {}) { if (Profiles.use(id)) { App.repo.reload(); rebuild(then) } else then() }

    // ── gestos y atajos ──
    private fun act(gesture: String, tick: Boolean = false) { val a = Gesture.of(gesture).act; if (a == "no") return; if (tick) ui.tick(pager, true); Acts.run(a, this) }
    fun openGestures() { drawer.stay = true; drawer.hideKeys(); ActsUi(ui, this).open() }
    fun understands(s: String) = console.exact(s.trim()).any { it.fill == null }
    fun command(s: String) { console.exact(s).firstOrNull { it.fill == null }?.run?.invoke() ?: App.repo.toast(tr("No pude: $s", "Couldn't: $s")) }
    private var made: ((Intent) -> Unit)? = null
    fun make(i: Intent, done: (Intent) -> Unit) { made = done; runCatching { @Suppress("DEPRECATION") startActivityForResult(i, REQ_SHORTCUT) }.onFailure { made = null; App.repo.toast(tr("No pude abrirla", "Couldn't open it")) } }

    @SuppressLint("WrongConstant", "PrivateApi")
    fun shade(how: String) { runCatching { Class.forName("android.app.StatusBarManager").getMethod(how).invoke(getSystemService("statusbar")) } }

    // ── menús ──
    private fun appMenu(e: Entry, from: View) {
        val favs = App.store.favs.orEmpty(); val at = favs.indexOf(e.key)
        val hidden = e.key in App.store.hidden
        fun setFavs(l: List<String>) { App.store.favs = l; home.refreshFavs(); home.post { if (drawer.visibility == View.VISIBLE) drawer.refresh() } }
        fun move(d: Int) = setFavs(favs.toMutableList().apply { removeAt(at); add((at + d).coerceIn(0, size), e.key) })
        val items = ArrayList<Sheets.Item>()
        if (e.act != null) items += Sheets.Item(tr("cambiar", "change"), Acts.name(e.act)) { App.store.mine.firstOrNull { "a:${it.id}" == e.key }?.let { ActsUi(ui, this).edit(it) } }
        for (s in App.repo.shortcutsOf(e)) items += Sheets.Item((s.shortLabel ?: s.id).toString(), tr("atajo", "shortcut")) { App.repo.startShortcut(s) }
        if (at >= 0) {
            if (at >= Hand.favs) items += Sheets.Item(tr("llevar al inicio", "move to home"), "%02d → %02d".format(at, Hand.favs - 1)) { move(Hand.favs - 1 - at) }
            val up = tr("subir", "move up"); val down = tr("bajar", "move down"); val flip = Hand.firstBelow && at < Hand.favs // con el primero abajo, subir es alejarse del 00
            if (at > 0) items += Sheets.Item(if (flip) down else up, "%02d → %02d".format(at, at - 1)) { move(-1) }
            if (at < favs.size - 1) items += Sheets.Item(if (flip) up else down, "%02d → %02d".format(at, at + 1)) { move(1) }
            items += Sheets.Item(tr("quitar de favoritos", "remove from favorites")) { setFavs(favs - e.key); undoable(tr("quitaste ${e.label}", "removed ${e.label}")) { putFav(e.key, at) } }
        } else items += Sheets.Item(tr("poner en favoritos", "add to favorites"), "%02d · ".format(favs.size) + if (favs.size < Hand.favs) tr("inicio", "home") else tr("consola", "console")) { setFavs(favs + e.key) }
        items += Sheets.Item(tr("renombrar", "rename"), if (e.label != e.original) e.original else "") { sheets.ask(tr("Nombre (vacío = original)", "Name (empty = original)"), e.label) { App.store.rename(e.key, it.takeIf { n -> n.trim() != e.original }); App.repo.reload() } }
        items += Sheets.Item(if (hidden) tr("mostrar", "unhide") else tr("ocultar", "hide")) { App.store.hidden = App.store.hidden.let { if (hidden) it - e.key else it + e.key }; App.repo.refilter(); if (!hidden) undoable(tr("ocultaste ${e.label}", "hid ${e.label}")) { App.store.hidden -= e.key } }
        if (e.act == null) items += Sheets.Item(tr("información", "app info")) { App.repo.openInfo(e) }
        items += if (e.act != null) Sheets.Item(tr("eliminar atajo", "delete shortcut"), hot = true) {
            val l = App.store.mine; val i = l.indexOfFirst { "a:${it.id}" == e.key }; if (i >= 0) { App.store.mine = l - l[i]; setFavs(favs - e.key); App.repo.reload(); undoable(tr("eliminaste ${e.label}", "deleted ${e.label}")) { putBack(l[i], i, at) } } }
        else if (e.shortcut != null) Sheets.Item(tr("eliminar atajo", "delete shortcut"), hot = true) { setFavs(favs - e.key); App.repo.unpin(e) }
        else Sheets.Item(tr("desinstalar", "uninstall"), hot = true) {
            runCatching { startActivity(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", e.pkg, null)).putExtra(Intent.EXTRA_USER, e.user)) }
        }
        sheets.menu(e.label, items, from)
    }

    private fun focusMenu() = sheets.menu(tr("inmersión: sin distracciones hasta salir a respirar", "dive: no distractions until you come up for air"),
        listOf(10 to tr("un chapuzón", "a quick dip"), 25 to tr("un pomodoro", "one pomodoro"), Wisdom.DIVE to tr("récord del emperador", "emperor's record"), 50 to tr("más allá del récord", "beyond the record")).map { (m, h) -> Sheets.Item("$m min", h) { startFocus(m) } } + Sheets.Item(tr("cambiar reloj", "change clock"), shown(App.store.clock)) { clocks() })

    private fun clocks() = sheets.page(tr("Reloj", "Clock")) { c, _ ->
        val now = java.util.Calendar.getInstance(); val h = now.get(java.util.Calendar.HOUR_OF_DAY); val m = now.get(java.util.Calendar.MINUTE)
        for (d in Clocks.all) c.addView(ui.col(
            ui.row(ui.label(shown(d.id), if (d.id == App.store.clock) ui.t.accent else ui.t.ink), ui.label(" · " + d.about)),
            ClockView(ui, d.id).apply { show("%02d:%02d".format(h, m), h, m); layoutParams = lp(MATCH, ui.dp(104), t = ui.dp(14)); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        ).apply {
            background = ui.box(ui.t.bg, 16f, if (d.id == App.store.clock) ui.t.accent else ui.t.faint); setPadding(ui.dp(16), ui.dp(14), ui.dp(16), ui.dp(16))
            contentDescription = tr("Reloj ${d.id}: ${d.about}", "Clock ${shown(d.id)}: ${d.about}"); setOnClickListener { ui.tick(it, true); setClock(d.id) }
        }, lp(MATCH, WRAP, b = ui.dp(10)))
    }
    override fun setAi(id: String) { App.store.ai = id; rebuild(); App.repo.toast(tr("Ahora responde ${Ai.main().name}", "${Ai.main().name} answers now")) }
    override fun setLang(id: String) { App.store.lang = id; rebuild() }
    override fun setHand(id: String?) { if (id == null) return openHand(); Hand.apply(id); rebuild(); App.repo.toast(tr("Una mano: ", "One hand: ") + shown(id)) }
    override fun setClock(id: String) { App.store.clock = id; rebuild() }

    private fun addMenu() = sheets.menu(tr("agregar al panel", "add to panel"), buildList {
        add(Sheets.Item("widget", tr("de tus apps o de ${Ai.main().name}", "from your apps or ${Ai.main().name}"), hot = true) { pickWidget() })
        for (m in Modules.all) add(Sheets.Item(shown(m.id), m.about) { App.store.panel = listOf(Store.Item("m", m.id)) + App.store.panel; loadPanel() })
    })

    private fun pickWidget() {
        val all = getSystemService(android.os.UserManager::class.java).userProfiles.flatMap { AppWidgetManager.getInstance(this).getInstalledProvidersForProfile(it) }
            .filter { it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 }
        fun app(p: AppWidgetProviderInfo) = runCatching { packageManager.getApplicationLabel(p.activityInfo.applicationInfo).toString() }.getOrDefault(p.provider.packageName)
        val d = resources.displayMetrics.density
        val groups = all.groupBy { it.provider.packageName }.values.sortedWith(compareBy({ it[0].provider.packageName != Ai.main().pkg }, { normalize(app(it[0])) }))
        if (groups.isEmpty()) return App.repo.toast(tr("Ninguna app ofrece widgets", "No app offers widgets"))
        sheets.menu(tr("¿de qué app?", "from which app?"), groups.map { g ->
            Sheets.Item(app(g[0]), if (g.size == 1) "1 widget" else "${g.size} widgets", hot = g[0].provider.packageName == Ai.main().pkg) {
                sheets.menu(app(g[0]), g.map { p ->
                    Sheets.Item(p.loadLabel(packageManager), "%.0f×%.0f".format(p.minWidth / d, p.minHeight / d)) {
                        widgets.start(p, true) { id -> if (id != null) { WidgetFlow.save(this, id); loadPanel(); pager.go(1) } }
                    }
                })
            }
        })
    }

    private fun itemMenu(i: Int) {
        val list = App.store.panel; val it = list.getOrNull(i) ?: return
        fun set(l: List<Store.Item>) { App.store.panel = l; loadPanel() }
        fun replace(n: Store.Item) = set(list.toMutableList().apply { this[i] = n })
        fun move(d: Int) = set(list.toMutableList().apply { removeAt(i); add(i + d, it) })
        sheets.menu(if (it.type == "m") shown(it.id) else "widget", buildList {
            if (i > 0) add(Sheets.Item(tr("subir", "move up")) { move(-1) })
            if (i < list.size - 1) add(Sheets.Item(tr("bajar", "move down")) { move(1) })
            add(Sheets.Item(if (it.half) tr("ancho completo", "full width") else tr("medio ancho", "half width"), if (it.half) "" else tr("dos por fila", "two per row")) { replace(it.copy(half = !it.half)) })
            if (it.type == "w") {
                add(Sheets.Item(tr("más alto", "taller"), "${it.height} dp") { replace(it.copy(height = (it.height + 40).coerceAtMost(700))); itemMenu(i) })
                add(Sheets.Item(tr("más bajo", "shorter")) { replace(it.copy(height = (it.height - 40).coerceAtLeast(60))); itemMenu(i) })
            }
            add(Sheets.Item(tr("quitar", "remove"), hot = true) { set(list - it)
                undoable(if (it.type == "m") tr("quitaste ${shown(it.id)}", "removed ${shown(it.id)}") else tr("quitaste un widget", "removed a widget"), { WidgetFlow.free(WidgetFlow.widgets(listOf(it))) }) { App.store.panel = App.store.panel.toMutableList().apply { add(i.coerceAtMost(size), it) } } })
        })
    }

    // ── consola ──
    override fun setTheme(id: String) {
        if (resources.configuration.isNightModeActive) App.store.themeNight = id else App.store.themeDay = id
        rebuild()
    }
    override fun startFocus(min: Int) { FocusReceiver.start(this, min); closeDrawer(false); pager.go(0); refresh() }
    override fun noteAdded() { panel.refresh(); App.repo.toast(tr("Al memo", "Added to memo")) }
    override fun showHelp() { drawer.stay = true; drawer.hideKeys(); sheets.page(tr("Ayuda", "Help")) { c, _ -> help(c) } }
    override fun update() {
        drawer.stay = true; drawer.hideKeys()
        App.repo.toast(tr("Buscando…", "Checking…"))
        App.updates.check { r, e ->
            home.refresh()
            when {
                e != null -> App.repo.toast(e.replaceFirstChar { it.uppercase() })
                r == null -> App.repo.toast(tr("Estás al día: ", "Up to date: ") + BuildConfig.VERSION_NAME)
                !isDestroyed -> offer(r)
            }
        }
    }
    internal fun offer(r: Updates.Release) = sheets.menu(tr("versión ", "version ") + r.name + if (r.notes.isEmpty()) "" else " · " + r.notes, listOf(
        Sheets.Item(tr("instalar", "install"), if (r.size > 0) "${r.size / 1000} KB" else "", hot = true) { App.updates.install(this, r) },
        Sheets.Item(tr("descargar apk", "download apk"), tr("con el navegador", "in the browser")) { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BuildConfig.UPDATE_URL + "pinguino.apk"))) }.onFailure { App.repo.toast(tr("No hay navegador", "No browser found")) } },
        Sheets.Item(tr("ver cambios", "see changes"), "github") { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/duaco/pinguinolauncher/commits"))) } },
        Sheets.Item(tr("ahora no", "not now")) { App.store.updateSkipped = r.code; home.refresh() }))
    override fun chance(coin: Boolean) { drawer.stay = true; drawer.hideKeys(); sheets.stage(Chance(ui, coin)) }
    override fun car() { App.store.carNow = ""; Car.enter(this) }
    override fun task(j: Job, data: String) {
        fun go(d: String) { if (Tasker.run(this, j.name, d)) App.repo.toast(tr("Enviada a Tasker", "Sent to Tasker")) }
        if (data.isNotEmpty() || j.data.isEmpty()) return go(data)
        drawer.stay = true; ask("${j.name}: ${j.data}", "") { if (it.isNotBlank()) go(it.trim()) }
    }
    fun openJobs() { drawer.stay = true; drawer.hideKeys(); JobsUi(ui, this).open() }
    override fun sales(q: String?) { drawer.stay = true; drawer.hideKeys(); VentasUi(ui, this).run { if (q == null) open() else chat(q) } }
    override fun sudoku(level: Int?) { drawer.stay = true; drawer.hideKeys(); SudokuUi(ui, this).open(level) }
    override fun sketch(new: Boolean) { drawer.stay = true; drawer.hideKeys(); NotasUi(ui, this).run { if (new) edit() else list() } }
    /** Sacaste el S Pen con el inicio a la vista. */
    private val pulled = Pen.Pulled { if (sheets.childCount == 0 && !Car.on) when (App.notas.pull) { "nota" -> if (Extras.on("notas")) sketch(true); "sudoku" -> if (Extras.on("sudoku")) sudoku(null) } }
    override fun dispatchTouchEvent(e: android.view.MotionEvent): Boolean { val f = Pen.fix(e) ?: return super.dispatchTouchEvent(e); return super.dispatchTouchEvent(f).also { f.recycle() } }
    override fun stage(v: View) = sheets.stage(v)
    override fun back() { sheets.back() }
    override fun showHidden() { drawer.showHidden() }
    override fun toggleTorch() {
        runCatching {
            val cm = getSystemService(CameraManager::class.java)
            val id = cm.cameraIdList.first { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            torch = !torch; cm.setTorchMode(id, torch)
        }.onFailure { App.repo.toast(tr("Linterna no disponible", "Flashlight unavailable")) }
    }
    override fun ask(title: String, initial: String, kind: Int, done: (String) -> Unit) = sheets.ask(title, initial, kind, done)
    override fun menu(title: String, items: List<Sheets.Item>) = sheets.menu(title, items)
    override fun page(title: String, build: (LinearLayout, redraw: () -> Unit) -> Unit) = sheets.page(title, build = build)
    override fun house(t: Thing, o: Thing.Option) = CasaModule.act(this, t, o)

    private fun help(c: LinearLayout) {
        fun head(s: String) = c.addView(ui.label(s, ui.t.accent), lp(MATCH, WRAP, t = ui.dp(22), b = ui.dp(8)))
        fun line(a: String, b: String) = c.addView(ui.row(ui.tv(a, 15f).apply { layoutParams = lp(ui.dp(118), WRAP) },
            ui.tv(b, 13f, ui.t.dim).apply { maxLines = 4; layoutParams = lp(0, WRAP, 1f) }), lp(MATCH, WRAP, b = ui.dp(12)))
        head(tr("el dial", "the dial"))
        line(tr("desliza", "slide"), tr("sintoniza una letra", "tunes a letter")); line(tr("sube", "move up"), tr("elige una app sin levantar el dedo", "pick an app without lifting your finger")); line(tr("suelta", "release"), tr("se abre", "it opens")); line(tr("toca", "tap"), tr("abre el cajón en esa letra", "opens the drawer at that letter"))
        head(tr("gestos en el inicio", "home gestures"))
        line(tr("jala arriba", "pull up"), tr("hasta que truene: consola, más favoritos y todas las apps", "until it snaps: console, more favorites and all apps")); line(tr("jala abajo", "pull down"), Acts.name(Gesture.of("gDown").act)); line(tr("izquierda", "swipe left"), tr("panel de widgets", "widget panel"))
        line(tr("doble toque", "double tap"), Acts.name(Gesture.of("doubleTap").act)); line(tr("mantener", "hold"), tr("ajustes; sobre una app, su menú; sobre el reloj, inmersión y cambiar reloj", "settings; on an app, its menu; on the clock, dive and change clock")); line(tr("pingüino", "penguin"), tr("tócalo, a veces dice algo útil", "tap it, sometimes it says something useful"))
        head(tr("consola", "console"))
        line("/", tr("lista de comandos; también funcionan sin la barra", "list of commands; they also work without the slash")); line("@", tr("manda texto a un servicio o a una app, ej. @maps tacos", "sends text to a service or an app, e.g. @maps tacos"))
        line("#", tr("ajustes del teléfono, ej. #wifi", "phone settings, e.g. #wifi")); line("?", tr("ideas y preguntas para ${Ai.main().name}", "ideas and questions for ${Ai.main().name}")); line("+", tr("anota; solo, muestra lo pendiente", "takes a note; alone, shows what's pending"))
        line("15*4+2", tr("calcula; Intro copia el resultado", "calculates; Enter copies the result")); line(tr("10 km a mi", "10 km to mi"), tr("convierte unidades", "converts units"))
        head(tr("comandos", "commands"))
        for (k in console.commands.filter { it.prefix[0].isLetter() }) line(k.prefix + if (k.needsArg) " …" else "", k.help)
    }

    // ── ajustes ──
    override fun openSettings() {
        drawer.stay = true; drawer.hideKeys()
        sheets.page(tr("Ajustes", "Settings")) { c, redraw -> settings(c, redraw) }
    }

    /** Interruptor de bloques: la opción activa va en tinta invertida. */
    internal fun choice(c: LinearLayout, name: String, now: String, opts: List<String>, set: (String) -> Unit) = c.addView(ui.row(
        ui.tv(name, 16f).apply { layoutParams = lp(0, WRAP, 1f) }).apply {
        minimumHeight = ui.dp(48)
        for (o in opts) addView(ui.tv(shown(o), 12f, if (o == now) ui.t.bg else ui.t.dim, ui.pixel).apply {
            setBackgroundColor(if (o == now) ui.t.ink else ui.t.panel); setPadding(ui.dp(9), ui.dp(10), ui.dp(9), ui.dp(10))
            contentDescription = "$name: ${shown(o)}"; isSelected = o == now
            setOnClickListener { ui.tick(it); set(o) }
        })
    }, lp(MATCH, WRAP))

    // ── una mano: la maqueta cambia al momento; el launcher se rearma al cerrar ──
    private var handStale = false
    private fun openHand() {
        drawer.stay = true; drawer.hideKeys()
        sheets.page(tr("Una mano", "One hand"), closed = { main.post {
            if (handStale && !isDestroyed) { val back = sheets.childCount > 0; rebuild { if (back) openSettings() } }
        } }) { c, redraw -> hand(c, redraw) }
    }
    private fun hand(c: LinearLayout, redraw: () -> Unit) {
        fun head(s: String) = c.addView(ui.label(s, ui.t.accent), lp(MATCH, WRAP, t = ui.dp(20), b = ui.dp(4)))
        fun pick(name: String, key: String, vararg opts: String) = choice(c, name, Hand[key], opts.toList()) { App.store.setHand(key, it); handStale = true; redraw() }
        c.addView(HandPreview(ui).apply { contentDescription = tr("Vista previa", "Preview") }, lp(MATCH, ui.dp(230), b = ui.dp(8)))
        choice(c, tr("base", "base"), Hand.preset.orEmpty(), Hand.presets.keys.toList()) { Hand.apply(it); handStale = true; redraw() }
        head(tr("el dial", "the dial"))
        pick(tr("ancho", "width"), "handDial", "100%", "85%", "70%")
        if (Hand.dialWidth < 1f) pick(tr("pegado a la", "sticks to the"), "handSide", "izquierda", "derecha")
        pick(tr("subirlo", "raise it"), "handLift", "0", "20", "40", "60")
        pick(tr("grosor", "height"), "handTall", "normal", "alto", "extra")
        pick(tr("sus apps", "its apps"), "handTune", "izquierda", "derecha")
        head(tr("inicio", "home"))
        pick(tr("favoritos", "favorites"), "handFavs", "izquierda", "derecha")
        pick(tr("cuántos", "how many"), "handCount", "4", "5", "6", "7", "8")
        pick(tr("el primero va", "first one goes"), "handFirst", "arriba", "abajo")
        pick(tr("jalón arriba", "pull up"), "handPull", "corto", "normal", "largo")
        head(tr("listas", "lists"))
        pick(tr("texto", "text"), "handList", "izquierda", "derecha")
        pick(tr("filas", "rows"), "handRows", "compacta", "normal", "amplia")
        pick(tr("bajarlas", "lower them"), "handTop", "0%", "20%", "30%", "40%")
        pick(tr("cerrar", "close"), "handClose", "arriba", "abajo")
        c.addView(ui.tv(tr("toda la fila responde al toque, así que el texto puede quedar del lado que tu pulgar no tapa.", "the whole row responds to touch, so text can sit on the side your thumb doesn't cover."), 13f, ui.t.dim).apply { maxLines = 4 }, lp(MATCH, WRAP, t = ui.dp(14)))
    }

    internal fun link(c: LinearLayout, name: String, value: String, hot: Boolean = false, click: () -> Unit) = c.addView(ui.row(
        ui.tv(name, 17f).apply { layoutParams = lp(0, WRAP, 1f) },
        ui.tv(value, 13f, if (hot) ui.t.accent else ui.t.dim, ui.pixel).apply { maxWidth = ui.dp(170) }).apply { minimumHeight = ui.dp(48); setOnClickListener { ui.tick(it); click() } }, lp(MATCH, WRAP))

    // ── funciones ──
    internal fun ui() = ui
    fun openExtras(): Unit = sheets.page(tr("Funciones", "Features")) { c, redraw ->
        c.addView(ui.tv(tr("enciende solo lo que uses. al apagar algo, sus ajustes se guardan.", "turn on only what you use. turning something off keeps its settings."), 13f, ui.t.dim).apply { maxLines = 4 }, lp(MATCH, WRAP, b = ui.dp(10)))
        for (e in Extras.all) {
            val on = Extras.on(e.id)
            choice(c, e.name, if (on) "sí" else "no", listOf("sí", "no")) { v -> if ((v == "sí") != on) { val was = Profiles.now?.id; Extras.set(e.id, !on); App.repo.reload(); if (e.id == "perfiles" && Profiles.now?.id != was && was != null) rebuild { openExtras() } else { loadPanel(); redraw() }; if (e.id == "ventas" && !on && !App.ventas.ready) VentasUi(ui, this).connect() } }
            c.addView(ui.tv(e.about, 13f, ui.t.dim).apply { maxLines = 3 }, lp(MATCH, WRAP, b = ui.dp(4)))
            if (on) when (e.id) {
                "ventas" -> link(c, tr("configurar", "set up"), if (App.ventas.ready) "→" else tr("conectar", "connect"), !App.ventas.ready) { VentasUi(ui, this).open() }
                "sudoku" -> link(c, tr("jugar", "play"), "→") { sudoku(null) }
                "notas" -> link(c, tr("ver y ajustar", "see and set up"), "→") { sketch(false) }
                "perfiles" -> link(c, tr("ver y ajustar", "see and set up"), Profiles.now?.name.orEmpty() + " →") { openProfiles() }
                "auto" -> link(c, tr("configurar", "set up"), "→") { openCar() }
            }
        }
    }

    // ── modo auto ──
    fun showNews(from: Int) = sheets.news(tr("novedades", "what's new") + " · " + BuildConfig.VERSION_NAME, News.after(from), { App.store.newsFrom = 0 }) { when (it) { "auto" -> openCar(); "ia" -> openAi(); "tareas" -> openJobs(); "gestos" -> openGestures(); else -> openExtras() } }
    private var redrawCar: (() -> Unit)? = null
    fun openCar() = sheets.page(tr("Modo auto", "Car mode"), { redrawCar = null }) { c, redraw -> redrawCar = redraw; carSettings(c, redraw) }
    /** Busca la dirección y te deja elegir el punto exacto; sin red o sin resultados, se queda como la escribiste. */
    private fun place(text: String, done: (String) -> Unit) {
        val t = text.trim()
        if (t.isEmpty() || !android.location.Geocoder.isPresent()) return done(t)
        App.repo.toast(tr("Buscando…", "Looking it up…"))
        App.repo.io.execute {
            @Suppress("DEPRECATION") // la variante con aviso exige Android 13
            val hits = runCatching { android.location.Geocoder(this, uiLocale).getFromLocationName(t, 5) }.getOrNull().orEmpty().filter { it.hasLatitude() && it.getAddressLine(0) != null }.distinctBy { it.getAddressLine(0) }
            runOnUiThread { if (!isDestroyed) if (hits.isEmpty()) done(t) else sheets.menu(tr("¿cuál es?", "which one?"), hits.map { h -> Sheets.Item(h.getAddressLine(0)) {
                App.store.carSpots += h.getAddressLine(0) to "%.6f,%.6f".format(java.util.Locale.US, h.latitude, h.longitude); done(h.getAddressLine(0))
            } } + Sheets.Item(tr("como lo escribí", "as I typed it"), t) { App.store.carSpots -= t; done(t) }) }
        }
    }
    private fun carSettings(c: LinearLayout, redraw: () -> Unit) {
        val s = App.store
        fun head(t: String) = c.addView(ui.label(t, ui.t.accent), lp(MATCH, WRAP, t = ui.dp(20), b = ui.dp(4)))
        fun say(t: String) = c.addView(ui.tv(t, 13f, ui.t.dim).apply { maxLines = 5 }, lp(MATCH, WRAP, t = ui.dp(6), b = ui.dp(6)))
        val on = tr("activo", "on"); val off = tr("activar", "turn on")
        link(c, tr("probarlo ahora", "try it now"), "/${tr("auto", "car")} →") { car() }
        head(tr("se enciende con", "turns on with"))
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            link(c, tr("ver tus bluetooth", "see your bluetooth devices"), off, true) { requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), REQ_BT) }
        } else {
            @SuppressLint("MissingPermission")
            val paired = runCatching { getSystemService(android.bluetooth.BluetoothManager::class.java).adapter.bondedDevices.map { Triple(it.address, it.alias ?: it.name ?: it.address, it.bluetoothClass?.deviceClass in CAR_KINDS) } }.getOrDefault(emptyList())
            for ((at, name, _) in paired.sortedWith(compareBy({ it.first !in s.carDevices }, { !it.third }, { normalize(it.second) })))
                choice(c, name, if (at in s.carDevices) "sí" else "no", listOf("sí", "no")) { s.carDevices = if (it == "sí") s.carDevices + (at to name) else s.carDevices - at; redraw() }
            link(c, if (paired.isEmpty()) tr("empareja tu auto", "pair your car") else tr("emparejar otro", "pair another"), "bluetooth →", paired.isEmpty()) { runCatching { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) } }
            val over = Settings.canDrawOverlays(this)
            link(c, tr("sobre otras apps", "over other apps"), if (over) on else off) { runCatching { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) } }
            say(tr("actívalo si no aparece solo cuando estás en otra app.", "turn it on if it doesn't show up by itself while you're in another app."))
        }
        head(tr("mapa", "map"))
        val turns = Settings.System.canWrite(this)
        link(c, tr("girar también el mapa", "rotate the map too"), if (turns) on else off, !turns) { runCatching { startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName"))) } }
        say(tr("con el giro bloqueado, algunos teléfonos ponen vertical la pantalla dividida. al salir del auto, tu ajuste queda como estaba.", "with rotation locked, some phones turn split screen to portrait. your setting is restored when you leave the car."))
        choice(c, tr("app", "app"), s.carMap, listOf("maps", "waze")) { s.carMap = it; redraw() }
        choice(c, tr("pantalla", "screen"), s.carSplit, listOf("dividida", "completa")) { s.carSplit = it; redraw() }
        say(tr("dividida: el mapa en una mitad y la música en la otra.", "split: the map on one half, music on the other."))
        s.carPlaces.forEachIndexed { i, (n, q) -> link(c, shown(n), q.ifEmpty { tr("agregar", "add") }) { sheets.ask(tr("Dirección o lugar (vacío = quitar)", "Address or place (empty = remove)"), q) { typed -> place(typed) { v ->
            s.carPlaces = s.carPlaces.toMutableList().apply { if (v.isBlank() && i > 1) removeAt(i) else this[i] = n to v }; redraw() } } } }
        if (s.carPlaces.size < 4) link(c, tr("otro destino", "another place"), "+") { sheets.ask(tr("Nombre corto", "Short name"), "") { n -> if (n.isNotBlank()) sheets.ask(tr("Dirección o lugar", "Address or place"), "") { typed -> place(typed) { q -> if (q.isNotBlank()) s.carPlaces += n.trim() to q; redraw() } } } }
        head(tr("música", "music"))
        link(c, tr("app", "app"), App.repo.all.firstOrNull { it.pkg == s.carMusic }?.label ?: tr("la última que sonó", "last one played")) { pickMusic(redraw) }
        choice(c, tr("tocar al conectar", "play on connect"), s.carPlay, listOf("sí", "no")) { s.carPlay = it; redraw() }
        head(tr("pantalla", "screen"))
        choice(c, tr("giro", "turn"), s.carTurn, listOf("auto", "vertical", "horizontal")) { s.carTurn = it; redraw() }
        choice(c, tr("encendida", "stay on"), s.carAwake, listOf("cargando", "siempre", "no")) { s.carAwake = it; redraw() }
        choice(c, tr("sobre el bloqueo", "over lock screen"), s.carLock, listOf("sí", "no")) { s.carLock = it; redraw() }
    }
    private fun pickMusic(redraw: () -> Unit) {
        val pk = packageManager.queryIntentServices(Intent("android.media.browse.MediaBrowserService"), 0).map { it.serviceInfo.packageName }.toSet()
        val apps = App.repo.all.filter { it.pkg in pk }.distinctBy { it.pkg }
        sheets.menu(tr("tu app de música", "your music app"), listOf(Sheets.Item(tr("la última que sonó", "last one played")) { App.store.carMusic = ""; redraw() }) + apps.map { e -> Sheets.Item(e.label) { App.store.carMusic = e.pkg; redraw() } })
    }

    private fun settings(c: LinearLayout, redraw: () -> Unit) {
        fun head(s: String) = c.addView(ui.label(s, ui.t.accent), lp(MATCH, WRAP, t = ui.dp(20), b = ui.dp(4)))
        fun line(name: String, value: String, hot: Boolean = false, click: () -> Unit) = link(c, name, value, hot, click)
        fun pick(name: String, now: String, opts: List<String>, look: Boolean = false, set: (String) -> Unit) =
            choice(c, name, now, opts) { set(it); if (look) rebuild { openSettings() } else redraw() }
        fun themes(name: String, now: String, set: (String) -> Unit) {
            c.addView(ui.tv(name, 17f), lp(MATCH, WRAP, t = ui.dp(12), b = ui.dp(10)))
            c.addView(ui.row().apply {
                for (t in Theme.all) addView(ui.col(View(this@HomeActivity).apply { setBackgroundColor(t.ink) }, View(this@HomeActivity).apply { setBackgroundColor(t.accent) }).apply {
                    background = ui.box(t.bg, 8f, if (t.id == now) ui.t.accent else ui.t.dim).apply { setStroke(ui.dp(if (t.id == now) 3 else 1), if (t.id == now) ui.t.accent else ui.t.faint) }
                    gravity = android.view.Gravity.CENTER
                    getChildAt(0).layoutParams = lp(ui.dp(16), ui.dp(4)); getChildAt(1).layoutParams = lp(ui.dp(16), ui.dp(4), t = ui.dp(4))
                    contentDescription = "$name: ${shown(t.id)}"
                    setOnClickListener { set(t.id); rebuild { openSettings() } }
                }, lp(0, ui.dp(48), 1f, l = ui.dp(3), r = ui.dp(3)))
            }, lp(MATCH, WRAP))
            c.addView(ui.label(shown(now)), lp(MATCH, WRAP, t = ui.dp(8), l = ui.dp(3)))
        }
        val s = App.store
        val isHome = getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)
        val hasNotif = Settings.Secure.getString(contentResolver, "enabled_notification_listeners").orEmpty().contains(ComponentName(this, NotifService::class.java).flattenToString())

        head(tr("conexiones", "connections"))
        line(tr("launcher predeterminado", "default launcher"), if (isHome) tr("activo", "on") else tr("activar", "turn on"), !isHome) {
            if (isHome) startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
            else startActivityForResult(getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_HOME), REQ_HOME)
        }
        line(tr("contadores y música", "badges and music"), if (hasNotif) tr("activo", "on") else tr("activar", "turn on"), !hasNotif) {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, NotifService.component(this).flattenToString()))
        }
        line(tr("eventos del calendario", "calendar events"), if (signals.canReadCalendar()) tr("activo", "on") else tr("activar", "turn on"), !signals.canReadCalendar()) {
            if (signals.canReadCalendar()) App.repo.openInfo(Entry("", "", packageName, android.os.Process.myUserHandle()))
            else requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR), REQ_CAL)
        }
        head(tr("aspecto", "look"))
        pick(tr("idioma", "language"), s.lang, listOf("auto", "español", "english"), true) { s.lang = it }
        themes(tr("tema de día", "day theme"), s.themeDay) { s.themeDay = it }
        themes(tr("tema de noche", "night theme"), s.themeNight) { s.themeNight = it }
        line(tr("reloj", "clock"), shown(s.clock)) { clocks() }
        pick(tr("letra", "font"), s.font, listOf("pixel", "mono"), true) { s.font = it }
        pick(tr("tamaño", "size"), s.size, listOf("S", "M", "L"), true) { s.size = it }
        pick(tr("iconos", "icons"), s.icons, listOf("no", "1bit", "color"), true) { s.icons = it }
        pick(tr("pingüino", "penguin"), s.penguin, listOf("sí", "no")) { s.penguin = it; home.strip.invalidate() }
        head(tr("inteligencia artificial", "artificial intelligence"))
        pick(tr("responde", "answers"), Ai.main().id, Ai.all.map { it.id }, true) { s.ai = it }
        line(tr("en la consola", "in the console"), if (Mind.here()) tr("contesta aquí →", "answers here →") else tr("abre su app →", "opens its app →")) { openAi() }
        head(tr("comportamiento", "behavior"))
        line(tr("funciones", "features"), Extras.all.filter { Extras.on(it.id) }.let { l -> "${l.size}/${Extras.all.size} →" }) { openExtras() }
        if (Profiles.on) line(tr("perfiles", "profiles"), Profiles.now?.name.orEmpty() + " →") { openProfiles() }
        if (Extras.on("auto")) line(tr("modo auto", "car mode"), (s.carDevices.values.firstOrNull() ?: "no") + " →") { openCar() }
        line(tr("una mano", "one hand"), (Hand.preset?.let { shown(it) } ?: tr("a tu medida", "custom")) + " →") { openHand() }
        line(tr("gestos y atajos", "gestures and shortcuts"), "→") { openGestures() }
        pick(tr("teclado al deslizar arriba", "keyboard on swipe up"), s.swipeKeys, listOf("sí", "no")) { s.swipeKeys = it }
        pick(tr("vibración", "vibration"), s.haptics, listOf("sí", "no")) { s.haptics = it }
        pick(tr("autoabrir si hay uno", "auto-open single match"), s.autoLaunch, listOf("sí", "no")) { s.autoLaunch = it }
        head(tr("respaldo", "backup"))
        line(tr("exportar", "export"), "json") { runCatching { startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(Intent.EXTRA_TITLE, "pinguino.json"), REQ_EXPORT) } }
        line(tr("importar", "import"), "json") { runCatching { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ_IMPORT) } }
        head("pingüino launcher")
        App.updates.found.let { r -> line(tr("verificar versión", "check version"), if (r != null) tr("hay ${r.name}", "${r.name} available") else BuildConfig.VERSION_NAME, r != null) { update() } }
        pick(tr("verificar cada día", "check daily"), s.autoUpdate, listOf("sí", "no")) { s.autoUpdate = it }
        line(tr("novedades", "what's new"), "→") { showNews(0) }
        line(tr("ayuda y comandos", "help and commands"), "→") { showHelp() }
        c.addView(ui.tv(Wisdom.creedOfDay(), 13f, ui.t.dim).apply { maxLines = 3 }, lp(MATCH, WRAP, t = ui.dp(10)))
    }

    override fun onRequestPermissionsResult(r: Int, p: Array<String>, g: IntArray) { refresh(); if (sheets.back()) if (r == REQ_BT) openCar() else if (r == REQ_TASKER) openGestures() else if (r == REQ_JOBS) openJobs() else openSettings() }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        widgets.onResult(req, res)
        if (req == REQ_SHORTCUT) { val f = made; made = null; if (res == RESULT_OK && data != null) f?.invoke(data); return }
        if (req == REQ_HOME) { App.repo.reload(); if (sheets.back()) openSettings() }
        val uri = data?.data?.takeIf { res == RESULT_OK } ?: return
        runCatching {
            if (req == REQ_EXPORT) { contentResolver.openOutputStream(uri, "wt")!!.use { it.write(App.store.export().toByteArray()) }; App.repo.toast(tr("Respaldo guardado", "Backup saved")) }
            if (req == REQ_IMPORT) {
                App.store.import(contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() })
                language = App.store.lang; App.repo.reload(); rebuild(); App.repo.toast(tr("Respaldo restaurado", "Backup restored"))
            }
        }.onFailure { App.repo.toast(tr("No se pudo: ${it.message}", "Failed: ${it.message}")) }
    }

    companion object {
        const val DIAL_GAP = 4; const val REQ_SHORTCUT = 6; const val REQ_TASKER = 7; const val REQ_JOBS = 8
        const val REQ_HOME = 1; const val REQ_CAL = 2; const val REQ_EXPORT = 3; const val REQ_IMPORT = 4; const val REQ_BT = 5
        val CAR_KINDS = setOf(android.bluetooth.BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE, android.bluetooth.BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO)
    }
}
