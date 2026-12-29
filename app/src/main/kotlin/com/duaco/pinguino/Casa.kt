package com.duaco.pinguino

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.concurrent.Executors

/**
 * Home Assistant por su API REST. Solo habla con la dirección que configures y solo mientras miras el panel.
 * La dirección y el token viven en un archivo aparte: ni el respaldo de Google ni "exportar" se los llevan.
 */
class Casa(ctx: Context) {
    private val p = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val net = Executors.newSingleThreadExecutor { Thread(it, "casa").apply { isDaemon = true } }

    val url: String get() = p.getString("url", "")!!
    private val token: String get() = p.getString("token", "")!!
    val ready get() = url.isNotEmpty() && token.isNotEmpty()
    var chosen: List<String>
        get() = JSONArray(p.getString("ids", "[]")).strings()
        set(v) { p.edit().putString("ids", JSONArray(v).toString()).apply(); states.keys.retainAll(v.toSet()); changed() }

    /** Último estado conocido de los dispositivos elegidos. Solo se toca desde el hilo principal. */
    val states = LinkedHashMap<String, Thing>()
    var problem: String? = null; private set
    val busy = HashSet<String>()
    private val listeners = LinkedHashSet<() -> Unit>()
    fun listen(l: () -> Unit) { listeners += l }
    fun unlisten(l: () -> Unit) { listeners -= l }
    private fun changed() = listeners.toList().forEach { it() }

    /** Comprueba dirección y token; solo los guarda si funcionan. done(null) = todo bien. */
    fun connect(url: String, token: String, done: (String?) -> Unit) = work({ call(url, token, "GET", "/api/") }) { r ->
        if (r.isSuccess) { p.edit().putString("url", url).putString("token", token).apply(); problem = null }
        done(r.exceptionOrNull()?.let(::explain)); changed()
    }

    fun forget() { p.edit().clear().apply(); states.clear(); busy.clear(); problem = null; changed() }

    fun all(done: (List<Thing>?, String?) -> Unit) = with(url to token) {
        work({ JSONArray(call(first, second, "GET", "/api/states")).let { a -> List(a.length()) { Thing.of(a.getJSONObject(it)) } } }) { r ->
            done(r.getOrNull()?.filter { it.domain in Thing.DOMAINS }?.sortedWith(compareBy({ Thing.DOMAINS.indexOf(it.domain) }, { normalize(it.name) })), r.exceptionOrNull()?.let(::explain))
        }
    }

    fun refresh() {
        if (!ready) return
        val ids = chosen; val u = url; val t = token
        work({
            if (ids.isEmpty()) call(u, t, "GET", "/api/")
            ids.map { id ->
                try { Thing.of(JSONObject(call(u, t, "GET", "/api/states/$id"))) }
                catch (e: Failure) { if (e.code == 404) Thing(id, "unavailable", JSONObject()) else throw e }
            }
        }) { r ->
            if (u != url) return@work // cambió la cuenta mientras tanto
            r.onSuccess { l -> l.forEach { if (it.id in chosen) states[it.id] = it }; problem = null }.onFailure { problem = explain(it) }
            changed()
        }
    }

    fun run(id: String, c: Call, failed: (String) -> Unit) {
        val u = url; val t = token
        busy += id; changed()
        val body = JSONObject(c.data).put("entity_id", id).toString()
        work({ call(u, t, "POST", "/api/services/${c.domain}/${c.service}", body) }) { r ->
            busy -= id
            r.onFailure { failed(explain(it)) }
            changed(); refresh()
            App.main.postDelayed({ refresh() }, 2500) // persianas, luces con transición…
        }
    }

    private fun <T> work(job: () -> T, done: (Result<T>) -> Unit) = net.execute { val r = runCatching(job); App.main.post { done(r) } }

    /** Una acción de Home Assistant: dominio.servicio con sus datos. */
    class Call(val domain: String, val service: String, val data: Map<String, Any> = emptyMap())
    class Failure(val code: Int) : IOException("HTTP $code")

