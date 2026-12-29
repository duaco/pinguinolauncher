package com.duaco.pinguino

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.drawable.Drawable
import android.os.UserHandle
import android.os.UserManager
import android.provider.MediaStore
import android.view.View
import android.widget.Toast
import java.time.LocalTime
import java.util.concurrent.Executors

/** Una app (o un atajo fijado, si shortcutId != null). */
class Entry(
    val key: String, val original: String, val pkg: String, val user: UserHandle,
    val info: LauncherActivityInfo? = null, val shortcut: ShortcutInfo? = null, custom: String? = null,
    /** Un atajo tuyo: qué hace, según [Acts]. */
    val act: String? = null,
) {
    val label = custom ?: original
    val norm = normalize(label)
    val normOriginal = normalize(original)
    val section = sectionOf(norm)
}

class Repo(private val ctx: Context) {
    private val la = ctx.getSystemService(LauncherApps::class.java)
    private val um = ctx.getSystemService(UserManager::class.java)
    val io = Executors.newSingleThreadExecutor()
    private val listeners = LinkedHashSet<() -> Unit>()

    /** Todas, ordenadas por nombre, incluidas las ocultas. */
    var all: List<Entry> = emptyList(); private set
    var visible: List<Entry> = emptyList(); private set
    var sections: List<Char> = emptyList(); private set
    var loaded = false; private set

    fun listen(l: () -> Unit) { listeners += l }
    fun unlisten(l: () -> Unit) { listeners -= l }
    private fun notifyAll_() = listeners.toList().forEach { it() }

    fun start() {
        la.registerCallback(object : LauncherApps.Callback() {
            override fun onPackageRemoved(p: String, u: UserHandle) = reload()
            override fun onPackageAdded(p: String, u: UserHandle) = reload()
            override fun onPackageChanged(p: String, u: UserHandle) = reload()
            override fun onPackagesAvailable(p: Array<String>, u: UserHandle, r: Boolean) = reload()
            override fun onPackagesUnavailable(p: Array<String>, u: UserHandle, r: Boolean) = reload()
            override fun onShortcutsChanged(p: String, s: MutableList<ShortcutInfo>, u: UserHandle) { if (p != ctx.packageName) reload() } // los nuestros los publica reload(): sería un ciclo
        }, App.main)
        reload()
    }

    /** Cuántas veces se ha leído la lista. */
    @Volatile var reloads = 0; private set
    fun reload() = io.execute {
        reloads++
        val list = ArrayList<Entry>()
        for (user in la.profiles) {
            val serial = um.getSerialNumberForUser(user)
            runCatching {
                for (a in la.getActivityList(null, user)) {
                    if (a.componentName.className == HomeActivity::class.java.name) continue
                    val key = a.componentName.flattenToShortString() + "#" + serial
                    list += Entry(key, a.label.toString(), a.componentName.packageName, user, info = a, custom = App.store.customName(key))
                }
            }
            runCatching {
                if (la.hasShortcutHostPermission()) for (s in pinned(null, user)) {
                    val key = "s:${s.`package`}/${s.id}#$serial"
                    list += Entry(key, (s.shortLabel ?: s.id).toString(), s.`package`, user, shortcut = s, custom = App.store.customName(key))
                }
            }
        }
        for (m in App.store.mine) { val key = "a:${m.id}"; list += Entry(key, m.name, ctx.packageName, android.os.Process.myUserHandle(), custom = App.store.customName(key), act = m.act) }
        Acts.publish()
        list.sortWith(compareBy({ it.section == '#' }, { it.norm }))
        App.main.post { all = list; loaded = true; refilter() }
    }

