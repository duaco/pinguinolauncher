package com.duaco.pinguino

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Todo el estado del launcher. Se exporta/importa como un solo JSON (para pasarlo al próximo teléfono). */
class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("pinguino", Context.MODE_PRIVATE)

    private fun str(k: String, d: String) = p.getString(k, d) ?: d
    private fun put(k: String, v: String) = p.edit().putString(k, v).apply()

    var themeDay get() = str("themeDay", "papel"); set(v) = put("themeDay", v)
    var themeNight get() = str("themeNight", "emperador"); set(v) = put("themeNight", v)
    var font get() = str("font", "pixel"); set(v) = put("font", v)
    var size get() = str("size", "M"); set(v) = put("size", v)
    /** "" = todavía no elige */
    var ai get() = str("ai", ""); set(v) = put("ai", v)
    var lang get() = str("lang", "auto"); set(v) { put("lang", v); language = v }
    var clock get() = str("clock", "lcd"); set(v) = put("clock", v)
    var swipeKeys get() = str("swipeKeys", "no"); set(v) = put("swipeKeys", v)
    var icons get() = str("icons", "1bit"); set(v) = put("icons", v)
    fun gesture(k: String, d: String) = str(k, d)
    fun setGesture(k: String, v: String) = put(k, v)
    var mine: List<Mine>
        get() = JSONArray(str("mine", "[]")).let { a -> List(a.length()) { a.getJSONObject(it).run { Mine(getLong("id"), getString("n"), getString("a")) } } }
        set(v) = put("mine", JSONArray(v.map { JSONObject().put("id", it.id).put("n", it.name).put("a", it.act) }).toString())
    /** Tareas de Tasker autorizadas; ver [Jobs]. */
    var jobs: List<Job>
        get() = JSONArray(str("jobs", "[]")).let { a -> List(a.length()) { a.getJSONObject(it).run { Job(getString("n"), optString("a"), optString("d"), optBoolean("ai")) } } }
        set(v) = put("jobs", JSONArray(v.map { JSONObject().put("n", it.name).put("a", it.about).put("d", it.data).put("ai", it.ai) }).toString())
    /** Lo que otra app (Tasker) quiso dejarte en el inicio. */
    var message get() = str("message", ""); set(v) = put("message", v)
    /** La llave de las acciones que configuras en Tasker. No sale en el respaldo. */
    val pluginKey: String get() = str("pluginKey", "").ifEmpty { java.util.UUID.randomUUID().toString().also { put("pluginKey", it) } }
    var penguin get() = str("penguin", "sí"); set(v) = put("penguin", v)
    var haptics get() = str("haptics", "sí"); set(v) = put("haptics", v)
    var autoLaunch get() = str("autoLaunch", "no"); set(v) = put("autoLaunch", v)
    var autoUpdate get() = str("autoUpdate", "sí"); set(v) = put("autoUpdate", v)
    var updateChecked get() = str("updateChecked", "0").toLong(); set(v) = put("updateChecked", v.toString())
    var updateFound get() = str("updateFound", ""); set(v) = put("updateFound", v)
    /** Versión que dijiste "ahora no": ya no se anuncia en el inicio. */
    var updateSkipped get() = str("updateSkipped", "0").toInt(); set(v) = put("updateSkipped", v.toString())
    var lastVersion get() = str("lastVersion", "0").toInt(); set(v) = put("lastVersion", v.toString())
    /** Versión desde la que se actualizó, mientras no hayas visto las novedades. 0 = nada que contar. */
    var newsFrom get() = str("newsFrom", "0").toInt(); set(v) = put("newsFrom", v.toString())
    var habit get() = str("habit", tr("moverme", "move")); set(v) = put("habit", v)
    var focusUntil get() = str("focusUntil", "0").toLong(); set(v) = put("focusUntil", v.toString())

    // ── modo auto ──
    /** dirección Bluetooth → nombre. No va en el respaldo: cada teléfono se empareja aparte. */
    var carDevices: Map<String, String>
        get() = JSONObject(str("carDevices", "{}")).let { o -> o.keys().asSequence().associateWith { o.getString(it) } }
        set(v) = put("carDevices", JSONObject(v).toString())
    var carOn get() = str("carOn", "no"); set(v) = put("carOn", v)
    var carNow get() = str("carNow", ""); set(v) = put("carNow", v)
    var carLeft get() = str("carLeft", "0").toLong(); set(v) = put("carLeft", v.toString())
    var carTurn get() = str("carTurn", "auto"); set(v) = put("carTurn", v)
    var carAwake get() = str("carAwake", "cargando"); set(v) = put("carAwake", v)
    var carLock get() = str("carLock", "sí"); set(v) = put("carLock", v)
    var carMap get() = str("carMap", "maps"); set(v) = put("carMap", v)
    var carSplit get() = str("carSplit", "dividida"); set(v) = put("carSplit", v)
    var carPlay get() = str("carPlay", "no"); set(v) = put("carPlay", v)
    var carMusic get() = str("carMusic", ""); set(v) = put("carMusic", v)
    /** Cómo estaba el giro del teléfono antes del modo auto ("automático,posición"), para dejarlo igual al salir. */
    var turnWas get() = str("turnWas", ""); set(v) = put("turnWas", v)
    var turnTold get() = str("turnTold", "no"); set(v) = put("turnTold", v)
    /** dirección elegida → "latitud,longitud": con el punto exacto el mapa no tiene que preguntar cuál es */
    var carSpots: Map<String, String>
        get() = JSONObject(str("carSpots", "{}")).let { o -> o.keys().asSequence().associateWith { o.getString(it) } }
        set(v) = put("carSpots", JSONObject(v).toString())
    /** nombre → dirección */
    var carPlaces: List<Pair<String, String>>
        get() = JSONArray(str("carPlaces", """[["casa",""],["trabajo",""]]""")).let { a -> List(a.length()) { i -> a.getJSONArray(i).let { it.getString(0) to it.getString(1) } } }
        set(v) = put("carPlaces", JSONArray(v.map { JSONArray(listOf(it.first, it.second)) }).toString())

    // ── ia en la consola; las claves no están aquí sino en [Mind] ──
    var aiHere get() = str("aiHere", "aquí"); set(v) = put("aiHere", v)
    var aiActs get() = str("aiActs", "sí"); set(v) = put("aiActs", v)
    var aiSee get() = str("aiSee", "no"); set(v) = put("aiSee", v)
    var aiStyle get() = str("aiStyle", ""); set(v) = put("aiStyle", v)

    // ── perfiles; ver [Profiles] ──
    var profiles get() = str("profiles", "[]"); set(v) = put("profiles", v)
    var profNow get() = str("profNow", ""); set(v) = put("profNow", v)
    /** El que tocaba por horario la última vez que se revisó. */
    var profDue get() = str("profDue", ""); set(v) = put("profDue", v)
    fun profileUses(id: String, std: Boolean) = JSONObject(str("profWhat", "{}")).optBoolean(id, std)
    fun setProfileUses(id: String, on: Boolean) = put("profWhat", JSONObject(str("profWhat", "{}")).put(id, on).toString())
    /** Los valores tal como están; null = sin tocar. */
    fun snapshot(keys: Collection<String>) = JSONObject().apply { for (k in keys) put(k, p.getString(k, null) ?: JSONObject.NULL) }
    /** Lo que no venga en o se queda como está. */
    fun restore(o: JSONObject, keys: Collection<String>) = p.edit().run { for (k in keys) if (o.has(k)) { if (o.isNull(k)) remove(k) else putString(k, o.getString(k)) }; apply() }

    fun extra(id: String, std: Boolean) = str("extra.$id", if (std) "sí" else "no") == "sí"
    fun setExtra(id: String, on: Boolean) = put("extra.$id", if (on) "sí" else "no")

    /** Ajustes de una mano; ver [Hand]. */
    fun hand(k: String) = str(k, Hand.base.getValue(k))
    fun setHand(k: String, v: String) = put(k, v)

    /** null = primera vez */
    var favs: List<String>?
        get() = p.getString("favs", null)?.let { JSONArray(it).strings() }
        set(v) = put("favs", JSONArray(v ?: emptyList<String>()).toString())
    var hidden: Set<String>
        get() = JSONArray(str("hidden", "[]")).strings().toSet()
        set(v) = put("hidden", JSONArray(v.toList()).toString())

    private var namesCache: JSONObject? = null
    private fun names() = namesCache ?: JSONObject(str("names", "{}")).also { namesCache = it }
    fun customName(key: String): String? = names().optString(key).ifEmpty { null }
    fun rename(key: String, name: String?) {
        names().run { if (name.isNullOrBlank()) remove(key) else put(key, name.trim()) }
        put("names", names().toString())
    }

    // ── uso: solo cuenta lo que abre el launcher y nunca sale del teléfono ──
    private var useCache: JSONObject? = null
    private fun uses() = useCache ?: JSONObject(str("use", "{}")).also { useCache = it }
    fun use(key: String): Double = uses().optDouble(key, 0.0)
    fun recordLaunch(key: String, hour: Int) {
        val u = uses()
        // decaimiento suave: lo que dejas de usar va cediendo su lugar
        for (k in u.keys().asSequence().toList()) (u.getDouble(k) * .995).let { if (it < .05) u.remove(k) else u.put(k, it) }
        u.put(key, u.optDouble(key, 0.0) + 1)
        put("use", u.toString())
        val log = today()
        val h = log.getJSONArray("h"); h.put(hour, h.getInt(hour) + 1)
        val a = log.getJSONObject("a"); a.put(key, a.optInt(key) + 1)
        put("log", log.toString())
    }
    private fun today(): JSONObject {
        val day = LocalDate.now().toEpochDay()
        return JSONObject(str("log", "{}")).takeIf { it.optLong("d") == day }
            ?: JSONObject().put("d", day).put("h", JSONArray(IntArray(24))).put("a", JSONObject())
    }
    fun launchesByHour(): IntArray = today().getJSONArray("h").let { a -> IntArray(24) { a.getInt(it) } }
    fun topToday(): List<Pair<String, Int>> = today().getJSONObject("a").let { a ->
        a.keys().asSequence().map { it to a.getInt(it) }.sortedByDescending { it.second }.toList()
    }

    // ── memo y racha ──
    class Note(val text: String, val done: Boolean)
    var notes: List<Note>
        get() = JSONArray(str("notes", "[]")).let { a -> List(a.length()) { i -> a.getJSONObject(i).let { Note(it.getString("t"), it.optBoolean("x")) } } }
        set(v) = put("notes", JSONArray(v.map { JSONObject().put("t", it.text).put("x", it.done) }).toString())
    fun addNote(t: String) { notes = listOf(Note(t, false)) + notes }
    var habitDays: Set<Long>
        get() = JSONArray(str("habitDays", "[]")).let { a -> List(a.length()) { a.getLong(it) } }.toSet()
        set(v) = put("habitDays", JSONArray(v.toList()).toString())

    // ── panel ──
    /** type "m": módulo propio (id = nombre). type "w": widget de Android (id = appWidgetId). */
    data class Item(val type: String, val id: String, val height: Int = 0, val half: Boolean = false)
    var panel: List<Item>
        get() = items(str("panel", DEFAULT_PANEL))
        set(v) = put("panel", pack(v))

    fun export(): String = JSONObject().put("pinguino", 1).put("data", JSONObject(p.all.filterKeys { it in PORTABLE })).toString(2)
    fun import(json: String) {
        App.undo.drop()
        val root = JSONObject(json)
        require(root.optInt("pinguino") == 1) { tr("No es un respaldo de Pingüino", "Not a Pingüino backup") }
        val d = root.getJSONObject("data")
        val e = p.edit()
        for (k in PORTABLE) if (d.has(k)) e.putString(k, d.getString(k))
        e.commit()
        namesCache = null; useCache = null
        panel = panel.filter { it.type == "m" } // los widgets de Android no se pueden mover entre teléfonos
        Profiles.list = Profiles.list.map { q -> q.copy(data = JSONObject(q.data.toString()).also { o -> o.optString("panel").let { if (it.isNotEmpty() && !o.isNull("panel")) o.put("panel", pack(items(it).filter { i -> i.type == "m" })) } }) }
    }

    companion object {
        fun items(s: String) = JSONArray(s).let { a -> List(a.length()) { i -> a.getJSONObject(i).let { Item(it.getString("t"), it.getString("id"), it.optInt("h"), it.optBoolean("half")) } } }
        fun pack(l: List<Item>) = JSONArray(l.map { JSONObject().put("t", it.type).put("id", it.id).put("h", it.height).put("half", it.half) }).toString()
        private const val DEFAULT_PANEL = """[{"t":"m","id":"calendario"},{"t":"m","id":"casa"},{"t":"m","id":"nido"},{"t":"m","id":"luna","half":true},{"t":"m","id":"sistema","half":true},{"t":"m","id":"memo"},{"t":"m","id":"bitacora"},{"t":"m","id":"colonia"}]"""
        private val PORTABLE = setOf("jobs", "aiHere", "aiActs", "aiSee", "aiStyle", "profiles", "profNow", "profWhat", "extra.perfiles", "themeDay", "themeNight", "font", "size", "clock", "ai", "lang", "swipeKeys", "icons", "mine", "penguin", "haptics", "autoLaunch", "autoUpdate",
            "habit", "favs", "hidden", "names", "use", "notes", "habitDays", "panel", "carTurn", "carAwake", "carLock", "carMap", "carSplit", "carPlay", "carMusic", "carPlaces", "carSpots", "extra.ventas", "extra.casa", "extra.auto", "extra.sudoku", "extra.notas") + Hand.base.keys + Gesture.KEYS
    }
}

fun JSONArray.strings() = List(length()) { getString(it) }
