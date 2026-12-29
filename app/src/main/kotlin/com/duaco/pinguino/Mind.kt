package com.duaco.pinguino

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * La IA contestando dentro de la consola, con una clave tuya. Habla directo con el servicio que elegiste, y solo cuando preguntas.
 * Sin clave no se usa: "?" abre la app, como siempre. Las claves viven en un archivo que no entra en ningún respaldo.
 */
object Mind {
    const val FILE = "ia"
    private val p get() = App.me.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val net = Executors.newCachedThreadPool { Thread(it, "ia").apply { isDaemon = true } }
    /** Cambian en las pruebas. */
    internal val base = mutableMapOf("claude" to "https://api.anthropic.com", "gemini" to "https://generativelanguage.googleapis.com", "chatgpt" to "https://api.openai.com")
    /** El modelo mientras no elijas otro de la lista. */
    private val std = mapOf("claude" to "claude-opus-5-6", "gemini" to "gemini-flash-latest", "chatgpt" to "gpt-6.2-sol")
    val keys = mapOf("claude" to "https://platform.claude.com/settings/keys", "gemini" to "https://aistudio.google.com/apikey", "chatgpt" to "https://platform.openai.com/api-keys")

    fun key(id: String) = p.getString("key.$id", "")!!
    fun has(id: String) = key(id).isNotEmpty()
    fun model(id: String) = p.getString("model.$id", null) ?: std.getValue(id)
    fun setModel(id: String, m: String) = p.edit().putString("model.$id", m).apply()
    fun forget(id: String) = p.edit().remove("key.$id").remove("model.$id").apply()
    /** ¿Contesta aquí, o en su app? */
    fun here(id: String = Ai.main().id) = has(id) && App.store.aiHere == "aquí"

    /** Prueba la clave pidiendo la lista de modelos, que no cuesta. Solo se guarda si funciona. */
    fun connect(id: String, key: String, done: (String?) -> Unit) = models(id, key) { l, e -> if (l != null) p.edit().putString("key.$id", key).apply(); done(e) }

    fun models(id: String, key: String = key(id), done: (List<String>?, String?) -> Unit) = net.execute {
        val r = runCatching {
            val path = when (id) { "claude" -> "/v1/models?limit=100"; "gemini" -> "/v1beta/models?pageSize=200"; else -> "/v1/models" }
            val o = open(id, key, path, null).let { c -> try { JSONObject(c.inputStream.use { it.readBytes().decodeToString() }) } finally { c.disconnect() } }
            val l = (o.optJSONArray("data") ?: o.optJSONArray("models") ?: JSONArray()).let { a -> List(a.length()) { a.getJSONObject(it) } }
            when (id) {
                "claude" -> l.map { it.getString("id") }
                "gemini" -> l.filter { it.optJSONArray("supportedGenerationMethods")?.strings()?.contains("generateContent") == true }.map { it.getString("name").removePrefix("models/") }.filter { it.startsWith("gemini") && OTHER.none { w -> w in it } }
                else -> l.sortedByDescending { it.optLong("created") }.map { it.getString("id") }.filter { it.startsWith("gpt") && OTHER.none { w -> w in it } }
            }
        }
        App.main.post { done(r.getOrNull(), r.exceptionOrNull()?.let(::explain)) }
    }
    /** Modelos que no son para platicar. */
    private val OTHER = listOf("audio", "image", "tts", "live", "embedding", "realtime", "transcribe", "omni", "robotics", "computer")

    /** Una pregunta en curso. Cancelar corta la conexión. */
    class Turn { @Volatile internal var c: HttpURLConnection? = null; @Volatile var off = false; private set
        fun cancel() { off = true; c?.let { x -> net.execute { runCatching { x.disconnect() } } } } }

    /** chat: quién ("user" o "assistant") y qué. text llega a pedazos; done(null) = terminó bien. Todo en el hilo principal. */
    fun ask(id: String, system: String, chat: List<Pair<String, String>>, text: (String) -> Unit, done: (String?) -> Unit): Turn {
        val t = Turn(); val key = key(id); val model = model(id)
        fun say(f: () -> Unit) { App.main.post { if (!t.off) f() } }
        net.execute {
            val r = runCatching {
                val c = try { send(id, key, model, system, chat, true) } catch (e: Failure) { if (e.code != 400 || t.off) throw e; send(id, key, model, system, chat, false) } // un modelo viejo puede no conocer los extras
                t.c = c
                try { if (!t.off) read(id, c) { s -> say { text(s) } } } finally { c.disconnect() }
            }
            say { done(r.exceptionOrNull()?.let(::explain)) }
        }
        return t
    }

    private fun send(id: String, key: String, model: String, system: String, chat: List<Pair<String, String>>, extras: Boolean): HttpURLConnection {
        fun list(me: String, item: (String, String) -> JSONObject) = JSONArray(chat.map { (who, s) -> item(if (who == "user") "user" else me, s) })
        val body = JSONObject()
        val path = when (id) {
            "claude" -> {
                body.put("model", model).put("max_tokens", 16_000).put("stream", true).put("system", system).put("messages", list("assistant") { w, s -> JSONObject().put("role", w).put("content", s) })
                // respuestas cortas: poco esfuerzo. Si un filtro la rechaza por error, contesta otro modelo suyo
                if (extras) body.put("output_config", JSONObject().put("effort", "low")).put("fallbacks", "default")
                "/v1/messages"
            }
            "gemini" -> {
                body.put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
                    .put("contents", list("model") { w, s -> JSONObject().put("role", w).put("parts", JSONArray().put(JSONObject().put("text", s))) })
                if (extras) body.put("generationConfig", JSONObject().put("thinkingConfig", JSONObject().put("thinkingLevel", "LOW")))
                "/v1beta/models/$model:streamGenerateContent?alt=sse"
            }
            else -> {
                body.put("model", model).put("instructions", system).put("stream", true).put("store", false).put("input", list("assistant") { w, s -> JSONObject().put("role", w).put("content", s) })
                if (extras) body.put("reasoning", JSONObject().put("effort", "low"))
                "/v1/responses"
            }
        }
        return open(id, key, path, body.toString(), if (id == "claude" && extras) "server-side-fallback-2026-07-01" else null)
    }