    companion object {
        const val FILE = "casa"
        const val MAX = 12

        private fun call(base: String, token: String, method: String, path: String, body: String? = null): String {
            val c = URL(base + path).openConnection() as HttpURLConnection
            try {
                c.requestMethod = method; c.connectTimeout = 4000; c.readTimeout = 10_000; c.useCaches = false
                c.instanceFollowRedirects = false // el token no viaja a otro sitio
                c.setRequestProperty("Authorization", "Bearer $token"); c.setRequestProperty("Content-Type", "application/json")
                if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
                val code = c.responseCode
                if (code !in 200..299) throw Failure(code)
                return c.inputStream.use { it.readBytes().decodeToString() }
            } finally { c.disconnect() }
        }

        fun explain(e: Throwable) = when {
            e is Failure && e.code == 401 -> tr("el token no es válido", "the token isn't valid")
            e is Failure && e.code == 403 -> tr("home assistant bloqueó el acceso", "home assistant blocked access")
            e is Failure && e.code in 300..399 -> tr("la dirección redirige: revísala", "the address redirects: check it")
            e is Failure -> tr("home assistant respondió ${e.code}", "home assistant answered ${e.code}")
            e is javax.net.ssl.SSLException -> tr("certificado no válido", "invalid certificate")
            e is IOException -> tr("no llego a tu casa", "can't reach your home")
            else -> tr("respuesta que no entiendo", "unexpected response")
        }

        /**
         * "192.168.1.5" → "http://192.168.1.5:8123"; "algo.ui.nabu.casa" → "https://algo.ui.nabu.casa".
         * Devuelve null si no es válida o si mandaría el token sin cifrar por internet.
         */
        fun address(raw: String, port: String = ":8123"): String? {
            val s = raw.trim().trimEnd('/')
            if (s.isEmpty() || s.any { it.isWhitespace() }) return null
            val typed = "://" in s
            val u = runCatching { URI(if (typed) s else "http://$s") }.getOrNull() ?: return null
            val host = u.host?.lowercase() ?: return null
            if (u.userInfo != null) return null
            val scheme = if (typed) u.scheme.lowercase() else if (isPrivate(host)) "http" else "https"
            if (scheme != "https" && (scheme != "http" || !isPrivate(host))) return null
            val at = if (u.port > 0) ":${u.port}" else if (!typed && scheme == "http") port else ""
            return "$scheme://$host$at"
        }

        private fun isPrivate(h: String): Boolean {
            if (h == "localhost" || h.endsWith(".local") || h.endsWith(".lan") || h.endsWith(".home.arpa")) return true
            if ('.' !in h && ':' !in h) return true // nombre suelto de la red local
            val n = h.split('.').map { it.toIntOrNull() ?: return false }
            if (n.size != 4 || n.any { it !in 0..255 }) return false
            return n[0] == 10 || n[0] == 127 || n[0] == 192 && n[1] == 168 || n[0] == 172 && n[1] in 16..31 || n[0] == 100 && n[1] in 64..127 // la última: Tailscale
        }
    }
}

/** Un dispositivo (entidad) y lo que se puede hacer con él. */
class Thing(val id: String, val state: String, val attrs: JSONObject) {
    class Option(val text: String, val hint: String, val call: Casa.Call, val risky: Boolean = false)

    val domain = id.substringBefore('.')
    val name: String = attrs.optString("friendly_name").ifBlank { id.substringAfter('.').replace('_', ' ') }
    private val kind = attrs.optString("device_class")
    val offline = state == "unavailable"
    val on = state in setOf("on", "open", "opening", "unlocked", "playing", "home", "cleaning", "heat", "cool", "heat_cool", "auto", "dry", "fan_only")
    private fun num(k: String): Double? = attrs.optDouble(k).takeIf { !it.isNaN() }
    /** Abrir esto por accidente tendría consecuencias: se pregunta antes. */
    private val guarded = domain == "lock" || domain == "cover" && kind in setOf("garage", "gate", "door")

