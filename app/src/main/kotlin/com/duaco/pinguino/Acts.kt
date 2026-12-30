package com.duaco.pinguino

import android.app.Activity
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.MediaStore
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.widget.EditText
import android.widget.LinearLayout

/**
 * Lo que puede hacer un gesto o un atajo tuyo, guardado como texto: una acción de [own] o "tipo:dato"
 * (app:clave · sc:paquete/id#usuario|nombre · intent:nombre|uri · tasker:tarea · cmd:orden de consola).
 */
object Acts {
    class Own(val id: String, val name: String, val extra: String? = null)
    /** Para agregar una: una línea aquí y su caso en [run]. */
    val own get() = listOf(
        Own("no", tr("nada", "nothing")), Own("notificaciones", tr("notificaciones", "notifications")), Own("rapidos", tr("ajustes rápidos", "quick settings")),
        Own("consola", tr("consola con teclado", "console with keyboard")), Own("apps", tr("todas las apps", "all apps")), Own("panel", "panel"), Own("ajustes", tr("ajustes", "settings")),
        Own("luz", tr("linterna", "flashlight")), Own("camara", tr("cámara", "camera")), Own("alarmas", tr("alarmas", "alarms")), Own("foco", tr("inmersión", "focus dive")), Own("ia", tr("tu ia", "your ai")),
        Own("pausa", tr("pausar o seguir", "play or pause")), Own("siguiente", tr("siguiente canción", "next song")),
        Own("deshacer", tr("deshacer", "undo")), Own("perfil", tr("cambiar de perfil", "switch profile"), "perfiles"),
        Own("nota", tr("nota a mano nueva", "new handwritten note"), "notas"), Own("sudoku", "sudoku", "sudoku"), Own("ventas", tr("ventas", "sales"), "ventas"), Own("auto", tr("modo auto", "car mode"), "auto"),
    ).filter { it.extra == null || Extras.on(it.extra) }

    fun name(act: String): String {
        val d = act.substringAfter(':', "")
        return when (act.substringBefore(':')) {
            "app" -> App.repo.byKey(d)?.label ?: tr("una app que ya no está", "an app that's gone")
            "sc" -> android.net.Uri.decode(d.substringAfterLast('|')); "intent" -> android.net.Uri.decode(d.substringBefore('|')); "tasker" -> "$d · tasker"; "cmd" -> d
            else -> own.firstOrNull { it.id == act }?.name ?: tr("nada", "nothing") // una función apagada no hace nada
        }
    }

    fun run(act: String, a: HomeActivity) {
        val d = act.substringAfter(':', "")
        when (act.substringBefore(':')) {
            "app" -> App.repo.byKey(d)?.takeIf { it.act != act }?.let { App.repo.launch(it, null) } ?: App.repo.toast(tr("Esa app ya no está", "That app is gone"))
            "sc" -> App.repo.startShortcut(d.substringBefore('/'), d.substringAfter('/').substringBeforeLast('|').substringBeforeLast('#'), d.substringBeforeLast('|').substringAfterLast('#').toLongOrNull() ?: 0)
            "intent" -> runCatching { a.startActivity(safe(d.substringAfter('|'))) }.onFailure { App.repo.toast(tr("Ese atajo ya no funciona", "That shortcut no longer works")) }
            "tasker" -> Tasker.run(a, d)
            "cmd" -> a.command(d)
            else -> if (own.any { it.id == act }) when (act) {
                "notificaciones" -> a.shade("expandNotificationsPanel"); "rapidos" -> a.shade("expandSettingsPanel")
                "consola" -> a.openDrawer(Repo.STAR, true); "apps" -> a.openDrawer(Repo.STAR, false); "panel" -> a.pager.go(1); "ajustes" -> a.openSettings()
                "luz" -> a.toggleTorch(); "foco" -> a.startFocus(Wisdom.DIVE); "ia" -> a.askAi()
                "camara" -> a.command("/foto"); "alarmas" -> runCatching { a.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
                "pausa" -> a.command("/pausa"); "siguiente" -> a.command("/sig")
                "nota" -> a.sketch(true); "sudoku" -> a.sudoku(null); "ventas" -> a.sales(null); "auto" -> a.car(); "deshacer" -> a.undo(); "perfil" -> a.profile(null)
            }
        }
    }

    /** Un atajo viene de otra app (o de un respaldo): no puede entrar a nuestras pantallas internas ni llevar permisos. */
    fun safe(uri: String): Intent = Intent.parseUri(uri, Intent.URI_INTENT_SCHEME).apply {
        selector = null; flags = Intent.FLAG_ACTIVITY_NEW_TASK
        require(component?.packageName != App.me.packageName && `package` != App.me.packageName)
    }

    /** Lo que ofrecemos fuera del launcher (Rutinas de Samsung, el lápiz, otros inicios): tus atajos y las funciones que tengas encendidas. */
    private var published = ""
    fun publish() {
        val sm = App.me.getSystemService(ShortcutManager::class.java) ?: return
        fun info(id: String, name: String, act: String) = ShortcutInfo.Builder(App.me, id).setShortLabel(name).setIcon(Icon.createWithResource(App.me, R.mipmap.ic_launcher))
            .setIntent(Intent(App.me, DoActivity::class.java).setAction("hacer").putExtra("act", act).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)).build()
        val l = App.store.mine.map { info("m${it.id}", App.store.customName("a:${it.id}") ?: it.name, it.act) } + (if (Profiles.on) Profiles.list.map { info("p${it.id}", it.name, "cmd:/perfil ${it.name}") } else emptyList()) + own.filter { it.extra != null }.map { info(it.id, it.name, it.id) } + info("luz", tr("linterna", "flashlight"), "luz")
        val now = l.joinToString("\n") { "${it.id}|${it.shortLabel}|${it.intent?.getStringExtra("act")}" }
        if (now == published) return // publicar avisa a todo el teléfono: solo si algo cambió
        runCatching { sm.dynamicShortcuts = l.take(minOf(sm.maxShortcutCountPerActivity, 12)); published = now }
    }
}