    private fun pinned(pkg: String?, user: UserHandle) = la.getShortcuts(
        LauncherApps.ShortcutQuery().setPackage(pkg).setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED), user).orEmpty()

    fun refilter() {
        val hidden = App.store.hidden
        visible = all.filter { it.key !in hidden }
        sections = visible.map { it.section }.distinct()
        if (App.store.favs == null && loaded) App.store.favs = guessFavs()
        notifyAll_()
    }

    fun byKey(key: String) = all.firstOrNull { it.key == key }
    fun favs() = App.store.favs.orEmpty().mapNotNull(::byKey)

    /** Las más usadas, primero. */
    fun ofSection(c: Char): List<Entry> =
        if (c == STAR) visible.filter { App.store.use(it.key) > 0 }.sortedByDescending { App.store.use(it.key) }.take(10)
            .ifEmpty { favs() }
        else visible.filter { it.section == c }.sortedByDescending { App.store.use(it.key) } // orden estable: a igual uso, alfabético

    fun search(q: String): List<Entry> {
        val n = normalize(q)
        return visible.mapNotNull { e ->
            val s = listOfNotNull(matchScore(e.norm, n), matchScore(e.normOriginal, n)).minOrNull() ?: return@mapNotNull null
            e to s
        }.sortedWith(compareBy<Pair<Entry, Int>> { it.second }.thenByDescending { App.store.use(it.first.key) }).map { it.first }
    }

    private fun guessFavs(): List<String> {
        val pm = ctx.packageManager
        fun pkgOf(i: Intent) = pm.resolveActivity(i, 0)?.activityInfo?.packageName?.takeIf { it != "android" }
        val wanted = listOfNotNull(
            pkgOf(Intent(Intent.ACTION_DIAL)), "com.whatsapp",
            pkgOf(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING)),
            pkgOf(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)),
            pkgOf(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.com"))),
            Ai.main().pkg, "com.spotify.music", "com.sec.android.gallery3d", "com.google.android.gm", "com.google.android.apps.maps")
        return wanted.distinct().mapNotNull { p -> visible.firstOrNull { it.pkg == p }?.key }.take(6)
            .ifEmpty { visible.take(5).map { it.key } }
    }

    fun launch(e: Entry, from: View?) {
        val opts = from?.let { ActivityOptions.makeScaleUpAnimation(it, 0, 0, it.width, it.height).toBundle() }
        if (e.act != null) { App.live?.get()?.let { Acts.run(e.act, it) }; return App.store.recordLaunch(e.key, LocalTime.now().hour) }
        try {
            if (e.shortcut != null) la.startShortcut(e.pkg, e.shortcut.id, null, opts, e.user)
            else la.startMainActivity(e.info!!.componentName, e.user, null, opts)
            App.store.recordLaunch(e.key, LocalTime.now().hour)
        } catch (x: Exception) { toast(tr("No se pudo abrir ${e.label}", "Couldn't open ${e.label}")) }
    }

    fun openInfo(e: Entry) {
        runCatching { la.startAppDetailsActivity(e.info?.componentName ?: ComponentName(e.pkg, e.pkg), e.user, null, null) }
    }

    fun shortcutsOf(e: Entry): List<ShortcutInfo> = runCatching {
        if (e.info == null || !la.hasShortcutHostPermission()) return emptyList()
        la.getShortcuts(LauncherApps.ShortcutQuery().setActivity(e.info.componentName).setQueryFlags(
            LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST), e.user).orEmpty().take(5)
    }.getOrDefault(emptyList())

    fun startShortcut(s: ShortcutInfo) { runCatching { la.startShortcut(s, null, null) }.onFailure { toast(tr("Atajo no disponible", "Shortcut unavailable")) } }

    fun startShortcut(pkg: String, id: String, serial: Long) { runCatching { la.startShortcut(pkg, id, null, null, um.getUserForSerialNumber(serial)!!) }.onFailure { toast(tr("Atajo no disponible", "Shortcut unavailable")) } }
    fun serial(u: UserHandle) = um.getSerialNumberForUser(u)

    fun unpin(e: Entry) = runCatching {
        la.pinShortcuts(e.pkg, pinned(e.pkg, e.user).map { it.id } - e.shortcut!!.id, e.user); reload()
    }

    fun icon(e: Entry): Drawable? = runCatching {
        e.info?.getIcon(0) ?: e.shortcut?.let { la.getShortcutIconDrawable(it, 0) }
    }.getOrNull()

    fun toast(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show()

    companion object {
        const val STAR = '★'
    }
}
