package com.duaco.pinguino

import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime

/** days: 1 = lunes … 7 = domingo; vacío = solo a mano. from y to en minutos del día; si to es menor, termina al día siguiente. */
class Profile(val id: String, val name: String, val days: Set<Int> = emptySet(), val from: Int = 0, val to: Int = 0, val data: JSONObject = JSONObject()) {
    fun copy(name: String = this.name, days: Set<Int> = this.days, from: Int = this.from, to: Int = this.to, data: JSONObject = this.data) = Profile(id, name, days, from, to, data)
    fun covers(t: LocalDateTime): Boolean {
        val d = t.dayOfWeek.value; val m = t.hour * 60 + t.minute; val before = if (d == 1) 7 else d - 1
        return if (from < to) d in days && m in from until to else d in days && m >= from || before in days && m < to
    }
}

/**
 * Perfiles: cada uno recuerda sus favoritos, su panel, su aspecto… No hay que "editarlos": cambias algo y se queda en el que esté activo.
 * El primero es el de siempre: a él se regresa cuando termina el horario de otro.
 */
object Profiles {
    class Group(val id: String, val std: Boolean, val keys: Set<String>)
    /** Lo que puede cambiar con el perfil. Para agregar algo: sus claves de [Store] aquí. */
    val groups = listOf(
        Group("favoritos", true, setOf("favs")), Group("panel", true, setOf("panel")), Group("aspecto", true, setOf("themeDay", "themeNight", "clock", "font", "size", "icons")),
        Group("apps ocultas", false, setOf("hidden")), Group("gestos", false, Gesture.KEYS), Group("una mano", false, Hand.base.keys))
    val on get() = Extras.on("perfiles")
    var list: List<Profile>
        get() = JSONArray(App.store.profiles).let { a -> List(a.length()) { a.getJSONObject(it).run { Profile(getString("id"), getString("n"), optJSONArray("d")?.let { d -> List(d.length()) { i -> d.getInt(i) } }.orEmpty().toSet(), optInt("f"), optInt("t"), optJSONObject("x") ?: JSONObject()) } } }
        set(v) { App.store.profiles = JSONArray(v.map { JSONObject().put("id", it.id).put("n", it.name).put("d", JSONArray(it.days.sorted())).put("f", it.from).put("t", it.to).put("x", it.data) }).toString() }
    val now: Profile? get() = list.let { l -> l.firstOrNull { it.id == App.store.profNow } ?: l.firstOrNull() }
    /** El nombre, si estás en uno que no es el de siempre. */
    val badge: String? get() = if (!on) null else now?.takeIf { it.id != list.first().id }?.name
    fun uses(g: Group) = App.store.profileUses(g.id, g.std)
    private fun keys() = groups.filter(::uses).flatMap { it.keys }

    fun start() { if (list.isEmpty()) { list = listOf(Profile("1", tr("casa", "home")), Profile("2", tr("trabajo", "work")), Profile("3", tr("noche", "night"), data = JSONObject().put("themeDay", "emperador"))); App.store.profNow = "1"; App.store.profDue = "" } }
    fun stop() { list.firstOrNull()?.let { use(it.id) } }

    /** true si cambió algo. */
    fun use(id: String): Boolean {
        val l = list; val from = now ?: return false; val to = l.firstOrNull { it.id == id } ?: return false
        if (from.id == to.id) return false
        App.undo.drop() // lo que quitaste era del otro perfil
        val k = keys(); val s = App.store
        val kept = JSONObject(from.data.toString()).also { o -> s.snapshot(k).let { n -> n.keys().forEach { o.put(it, n.get(it)) } } }
        list = l.map { if (it.id == from.id) it.copy(data = kept) else it }
        s.restore(to.data, k); s.profNow = to.id
        s.panel = s.panel.filter { it.type == "w" || Extras.on(it.id) }
        return true
    }

