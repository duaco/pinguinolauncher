package com.duaco.pinguino

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.provider.Settings
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * Se actualiza desde la release "ultima" de GitHub, que solo contiene versiones que pasaron las pruebas.
 * Pide un archivo público y no manda ningún dato. Nada se instala sin que lo aceptes, y Android rechaza un APK con otra firma.
 */
class Updates(private val ctx: Context, private val base: String = BuildConfig.UPDATE_URL) {
    class Release(val code: Int, val name: String, val sha: String, val size: Long, val notes: String)
    /** Un problema que se puede contar tal cual. */
    class Problem(message: String) : IOException(message)

    private val net = Executors.newSingleThreadExecutor { Thread(it, "actualizar").apply { isDaemon = true } }
    var working = false; private set
    private var resume = false // esperando el permiso para instalar

    /** La versión nueva que ya se encontró, si la hay. */
    val found: Release? get() = runCatching { parse(App.store.updateFound) }.getOrNull()?.takeIf { it.code > BuildConfig.VERSION_CODE }

    /** Una vez al día, en silencio. */
    fun daily(done: () -> Unit) {
        val now = System.currentTimeMillis()
        if (App.store.autoUpdate != "sí" || now - App.store.updateChecked in 0 until DAY) return
        App.store.updateChecked = now - DAY + HOUR // si no hay red, se reintenta en una hora
        check { _, e -> if (e == null) done() }
    }

    fun check(done: (Release?, String?) -> Unit) = net.execute {
        val r = runCatching { fetch() }
        App.main.post {
            r.onSuccess { App.store.updateFound = it.second; App.store.updateChecked = System.currentTimeMillis() }
            done(found.takeIf { r.isSuccess }, r.exceptionOrNull()?.let(::explain))
        }
    }

    /** Descarga, comprueba e instala. Si falta el permiso, abre su pantalla y sigue al volver. */
    fun install(a: Activity, r: Release) {
        if (working) return
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            resume = true; App.repo.toast(tr("Permite instalar desde Pingüino y vuelve", "Allow installs from Pingüino, then come back"))
            runCatching { a.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName))) }
            return
        }
        resume = false; working = true
        App.repo.toast(tr("Descargando ${r.name}…", "Downloading ${r.name}…"))
        net.execute {
            val e = runCatching { val f = download(r); try { inspect(f, r); commit(f) } finally { f.delete() } }.exceptionOrNull()
            App.main.post { working = false; if (e != null) App.repo.toast(tr("No se actualizó: ", "Not updated: ") + explain(e)) }
        }
    }
    fun resumed(a: Activity) { if (resume) { resume = false; if (ctx.packageManager.canRequestPackageInstalls()) found?.let { install(a, it) } } }

    // ── lo que sigue corre fuera del hilo principal ──
    fun fetch(): Pair<Release, String> = open("version.json") { it.readBytes().decodeToString() }.let { parse(it) to it }

    fun download(r: Release): File {
        val f = File(ctx.cacheDir, "nueva.apk"); val sum = MessageDigest.getInstance("SHA-256")
        open("pinguino.apk") { i -> f.outputStream().use { o ->
            val b = ByteArray(32_768); var total = 0L
            while (true) { val n = i.read(b); if (n < 0) break; total += n; if (total > MAX) throw Problem(tr("archivo demasiado grande", "file too large")); sum.update(b, 0, n); o.write(b, 0, n) }
        } }
        if (sum.digest().joinToString("") { "%02x".format(it) } != r.sha) { f.delete(); throw Problem(tr("la descarga llegó incompleta, intenta otra vez", "incomplete download, try again")) }
        return f
    }

    private fun inspect(f: File, r: Release) {
        val i = ctx.packageManager.getPackageArchiveInfo(f.path, 0)
        if (i?.packageName != ctx.packageName || i.longVersionCode != r.code.toLong()) throw Problem(tr("el archivo no es el esperado", "unexpected file"))
    }

    private fun commit(f: File) {
        val pi = ctx.packageManager.packageInstaller
        pi.mySessions.forEach { runCatching { pi.abandonSession(it.sessionId) } }
        val p = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName); setSize(f.length())
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED) // ya dijiste que sí; Android confirma al menos la primera vez
        }
        pi.openSession(pi.createSession(p)).use { s ->
            s.openWrite("pinguino", 0, f.length()).use { o -> f.inputStream().use { it.copyTo(o) }; s.fsync(o) }
            // mutable: Android le agrega el resultado
            s.commit(PendingIntent.getBroadcast(ctx, 2, Intent(ctx, UpdateReceiver::class.java), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT).intentSender)
        }
    }

    private fun <T> open(file: String, use: (java.io.InputStream) -> T): T {
        val c = URL(base + file).openConnection() as HttpURLConnection
        try { c.connectTimeout = 8000; c.readTimeout = 20_000; c.useCaches = false; return c.inputStream.use(use) } finally { c.disconnect() }
    }

    companion object {
        private const val HOUR = 3_600_000L; private const val DAY = 24 * HOUR; private const val MAX = 50_000_000L
        fun parse(s: String) = JSONObject(s).let { Release(it.getInt("code"), it.getString("name"), it.getString("sha256").lowercase(), it.optLong("size"), it.optString("notes")) }
        fun explain(e: Throwable) = when (e) {
            is Problem -> e.message!!
            is FileNotFoundException -> tr("aún no hay una versión publicada", "no published version yet")
            is IOException -> tr("sin conexión con GitHub", "can't reach GitHub")
            else -> tr("respuesta que no entiendo", "unexpected response")
        }
    }
}

/** Lo que responde el instalador de Android. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)?.let { runCatching { c.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> Unit // listo, o dijiste que no
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> App.repo.toast(tr("La versión nueva tiene otra firma: no se instaló", "The new version has a different signature: not installed"))
            else -> App.repo.toast(tr("Android no la instaló: ", "Android didn't install it: ") + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty())
        }
    }
}

/**
 * Al reemplazar la app, Android a veces alcanza a abrir otro launcher en el hueco.
 * Si Pingüino estaba en pantalla, vuelve; si estabas en otra app, no interrumpe.
 */
class ReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_MY_PACKAGE_REPLACED || App.store.onTop != "sí") return
        if (!c.getSystemService(android.app.role.RoleManager::class.java).isRoleHeld(android.app.role.RoleManager.ROLE_HOME)) return
        runCatching { c.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setClass(c, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
