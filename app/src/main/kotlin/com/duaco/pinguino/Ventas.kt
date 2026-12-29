package com.duaco.pinguino

import android.content.Context
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.Executors

/** Lo vendido en un periodo, tal como lo resume el servidor. */
class Sales(val from: String, val to: String, o: JSONObject) {
    class Line(val name: String, val amount: Double, val count: Double)
    private val k = o.getJSONObject("kpis")
    val total = k.getDouble("total"); val orders = k.optInt("orders"); val average = k.optDouble("avgTicket", 0.0); val items = k.optDouble("items", 0.0)
    /** hora local → venta */
    val hours: Map<Int, Double> = o.list("byHour").associate { it.getInt("hour") to it.getDouble("total") }
    /** fecha → venta */
    val days: List<Pair<String, Double>> = o.list("byDay").map { it.getString("date") to it.getDouble("total") }
    val payments = o.list("payments").map { Line(it.optString("name"), it.optDouble("amount", 0.0), it.optDouble("count", 0.0)) }.sortedByDescending { it.amount }
    val top = o.list("topRevenue").map { Line(it.optString("name"), it.optDouble("revenue", 0.0), it.optDouble("qty", 0.0)) }
    val spent = o.optDouble("expensesTotal", 0.0); val spentCount = o.optInt("expensesCount")

    /** Lo que se llevaba vendido a cierta hora: la hora en curso cuenta en proporción. */
    fun until(t: LocalTime) = hours.entries.sumOf { (h, v) -> if (h < t.hour) v else if (h == t.hour) v * t.minute / 60 else 0.0 }

    private companion object { fun JSONObject.list(k: String) = optJSONArray(k)?.let { a -> List(a.length()) { a.getJSONObject(it) } }.orEmpty() }
}

/**
 * Las ventas de tu punto de venta. Solo lee, solo habla con la dirección que configures y solo mientras miras el panel.
 * La contraseña se usa una vez y no se guarda: queda el pase que entrega el servidor, en un archivo que no entra en ningún respaldo.
 */
class Ventas(ctx: Context) {
    private val p = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val net = Executors.newSingleThreadExecutor { Thread(it, "ventas").apply { isDaemon = true } }
    private val talk = Executors.newSingleThreadExecutor { Thread(it, "preguntas").apply { isDaemon = true } } // una respuesta puede tardar minutos
    private fun get(k: String) = p.getString(k, "")!!

    val url get() = get("url")
    val who get() = get("who")
    val ready get() = url.isNotEmpty()
    /** Minutos entre consultas. */
    var every: Int get() = p.getInt("every", 5); set(v) = p.edit().putInt("every", v).apply()
    var hidden: Boolean get() = p.getBoolean("hidden", false); set(v) { p.edit().putBoolean("hidden", v).apply(); changed() }

    /** Lo de hoy y lo del mismo día de la semana pasada. Se guardan: sin red se ve lo último, con su hora. */
    val today: Sales? get() = kept("today", day())
    val before: Sales? get() = kept("before", day().minusDays(7))
    var at: Long get() = p.getLong("at", 0); private set(v) = p.edit().putLong("at", v).apply()
    var problem: String? = null; private set
    /** El pase ya no se puede renovar: cambió la contraseña o el usuario. */
    var expired = false; private set
    var loading = false; private set
    private var tried = 0L
    private var memo = HashMap<String, Pair<String, Sales?>>()
    private fun kept(k: String, d: LocalDate): Sales? {
        val raw = get(k); val m = memo[k]
        val s = if (m?.first == raw) m.second else runCatching { JSONObject(raw).let { Sales(it.getString("d"), it.getString("d"), it.getJSONObject("r")) } }.getOrNull().also { memo[k] = raw to it }
        return s?.takeIf { it.from == d.toString() }
    }

    private val listeners = LinkedHashSet<() -> Unit>()
    fun listen(l: () -> Unit) { listeners += l }
    fun unlisten(l: () -> Unit) { listeners -= l }
    private fun changed() = listeners.toList().forEach { it() }

