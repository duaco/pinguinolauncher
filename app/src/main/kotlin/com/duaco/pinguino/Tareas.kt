package com.duaco.pinguino

import android.widget.LinearLayout

/**
 * Una tarea de Tasker que autorizaste. about: qué hace, para que la IA sepa cuándo sirve. data: qué dato pide ("artista"), o vacío.
 * El dato le llega a la tarea como %par1.
 */
class Job(val name: String, val about: String = "", val data: String = "", val ai: Boolean = true) {
    fun copy(about: String = this.about, data: String = this.data, ai: Boolean = this.ai) = Job(name, about, data, ai)
}

/** El catálogo: solo estas se lanzan con /tarea, y solo las que tengan [Job.ai] se le cuentan a la IA. */
object Jobs {
    val on get() = Tasker.here && Tasker.allowed && App.store.jobs.isNotEmpty()

    /** "Música: jazz" → la tarea y su dato. Gana el nombre más largo, por si uno empieza igual que otro. */
    fun parse(s: String, colon: Boolean = false): Pair<Job, String>? {
        val a = s.trim()
        for (j in App.store.jobs.sortedByDescending { it.name.length }) {
            if (a.length < j.name.length || normalize(a.take(j.name.length)) != normalize(j.name)) continue
            val rest = a.drop(j.name.length)
            if (rest.isBlank() || rest.trimStart().startsWith(':') || !colon && rest[0] == ' ') return j to rest.trimStart().removePrefix(":").trim()
        }
        return null
    }

    /** ¿Puede la IA ofrecer esta orden? Las que no son tareas, sí; una tarea, solo si la autorizaste y escrita sin ambigüedad. */
    fun offers(order: String): Boolean {
        val word = normalize(order.trim().removePrefix("/").substringBefore(' '))
        return word !in WORDS || on && order.substringAfter(' ', "").let { parse(it, true) }?.first?.ai == true
    }
    val WORDS = setOf("tarea", "task")

    /** Lo que se le cuenta a la IA. */
    fun forAi(): String {
        val l = if (on) App.store.jobs.filter { it.ai } else emptyList(); if (l.isEmpty()) return ""
        val w = tr("tarea", "task")
        return tr("Tareas que la persona autorizó en Tasker. Se ofrecen igual: \"▶ /$w Nombre\", o \"▶ /$w Nombre: dato\" si pide un dato. Copia el nombre tal cual y no inventes otras:",
            "Tasks the person authorized in Tasker. Offer them the same way: \"▶ /$w Name\", or \"▶ /$w Name: value\" if it needs one. Copy the name exactly and don't make up others:") + "\n" +
            l.joinToString("\n") { "- ${it.name}" + (if (it.about.isEmpty()) "" else ": ${it.about}") + if (it.data.isEmpty()) "" else tr(" (dato: ${it.data})", " (value: ${it.data})") }
    }

    /** Lo que una tarea contesta: a la plática si está abierta; si no, al inicio. */
    fun answer(text: String) {
        val s = text.trim().take(2000); if (s.isEmpty()) return
        if (!ChatUi.hear(s)) { App.store.message = s.replace(Regex("\\s+"), " ").take(160); App.live?.get()?.refresh() }
    }
}

class JobsUi(private val ui: Ui, private val a: HomeActivity) {
    private lateinit var again: () -> Unit
    fun open() = a.sheets.page(tr("Tareas", "Tasks")) { c, redraw -> again = redraw; build(c) }