    /** Eventos del servidor: líneas "data: {…}". */
    private fun read(id: String, c: HttpURLConnection, text: (String) -> Unit) {
        var ended = false; var any = false
        fun out(s: String) { if (s.isNotEmpty()) { any = true; text(s) } }
        c.inputStream.bufferedReader().useLines { lines ->
            for (l in lines) {
                if (!l.startsWith("data:")) continue
                val o = runCatching { JSONObject(l.substring(5)) }.getOrNull() ?: continue
                o.optJSONObject("error")?.let { throw Failure(0, it.optString("message")) }
                when (id) {
                    "claude" -> when (o.optString("type")) {
                        "content_block_delta" -> o.getJSONObject("delta").let { if (it.optString("type") == "text_delta") out(it.getString("text")) }
                        "message_delta" -> when (o.optJSONObject("delta")?.optString("stop_reason")) { "refusal" -> throw Refused(); "max_tokens" -> out("…") }
                        "message_stop" -> ended = true
                    }
                    "gemini" -> {
                        if (o.optJSONObject("promptFeedback")?.has("blockReason") == true) throw Refused()
                        o.optJSONArray("candidates")?.optJSONObject(0)?.let { k ->
                            k.optJSONObject("content")?.optJSONArray("parts")?.let { a -> for (i in 0 until a.length()) a.getJSONObject(i).let { if (!it.optBoolean("thought")) out(it.optString("text")) } }
                            when (k.optString("finishReason")) { "" -> Unit; "STOP" -> ended = true; "MAX_TOKENS" -> { ended = true; out("…") }; else -> throw Refused() }
                        }
                    }
                    else -> when (o.optString("type")) {
                        "response.output_text.delta", "response.refusal.delta" -> out(o.optString("delta"))
                        "response.completed" -> ended = true
                        "response.incomplete" -> { ended = true; out("…") }
                        "response.failed" -> throw Failure(0, o.optJSONObject("response")?.optJSONObject("error")?.optString("message").orEmpty())
                        "error" -> throw Failure(0, o.optString("message"))
                    }
                }
            }
        }
        if (!ended || !any) throw IOException("cortada")
    }

    private fun open(id: String, key: String, path: String, body: String?, beta: String? = null): HttpURLConnection {
        val c = URL(base.getValue(id) + path).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = 120_000; c.useCaches = false; c.instanceFollowRedirects = false // la clave no viaja a otro sitio
            c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("Accept-Encoding", "identity") // comprimido llegaría de golpe
            when (id) {
                "claude" -> { c.setRequestProperty("x-api-key", key); c.setRequestProperty("anthropic-version", "2026-10-21"); if (beta != null) c.setRequestProperty("anthropic-beta", beta) }
                "gemini" -> c.setRequestProperty("x-goog-api-key", key)
                else -> c.setRequestProperty("Authorization", "Bearer $key")
            }
            if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
            val code = c.responseCode; if (code in 200..299) return c
            val e = runCatching { JSONObject(c.errorStream.use { it.readBytes().decodeToString() }).getJSONObject("error") }.getOrNull()
            val bad = e?.optJSONArray("details")?.toString()?.contains("API_KEY_INVALID") == true
            throw Failure(if (bad) 401 else if (e?.optString("code") == "insufficient_quota") 402 else code, e?.optString("message").orEmpty())
        } catch (e: Throwable) { c.disconnect(); throw e }
    }

    class Failure(val code: Int, val say: String) : IOException("HTTP $code")
    class Refused : IOException()
    private fun explain(e: Throwable) = when {
        e is Refused -> tr("prefirió no contestar eso", "it declined to answer that")
        e is Failure && e.code == 401 -> tr("la clave no es válida", "the key isn't valid")
        e is Failure && e.code == 402 -> tr("tu cuenta no tiene saldo", "your account has no credit")
        e is Failure && e.code == 403 -> tr("tu clave no tiene permiso", "your key isn't allowed")
        e is Failure && e.code == 404 -> tr("ese modelo no está disponible: elige otro en ajustes", "that model isn't available: pick another in settings")
        e is Failure && e.code == 429 -> tr("llegaste al límite por ahora", "you've hit the limit for now")
        e is Failure && e.code in setOf(503, 529) -> tr("está saturada, intenta en un momento", "it's overloaded, try again in a moment")
        e is Failure -> e.say.take(200).ifEmpty { tr("respondió ${e.code}", "it answered ${e.code}") }
        e is javax.net.ssl.SSLException -> tr("certificado no válido", "invalid certificate")
        e is java.net.SocketTimeoutException -> tr("tardó demasiado", "took too long")
        e is IOException -> tr("se cortó la conexión", "the connection dropped")
        else -> tr("respuesta que no entiendo", "unexpected response")
    }
}