    val value: String = when {
        offline -> word("unavailable")
        state == "unknown" && domain !in setOf("scene", "button", "input_button") -> "?"
        domain in setOf("scene", "script", "button", "input_button") && state != "on" -> "►"
        domain == "light" && on -> num("brightness")?.let { "${Math.round(it / 255 * 100).coerceAtLeast(1)}%" } ?: word("on")
        domain == "climate" -> listOfNotNull(num("current_temperature")?.let { short(it) + "°" }, if (state == "off") word("off") else num("temperature")?.let { "→ " + short(it) + "°" }).joinToString(" ").ifEmpty { word(state) }
        domain == "cover" && state == "open" -> num("current_position")?.takeIf { it < 100 }?.let { "${short(it)}%" } ?: word("open")
        domain == "sensor" -> (state.toDoubleOrNull()?.let(::short) ?: state) + attrs.optString("unit_of_measurement").let { if (it.isEmpty()) "" else if (it[0] in "%°") it else " $it" }
        domain == "binary_sensor" && kind in setOf("door", "window", "opening", "garage_door") -> word(if (on) "open" else "closed")
        domain == "media_player" && on -> attrs.optString("media_title").ifBlank { word("playing") }
        else -> word(state)
    }

    /** Lo que hace un toque. null = solo se mira. */
    val tap: Option? = when {
        offline -> null
        domain in setOf("light", "switch", "fan", "input_boolean", "humidifier", "siren", "automation") -> Option(if (on) tr("apagar", "turn off") else tr("encender", "turn on"), "", Casa.Call("homeassistant", "toggle"))
        domain == "scene" || domain == "script" -> Option(tr("activar", "activate"), "", Casa.Call(domain, "turn_on"))
        domain == "button" || domain == "input_button" -> Option(tr("pulsar", "press"), "", Casa.Call(domain, "press"))
        domain == "cover" -> if (state == "closed") Option(tr("abrir", "open"), "", Casa.Call("cover", "open_cover"), guarded) else if (state == "open") Option(tr("cerrar", "close"), "", Casa.Call("cover", "close_cover")) else Option(tr("detener", "stop"), "", Casa.Call("cover", "stop_cover"))
        domain == "lock" -> if (state == "locked") Option(tr("abrir la cerradura", "unlock"), "", Casa.Call("lock", "unlock"), true) else Option(tr("cerrar con llave", "lock"), "", Casa.Call("lock", "lock"))
        domain == "media_player" -> if (state == "off") Option(tr("encender", "turn on"), "", Casa.Call("media_player", "turn_on")) else Option(tr("pausa / seguir", "pause / play"), "", Casa.Call("media_player", "media_play_pause"))
        domain == "vacuum" -> if (on) Option(tr("a la base", "return to base"), "", Casa.Call("vacuum", "return_to_base")) else Option(tr("limpiar", "clean"), "", Casa.Call("vacuum", "start"))
        else -> null
    }

    /** Lo que ofrece el valor de la derecha. */
    val options: List<Option> = if (offline) emptyList() else when (domain) {
        "light" -> if (dimmable()) listOf(100, 75, 50, 25, 10).map { Option("$it%", tr("brillo", "brightness"), Casa.Call("light", "turn_on", mapOf("brightness_pct" to it))) } + Option(tr("apagar", "turn off"), "", Casa.Call("light", "turn_off")) else emptyList()
        "fan" -> if (attrs.has("percentage")) listOf(100, 66, 33).map { Option("$it%", tr("velocidad", "speed"), Casa.Call("fan", "set_percentage", mapOf("percentage" to it))) } + Option(tr("apagar", "turn off"), "", Casa.Call("fan", "turn_off")) else emptyList()
        "cover" -> listOf(Option(tr("abrir", "open"), "", Casa.Call("cover", "open_cover"), guarded), Option(tr("detener", "stop"), "", Casa.Call("cover", "stop_cover")), Option(tr("cerrar", "close"), "", Casa.Call("cover", "close_cover")))
        "climate" -> climate()
        "media_player" -> listOf(Option(tr("siguiente", "next"), "", Casa.Call("media_player", "media_next_track")), Option(tr("anterior", "previous"), "", Casa.Call("media_player", "media_previous_track")),
            Option(tr("más volumen", "volume up"), "", Casa.Call("media_player", "volume_up")), Option(tr("menos volumen", "volume down"), "", Casa.Call("media_player", "volume_down")), Option(tr("apagar", "turn off"), "", Casa.Call("media_player", "turn_off")))
        else -> emptyList()
    }