/** Un atajo con tu nombre: sale en el cajón, en la búsqueda y puede ir al inicio como cualquier app. */
class Mine(val id: Long, val name: String, val act: String)

/** Los gestos del inicio. first: lo que hace si no lo has cambiado. */
class Gesture(val key: String, val name: String, val first: String) {
    var act: String get() = App.store.gesture(key, first).let { if (it == "claude") "ia" else it }; set(v) = App.store.setGesture(key, v)
    companion object {
        val all get() = listOf(
            Gesture("doubleTap", tr("doble toque", "double tap"), "luz"), Gesture("gHold", tr("mantener el fondo", "hold the background"), "ajustes"), Gesture("gDown", tr("jalar abajo", "pull down"), "notificaciones"),
            Gesture("gRight", tr("deslizar a la derecha", "swipe right"), "no"), Gesture("gTwoDown", tr("dos dedos abajo", "two fingers down"), "no"), Gesture("gTwoUp", tr("dos dedos arriba", "two fingers up"), "no"),
            Gesture("gClock", tr("tocar el reloj", "tap the clock"), "alarmas"))
        fun of(key: String) = all.first { it.key == key }
        val KEYS = setOf("doubleTap", "gHold", "gDown", "gRight", "gTwoDown", "gTwoUp", "gClock")
    }
}

/** La puerta de entrada de los atajos que publicamos. No es exportada: solo Android la abre, en nuestro nombre. */
class DoActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b); App.pending = intent.getStringExtra("act")
        startActivity(Intent(this, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish()
    }
}

/** Pantalla "gestos y atajos" y el selector de acciones. */
class ActsUi(private val ui: Ui, private val a: HomeActivity) {
    private fun item(t: String, h: String = "", hot: Boolean = false, f: () -> Unit) = Sheets.Item(t, h, hot, f)
    private lateinit var again: () -> Unit

    fun open() = a.sheets.page(tr("Gestos", "Gestures")) { c, redraw -> again = redraw; build(c) }

