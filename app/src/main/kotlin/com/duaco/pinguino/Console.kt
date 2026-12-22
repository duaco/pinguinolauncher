package com.duaco.pinguino

import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.PersistableBundle
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * La consola del cajón. Para agregar un comando: una línea en [Console.commands].
 * Como en el chat de un modelo, un símbolo abre su menú: / comandos, @ a quién, # ajustes del teléfono, ? la IA elegida, + memo.
 * Los comandos también funcionan sin la barra: "/t 10" = "t 10".
 */
/** fill: en vez de ejecutar, completa el texto de la consola. */
class Action(val title: String, val hint: String, val fill: String? = null, val run: () -> Unit = {})
/** choices: opciones que se ofrecen al escribir el argumento. */
class Command(val prefix: String, val help: String, val needsArg: Boolean = true, val choices: () -> List<String> = { emptyList() }, val build: (String) -> Action?)
/** Destino de "@": manda el texto a un servicio. */
class Target(val id: String, val help: String, val send: (String) -> Unit)

interface Shell {
    val ctx: Context
    val signals: Signals
    fun setTheme(id: String)
    fun openSettings()
    fun toggleTorch()
    fun startFocus(min: Int)
    fun noteAdded()
    fun showHelp()
    fun showHidden()
    fun setClock(id: String)
    fun setAi(id: String)
    fun house(t: Thing, o: Thing.Option)
}

