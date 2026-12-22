package com.duaco.pinguino

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri

/** La IA que responde a "?". Para agregar otra: una línea en [all]. */
class Ai(val id: String, val name: String, val pkg: String, private val home: String, private val ask: String?, private val how: List<Way>) {
    /** Formas de pasarle la pregunta a su app, en orden de preferencia. */
    enum class Way { LINK, SHARE }

    /** Abre la app con la pregunta; si no está instalada, su web. Vacío = conversación nueva. */
    fun open(c: Context, q: String) {
        fun go(i: Intent) = runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        val link = Intent(Intent.ACTION_VIEW, Uri.parse(if (q.isBlank() || ask == null) home else ask + Uri.encode(q)))
        val launch = { c.packageManager.getLaunchIntentForPackage(pkg)?.let(::go) == true }
        // no hay forma documentada de pasarles texto a Gemini ni a la app de ChatGPT: la pregunta también queda copiada
        if (q.isNotBlank() && id != "claude") {
            c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("pregunta", q))
            App.repo.toast(tr("Pregunta copiada: si no aparece, pégala", "Question copied: paste it if it doesn't show up"))
        }
        if (q.isBlank() && id != "claude" && launch()) return
        for (w in how) if (go(when (w) {
                Way.LINK -> Intent(link).setPackage(pkg)
                Way.SHARE -> Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, q).setPackage(pkg)
            })) return
        if (!launch() && !go(link)) App.repo.toast(tr("No pude abrir $name", "Couldn't open $name"))
    }

    companion object {
        val all = listOf(
            Ai("claude", "Claude", "com.anthropic.claude", "https://claude.ai/new", "https://claude.ai/new?q=", listOf(Way.LINK)),
            Ai("gemini", "Gemini", "com.google.android.apps.bard", "https://gemini.google.com/app", null, listOf(Way.SHARE)),
            Ai("chatgpt", "ChatGPT", "com.openai.chatgpt", "https://chatgpt.com/", "https://chatgpt.com/?q=", listOf(Way.SHARE, Way.LINK)),
        )
        /** La elegida; si aún no eliges, la primera instalada (Gemini al final: suele venir de fábrica). */
        fun main(): Ai = all.firstOrNull { it.id == App.store.ai }
            ?: listOf("claude", "chatgpt", "gemini").map { id -> all.first { it.id == id } }.firstOrNull { a -> App.repo.all.any { it.pkg == a.pkg } } ?: all[0]
    }
}
