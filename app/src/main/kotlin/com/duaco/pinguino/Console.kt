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

/**
 * La consola del cajón. Para agregar un comando: una línea en [Console.commands].
 * Como en el chat de un modelo, un símbolo abre su menú: / comandos, @ a quién, # ajustes del teléfono, ? la IA elegida, + memo.
 * Los comandos también funcionan sin la barra: "/t 10" = "t 10".
 */
/** fill: en vez de ejecutar, completa el texto de la consola. */
class Action(val title: String, val hint: String, val fill: String? = null, val run: () -> Unit = {})
/** names: "español|english", o uno solo si es igual en ambos. choices: opciones que se ofrecen al escribir el argumento. */
class Command(names: String, val help: String, val needsArg: Boolean = true, val choices: () -> List<String> = { emptyList() }, val build: (String) -> Action?) {
    val prefix = names.split('|').let { if (spanish) it.first() else it.last() }
    /** El nombre en el otro idioma: funciona con la barra, pero no se anuncia. */
    val other = names.split('|').let { if (spanish) it.last() else it.first() }
}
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
        .onFailure { App.repo.toast(tr("Ninguna app puede hacer eso", "No app can do that")) }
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
    private fun result(t: String) = Action(t, tr("copiar", "copy")) { copy(t.removePrefix("= ")) }
    private fun nums(vararg n: Int) = { n.map { it.toString() } }
    private fun apps() = App.repo.visible.sortedByDescending { App.store.use(it.key) }.map { it.label }
    private fun app(q: String) = App.repo.search(q).firstOrNull()
    private fun media(name: String, f: android.media.session.MediaController.TransportControls.() -> Unit) = Action(name, tr("música", "music")) {
        sh.signals.media()?.let { it.ctl.transportControls.f() } ?: App.repo.toast(tr("No hay nada sonando", "Nothing is playing"))
    }

    val commands: List<Command> = listOf(
        Command("?", tr("pregúntale a tu IA", "ask your AI")) { q -> Action(q, Ai.main().id) { askAi(q) } },
        Command("+", tr("agrega al memo", "adds to the memo")) { q -> Action(q, "memo") { App.store.addNote(q); sh.noteAdded() } },
        // tiempo
        Command("t", tr("temporizador, minutos", "timer, minutes"), choices = nums(5, 10, 15, 30)) { a -> a.toIntOrNull()?.takeIf { it in 1..1440 }?.let { m -> Action("$m min", tr("temporizador", "timer")) {
            go(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, m * 60).putExtra(AlarmClock.EXTRA_SKIP_UI, true)) } } },
        Command("a", tr("alarma, ej. 7:30", "alarm, e.g. 7:30")) { a -> parseTime(a)?.let { (h, m) -> Action("%d:%02d".format(h, m), tr("alarma", "alarm")) {
            go(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, h).putExtra(AlarmClock.EXTRA_MINUTES, m).putExtra(AlarmClock.EXTRA_SKIP_UI, true)) } } },
        Command("foco|focus", tr("inmersión, minutos", "focus dive, minutes"), choices = nums(10, 25, Wisdom.DIVE, 50)) { a -> a.toIntOrNull()?.takeIf { it in 1..600 }?.let { m -> Action("$m min", shown("foco")) { sh.startFocus(m) } } },
        Command("evento|event", tr("dentista mañana 10:30", "dentist tomorrow 10:30")) { a -> event(a) },
        Command("fecha|date", tr("cuánto falta, ej. 25/12", "days until, e.g. 12/25"), choices = { listOf(tr("viernes", "friday"), tr("navidad", "christmas")) }) { a -> val t = LocalDate.now()
            Tools.date(a, t)?.let { d -> result(Tools.until(d, t) + " · " + d.format(DateTimeFormatter.ofPattern("EEEE d MMM", uiLocale))) } },
        Command("hora|time", tr("en otra ciudad", "in another city"), choices = { listOf(tr("nueva york", "new york"), "madrid", tr("tokio", "tokyo"), tr("antártida", "antarctica")) }) { a -> Tools.clock(a, ZonedDateTime.now())?.let { result(it) } },
        Command("habito|habit", tr("marca el de hoy", "mark today's"), false) { val d = LocalDate.now().toEpochDay(); val done = d in App.store.habitDays
            Action(App.store.habit, if (done) tr("desmarcar", "unmark") else tr("hecho hoy", "done today")) { App.store.habitDays = App.store.habitDays.let { if (done) it - d else it + d } } },
        // calcular
        Command("conv", tr("unidades, ej. 10 km a mi", "units, e.g. 10 km to mi"), choices = { listOf(tr("10 km a mi", "10 km to mi"), tr("70 kg a lb", "70 kg to lb"), tr("30 c a f", "30 c to f"), tr("2 tz a ml", "2 cups to ml")) }) { a -> Tools.convert(a)?.let { result("= $it") } },
        Command("clave|pass", tr("contraseña segura", "strong password"), choices = nums(16, 20, 32)) { a -> a.toIntOrNull()?.takeIf { it in 8..64 }?.let { n -> Tools.password(n).let { p -> Action(p, tr("copiar", "copy")) { copy(p, true) } } } },
        Command("elige|pick", tr("decide: pizza, tacos", "decides: pizza, tacos")) { a -> a.split(',').map { it.trim() }.filter { it.isNotEmpty() }.takeIf { it.size > 1 }?.let { o ->
            Action(tr("elegir entre ${o.size}", "choose from ${o.size}"), tr("azar", "random")) { App.repo.toast(tr("El pingüino elige: ", "The penguin picks: ") + o.random()) } } },
        Command("dado|dice", tr("tira un dado", "rolls a die"), false) { Action(tr("tirar el dado", "roll the die"), tr("azar", "random")) { App.repo.toast(tr("Salió ", "You got ") + (1..6).random()) } },
        Command("moneda|coin", tr("cara o cruz", "heads or tails"), false) { Action(tr("lanzar la moneda", "flip the coin"), tr("azar", "random")) { App.repo.toast(listOf(tr("Cara", "Heads"), tr("Cruz", "Tails")).random()) } },
        Command("cuenta|count", tr("letras y palabras", "characters and words")) { a -> result(a.split(Regex("\\s+")).size.let { w -> tr("${a.length} letras, $w palabras", "${a.length} characters, $w words") }) },
        Command("hex", tr("decimal ↔ hexadecimal", "decimal ↔ hexadecimal")) { a -> Tools.hex(a)?.let { result(it) } },
        Command("b64", tr("codifica o decodifica", "encodes or decodes")) { a -> Tools.base64(a)?.let { result(it) } },
        Command("uuid", tr("identificador nuevo", "new identifier"), false) { result(java.util.UUID.randomUUID().toString()) },
        Command("ip", tr("la de este teléfono", "this phone's address"), false) { result(localIp() ?: tr("sin red", "no network")) },
        // comunicar
        Command("tel", tr("marca un número", "dials a number")) { n -> Action(n, tr("marcar", "dial")) { go(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", n, null))) } },
        Command("wa", tr("mensaje de whatsapp", "whatsapp message")) { q -> Action(q, "whatsapp") { view("https://wa.me/?text=" + enc(q)) } },
        Command("sms", tr("mensaje de texto", "text message")) { q -> Action(q, "sms") { go(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).putExtra("sms_body", q)) } },
        Command("mail", tr("correo con ese asunto", "email with that subject")) { q -> Action(q, tr("correo", "email")) { go(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:?subject=" + enc(q)))) } },
        // buscar
        Command("g", tr("busca en la web", "searches the web")) { q -> Action(q, "web") { web(q) } },
        Command("m", tr("busca en mapas", "searches maps")) { q -> Action(q, tr("mapas", "maps")) { view("geo:0,0?q=" + enc(q)) } },
        Command("ir|go", tr("navega a un lugar", "navigates to a place")) { q -> Action(q, tr("navegar", "navigate")) { view("google.navigation:q=" + enc(q)) } },
        Command("yt", tr("busca en youtube", "searches youtube")) { q -> Action(q, "youtube") { view("https://www.youtube.com/results?search_query=" + enc(q)) } },
        // teléfono
        Command("luz|light", tr("linterna", "flashlight"), false) { Action(tr("linterna", "flashlight"), shown("luz")) { sh.toggleTorch() } },
        Command("foto|photo", tr("abre la cámara", "opens the camera"), false) { Action(tr("cámara", "camera"), tr("foto", "photo")) { go(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) } },
        Command("video", tr("graba un video", "records a video"), false) { Action("video", tr("cámara", "camera")) { go(Intent(MediaStore.INTENT_ACTION_VIDEO_CAMERA)) } },
        Command("vol", tr("volumen de la música, %", "music volume, %"), choices = nums(0, 25, 50, 75, 100)) { a -> a.removeSuffix("%").toIntOrNull()?.takeIf { it in 0..100 }?.let { v -> Action("$v%", tr("volumen", "volume")) {
            runCatching { sh.ctx.getSystemService(AudioManager::class.java).run { setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(getStreamMaxVolume(AudioManager.STREAM_MUSIC) * v / 100f), AudioManager.FLAG_SHOW_UI) } }
                .onFailure { App.repo.toast(tr("El teléfono no lo permite ahora", "The phone doesn't allow it right now")) } } } },
        Command("pausa|pause", tr("pausa o sigue la música", "pauses or resumes music"), false) { val on = sh.signals.media()?.playing == true; media(if (on) tr("pausar", "pause") else tr("seguir", "resume")) { if (on) pause() else play() } },
        Command("sig|next", tr("siguiente canción", "next song"), false) { media(tr("siguiente", "next")) { skipToNext() } },
        Command("ant|prev", tr("canción anterior", "previous song"), false) { media(tr("anterior", "previous")) { skipToPrevious() } },
        Command("info", tr("detalles de una app", "app details"), choices = ::apps) { q -> app(q)?.let { e -> Action(e.label, tr("información", "app info")) { App.repo.openInfo(e) } } },
        Command("quita|remove", tr("desinstala una app", "uninstalls an app"), choices = ::apps) { q -> app(q)?.takeIf { it.shortcut == null }?.let { e -> Action(e.label, tr("desinstalar", "uninstall")) {
            go(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", e.pkg, null)).putExtra(Intent.EXTRA_USER, e.user)) } } },
        Command("casa|home", tr("acciona un dispositivo", "controls a device"), choices = { App.casa.states.values.filter { it.tap != null }.map { it.name } }) { a ->
            App.casa.states.values.mapNotNull { t -> matchScore(normalize(t.name), normalize(a))?.let { t to it } }.minByOrNull { it.second }?.first
                ?.let { t -> t.tap?.let { o -> Action("${t.name}: ${o.text}", shown("casa")) { sh.house(t, o) } } } },
        // pingüino
        Command("tema|theme", tr("cambia los colores", "changes the colors"), choices = { Theme.all.map { shown(it.id) } }) { a -> Theme.all.firstOrNull { shown(it.id).startsWith(normalize(a)) }?.let { t -> Action(shown(t.id), tr("tema", "theme")) { sh.setTheme(t.id) } } },
        Command("reloj|clock", tr("cambia la carátula", "changes the clock face"), choices = { Clocks.all.map { shown(it.id) } }) { a -> Clocks.all.firstOrNull { shown(it.id).startsWith(normalize(a)) }?.let { d -> Action(shown(d.id), tr("reloj", "clock")) { sh.setClock(d.id) } } },
        Command("ia|ai", tr("quién responde a ?", "who answers ?"), choices = { Ai.all.map { it.id } }) { a -> Ai.all.firstOrNull { it.id.startsWith(normalize(a)) }?.let { i -> Action(i.id, tr("ia principal", "main ai")) { sh.setAi(i.id) } } },
        Command("wifi", tr("redes", "networks"), false) { Action("wifi", tr("ajuste", "setting"), run = setting(Settings.Panel.ACTION_WIFI)) },
        Command("bt", "bluetooth", false) { Action("bluetooth", tr("ajuste", "setting"), run = setting(Settings.ACTION_BLUETOOTH_SETTINGS)) },
        Command("ocultas|hidden", tr("apps escondidas", "apps you hid"), false) { Action(tr("apps ocultas", "hidden apps"), "pingüino") { sh.showHidden() } },
        Command("config", tr("ajustes de pingüino", "pingüino settings"), false) { Action(tr("configurar", "settings"), "pingüino") { sh.openSettings() } },
        Command("ayuda|help", tr("todo lo que puedo hacer", "everything I can do"), false) { Action(tr("comandos", "commands"), "pingüino") { sh.showHelp() } },
    )

    /** La IA principal va primero; las demás siguen a mano. */
    val targets get() = Ai.all.sortedBy { it !== Ai.main() }.map { ai -> Target(ai.id, tr("pregunta", "question")) { ai.open(sh.ctx, it) } } + services
    private val services = listOf(
        Target("web", tr("busca en internet", "searches the internet")) { web(it) },
        Target("maps", tr("busca un lugar", "finds a place")) { view("geo:0,0?q=" + enc(it)) },
        Target("youtube", tr("busca videos", "finds videos")) { view("https://www.youtube.com/results?search_query=" + enc(it)) },
        Target("spotify", tr("busca música", "finds music")) { view("https://open.spotify.com/search/" + enc(it)) },
        Target(tr("traductor", "translate"), tr("traduce", "translates")) { view("https://translate.google.com/?sl=auto&tl=${if (spanish) "en" else "es"}&text=" + enc(it)) },
        Target("wiki", "wikipedia") { view("https://${tr("es", "en")}.wikipedia.org/w/index.php?search=" + enc(it)) },
        Target(tr("imagenes", "images"), tr("busca imágenes", "finds images")) { view("https://www.google.com/search?udm=2&q=" + enc(it)) },
        Target("play", tr("busca apps", "finds apps")) { view("https://play.google.com/store/search?c=apps&q=" + enc(it)) },
        Target("github", tr("busca código", "finds code")) { view("https://github.com/search?type=repositories&q=" + enc(it)) },
        Target("reddit", tr("busca opiniones", "finds opinions")) { view("https://www.reddit.com/search/?q=" + enc(it)) },
    )

    /** "#": atajos a los ajustes del teléfono. */
    val phone = listOf(
        "wifi" to Settings.Panel.ACTION_WIFI, "internet" to Settings.Panel.ACTION_INTERNET_CONNECTIVITY, "bluetooth" to Settings.ACTION_BLUETOOTH_SETTINGS,
        tr("sonido", "sound") to Settings.ACTION_SOUND_SETTINGS, tr("volumen", "volume") to Settings.Panel.ACTION_VOLUME, tr("pantalla", "display") to Settings.ACTION_DISPLAY_SETTINGS,
        tr("bateria", "battery") to Intent.ACTION_POWER_USAGE_SUMMARY, tr("almacenamiento", "storage") to Settings.ACTION_INTERNAL_STORAGE_SETTINGS, "apps" to Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS,
        tr("no molestar", "do not disturb") to "android.settings.ZEN_MODE_SETTINGS", tr("ubicacion", "location") to Settings.ACTION_LOCATION_SOURCE_SETTINGS, "nfc" to Settings.ACTION_NFC_SETTINGS,
        tr("avion", "airplane mode") to Settings.ACTION_AIRPLANE_MODE_SETTINGS, "vpn" to Settings.ACTION_VPN_SETTINGS, tr("privacidad", "privacy") to Settings.ACTION_PRIVACY_SETTINGS, tr("seguridad", "security") to Settings.ACTION_SECURITY_SETTINGS,
        tr("teclado", "keyboard") to Settings.ACTION_INPUT_METHOD_SETTINGS, tr("idioma", "language") to Settings.ACTION_LOCALE_SETTINGS, tr("fecha", "date") to Settings.ACTION_DATE_SETTINGS, tr("accesibilidad", "accessibility") to Settings.ACTION_ACCESSIBILITY_SETTINGS,
        tr("cuentas", "accounts") to Settings.ACTION_SYNC_SETTINGS, tr("desarrollador", "developer") to Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, tr("acerca", "about") to Settings.ACTION_DEVICE_INFO_SETTINGS, tr("todos", "all") to Settings.ACTION_SETTINGS)

    private val starters = listOf(tr("explícame fácil ", "explain simply: "), tr("resume en 5 puntos: ", "summarize in 5 points: "), tr("traduce al inglés: ", "translate to Spanish: "), tr("ayúdame a responder: ", "help me reply: "), tr("dame ideas para ", "give me ideas for "), tr("¿qué puedo cocinar con ", "what can I cook with "))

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
            '#' -> phone.filter { (n, _) -> hits(n, q.drop(1)) }.map { (n, a) -> Action("#$n", tr("ajuste", "setting"), run = setting(a)) }
            '?' -> if (q.length > 1 && q.drop(1).isNotBlank()) typed(q) else starters.map { Action(it.trim() + "…", "", fill = "?$it") }
            '+' -> if (q.drop(1).isNotBlank()) typed(q) else App.store.notes.filter { !it.done }.take(5).map { n ->
                Action(n.text, tr("hecho", "done")) { App.store.notes = App.store.notes.map { if (it.text == n.text) Store.Note(it.text, true) else it }; App.repo.toast(tr("Hecho: ${n.text}", "Done: ${n.text}")) } }
                .ifEmpty { listOf(Action(tr("escribe una nota", "write a note"), "memo", fill = "+")) }
            else -> listOfNotNull(Calc.eval(q.trim())?.let { result("= $it") }, Tools.convert(q.trim())?.let { result("= $it") }) + typed(q)
        }
    }

    /** Título del menú abierto, para el rótulo de arriba. */
    fun menuName(raw: String) = when (raw.trimStart().firstOrNull()) { '/' -> tr("comandos", "commands"); '@' -> tr("enviar a", "send to"); '#' -> tr("ajustes del teléfono", "phone settings"); '?' -> Ai.main().id; '+' -> "memo"; else -> null }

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

    private fun slash(raw: String): List<Action> {
        val typedName = normalize(raw.substringBefore(' '))
        val s = commands.firstOrNull { it.other == typedName }?.takeIf { commands.none { c -> c.prefix == typedName } }?.let { it.prefix + raw.drop(raw.substringBefore(' ').length) } ?: raw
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
            apps.filter { hits(it.label, word) || id(it).startsWith(word) }.sortedByDescending { App.store.use(it.key) }.take(if (word.isEmpty()) 12 else 8).map { Action("@${id(it)}", tr("enviar texto", "send text"), fill = "@${id(it)} ") }
        targets.firstOrNull { it.id == word }?.let { t -> return listOf(if (text.isEmpty()) Action("@${t.id} …", t.help, fill = "@${t.id} ") else Action(text, t.id) { t.send(text) }) }
        val e = apps.firstOrNull { id(it) == word } ?: return emptyList()
        if (text.isEmpty()) return listOf(Action(tr("abrir ${e.label}", "open ${e.label}"), tr("o escribe algo", "or type something")) { App.repo.launch(e, null) })
        return listOf(Action(text, tr("a ${e.label}", "to ${e.label}")) {
            runCatching { sh.ctx.startActivity(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).setPackage(e.pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                .onFailure { App.repo.toast(tr("${e.label} no recibe texto", "${e.label} doesn't accept text")) }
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
