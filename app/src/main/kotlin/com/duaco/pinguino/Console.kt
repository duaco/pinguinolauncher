package com.duaco.pinguino

import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.Settings

/**
 * La consola del cajón. Para agregar un comando: una línea en [Console.commands].
 * `prefix` se escribe con espacio ("t 10"), salvo los símbolos ("?hola", "+pan").
 */
class Action(val title: String, val hint: String, val run: () -> Unit)
class Command(val prefix: String, val help: String, val needsArg: Boolean = true, val build: (String) -> Action?)

interface Shell {
    val ctx: Context
    fun setTheme(id: String)
    fun openSettings()
    fun toggleTorch()
    fun startFocus(min: Int)
    fun noteAdded()
    fun showHelp()
    fun showHidden()
    fun setClock(id: String)
    fun house(t: Thing, o: Thing.Option)
}

class Console(private val sh: Shell) {
    private fun go(i: Intent) = runCatching { sh.ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { App.repo.toast("Ninguna app puede hacer eso") }
    private fun view(url: String) = go(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    private fun setting(a: String) = { go(Intent(a)); Unit }

    fun askClaude(q: String) {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://claude.ai/new" + if (q.isBlank()) "" else "?q=" + Uri.encode(q)))
        runCatching { sh.ctx.startActivity(Intent(i).setPackage(Repo.CLAUDE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { go(i) }
    }
    private fun web(q: String) = runCatching {
        sh.ctx.startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { view("https://www.google.com/search?q=" + Uri.encode(q)) }

    val commands = listOf(
        Command("?", "pregúntale a Claude") { q -> Action(q, "claude") { askClaude(q) } },
        Command("+", "agrega al memo") { q -> Action(q, "memo") { App.store.addNote(q); sh.noteAdded() } },
        Command("t", "temporizador en minutos") { a -> a.toIntOrNull()?.takeIf { it in 1..1440 }?.let { m -> Action("$m min", "temporizador") {
            go(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, m * 60).putExtra(AlarmClock.EXTRA_SKIP_UI, true)) } } },
        Command("a", "alarma, ej. a 7:30") { a -> parseTime(a)?.let { (h, m) -> Action("%d:%02d".format(h, m), "alarma") {
            go(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, h).putExtra(AlarmClock.EXTRA_MINUTES, m).putExtra(AlarmClock.EXTRA_SKIP_UI, true)) } } },
        Command("foco", "inmersión en minutos (récord emperador: 32)") { a -> a.toIntOrNull()?.takeIf { it in 1..600 }?.let { m -> Action("$m min", "foco") { sh.startFocus(m) } } },
        Command("g", "busca en la web") { q -> Action(q, "web") { web(q) } },
        Command("m", "busca en mapas") { q -> Action(q, "mapas") { view("geo:0,0?q=" + Uri.encode(q)) } },
        Command("yt", "busca en youtube") { q -> Action(q, "youtube") { view("https://www.youtube.com/results?search_query=" + Uri.encode(q)) } },
        Command("tel", "marca un número") { n -> Action(n, "marcar") { go(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", n, null))) } },
        Command("tema", Theme.all.joinToString(" ") { it.id }) { a -> Theme.all.firstOrNull { it.id.startsWith(normalize(a)) }?.let { t -> Action(t.id, "tema") { sh.setTheme(t.id) } } },
        Command("reloj", Clocks.all.joinToString(" ") { it.id }) { a -> Clocks.all.firstOrNull { it.id.startsWith(normalize(a)) }?.let { d -> Action(d.id, "reloj") { sh.setClock(d.id) } } },
        Command("casa", "acciona un dispositivo, ej. casa sala") { a ->
            App.casa.states.values.mapNotNull { t -> matchScore(normalize(t.name), normalize(a))?.let { t to it } }.minByOrNull { it.second }?.first
                ?.let { t -> t.tap?.let { o -> Action("${t.name}: ${o.text}", "casa") { sh.house(t, o) } } } },
        Command("luz", "linterna", false) { Action("linterna", "luz") { sh.toggleTorch() } },
        Command("wifi", "redes", false) { Action("wifi", "ajuste", setting(Settings.Panel.ACTION_WIFI)) },
        Command("bt", "bluetooth", false) { Action("bluetooth", "ajuste", setting(Settings.ACTION_BLUETOOTH_SETTINGS)) },
        Command("ocultas", "apps escondidas", false) { Action("apps ocultas", "pingüino") { sh.showHidden() } },
        Command("config", "ajustes de pingüino", false) { Action("configurar", "pingüino") { sh.openSettings() } },
        Command("ayuda", "todos los comandos", false) { Action("comandos", "pingüino") { sh.showHelp() } },
    )

    /** Órdenes explícitas: van antes que las apps. */
    fun exact(raw: String): List<Action> {
        val q = raw.trim()
        val out = ArrayList<Action>()
        Calc.eval(q)?.let { r -> out += Action("= $r", "copiar") {
            sh.ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("resultado", r)) } }
        for (c in commands) {
            val symbol = !c.prefix[0].isLetter()
            val arg = when {
                symbol && q.startsWith(c.prefix) -> q.removePrefix(c.prefix).trim()
                !symbol && c.needsArg && q.startsWith(c.prefix + " ", true) -> q.substring(c.prefix.length).trim()
                !c.needsArg && normalize(q) == c.prefix -> ""
                else -> continue
            }
            if (c.needsArg && arg.isEmpty()) continue
            c.build(arg)?.let { out += it }
        }
        return out
    }

    /** Siempre disponibles, después de las apps. */
    fun fallback(raw: String): List<Action> {
        val q = raw.trim()
        if (q.length < 2 || !q[0].isLetterOrDigit() && q[0] != '¿') return emptyList()
        return listOf(Action(q, "claude") { askClaude(q) }, Action(q, "web") { web(q) })
    }

    companion object {
        fun parseTime(s: String): Pair<Int, Int>? {
            val m = Regex("(\\d{1,2})(?:[:. h](\\d{2}))?\\s*(am|pm)?").matchEntire(s.trim().lowercase()) ?: return null
            var h = m.groupValues[1].toInt()
            val min = m.groupValues[2].ifEmpty { "0" }.toInt()
            when (m.groupValues[3]) { "pm" -> if (h in 1..11) h += 12; "am" -> if (h == 12) h = 0 }
            return if (h in 0..23 && min in 0..59) h to min else null
        }
    }
}