    private fun build(c: LinearLayout) {
        fun say(t: String) = c.addView(ui.tv(t, 13f, ui.t.dim).apply { maxLines = 9 }, lp(MATCH, WRAP, t = ui.dp(4), b = ui.dp(6)))
        fun head(t: String) = c.addView(ui.label(t, ui.t.accent), lp(MATCH, WRAP, t = ui.dp(20), b = ui.dp(4)))
        say(tr("elige qué tareas de tasker puedes lanzar con /tarea y cuáles puede ofrecerte tu ia. ella solo ve las que le permitas, y nada corre hasta que tocas el botón.",
            "choose which tasker tasks you can run with /task and which ones your ai may offer. it only sees the ones you let it, and nothing runs until you tap the button."))
        if (!Tasker.here) return say(tr("tasker no está instalado en este teléfono.", "tasker isn't installed on this phone."))
        if (!Tasker.allowed) return a.link(c, tr("correr sus tareas", "run its tasks"), tr("permitir", "allow"), true) { a.requestPermissions(arrayOf(Tasker.PERMISSION), HomeActivity.REQ_JOBS) }
        for (j in App.store.jobs) a.link(c, j.name, if (j.ai) tr("tú y la ia", "you and the ai") else tr("solo tú", "only you")) { edit(j.name) }
        a.link(c, tr("+ tarea", "+ task"), "", true) { Tasker.pick(a) { n -> add(n) } }
        if (Tasker.closed) say(tr("ojo: tasker no está aceptando órdenes. actívalo en tasker: preferencias → varios → permitir acceso externo.", "heads up: tasker isn't taking orders. turn it on in tasker: preferences → misc → allow external access."))
        head(tr("con datos", "with data"))
        say(tr("si la tarea necesita un dato, le llega en la variable %par1. ejemplo: /tarea música: jazz.", "if the task needs a value, it gets it in the variable %par1. example: /task music: jazz."))
        say(tr("para que conteste, termina la tarea en tasker con plugin → pingüino → contestar. sale en la plática si está abierta; si no, en el inicio.", "to get an answer back, end the task in tasker with plugin → pingüino → answer. it shows in the chat if it's open, or on your home screen."))
    }
    private fun job(n: String) = App.store.jobs.firstOrNull { it.name == n }
    private fun put(n: String, f: (Job) -> Job) { App.store.jobs = App.store.jobs.map { if (it.name == n) f(it) else it }; again() }
    private fun add(n: String) {
        if (App.store.jobs.any { normalize(it.name) == normalize(n) }) return App.repo.toast(tr("Ya está en la lista", "Already on the list"))
        App.store.jobs += Job(n); again()
        about(n) { data(n) }
    }
    private fun about(n: String, then: () -> Unit = {}) = a.ask(tr("¿Qué hace? Así tu IA sabe cuándo ofrecerla", "What does it do? So your AI knows when to offer it"), job(n)?.about.orEmpty()) { s -> put(n) { it.copy(about = s.trim().take(120)) }; then() }
    private fun data(n: String) = a.ask(tr("¿Qué dato pide? Ej. artista. Vacío = ninguno", "What value does it need? E.g. artist. Empty = none"), job(n)?.data.orEmpty()) { s -> put(n) { it.copy(data = s.trim().take(40)) } }
    private fun edit(n: String) {
        val j = job(n) ?: return
        a.menu(n, listOf(
            Sheets.Item(tr("probar", "try it"), hot = true) { a.task(j, "") },
            Sheets.Item(tr("qué hace", "what it does"), j.about.ifEmpty { tr("sin decir", "not set") }) { about(n) },
            Sheets.Item(tr("dato que pide", "value it needs"), j.data.ifEmpty { tr("ninguno", "none") }) { data(n) },
            Sheets.Item(tr("la ia puede ofrecerla", "the ai can offer it"), if (j.ai) tr("sí", "yes") else tr("no", "no")) { put(n) { it.copy(ai = !it.ai) } },
            Sheets.Item(tr("quitar", "remove"), tr("sigue en tasker", "stays in tasker"), hot = true) {
                val at = App.store.jobs.indexOfFirst { it.name == n }; val gone = job(n)
                if (gone != null) { App.store.jobs = App.store.jobs.filter { it.name != n }; again()
                    a.undoable(tr("quitaste $n", "removed $n")) { App.store.jobs = App.store.jobs.toMutableList().apply { add(at.coerceAtMost(size), gone) }; again() } }
            }))
    }
}