    private fun build(c: LinearLayout) {
        fun head(t: String) = c.addView(ui.label(t, ui.t.accent), lp(MATCH, WRAP, t = ui.dp(20), b = ui.dp(4)))
        fun say(t: String) = c.addView(ui.tv(t, 13f, ui.t.dim).apply { maxLines = 6 }, lp(MATCH, WRAP, t = ui.dp(4), b = ui.dp(6)))
        fun line(n: String, v: String, hot: Boolean = false, f: () -> Unit) = a.link(c, n, v, hot, f)
        head(tr("en el inicio", "on the home screen"))
        for (g in Gesture.all) line(g.name, Acts.name(g.act)) { pick(g.name) { act, _ -> g.act = act; again() } }
        say(tr("jalar hacia arriba siempre abre la consola, y a la izquierda está el panel. los ajustes también se abren con /config.", "pulling up always opens the console, and the panel is to the left. settings also open with /config."))
        head(tr("mis atajos", "my shortcuts"))
        for (m in App.store.mine) { val e = App.repo.byKey("a:${m.id}"); line(e?.label ?: m.name, Acts.name(m.act)) { edit(m) } }
        line(tr("+ atajo", "+ shortcut"), "", true) { pick(tr("¿qué hace?", "what does it do?")) { act, n -> a.ask(tr("¿cómo se llama?", "what's it called?"), n) { name -> if (name.isNotBlank()) { App.store.mine += Mine(System.currentTimeMillis(), name.trim(), act); changed() } } } }
        say(tr("salen en el cajón y en la búsqueda, y puedes ponerlos en el inicio como a cualquier app. también se ofrecen al resto del teléfono: en modos y rutinas, búscalos en la acción de abrir una app.", "they show in the drawer and search, and can go on your home screen like any app. the rest of the phone can use them too: in modes and routines, look under the open an app action."))
        head("tasker")
        when { !Tasker.here -> say(tr("no está instalado. cuando lo esté, aquí podrás correr sus tareas con un gesto.", "it isn't installed. once it is, you can run its tasks with a gesture from here."))
            !Tasker.allowed -> { line(tr("correr sus tareas", "run its tasks"), tr("permitir", "allow"), true) { a.requestPermissions(arrayOf(Tasker.PERMISSION), HomeActivity.REQ_TASKER) } }
            else -> { line(tr("probar una tarea", "try a task"), "→") { Tasker.pick(a) { Tasker.run(a, it) } }
                line(tr("tareas para la consola y tu ia", "tasks for the console and your ai"), "${App.store.jobs.size} →") { JobsUi(ui, a).open() }
                say(tr("en tasker hace falta: preferencias → varios → permitir acceso externo.", "in tasker you need: preferences → misc → allow external access.")) } }
        if (Tasker.here) say(tr("al revés también: en una tarea, agrega la acción plugin → pingüino para cambiar el tema, poner un mensaje en el inicio, sumergirte o abrir el modo auto.", "the other way works too: in a task, add the action plugin → pingüino to change the theme, put a message on your home screen, start a dive or open car mode."))
    }
    private fun changed() { App.repo.reload(); again() }
    fun edit(m: Mine) {
        fun put(n: Mine?) { val at = App.store.mine.indexOfFirst { it.id == m.id }; val fav = App.store.favs.orEmpty().indexOf("a:${m.id}"); App.store.mine = App.store.mine.mapNotNull { if (it.id == m.id) n else it }; if (n == null) App.store.favs = App.store.favs.orEmpty() - "a:${m.id}"; App.repo.reload(); if (::again.isInitialized) again()
            if (n == null) a.undoable(tr("eliminaste ${m.name}", "deleted ${m.name}")) { a.putBack(m, at, fav); if (::again.isInitialized) again() } }
        a.menu(m.name, listOf(item(tr("probar", "try it")) { Acts.run(m.act, a) }, item(tr("cambiar lo que hace", "change what it does"), Acts.name(m.act)) { pick(m.name) { act, _ -> put(Mine(m.id, m.name, act)) } },
            item(tr("eliminar", "delete"), hot = true) { put(null) }))
    }

    /** done(acción, nombre sugerido) */
    fun pick(title: String, done: (String, String) -> Unit) = a.menu(title, buildList {
        add(item(tr("algo de pingüino", "something in pingüino"), "→") { a.menu(title, Acts.own.map { o -> item(o.name) { done(o.id, o.name) } }) })
        add(item(tr("abrir una app", "open an app"), "→") { apps(done) })
        add(item(tr("un atajo de otra app", "another app's shortcut"), "→") { makers(done) })
        if (Tasker.here) add(item(tr("una tarea de tasker", "a tasker task"), "→") { if (Tasker.allowed) Tasker.pick(a) { done("tasker:$it", it) } else a.requestPermissions(arrayOf(Tasker.PERMISSION), HomeActivity.REQ_TASKER) })
        add(item(tr("orden de consola", "console command"), "/t 10") { a.ask(tr("la orden, como en la consola", "the command, as in the console"), "/", InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) { s ->
            if (s.trim().length > 1) if (a.understands(s)) done("cmd:${s.trim()}", s.trim().removePrefix("/")) else App.repo.toast(tr("No conozco esa orden", "I don't know that command")) } })
    })