    /** El que toca por horario; el primero de la lista gana. */
    fun due(t: LocalDateTime) = list.firstOrNull { it.covers(t) }
    /** Solo al empezar o terminar un horario: si cambias a mano, se respeta hasta el siguiente cambio. */
    fun tick(t: LocalDateTime = LocalDateTime.now()): Boolean {
        if (!on) return false
        val d = due(t)?.id.orEmpty(); if (d == App.store.profDue) return false
        App.store.profDue = d; return use(d.ifEmpty { list.first().id })
    }

    // ── horario escrito ──
    private val DAYS get() = if (spanish) listOf("lun", "mar", "mie", "jue", "vie", "sab", "dom") else listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")
    /** "lun mié vie" → 1, 3, 5 */
    fun days(s: String) = normalize(s).split(Regex("[^a-z]+")).filter { it.length > 2 }.map { DAYS.indexOf(it.take(3)) + 1 }.toSet().takeIf { it.isNotEmpty() && 0 !in it }
    /** "9-18", "22:30 a 7" */
    fun hours(s: String): Pair<Int, Int>? {
        val l = s.lowercase().split(Regex("\\s*(?:-|–|\\ba\\b|\\bto\\b)\\s*")).filter { it.isNotBlank() }.map { Console.parseTime(it) ?: return null }
        return if (l.size == 2 && l[0] != l[1]) l[0].let { it.first * 60 + it.second } to l[1].let { it.first * 60 + it.second } else null
    }
    fun text(p: Profile): String {
        if (p.days.isEmpty()) return tr("a mano", "by hand")
        val d = when (p.days) { (1..5).toSet() -> tr("lun–vie", "mon–fri"); setOf(6, 7) -> tr("sáb–dom", "sat–sun"); (1..7).toSet() -> tr("diario", "daily"); else -> p.days.sorted().joinToString(" ") { DAYS[it - 1] } }
        fun h(m: Int) = if (m % 60 == 0) "${m / 60}" else "%d:%02d".format(m / 60, m % 60)
        return "$d ${h(p.from)}–${h(p.to)}"
    }
}

class ProfilesUi(private val ui: Ui, private val a: HomeActivity) {
    private lateinit var again: () -> Unit
    fun open() = a.sheets.page(tr("Perfiles", "Profiles")) { c, redraw -> again = redraw; build(c) }
    /** Cambiar rápido, desde la fecha del inicio o un gesto. */
    fun pick() = a.menu(tr("perfil", "profile"), Profiles.list.map { p -> Sheets.Item(p.name, Profiles.text(p), hot = p.id == Profiles.now?.id) { a.setProfile(p.id) } } + Sheets.Item(tr("ajustar", "adjust"), "→") { open() })