class Console(private val sh: Shell) {
    private fun go(i: Intent) = runCatching { sh.ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { App.repo.toast("Ninguna app puede hacer eso") }
    private fun view(url: String) = go(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    private fun setting(a: String) = { go(Intent(a)); Unit }

    fun askAi(q: String) = Ai.main().open(sh.ctx, q)
    private fun web(q: String) = runCatching {
        sh.ctx.startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { view("https://www.google.com/search?q=" + Uri.encode(q)) }

    private fun enc(q: String) = Uri.encode(q)
    private fun copy(t: String, secret: Boolean = false) {
        val clip = ClipData.newPlainText("pingüino", t)
        if (secret) clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        sh.ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    }
    /** Un resultado: al tocarlo se copia. */
    private fun result(t: String) = Action(t, "copiar") { copy(t.removePrefix("= ")) }
    private fun nums(vararg n: Int) = { n.map { it.toString() } }
    private fun apps() = App.repo.visible.sortedByDescending { App.store.use(it.key) }.map { it.label }
    private fun app(q: String) = App.repo.search(q).firstOrNull()
    private fun media(name: String, f: android.media.session.MediaController.TransportControls.() -> Unit) = Action(name, "música") {
        sh.signals.media()?.let { it.ctl.transportControls.f() } ?: App.repo.toast("No hay nada sonando")
    }

    val commands: List<Command> = listOf(
        Command("?", "pregúntale a tu IA") { q -> Action(q, Ai.main().id) { askAi(q) } },
        Command("+", "agrega al memo") { q -> Action(q, "memo") { App.store.addNote(q); sh.noteAdded() } },
        // tiempo
        Command("t", "temporizador, minutos", choices = nums(5, 10, 15, 30)) { a -> a.toIntOrNull()?.takeIf { it in 1..1440 }?.let { m -> Action("$m min", "temporizador") {
            go(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, m * 60).putExtra(AlarmClock.EXTRA_SKIP_UI, true)) } } },
        Command("a", "alarma, ej. 7:30") { a -> parseTime(a)?.let { (h, m) -> Action("%d:%02d".format(h, m), "alarma") {
            go(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, h).putExtra(AlarmClock.EXTRA_MINUTES, m).putExtra(AlarmClock.EXTRA_SKIP_UI, true)) } } },
        Command("foco", "inmersión, minutos", choices = nums(10, 25, Wisdom.DIVE, 50)) { a -> a.toIntOrNull()?.takeIf { it in 1..600 }?.let { m -> Action("$m min", "foco") { sh.startFocus(m) } } },
        Command("evento", "dentista mañana 10:30") { a -> event(a) },
        Command("fecha", "cuánto falta, ej. 25/12", choices = { listOf("viernes", "navidad") }) { a -> val t = LocalDate.now()
            Tools.date(a, t)?.let { d -> result(Tools.until(d, t) + " · " + d.format(DateTimeFormatter.ofPattern("EEEE d MMM"))) } },
        Command("hora", "en otra ciudad", choices = { listOf("nueva york", "madrid", "tokio", "antártida") }) { a -> Tools.clock(a, ZonedDateTime.now())?.let { result(it) } },
        Command("habito", "marca el de hoy", false) { val d = LocalDate.now().toEpochDay(); val done = d in App.store.habitDays
            Action(App.store.habit, if (done) "desmarcar" else "hecho hoy") { App.store.habitDays = App.store.habitDays.let { if (done) it - d else it + d } } },
        // calcular
        Command("conv", "unidades, ej. 10 km a mi", choices = { listOf("10 km a mi", "70 kg a lb", "30 c a f", "2 tz a ml") }) { a -> Tools.convert(a)?.let { result("= $it") } },
        Command("clave", "contraseña segura", choices = nums(16, 20, 32)) { a -> a.toIntOrNull()?.takeIf { it in 8..64 }?.let { n -> Tools.password(n).let { p -> Action(p, "copiar") { copy(p, true) } } } },
        Command("elige", "decide: pizza, tacos") { a -> a.split(',').map { it.trim() }.filter { it.isNotEmpty() }.takeIf { it.size > 1 }?.let { o ->
            Action("elegir entre ${o.size}", "azar") { App.repo.toast("El pingüino elige: " + o.random()) } } },
        Command("dado", "tira un dado", false) { Action("tirar el dado", "azar") { App.repo.toast("Salió " + (1..6).random()) } },
        Command("moneda", "cara o cruz", false) { Action("lanzar la moneda", "azar") { App.repo.toast(listOf("Cara", "Cruz").random()) } },
        Command("cuenta", "letras y palabras") { a -> result("${a.length} letras, ${a.split(Regex("\\s+")).size} palabras") },
        Command("hex", "decimal ↔ hexadecimal") { a -> Tools.hex(a)?.let { result(it) } },
        Command("b64", "codifica o decodifica") { a -> Tools.base64(a)?.let { result(it) } },
        Command("uuid", "identificador nuevo", false) { result(java.util.UUID.randomUUID().toString()) },
        Command("ip", "la de este teléfono", false) { result(localIp() ?: "sin red") },
        // comunicar
        Command("tel", "marca un número") { n -> Action(n, "marcar") { go(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", n, null))) } },
        Command("wa", "mensaje de whatsapp") { q -> Action(q, "whatsapp") { view("https://wa.me/?text=" + enc(q)) } },
        Command("sms", "mensaje de texto") { q -> Action(q, "sms") { go(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).putExtra("sms_body", q)) } },
        Command("mail", "correo con ese asunto") { q -> Action(q, "correo") { go(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:?subject=" + enc(q)))) } },
        // buscar
        Command("g", "busca en la web") { q -> Action(q, "web") { web(q) } },
        Command("m", "busca en mapas") { q -> Action(q, "mapas") { view("geo:0,0?q=" + enc(q)) } },
        Command("ir", "navega a un lugar") { q -> Action(q, "navegar") { view("google.navigation:q=" + enc(q)) } },
        Command("yt", "busca en youtube") { q -> Action(q, "youtube") { view("https://www.youtube.com/results?search_query=" + enc(q)) } },
        // teléfono
        Command("luz", "linterna", false) { Action("linterna", "luz") { sh.toggleTorch() } },
        Command("foto", "abre la cámara", false) { Action("cámara", "foto") { go(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) } },
        Command("video", "graba un video", false) { Action("video", "cámara") { go(Intent(MediaStore.INTENT_ACTION_VIDEO_CAMERA)) } },
        Command("vol", "volumen de la música, %", choices = nums(0, 25, 50, 75, 100)) { a -> a.removeSuffix("%").toIntOrNull()?.takeIf { it in 0..100 }?.let { v -> Action("$v%", "volumen") {
            runCatching { sh.ctx.getSystemService(AudioManager::class.java).run { setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(getStreamMaxVolume(AudioManager.STREAM_MUSIC) * v / 100f), AudioManager.FLAG_SHOW_UI) } }
                .onFailure { App.repo.toast("El teléfono no lo permite ahora") } } } },
        Command("pausa", "pausa o sigue la música", false) { val on = sh.signals.media()?.playing == true; media(if (on) "pausar" else "seguir") { if (on) pause() else play() } },
        Command("sig", "siguiente canción", false) { media("siguiente") { skipToNext() } },
        Command("ant", "canción anterior", false) { media("anterior") { skipToPrevious() } },
        Command("info", "detalles de una app", choices = ::apps) { q -> app(q)?.let { e -> Action(e.label, "información") { App.repo.openInfo(e) } } },
        Command("quita", "desinstala una app", choices = ::apps) { q -> app(q)?.takeIf { it.shortcut == null }?.let { e -> Action(e.label, "desinstalar") {
            go(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", e.pkg, null)).putExtra(Intent.EXTRA_USER, e.user)) } } },
        Command("casa", "acciona un dispositivo", choices = { App.casa.states.values.filter { it.tap != null }.map { it.name } }) { a ->
            App.casa.states.values.mapNotNull { t -> matchScore(normalize(t.name), normalize(a))?.let { t to it } }.minByOrNull { it.second }?.first
                ?.let { t -> t.tap?.let { o -> Action("${t.name}: ${o.text}", "casa") { sh.house(t, o) } } } },
        // pingüino
        Command("tema", "cambia los colores", choices = { Theme.all.map { it.id } }) { a -> Theme.all.firstOrNull { it.id.startsWith(normalize(a)) }?.let { t -> Action(t.id, "tema") { sh.setTheme(t.id) } } },
        Command("reloj", "cambia la carátula", choices = { Clocks.all.map { it.id } }) { a -> Clocks.all.firstOrNull { it.id.startsWith(normalize(a)) }?.let { d -> Action(d.id, "reloj") { sh.setClock(d.id) } } },
        Command("ia", "quién responde a ?", choices = { Ai.all.map { it.id } }) { a -> Ai.all.firstOrNull { it.id.startsWith(normalize(a)) }?.let { i -> Action(i.id, "ia principal") { sh.setAi(i.id) } } },
        Command("wifi", "redes", false) { Action("wifi", "ajuste", run = setting(Settings.Panel.ACTION_WIFI)) },
        Command("bt", "bluetooth", false) { Action("bluetooth", "ajuste", run = setting(Settings.ACTION_BLUETOOTH_SETTINGS)) },
        Command("ocultas", "apps escondidas", false) { Action("apps ocultas", "pingüino") { sh.showHidden() } },
        Command("config", "ajustes de pingüino", false) { Action("configurar", "pingüino") { sh.openSettings() } },
        Command("ayuda", "todo lo que puedo hacer", false) { Action("comandos", "pingüino") { sh.showHelp() } },
    )

    /** La IA principal va primero; las demás siguen a mano. */
    val targets get() = Ai.all.sortedBy { it !== Ai.main() }.map { ai -> Target(ai.id, "pregunta") { ai.open(sh.ctx, it) } } + services
    private val services = listOf(
        Target("web", "busca en internet") { web(it) },
        Target("maps", "busca un lugar") { view("geo:0,0?q=" + enc(it)) },
        Target("youtube", "busca videos") { view("https://www.youtube.com/results?search_query=" + enc(it)) },
        Target("spotify", "busca música") { view("https://open.spotify.com/search/" + enc(it)) },
        Target("traductor", "traduce") { view("https://translate.google.com/?sl=auto&tl=${if (Locale.getDefault().language == "es") "en" else "es"}&text=" + enc(it)) },
        Target("wiki", "wikipedia") { view("https://es.wikipedia.org/w/index.php?search=" + enc(it)) },
        Target("imagenes", "busca imágenes") { view("https://www.google.com/search?udm=2&q=" + enc(it)) },
        Target("play", "busca apps") { view("https://play.google.com/store/search?c=apps&q=" + enc(it)) },
        Target("github", "busca código") { view("https://github.com/search?type=repositories&q=" + enc(it)) },
        Target("reddit", "busca opiniones") { view("https://www.reddit.com/search/?q=" + enc(it)) },
    )

    /** "#": atajos a los ajustes del teléfono. */
    val phone = listOf(
        "wifi" to Settings.Panel.ACTION_WIFI, "internet" to Settings.Panel.ACTION_INTERNET_CONNECTIVITY, "bluetooth" to Settings.ACTION_BLUETOOTH_SETTINGS,
        "sonido" to Settings.ACTION_SOUND_SETTINGS, "volumen" to Settings.Panel.ACTION_VOLUME, "pantalla" to Settings.ACTION_DISPLAY_SETTINGS,
        "bateria" to Intent.ACTION_POWER_USAGE_SUMMARY, "almacenamiento" to Settings.ACTION_INTERNAL_STORAGE_SETTINGS, "apps" to Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS,
        "no molestar" to "android.settings.ZEN_MODE_SETTINGS", "ubicacion" to Settings.ACTION_LOCATION_SOURCE_SETTINGS, "nfc" to Settings.ACTION_NFC_SETTINGS,
        "avion" to Settings.ACTION_AIRPLANE_MODE_SETTINGS, "vpn" to Settings.ACTION_VPN_SETTINGS, "privacidad" to Settings.ACTION_PRIVACY_SETTINGS, "seguridad" to Settings.ACTION_SECURITY_SETTINGS,
        "teclado" to Settings.ACTION_INPUT_METHOD_SETTINGS, "idioma" to Settings.ACTION_LOCALE_SETTINGS, "fecha" to Settings.ACTION_DATE_SETTINGS, "accesibilidad" to Settings.ACTION_ACCESSIBILITY_SETTINGS,
        "cuentas" to Settings.ACTION_SYNC_SETTINGS, "desarrollador" to Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, "acerca" to Settings.ACTION_DEVICE_INFO_SETTINGS, "todos" to Settings.ACTION_SETTINGS)

    private val starters = listOf("explícame fácil ", "resume en 5 puntos: ", "traduce al inglés: ", "ayúdame a responder: ", "dame ideas para ", "¿qué puedo cocinar con ")

    private fun event(a: String): Action {
        val e = Tools.event(a, LocalDate.now()); val day = e.day ?: LocalDate.now().let { if (e.time != null && e.time < LocalTime.now()) it.plusDays(1) else it }
        val whenText = listOfNotNull(Tools.until(day, LocalDate.now()), e.time?.let { "%d:%02d".format(it.hour, it.minute) }).joinToString(" ")
        return Action(e.title, whenText) {
            val from = day.atTime(e.time ?: LocalTime.MIDNIGHT).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            go(Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE, e.title)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, from).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, from + 3_600_000).putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, e.time == null))
        }
    }

    private fun localIp() = runCatching {
        java.net.NetworkInterface.getNetworkInterfaces().asSequence().filter { it.isUp && !it.isLoopback }.sortedBy { !it.name.startsWith("wlan") }
            .flatMap { it.inetAddresses.asSequence() }.firstOrNull { it is java.net.Inet4Address }?.hostAddress
    }.getOrNull()

    /** Órdenes explícitas: van antes que las apps. La primera es la mejor. */
    fun exact(raw: String): List<Action> {
        val q = raw.trimStart()
        return when (q.firstOrNull()) {
            null -> emptyList()
            '/' -> slash(q.drop(1))
            '@' -> mention(q.drop(1))
            '#' -> phone.filter { (n, _) -> hits(n, q.drop(1)) }.map { (n, a) -> Action("#$n", "ajuste", run = setting(a)) }
            '?' -> if (q.length > 1 && q.drop(1).isNotBlank()) typed(q) else starters.map { Action(it.trim() + "…", "", fill = "?$it") }
            '+' -> if (q.drop(1).isNotBlank()) typed(q) else App.store.notes.filter { !it.done }.take(5).map { n ->
                Action(n.text, "hecho") { App.store.notes = App.store.notes.map { if (it.text == n.text) Store.Note(it.text, true) else it }; App.repo.toast("Hecho: ${n.text}") } }
                .ifEmpty { listOf(Action("escribe una nota", "memo", fill = "+")) }
            else -> listOfNotNull(Calc.eval(q.trim())?.let { result("= $it") }, Tools.convert(q.trim())?.let { result("= $it") }) + typed(q)
        }
    }

    /** Título del menú abierto, para el rótulo de arriba. */
    fun menuName(raw: String) = when (raw.trimStart().firstOrNull()) { '/' -> "comandos"; '@' -> "enviar a"; '#' -> "ajustes del teléfono"; '?' -> Ai.main().id; '+' -> "memo"; else -> null }

    private fun hits(name: String, q: String) = normalize(q).let { n -> n.isEmpty() || normalize(name).split(' ').any { it.startsWith(n) } || n.length > 2 && n in normalize(name) }

    /** "tema lc" → sus opciones; "t 10" → la orden. */
    private fun typed(q: String): List<Action> {
        val out = ArrayList<Action>()
        for (c in commands) {
            val symbol = !c.prefix[0].isLetter()
            val arg = when {
                symbol && q.startsWith(c.prefix) -> q.removePrefix(c.prefix)
                !symbol && c.needsArg && q.startsWith(c.prefix + " ", true) -> q.substring(c.prefix.length)
                !c.needsArg && normalize(q) == c.prefix -> ""
                else -> continue
            }.trim()
            val own = if (c.needsArg && arg.isEmpty()) null else c.build(arg)
            val more = if (c.needsArg) c.choices().filter { arg.isEmpty() || hits(it, arg) }.take(8).mapNotNull(c.build) else emptyList()
            out += (listOfNotNull(own) + more).distinctBy { it.title }
        }
        return out
    }

    private fun slash(s: String): List<Action> {
        val word = normalize(s.substringBefore(' '))
        if (' ' in s) return typed(s).ifEmpty { commands.filter { it.prefix == word }.map { Action("/${it.prefix} …", it.help, fill = "/${it.prefix} ") } }
        return commands.filter { it.prefix[0].isLetter() }.mapNotNull { c ->
            val rank = when { word.isEmpty() -> 0; c.prefix == word -> 0; c.prefix.startsWith(word) -> 1; word.length > 2 && hits(c.help, word) -> 2; else -> return@mapNotNull null }
            rank to if (c.needsArg) Action("/${c.prefix}", c.help, fill = "/${c.prefix} ") else c.build("").let { b -> Action("/${c.prefix}", c.help) { b?.run?.invoke() } }
        }.sortedBy { it.first }.map { it.second }
    }

    private fun mention(s: String): List<Action> {
        fun id(e: Entry) = e.norm.replace(" ", "")
        val word = normalize(s.substringBefore(' ')); val text = s.substringAfter(' ', "").trim()
        val targets = targets
        val apps = App.repo.visible.filter { it.shortcut == null && targets.none { t -> t.id == id(it) } }
        if (' ' !in s) return targets.filter { hits(it.id, word) || word.length > 2 && hits(it.help, word) }.map { Action("@${it.id}", it.help, fill = "@${it.id} ") } +
            apps.filter { hits(it.label, word) || id(it).startsWith(word) }.sortedByDescending { App.store.use(it.key) }.take(if (word.isEmpty()) 12 else 8).map { Action("@${id(it)}", "enviar texto", fill = "@${id(it)} ") }
        targets.firstOrNull { it.id == word }?.let { t -> return listOf(if (text.isEmpty()) Action("@${t.id} …", t.help, fill = "@${t.id} ") else Action(text, t.id) { t.send(text) }) }
        val e = apps.firstOrNull { id(it) == word } ?: return emptyList()
        if (text.isEmpty()) return listOf(Action("abrir ${e.label}", "o escribe algo") { App.repo.launch(e, null) })
        return listOf(Action(text, "a ${e.label}") {
            runCatching { sh.ctx.startActivity(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).setPackage(e.pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                .onFailure { App.repo.toast("${e.label} no recibe texto") }
        })
    }

    /** Siempre disponibles, después de las apps. */
    fun fallback(raw: String): List<Action> {
        val q = raw.trim()
        if (q.length < 2 || !q[0].isLetterOrDigit() && q[0] != '¿') return emptyList()
        return listOf(Action(q, Ai.main().id) { askAi(q) }, Action(q, "web") { web(q) })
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