    private fun apps(done: (String, String) -> Unit) = a.sheets.page(tr("App", "App")) { c, _ ->
        val list = ui.col(); val input = EditText(a).apply {
            background = ui.box(ui.t.bg, 12f, ui.t.dim); setPadding(ui.dp(14), 0, ui.dp(14), 0); isSingleLine = true; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            typeface = ui.text; setTextSize(0, ui.sp(16f)); setTextColor(ui.t.ink); setHintTextColor(ui.t.dim); hint = tr("filtrar", "filter")
        }
        fun draw() {
            list.removeAllViews(); val q = input.text.toString()
            for (e in (if (q.isBlank()) App.repo.visible else App.repo.search(q)).filter { it.act == null }) list.addView(ui.tv(e.label, 18f).apply { minHeight = ui.dp(48); gravity = android.view.Gravity.CENTER_VERTICAL; setOnClickListener {
                val sc = App.repo.shortcutsOf(e)
                if (sc.isEmpty()) { a.sheets.back(); done("app:${e.key}", e.label) }
                else a.menu(e.label, listOf(item(tr("abrir la app", "open the app"), hot = true) { a.sheets.back(); done("app:${e.key}", e.label) }) + sc.map { s -> val n = (s.shortLabel ?: s.id).toString(); item(n, tr("atajo", "shortcut")) { a.sheets.back(); done("sc:${s.`package`}/${s.id}#${App.repo.serial(s.userHandle)}|${android.net.Uri.encode(n)}", n) } })
            } }, lp(MATCH, WRAP))
        }
        input.addTextChangedListener(object : TextWatcher { override fun afterTextChanged(s: Editable?) = draw(); override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit; override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit })
        c.addView(input, lp(MATCH, ui.dp(48), b = ui.dp(10))); c.addView(list, lp(MATCH, WRAP)); draw()
    }

    /** Apps que saben fabricar atajos: un contacto, una ruta, una carpeta, una rutina… */
    private fun makers(done: (String, String) -> Unit) {
        val pm = a.packageManager; val l = pm.queryIntentActivities(Intent(Intent.ACTION_CREATE_SHORTCUT), 0).filter { it.activityInfo.exported }.map { it to it.loadLabel(pm).toString() }.sortedBy { normalize(it.second) }
        if (l.isEmpty()) return App.repo.toast(tr("Ninguna app ofrece atajos", "No app offers shortcuts"))
        a.menu(tr("¿de cuál?", "from which one?"), l.map { (r, n) -> item(n, runCatching { pm.getApplicationLabel(r.activityInfo.applicationInfo).toString() }.getOrDefault("").takeIf { it != n }.orEmpty()) {
            a.make(Intent(Intent.ACTION_CREATE_SHORTCUT).setClassName(r.activityInfo.packageName, r.activityInfo.name)) { data -> read(data)?.let { (act, name) -> done(act, name) } ?: App.repo.toast(tr("Esa app no entregó un atajo", "That app didn't return a shortcut")) }
        } })
    }
    @Suppress("DEPRECATION")
    private fun read(d: Intent): Pair<String, String>? = runCatching {
        val r = a.getSystemService(LauncherApps::class.java).getPinItemRequest(d); val s = r?.shortcutInfo
        if (s != null && r.isValid && r.accept()) { App.repo.reload(); val n = (s.shortLabel ?: s.id).toString(); return "sc:${s.`package`}/${s.id}#${App.repo.serial(s.userHandle)}|${android.net.Uri.encode(n)}" to n }
        val i = d.getParcelableExtra<Intent>(Intent.EXTRA_SHORTCUT_INTENT) ?: return null
        val n = d.getStringExtra(Intent.EXTRA_SHORTCUT_NAME) ?: tr("atajo", "shortcut"); val uri = i.toUri(Intent.URI_INTENT_SCHEME); Acts.safe(uri)
        "intent:${android.net.Uri.encode(n)}|$uri" to n
    }.getOrNull()
}