    /** done(null) = conectado. */
    fun connect(url: String, user: String, password: String, done: (String?) -> Unit) = work(net, {
        val (body, pass) = call(url, "/api/auth/login", JSONObject().put("login", user).put("password", password), "")
        val o = JSONObject(body)
        forgetQuietly()
        p.edit().putString("url", url).putInt("uid", o.getInt("uid")).putString("session", o.optString("session_id")).putString("refresh", o.optString("refresh_token"))
            .putString("pass", pass).putString("who", o.optJSONObject("user")?.optString("name").orEmpty()).commit()
    }) { r -> if (r.isSuccess) { problem = null; expired = false; tried = 0 }; done(r.exceptionOrNull()?.let { if (it is Failure && it.code == 401) tr("usuario o contraseña incorrectos", "wrong user or password") else explain(it) }); changed(); refresh() }

    private fun forgetQuietly() { val e = every; val h = hidden; p.edit().clear().putInt("every", e).putBoolean("hidden", h).commit() }
    fun forget() { forgetQuietly(); memo.clear(); problem = null; changed() }

    /** Consulta si ya toca; force = ahora mismo. */
    fun refresh(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!ready || loading) return
        if (!force && (now - tried in 0 until RETRY || problem == null && today != null && now - at in 0 until every * 60_000L)) return
        loading = true; tried = now; changed()
        val u = url; val d = day(); val old = d.minusDays(7); val need = before == null
        work(net, {
            val t = dashboard(d, d)
            // el día pasado ya no cambia: se pide una sola vez, y si falla no estorba
            t to if (need) runCatching { dashboard(old, old) }.getOrNull() else null
        }) { r ->
            loading = false
            if (u == url) r.onSuccess { (t, b) ->
                val e = p.edit().putString("today", JSONObject().put("d", d.toString()).put("r", t).toString())
                if (b != null) e.putString("before", JSONObject().put("d", old.toString()).put("r", b).toString())
                e.apply(); at = System.currentTimeMillis(); problem = null; expired = false
            }.onFailure { problem = explain(it); expired = it is Expired }
            changed()
        }
    }

    fun range(from: LocalDate, to: LocalDate, done: (Sales?, String?) -> Unit) = work(net, { Sales(from.toString(), to.toString(), dashboard(from, to)) }) { done(it.getOrNull(), it.exceptionOrNull()?.let(::explain)) }

    /** Lo que el servidor cree que hay que revisar: título y detalle. */
    fun health(done: (List<Pair<String, String>>?) -> Unit) = work(net, {
        JSONObject(send("/api/salud", null)).optJSONArray("issues").let { a -> List(a?.length() ?: 0) { a!!.getJSONObject(it).let { i -> i.optString("title") to i.optString("detail") } } }
    }) { done(it.getOrNull()) }

    /** chat: quién habla ("user" o "assistant") y qué dijo. Contesta el asistente del punto de venta, que solo puede leer. */
    fun ask(chat: List<Pair<String, String>>, done: (String?, String?) -> Unit) = work(talk, {
        JSONObject(send("/api/asistente", JSONObject().put("messages", JSONArray(chat.takeLast(9).map { JSONObject().put("role", it.first).put("content", it.second) })), 300_000)).getString("reply")
    }) { done(it.getOrNull()?.let(::plain), it.exceptionOrNull()?.let(::explain)) }

    // ── lo que sigue corre fuera del hilo principal ──
    private fun dashboard(from: LocalDate, to: LocalDate) =
        JSONObject(send("/api/reportes", JSONObject().put("action", "dashboard").put("params", JSONObject().put("date_from", from.toString()).put("date_to", to.toString())))).getJSONObject("result").also { Sales("", "", it) } // si no se entiende, falla aquí

    /** Manda con el pase guardado; si caducó, lo renueva una vez. */
    private fun send(path: String, body: JSONObject?, wait: Int = 60_000): String = try { call(url, path, body, get("pass"), wait).first }
        catch (e: Failure) { if (e.code != 401) throw e; renew(); call(url, path, body, get("pass"), wait).first }

    @Synchronized private fun renew() {
        val (body, pass) = call(url, "/api/auth/refresh", JSONObject().put("session_id", get("session")).put("refresh_token", get("refresh")).put("uid", p.getInt("uid", 0)), "")
        val o = JSONObject(body)
        if (!o.optBoolean("ok")) throw if (o.optString("reason") in setOf("sin_conexion", "error")) Failure(503) else Expired()
        if (pass.isEmpty()) throw Failure(503)
        p.edit().putString("session", o.optString("session_id")).putString("pass", pass).commit()
    }

    private fun <T> work(on: java.util.concurrent.Executor, job: () -> T, done: (Result<T>) -> Unit) = on.execute { val r = runCatching(job); App.main.post { done(r) } }

    class Failure(val code: Int, message: String = "HTTP $code") : IOException(message)
    class Expired : IOException()

    companion object {
        const val FILE = "ventas"
        private const val PASS = "dlr_access"
        private const val RETRY = 60_000L
        /** El servidor corta los días en hora de México, estés donde estés. */
        private val zone = ZoneId.of("America/Mexico_City")
        fun day(): LocalDate = LocalDate.now(zone)
        fun time(): LocalTime = LocalTime.now(zone)
        private val format = java.text.DecimalFormat("#,##0", java.text.DecimalFormatSymbols(java.util.Locale.US))
        fun money(v: Double) = (if (v < 0) "-$" else "$") + format.format(Math.abs(v))
        fun count(v: Double): String = format.format(v)

        /** Respuesta y pase nuevo, si vino uno. body null = GET. */
        private fun call(base: String, path: String, body: JSONObject?, pass: String, wait: Int = 60_000): Pair<String, String> {
            val c = URL(base + path).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 8000; c.readTimeout = wait; c.useCaches = false
                c.instanceFollowRedirects = false // el pase no viaja a otro sitio
                if (pass.isNotEmpty()) c.setRequestProperty("Cookie", "$PASS=$pass")
                if (body != null) { c.requestMethod = "POST"; c.setRequestProperty("Content-Type", "application/json"); c.doOutput = true; c.outputStream.use { it.write(body.toString().toByteArray()) } }
                val code = c.responseCode
                if (code !in 200..299) throw Failure(code)
                val fresh = c.headerFields.entries.filter { it.key.equals("Set-Cookie", true) }.flatMap { it.value }.firstOrNull { it.startsWith("$PASS=") }?.substringAfter('=')?.substringBefore(';').orEmpty()
                return c.inputStream.use { it.readBytes().decodeToString() } to fresh
            } finally { c.disconnect() }
        }

        /** Sin las marcas de formato, que en la consola estorban. */
        fun plain(s: String) = s.replace(Regex("\\*\\*|__|`"), "").replace(Regex("(?m)^#+\\s*"), "").replace(Regex("(?m)^\\s*[*-] "), "· ").trim()

        fun explain(e: Throwable) = when {
            e is Expired -> tr("vuelve a iniciar sesión", "sign in again")
            e is Failure && e.code == 503 -> tr("odoo no responde", "odoo isn't responding")
            e is Failure && (e.code == 404 || e.code in 300..399) -> tr("ahí no está tu punto de venta", "your point of sale isn't there")
            e is Failure -> tr("tu servidor respondió ${e.code}", "your server answered ${e.code}")
            e is javax.net.ssl.SSLException -> tr("certificado no válido", "invalid certificate")
            e is java.net.SocketTimeoutException -> tr("tardó demasiado", "took too long")
            e is IOException -> tr("no llego a tu servidor", "can't reach your server")
            e is JSONException -> tr("ahí no está tu punto de venta", "your point of sale isn't there")
            else -> tr("respuesta que no entiendo", "unexpected response")
        }
    }
}