    private fun dimmable(): Boolean {
        val m = attrs.optJSONArray("supported_color_modes")?.strings() ?: return attrs.has("brightness")
        return m.any { it != "onoff" && it != "unknown" }
    }

    private fun climate(): List<Option> {
        val t = num("temperature"); val step = num("target_temp_step") ?: .5
        val lo = num("min_temp") ?: 7.0; val hi = num("max_temp") ?: 35.0
        fun to(v: Double) = Option(short(v) + "°", if (v > t!!) tr("más calor", "warmer") else tr("más fresco", "cooler"), Casa.Call("climate", "set_temperature", mapOf("temperature" to v)))
        val temps = if (t == null) emptyList() else listOf(t + 1, t + step, t - step, t - 1).distinct().filter { it in lo..hi }.map(::to)
        val modes = attrs.optJSONArray("hvac_modes")?.strings().orEmpty().filter { it != state }.map { Option(word(it), tr("modo", "mode"), Casa.Call("climate", "set_hvac_mode", mapOf("hvac_mode" to it))) }
        return temps + modes
    }

    companion object {
        /** En el orden en que se ofrecen al elegir. */
        val DOMAINS = listOf("light", "switch", "scene", "script", "climate", "cover", "lock", "media_player", "fan", "vacuum", "input_boolean",
            "button", "input_button", "humidifier", "siren", "automation", "sensor", "binary_sensor", "person", "alarm_control_panel", "weather")
        val KIND get() = if (spanish) KIND_ES else KIND_EN
        private val KIND_EN = mapOf("switch" to "switch", "climate" to "climate", "cover" to "cover", "media_player" to "media", "input_boolean" to "toggle", "input_button" to "button",
            "binary_sensor" to "sensor", "alarm_control_panel" to "alarm").let { m -> DOMAINS.associateWith { m[it] ?: it } }
        private val KIND_ES = mapOf("light" to "luz", "switch" to "enchufe", "scene" to "escena", "script" to "script", "climate" to "clima", "cover" to "persiana", "lock" to "cerradura",
            "media_player" to "audio", "fan" to "ventilador", "vacuum" to "aspiradora", "input_boolean" to "interruptor", "button" to "botón", "input_button" to "botón",
            "humidifier" to "humidificador", "siren" to "sirena", "automation" to "automatización", "sensor" to "sensor", "binary_sensor" to "sensor", "person" to "persona",
            "alarm_control_panel" to "alarma", "weather" to "tiempo")
        private val WORDS = mapOf("on" to "sí", "off" to "no", "open" to "abierta", "closed" to "cerrada", "opening" to "abriendo", "closing" to "cerrando", "locked" to "con llave",
            "unlocked" to "sin llave", "locking" to "cerrando", "unlocking" to "abriendo", "jammed" to "atascada", "home" to "en casa", "not_home" to "fuera", "playing" to "suena",
            "paused" to "en pausa", "idle" to "en espera", "standby" to "en espera", "docked" to "en su base", "cleaning" to "limpiando", "returning" to "volviendo", "heat" to "calor",
            "cool" to "frío", "heat_cool" to "calor y frío", "auto" to "auto", "dry" to "seco", "fan_only" to "ventilar", "disarmed" to "desarmada", "armed_home" to "armada en casa",
            "armed_away" to "armada", "armed_night" to "armada de noche", "triggered" to "¡sonando!", "sunny" to "sol", "cloudy" to "nublado", "partlycloudy" to "algo nublado",
            "rainy" to "lluvia", "clear-night" to "despejado", "unavailable" to "sin señal", "unknown" to "?")
        private val WORDS_EN = mapOf("not_home" to "away", "heat_cool" to "heat & cool", "fan_only" to "fan only", "armed_away" to "armed", "triggered" to "triggered!", "partlycloudy" to "partly cloudy",
            "clear-night" to "clear", "unavailable" to "no signal", "unknown" to "?")
        fun word(s: String) = (if (spanish) WORDS else WORDS_EN)[s] ?: s.replace('_', ' ')
        fun short(v: Double): String = Calc.format(Math.round(v * 10) / 10.0)
        fun of(o: JSONObject) = Thing(o.getString("entity_id"), o.optString("state", "unknown"), o.optJSONObject("attributes") ?: JSONObject())
    }
}