    private fun build(c: LinearLayout) {
        // en naranja, el activo
        fun head(t: String) = c.addView(ui.label(t, ui.t.accent), lp(MATCH, WRAP, t = ui.dp(20), b = ui.dp(4)))
        fun say(t: String) = c.addView(ui.tv(t, 13f, ui.t.dim).apply { maxLines = 7 }, lp(MATCH, WRAP, t = ui.dp(4), b = ui.dp(6)))
        val l = Profiles.list; val now = Profiles.now?.id
        say(tr("cada perfil recuerda lo suyo. cambia a uno, acomoda tus favoritos, el panel o el tema, y así se queda.", "each profile remembers its own setup. switch to one, arrange your favorites, panel or theme, and it stays that way."))
        for (p in l) a.link(c, p.name, if (p.id == l.first().id) tr("el de siempre", "the usual") else Profiles.text(p), p.id == now) { edit(p, p.id == l.first().id) }
        a.link(c, tr("+ perfil", "+ profile"), "", true) { a.ask(tr("¿cómo se llama?", "what's it called?"), "") { n -> name(n, null)?.let { ok -> Profiles.list += Profile("${System.currentTimeMillis()}", ok); changed() } } }
        say(tr("\"${l.first().name}\" es el de siempre: se regresa a él cuando termina un horario. también cambias con /perfil, tocando la fecha del inicio, con un gesto o desde tasker, por ejemplo al llegar a tu wifi.", "\"${l.first().name}\" is the usual one: you return to it when a schedule ends. you can also switch with /profile, by tapping the date on the home screen, with a gesture or from tasker, for example when you join your wifi."))
        head(tr("qué cambia con el perfil", "what changes with the profile"))
        for (g in Profiles.groups) a.choice(c, shown(g.id), if (Profiles.uses(g)) "sí" else "no", listOf("sí", "no")) { App.store.setProfileUses(g.id, it == "sí"); again() }
    }
    private fun changed() { App.repo.reload(); again() }
    /** El nombre también es la orden de /perfil: no puede repetirse. */
    private fun name(n: String, own: String?): String? {
        val s = n.trim().take(20); if (s.isEmpty()) return null
        if (Profiles.list.any { it.id != own && normalize(it.name) == normalize(s) }) { App.repo.toast(tr("Ya hay uno con ese nombre", "There's already one with that name")); return null }
        return s
    }
    private fun put(p: Profile, timed: Boolean = false) { Profiles.list = Profiles.list.map { if (it.id == p.id) p else it }; if (timed) App.store.profDue = "?"; changed() } // con horario nuevo se vuelve a revisar cuál toca
    private fun edit(p: Profile, base: Boolean) {
        fun fresh() = Profiles.list.first { it.id == p.id } // sus datos pudieron cambiar mientras el menú estaba abierto
        a.menu(p.name, buildList {
            if (p.id != Profiles.now?.id) add(Sheets.Item(tr("usar ahora", "use now"), hot = true) { a.setProfile(p.id) { a.openProfiles() } }) // otra página: esta tiene los colores del tema anterior
            if (!base) add(Sheets.Item(tr("horario", "schedule"), Profiles.text(p)) { schedule(p.name) { d, h -> put(fresh().copy(days = d, from = h.first, to = h.second), true) } })
            add(Sheets.Item(tr("renombrar", "rename")) { a.ask(tr("Nombre", "Name"), p.name) { n -> name(n, p.id)?.let { put(fresh().copy(name = it)) } } })
            if (!base) add(Sheets.Item(tr("eliminar", "delete"), hot = true) {
                val was = p.id == Profiles.now?.id; if (was) Profiles.use(Profiles.list.first().id)
                val at = Profiles.list.indexOfFirst { it.id == p.id }; val gone = Profiles.list[at]; Profiles.list = Profiles.list.filter { it.id != p.id }
                fun redo() { App.repo.reload(); if (was) a.rebuild { a.openProfiles() } else again() }
                redo(); a.undoable(tr("eliminaste ${p.name}", "deleted ${p.name}"), { WidgetFlow.free(WidgetFlow.widgets(gone)) }) { Profiles.list = Profiles.list.toMutableList().apply { add(at.coerceAtMost(size), gone) }; App.repo.reload(); if (a.sheets.childCount > 0) { a.sheets.clear(); a.openProfiles() } }
            })
        })
    }
    private fun huh(s: String, t: String) { if (s.isNotBlank()) App.repo.toast(t) }
    private fun schedule(name: String, done: (Set<Int>, Pair<Int, Int>) -> Unit) {
        fun hours(d: Set<Int>) = a.ask(tr("¿De qué hora a qué hora? Ej. 9-18", "From what time to what time? E.g. 9-18"), "") { s -> Profiles.hours(s)?.let { done(d, it) } ?: huh(s, tr("No entendí ese horario", "I didn't get that schedule")) }
        a.menu(tr("$name: ¿qué días?", "$name: which days?"), listOf(
            Sheets.Item(tr("lunes a viernes", "monday to friday")) { hours((1..5).toSet()) }, Sheets.Item(tr("sábado y domingo", "saturday and sunday")) { hours(setOf(6, 7)) }, Sheets.Item(tr("todos", "every day")) { hours((1..7).toSet()) },
            Sheets.Item(tr("otros días…", "other days…")) { a.ask(tr("Días, ej. lun mié vie", "Days, e.g. mon wed fri"), "") { s -> Profiles.days(s)?.let { hours(it) } ?: huh(s, tr("No entendí esos días", "I didn't get those days")) } },
            Sheets.Item(tr("solo a mano", "by hand only")) { done(emptySet(), 0 to 0) }))
    }
}
