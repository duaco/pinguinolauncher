package com.duaco.pinguino

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.Gravity

/** Pedirle tareas a Tasker. Hace falta su permiso y, dentro de Tasker, "permitir acceso externo". */
object Tasker {
    private const val NAME = "net.dinglisch.android.tasker"
    const val PERMISSION = "$NAME.PERMISSION_RUN_TASKS"
    private val pkg get() = listOf(NAME + "m", NAME).firstOrNull { runCatching { App.me.packageManager.getPackageInfo(it, 0) }.isSuccess } // el de Play termina en m
    val here get() = pkg != null
    val allowed get() = App.me.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** true solo si Tasker dice que tiene apagado "permitir acceso externo". */
    val closed get() = runCatching { App.me.contentResolver.query(Uri.parse("content://$NAME/prefs"), null, null, null, null)?.use { c -> c.moveToFirst() && c.getString(c.getColumnIndexOrThrow("ext_access")) == "false" } }.getOrNull() == true

    /** data le llega a la tarea como %par1. true si se mandó; Tasker no avisa si la corrió. */
    fun run(c: Context, task: String, data: String = ""): Boolean {
        fun no(s: String): Boolean { App.repo.toast(s); return false }
        val to = pkg ?: return no(tr("Tasker no está instalado", "Tasker isn't installed"))
        if (!allowed) return no(tr("Falta el permiso: ajustes → gestos y atajos → tasker", "Permission needed: settings → gestures and shortcuts → tasker"))
        val i = Intent("$NAME.ACTION_TASK").setPackage(to).putExtra("version_number", "1.1").putExtra("task_name", task).addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        if (data.isNotEmpty()) i.putStringArrayListExtra("varNames", arrayListOf("%par1")).putStringArrayListExtra("varValues", arrayListOf(data))
        // su ejemplo oficial agrega un dato "id:…" al azar; se usa solo si su receptor lo declara
        val tagged = Intent(i).setData(Uri.parse("id:" + System.nanoTime()))
        c.sendBroadcast(if (c.packageManager.queryBroadcastReceivers(tagged, 0).isNotEmpty()) tagged else i)
        return true
    }

    /** La lista sale de Tasker; si no la presta, se escribe el nombre. */
    fun pick(a: HomeActivity, done: (String) -> Unit) = App.repo.io.execute {
        val l = runCatching { App.me.contentResolver.query(Uri.parse("content://$NAME/tasks"), null, null, null, null)?.use { c -> val n = c.getColumnIndexOrThrow("name"); generateSequence { if (c.moveToNext()) c.getString(n) else null }.toList() } }.getOrNull().orEmpty().distinct().sortedBy { normalize(it) }
        App.main.post { if (!a.isDestroyed) if (l.isEmpty()) a.ask(tr("Nombre exacto de la tarea", "Exact task name"), "") { if (it.isNotBlank()) done(it.trim()) } else a.menu(tr("tareas de tasker", "tasker tasks"), l.map { t -> Sheets.Item(t) { done(t) } }) }
    }
}

/**
 * Lo que Tasker (o MacroDroid, o cualquier app con plugins "Locale") puede pedirnos. Cada acción configurada lleva una llave
 * que solo se entrega en [PluginEdit], así que otra app no puede inventarse órdenes.
 */
object Plugin {
    const val BUNDLE = "com.twofortyfouram.locale.intent.extra.BUNDLE"; const val BLURB = "com.twofortyfouram.locale.intent.extra.BLURB"; const val FIRE = "com.twofortyfouram.locale.intent.action.FIRE_SETTING"
    private const val VARS = "net.dinglisch.android.tasker.extras.VARIABLE_REPLACE_KEYS"
    fun bundle(what: String, value: String) = Bundle().apply { putString("que", what); putString("valor", value); putString("llave", App.store.pluginKey); if (what == "mensaje" || what == "respuesta") putString(VARS, "valor") }

    fun fire(c: Context, b: Bundle): Boolean {
        val key = App.store.pluginKey.toByteArray(); if (!java.security.MessageDigest.isEqual(b.getString("llave").orEmpty().toByteArray(), key)) return false
        val v = b.getString("valor").orEmpty(); val home = App.live?.get()
        when (b.getString("que")) {
            "mensaje" -> { App.store.message = v.trim().take(160); home?.refresh() }
            "respuesta" -> Jobs.answer(v)
            "tema" -> Theme.all.firstOrNull { it.id == v }?.let { if (home != null) home.setTheme(v) else if (currentTheme(c).id == App.store.themeNight) App.store.themeNight = v else App.store.themeDay = v }
            "foco" -> { val m = v.toIntOrNull() ?: return false; if (m in 1..600) FocusReceiver.start(c, m) else FocusReceiver.stop(c); home?.refresh() }
            "auto" -> if (Extras.on("auto")) { if (v == "salir") Car.leave() else Car.enter(c) }
            "mano" -> if (v in Hand.presets) { Hand.apply(v); home?.setHand(v) }
            "perfil" -> if (Profiles.on && Profiles.list.any { it.id == v }) { if (home != null) home.setProfile(v) else Profiles.use(v) }
            else -> return false
        }
        return true
    }
}

class PluginReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { if (i.action == Plugin.FIRE) runCatching { i.getBundleExtra(Plugin.BUNDLE)?.let { Plugin.fire(c, it) } } }
}

/** Aquí se configura, desde Tasker, qué hará Pingüino. */
class PluginEdit : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val ui = Ui(this, currentTheme(this)); paintBars(window, ui.t); val sheets = Sheets(ui)
        fun done(what: String, value: String, blurb: String) { setResult(RESULT_OK, Intent().putExtra(Plugin.BUNDLE, Plugin.bundle(what, value)).putExtra(Plugin.BLURB, blurb.take(60))); finish() }
        val now = runCatching { intent.getBundleExtra(Plugin.BUNDLE) }.getOrNull(); fun before(what: String) = now?.takeIf { it.getString("que") == what }?.getString("valor").orEmpty()
        val c = ui.col().apply { gravity = Gravity.CENTER_VERTICAL; setPadding(ui.dp(28), ui.dp(48), ui.dp(28), ui.dp(48)); setBackgroundColor(ui.t.bg) }
        fun line(t: String, h: String, f: () -> Unit) = c.addView(ui.col(ui.tv(t, 20f), ui.tv(h, 13f, ui.t.dim)).apply { minimumHeight = ui.dp(64); setOnClickListener { ui.tick(it); f() } }, lp(MATCH, WRAP))
        fun options(what: String, t: String, l: List<Pair<String, String>>) = sheets.menu(t, l.map { (v, n) -> Sheets.Item(n) { done(what, v, "$t: $n") } })
        c.addView(ui.label(tr("pingüino hará", "pingüino will"), ui.t.accent), lp(MATCH, WRAP, b = ui.dp(18)))
        line(tr("poner un mensaje", "show a message"), tr("en el inicio, hasta que lo toques. acepta variables de tasker", "on the home screen until you tap it. takes tasker variables")) { sheets.ask(tr("El mensaje (vacío = quitarlo)", "The message (empty = clear it)"), before("mensaje")) { done("mensaje", it, tr("mensaje: ", "message: ") + it) } }
        line(tr("contestar", "answer"), tr("lo que encontró la tarea: a tu ia si la plática está abierta, o al inicio. acepta variables", "what the task found: to your ai if the chat is open, or the home screen. takes variables")) { sheets.ask(tr("La respuesta, ej. %resultado", "The answer, e.g. %result"), before("respuesta")) { if (it.isNotBlank()) done("respuesta", it, tr("contesta: ", "answers: ") + it) } }
        val theme = tr("tema", "theme"); line(tr("cambiar el tema", "change the theme"), tr("el de día o el de noche, según esté el teléfono", "day or night, whichever is in use")) { options("tema", theme, Theme.all.map { it.id to shown(it.id) }) }
        val dive = tr("inmersión", "focus dive"); line(tr("sumergirte", "start a dive"), tr("o salir a respirar", "or come up for air")) { options("foco", dive, listOf(10, 25, Wisdom.DIVE, 50, 90).map { "$it" to "$it min" } + ("0" to tr("terminar", "end"))) }
        if (Extras.on("auto")) { val car = tr("modo auto", "car mode"); line(car, tr("entrar o salir", "start or stop")) { options("auto", car, listOf("entrar" to tr("entrar", "start"), "salir" to tr("salir", "stop"))) } }
        val hand = tr("una mano", "one hand"); line(hand, tr("elegir una de sus bases", "choose one of its presets")) { options("mano", hand, Hand.presets.keys.map { it to shown(it) }) }
        if (Profiles.on) { val prof = tr("perfil", "profile"); line(prof, tr("cambiar a uno, por ejemplo al llegar a tu wifi", "switch to one, for example when you join your wifi")) { options("perfil", prof, Profiles.list.map { it.id to it.name }) } }
        setContentView(android.widget.FrameLayout(this).apply { addView(c); addView(sheets); setOnApplyWindowInsetsListener { _, i -> i.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.ime()).let { sheets.insets(it.top, it.bottom) }; i } })
        back = { if (!sheets.back()) finish() }
    }
    private var back = {}
    @Deprecated("Deprecated in Java") override fun onBackPressed() = back()
}
