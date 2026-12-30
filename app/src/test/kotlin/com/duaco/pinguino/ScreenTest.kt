package com.duaco.pinguino

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.time.LocalDate

/** Recorre el launcher en tamaño S23 y S23 Ultra. Deja capturas en /shots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "es-rMX-w360dp-h780dp-xxhdpi")
class ScreenTest {
    private lateinit var c: ActivityController<HomeActivity>
    private val a get() = c.get()

    private val names = ("WhatsApp,Cámara,Claude,Chrome,Teléfono,Spotify,Google Maps,Gmail,Galería,Ajustes,Calculadora,Calendario,Clima,Contactos," +
        "Discord,Drive,Duolingo,Excel,Facebook,Fotos,GitHub,Instagram,Kindle,LinkedIn,Mensajes,Netflix,Notion,Outlook,Paint,Pinterest,Reloj,Samsung Health," +
        "Slack,Telegram,Termux,TikTok,Todoist,Uber,Waze,X,YouTube,Zoom,9GAG").split(",")

    @Before fun setUp() {
        val app = RuntimeEnvironment.getApplication()
        val la = shadowOf(app.getSystemService(android.content.pm.LauncherApps::class.java))
        for (n in names) la.addActivity(android.os.Process.myUserHandle(), fakeApp(n))
        App.repo.reload(); settle()
        shadowOf(app.getSystemService(android.os.BatteryManager::class.java)).setIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY, 76)
        val today = LocalDate.now().toEpochDay()
        App.store.habitDays = setOf(today - 1, today - 2, today - 3, today - 5)
        App.store.addNote("comprar café en grano"); App.store.addNote("renovar pasaporte")
        App.store.favs = listOf("WhatsApp", "Cámara", "Claude", "Chrome", "Spotify", "Gmail").map { n -> App.repo.all.first { it.label == n }.key }
        NotifService.counts = mapOf(App.repo.byKey(App.store.favs!![0])!!.pkg to 3, App.repo.byKey(App.store.favs!![5])!!.pkg to 12)
        App.store.lang = "auto"
        App.store.updateChecked = System.currentTimeMillis() // sin salir a la red en las pruebas
        repeat(5) { App.store.recordLaunch(App.store.favs!![0], 9) }; repeat(3) { App.store.recordLaunch(App.store.favs!![2], 11) }
    }

    private fun fakeApp(n: String): LauncherActivityInfo {
        val pkg = "app." + normalize(n).replace(Regex("[^a-z0-9]"), "").let { "x$it" }
        val m = org.mockito.Mockito.mock(LauncherActivityInfo::class.java)
        org.mockito.Mockito.`when`(m.componentName).thenReturn(ComponentName(pkg, "$pkg.Main"))
        org.mockito.Mockito.`when`(m.label).thenReturn(n)
        org.mockito.Mockito.`when`(m.applicationInfo).thenReturn(ApplicationInfo().apply { packageName = pkg })
        org.mockito.Mockito.`when`(m.getIcon(0)).thenAnswer { fakeIcon(n) }
        return m
    }

    private fun fakeIcon(n: String) = object : android.graphics.drawable.ColorDrawable() {
        override fun draw(c: Canvas) {
            val s = bounds.width().toFloat(); val p = android.graphics.Paint(1)
            p.shader = android.graphics.LinearGradient(0f, 0f, s, s, android.graphics.Color.HSVToColor(floatArrayOf(n.hashCode().mod(360).toFloat(), .9f, .9f)),
                android.graphics.Color.HSVToColor(floatArrayOf(n.length * 40f % 360, .8f, .35f)), android.graphics.Shader.TileMode.CLAMP)
            c.drawRoundRect(0f, 0f, s, s, s * .3f, s * .3f, p)
            p.shader = null; p.color = -1; p.textSize = s * .7f; p.isFakeBoldText = true; p.textAlign = android.graphics.Paint.Align.CENTER
            c.drawText(n.take(1), s / 2, s * .75f, p)
        }
    }

    private fun settle() { repeat(3) { App.repo.io.submit {}.get(); ShadowLooper.idleMainLooper(400, java.util.concurrent.TimeUnit.MILLISECONDS) } }
    private fun start() { c = Robolectric.buildActivity(HomeActivity::class.java).setup(); settle() }
    private fun shot(name: String) {
        settle()
        val v = a.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
        val f = File(System.getProperty("user.dir")!!).let { if (it.name == "app") it.parentFile else it }.resolve("shots/$name.png")
        f.parentFile.mkdirs(); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun touch(v: View, act: Int, x: Float, y: Float) {
        val t = SystemClock.uptimeMillis(); val e = MotionEvent.obtain(t, t, act, x, y, 0); v.dispatchTouchEvent(e); e.recycle()
    }
    private fun xOf(s: Char): Float { val d = a.resources.displayMetrics.density; val i = a.dial.sections.indexOf(s); return 20 * d + i * (a.dial.width - 40 * d) / (a.dial.sections.size - 1) }

    @Test fun recorridoS23() {
        start(); shot("s23-1-inicio")
        a.pager.go(1, false); shot("s23-2-panel")
        a.panel.scrollTo(0, 100000); shot("s23-3-panel-abajo"); a.pager.go(0, false)
        a.openDrawer(Repo.STAR, false); shot("s23-4-cajon")
        a.drawer.input.setText("ca"); shot("s23-5-busqueda")
        a.drawer.input.setText("15*4+2"); shot("s23-6-consola")
        a.closeDrawer(false); a.openSettings(); shot("s23-7-ajustes")
        a.sheets.clear(); a.showHelp(); shot("s23-8-ayuda"); a.sheets.clear()
        a.startFocus(32); shot("s23-9-inmersion")
    }

    @Test @Config(qualifiers = "es-rMX-w384dp-h824dp-night-560dpi")
    fun recorridoUltraDeNoche() {
        start(); shot("ultra-1-inicio")
        a.pager.go(1, false); shot("ultra-2-panel"); a.pager.go(0, false)
        a.openDrawer(Repo.STAR, false); shot("ultra-3-cajon"); a.closeDrawer(false)
    }

    @Test fun dialEligeYAbreEnUnGesto() {
        start(); val d = a.resources.displayMetrics.density
        val x = xOf('C')
        touch(a.dial, MotionEvent.ACTION_DOWN, xOf('M'), 60f); touch(a.dial, MotionEvent.ACTION_MOVE, x, 60f)
        assertEquals('C', a.tune.section)
        assertEquals(View.VISIBLE, a.tune.visibility)
        assertNull(a.tune.picked())
        // en diagonal hacia arriba: la letra no debe cambiar
        touch(a.dial, MotionEvent.ACTION_MOVE, x, -20 * d); touch(a.dial, MotionEvent.ACTION_MOVE, x + 90 * d, -(72 + 46 * 1.5f) * d)
        assertEquals('C', a.tune.section)
        val e = a.tune.picked(); assertNotNull(e); shot("s23-0-dial")
        assertEquals("Claude", a.tune.list[0].label) // la más usada, junto al pulgar
        val before = App.store.use(e!!.key)
        touch(a.dial, MotionEvent.ACTION_UP, x + 90 * d, -(72 + 46 * 1.5f) * d); settle()
        assertTrue("debió abrir ${e.label}", App.store.use(e.key) > before)
        assertEquals(View.INVISIBLE, a.tune.visibility)
    }

    private fun slide(from: Float, to: Float, ms: Long, y: Float = 60f) { // un dedo real: un evento cada 8 ms
        val n = (ms / 8).toInt(); val t0 = SystemClock.uptimeMillis()
        for (i in 1..n) { val e = MotionEvent.obtain(t0, t0 + i * 8L, MotionEvent.ACTION_MOVE, from + (to - from) * i / n, y, 0); a.dial.dispatchTouchEvent(e); e.recycle() }
    }

    @Test fun dialDespacioEsFinoYRapidoSigueAlDedo() {
        start(); val s = a.dial.sections; val step = xOf(s[1]) - xOf(s[0]); val i = s.indexOf('G')
        touch(a.dial, MotionEvent.ACTION_DOWN, xOf('G'), 60f)
        slide(xOf('G'), xOf('G') + step * 4, 1500) // despacio, cuatro letras de recorrido…
        val slow = s.indexOf(a.tune.section) - i; assertTrue("avanzó $slow", slow in 1..2); shot("dial-lupa")
        slide(xOf('G') + step * 4, xOf('T'), 90) // …y un barrido rápido llega a donde está el dedo
        assertTrue(kotlin.math.abs(s.indexOf(a.tune.section) - s.indexOf('T')) <= 1)
        slide(xOf('T'), a.dial.width.toFloat(), 1500); assertEquals(s.last(), a.tune.section) // los extremos siempre se alcanzan
        shot("dial-lupa-fin")
        slide(a.dial.width.toFloat(), 0f, 2500); assertEquals(Repo.STAR, a.tune.section)
        touch(a.dial, MotionEvent.ACTION_CANCEL, 0f, 60f); settle(); shot("dial-reposo")
    }

    @Test fun dialTocarAbreCajonYSoltarSinElegirTambien() {
        start()
        touch(a.dial, MotionEvent.ACTION_DOWN, xOf('S'), 60f); touch(a.dial, MotionEvent.ACTION_UP, xOf('S'), 60f); settle()
        assertEquals(View.VISIBLE, a.drawer.visibility)
        a.onBackPressed(); settle(); assertEquals(View.GONE, a.drawer.visibility)
    }

    @Test fun deslizarMuyRapidoSobreUnaAppAbreElPanel() {
        start(); val y = a.pager.height * .6f; val w = a.pager.width
        // el sistema puede agrupar todo el gesto en un solo MOVE, y sin velocidad útil al soltar
        touch(a.pager, MotionEvent.ACTION_DOWN, w * .85f, y); touch(a.pager, MotionEvent.ACTION_MOVE, w * .15f, y)
        ShadowLooper.idleMainLooper(80, java.util.concurrent.TimeUnit.MILLISECONDS)
        touch(a.pager, MotionEvent.ACTION_UP, w * .15f, y); settle()
        assertEquals(1, a.pager.page); assertEquals(View.VISIBLE, a.panel.visibility)
        touch(a.pager, MotionEvent.ACTION_DOWN, w * .15f, 40f); touch(a.pager, MotionEvent.ACTION_MOVE, w * .85f, 40f)
        ShadowLooper.idleMainLooper(80, java.util.concurrent.TimeUnit.MILLISECONDS)
        touch(a.pager, MotionEvent.ACTION_UP, w * .85f, 40f); settle()
        assertEquals(0, a.pager.page)
    }

    private fun texts(v: View): List<android.widget.TextView> = when (v) {
        is android.widget.TextView -> listOf(v)
        is android.view.ViewGroup -> (0 until v.childCount).flatMap { texts(v.getChildAt(it)) }
        else -> emptyList()
    }
    /** Toca un texto como lo haría un dedo: sube hasta el primer padre que recibe clics. */
    private fun tap(s: String, long: Boolean = false, root: View = a.sheets) {
        var v: View = texts(root).last { it.text.toString() == s }
        while (!v.hasOnClickListeners()) v = v.parent as View
        if (long) v.performLongClick() else v.performClick()
        settle()
    }

    @Test fun losMenusHacenLoSuyoYSeCierran() {
        start()
        tap("Cámara", long = true, root = a.home); shot("s23-menu"); assertEquals(1, a.sheets.childCount)
        tap("subir"); assertEquals(0, a.sheets.childCount)
        assertEquals("Cámara", App.repo.favs()[0].label)
        tap("Gmail", long = true, root = a.home); tap("quitar de favoritos"); assertEquals(5, App.repo.favs().size)
        tap("Claude", long = true, root = a.home); tap("renombrar"); assertEquals(1, a.sheets.childCount)
        texts(a.sheets).first { it is android.widget.EditText }.text = "IA"; tap("guardar")
        assertEquals(0, a.sheets.childCount); assertTrue(App.repo.favs().any { it.label == "IA" })
        val n = App.store.panel.size
        tap("+ agregar", root = a.panel); shot("s23-agregar"); tap("credo")
        assertEquals(0, a.sheets.childCount); assertEquals(n + 1, App.store.panel.size); assertEquals("credo", App.store.panel[0].id)
        a.openSettings(); tap("mono"); assertEquals("mono", App.store.font); assertEquals(1, a.sheets.childCount)
        tap("CERRAR ×"); assertEquals(0, a.sheets.childCount); shot("s23-mono")
    }

    private fun await(what: String, ok: () -> Boolean) {
        val end = System.nanoTime() + 15_000_000_000
        while (!ok()) { assertTrue("no ocurrió: $what (${App.casa.problem})", System.nanoTime() < end); Thread.sleep(20); ShadowLooper.idleMainLooper(20, java.util.concurrent.TimeUnit.MILLISECONDS) }
    }
    private fun module(): CasaModule {
        fun find(v: View): CasaModule? = v as? CasaModule ?: (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return find(a.panel)!!
    }
    private fun row(id: String, value: Boolean = false) {
        val d = a.resources.displayMetrics.density; val m = module()
        m.tap(if (value) m.width - 30 * d else 60 * d, (48 + 42 * (App.casa.chosen.indexOf(id) + .5f)) * d); ShadowLooper.idleMainLooper()
    }
    private fun connect(url: String, token: String): String? { var r: String? = "?"; App.casa.connect(url, token) { r = it }; await("conectar") { r != "?" }; return r }

    /** Contra un Home Assistant de verdad: HA_URL y HA_TOKEN (la integración demo). En el CI se omite. */
    @Test fun casaDeVerdad() {
        val url = System.getenv("HA_URL"); org.junit.Assume.assumeNotNull(url)
        App.store.panel = listOf(Store.Item("m", "casa"), Store.Item("m", "nido"))
        start(); a.pager.go(1, false); settle(); shot("casa-0-sin-conectar")
        assertEquals("el token no es válido", connect(url, "malo")); assertFalse(App.casa.ready)
        assertNull(connect(url, System.getenv("HA_TOKEN")))
        var all: List<Thing>? = null; App.casa.all { l, _ -> all = l }; await("lista") { all != null }
        module().tap(60f, 300f); await("selector") { a.sheets.childCount == 1 }
        texts(a.sheets).first { it is android.widget.EditText }.text = "luz"; shot("casa-1-elegir"); a.sheets.clear()
        App.casa.chosen = listOf("light.kitchen_lights", "light.bed_light", "switch.ac", "cover.hall_window", "cover.garage_door", "lock.front_door", "climate.heatpump", "media_player.walkman", "sensor.outside_temperature")
        App.casa.refresh(); await("estados") { App.casa.states.size == 9 && App.casa.problem == null }; shot("casa-2-panel")
        fun st(id: String) = App.casa.states[id]!!

        val before = st("switch.ac").on; row("switch.ac"); await("alternar enchufe") { st("switch.ac").on != before }
        row("light.kitchen_lights", true); tap("25%"); await("brillo") { st("light.kitchen_lights").value == "25%" }
        row("climate.heatpump", true); val warm = texts(a.sheets).first { it.text.endsWith("°") }.text.toString(); shot("casa-3-clima")
        tap(warm); await("temperatura") { st("climate.heatpump").value.endsWith("→ $warm") }

        row("lock.front_door"); settle() // abrir la puerta exige confirmar
        assertEquals("locked", st("lock.front_door").state); shot("casa-4-seguro"); tap("cancelar"); settle(); assertEquals("locked", st("lock.front_door").state)
        row("lock.front_door"); tap("sí, abrir la cerradura"); await("abrir") { st("lock.front_door").state == "unlocked" }
        row("lock.front_door"); await("cerrar sin preguntar") { st("lock.front_door").state == "locked" }

        val k = Console(a); val o = k.exact("casa ac")[0]; val was = st("switch.ac").on
        assertTrue(o.title.startsWith(st("switch.ac").name)); o.run(); await("por consola") { st("switch.ac").on != was }
        assertFalse(App.store.export().contains(System.getenv("HA_TOKEN")!!.take(20)))
        App.casa.forget(); assertFalse(App.casa.ready); shot("casa-5-desconectada")
    }

    @Test fun casaSinRedNiSorpresas() {
        val s = okhttp3.mockwebserver.MockWebServer(); s.start(java.net.InetAddress.getByName("127.0.0.1"), 0); val url = "http://127.0.0.1:${s.port}"
        fun reply(code: Int, body: String = "{}") = s.enqueue(okhttp3.mockwebserver.MockResponse().setResponseCode(code).setBody(body))
        App.store.panel = listOf(Store.Item("m", "casa")); start()
        reply(302); assertEquals("la dirección redirige: revísala", connect(url, "secreto"))
        reply(200); assertNull(connect(url, "secreto")); s.takeRequest()
        assertEquals("Bearer secreto", s.takeRequest().getHeader("Authorization"))
        App.casa.chosen = listOf("light.sala", "light.borrada")
        reply(200, """{"entity_id":"light.sala","state":"on","attributes":{"friendly_name":"Sala","brightness":128,"supported_color_modes":["brightness"]}}"""); reply(404)
        App.casa.refresh(); await("estados") { App.casa.states.size == 2 }
        assertEquals("50%", App.casa.states["light.sala"]!!.value); assertTrue(App.casa.states["light.borrada"]!!.offline)
        s.takeRequest(); s.takeRequest()
        val out = ArrayList<String>(); reply(500)
        App.casa.run("light.sala", App.casa.states["light.sala"]!!.tap!!.call) { out += it }; await("aviso de fallo") { out.isNotEmpty() }
        assertEquals("home assistant respondió 500", out[0])
        s.takeRequest().let { assertEquals("/api/services/homeassistant/toggle", it.path); assertEquals("""{"entity_id":"light.sala"}""", it.body.readUtf8()) }
        s.shutdown(); App.casa.refresh(); await("sin red") { App.casa.problem == "no llego a tu casa" }
        a.pager.go(1, false); shot("casa-6-sin-red"); App.casa.forget()
    }

    /** Deslizar en el inicio, empezando sobre una app favorita, un evento cada 8 ms. */
    private fun swipe(dyDp: Float, dxDp: Float = 0f, ms: Int = 160) {
        val d = a.resources.displayMetrics.density; val x = 120 * d; val y = a.pager.height - 150 * d; val n = ms / 8; val t = SystemClock.uptimeMillis()
        fun ev(act: Int, i: Int) { val e = MotionEvent.obtain(t, t + i * 8L, act, x + dxDp * d * i / n, y + dyDp * d * i / n, 0); a.pager.dispatchTouchEvent(e); e.recycle() }
        ev(MotionEvent.ACTION_DOWN, 0); for (i in 1..n) ev(MotionEvent.ACTION_MOVE, i); ev(MotionEvent.ACTION_UP, n); settle()
    }

    @Test fun deslizarArribaSigueLosFavoritos() {
        App.store.favs = "WhatsApp,Cámara,Claude,Chrome,Spotify,Gmail,Teléfono,Galería,Notion,Todoist,Waze".split(",").map { n -> App.repo.all.first { it.label == n }.key }
        start(); shot("fav-1-inicio"); assertEquals(8, a.home.favsShown)
        val used = App.store.use(App.store.favs!![6])
        swipe(-15f); assertEquals("un roce no abre nada", View.GONE, a.drawer.visibility)
        swipe(-290f); assertEquals(View.VISIBLE, a.drawer.visibility); shot("fav-2-consola")
        assertEquals("no debió abrir la app bajo el dedo", used, App.store.use(App.store.favs!![6]), 0.0)
        val t = texts(a.drawer).map { it.text.toString() }.filter { it.isNotEmpty() }
        val i = t.indexOf("08"); assertEquals(listOf("08", "Notion", "09", "Todoist", "10", "Waze", "TODAS", "A", "Ajustes"), t.subList(i, i + 9))
        a.drawer.jump('W'); settle(); assertTrue(texts(a.drawer).any { it.text == "WhatsApp" }) // el dial salta a las letras, no a los favoritos
        a.closeDrawer(false); swipe(0f, -200f); assertEquals(1, a.pager.page)
        a.pager.go(0, false); App.store.favs = App.store.favs!!.take(3); a.home.refreshFavs(); settle()
        swipe(-290f, ms = 80); assertEquals(View.VISIBLE, a.drawer.visibility); shot("fav-3-sin-mas")
    }

    @Test fun jalarEstiraYSoloTruenaEnElPunto() {
        App.store.favs = App.repo.all.take(8).map { it.key }; start()
        val d = a.resources.displayMetrics.density; val y = a.home.height * .6f; val top = a.home.getChildAt(1)
        touch(a.pager, MotionEvent.ACTION_DOWN, 300f, y); for (i in 1..20) touch(a.pager, MotionEvent.ACTION_MOVE, 300f, y - i * 10 * d)
        assertEquals("a 200 dp aún no abre", View.GONE, a.drawer.visibility)
        val rows = texts(a.home).first { it.text == App.repo.all[7].label }.parent as View
        assertTrue("lo de abajo se estira ${rows.scaleY}", rows.scaleY > 1.2f); assertTrue("lo de arriba se aplasta ${top.scaleY}", top.scaleY < 1f)
        // ninguna fila se encima ni se voltea
        val order = texts(a.home).filter { t -> App.repo.all.take(8).any { it.label == t.text } }.map { it.parent as View }
        order.zipWithNext { p, q -> assertTrue(p.top + p.translationY + p.height * p.scaleY <= q.top + q.translationY + 1) }; assertTrue(order.all { it.scaleY > .1f })
        val b = Bitmap.createBitmap(a.window.decorView.width, a.window.decorView.height, Bitmap.Config.ARGB_8888); a.window.decorView.draw(Canvas(b))
        File(System.getProperty("user.dir")!!).let { if (it.name == "app") it.parentFile else it }.resolve("shots/jalar.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        touch(a.pager, MotionEvent.ACTION_UP, 300f, y - 200 * d); settle(); settle()
        assertEquals(View.GONE, a.drawer.visibility); assertEquals(1f, rows.scaleY); assertEquals(0f, rows.translationY);
        swipe(-290f); assertEquals(View.VISIBLE, a.drawer.visibility); a.closeDrawer(false); assertEquals(1f, rows.scaleY)
    }

    @Test fun tocarYMantenerSeAniman() {
        start()
        fun idle(ms: Long) = repeat((ms / 16).toInt()) { ShadowLooper.idleMainLooper(16, java.util.concurrent.TimeUnit.MILLISECONDS) }
        fun now(n: String): Bitmap { val v = a.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
            File(System.getProperty("user.dir")!!).let { if (it.name == "app") it.parentFile else it }.resolve("shots/$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; return b }
        val row = texts(a.home).first { it.text == "Claude" }.parent as View
        val calm = now("toque-0")
        // cuadro por cuadro: si no, el simulador salta al final de cada animación
        org.robolectric.shadows.ShadowChoreographer.setPaused(true); org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        row.drawableHotspotChanged(row.width * .3f, row.height / 2f); row.isPressed = true; idle(250)
        assertTrue(row.translationX > 0f); assertFalse("se carga de tinta", now("toque-1-carga").sameAs(calm))
        row.performLongClick(); idle(100); now("toque-2-despliega"); row.isPressed = false; idle(1200)
        assertEquals(1, a.sheets.childCount); assertEquals(0f, row.translationX)
        val panel = (a.sheets.getChildAt(0) as android.view.ViewGroup).getChildAt(0); assertEquals(1f, panel.scaleY); assertEquals(0f, panel.translationY)
        assertTrue(texts(a.sheets).all { (it.parent as View).alpha == 1f }); now("toque-3-menu"); a.sheets.clear()
        row.performClick(); idle(130); assertFalse("onda al tocar", now("toque-4-onda").sameAs(calm)); idle(1200); assertTrue("no deja rastro", now("toque-5").sameAs(calm))
        a.openDrawer('C', false); idle(600); val r = texts(a.drawer).first { it.text == "Clima" }.parent as View
        r.isPressed = true; idle(300); now("toque-6-lista"); r.isPressed = false; idle(600); assertEquals(0f, r.translationX)
    }

    @Test fun jalonRapidoCuentaHastaDondeSueltas() {
        start(); val d = a.resources.displayMetrics.density; val y = a.home.height * .8f
        fun flick(end: Float) { touch(a.pager, MotionEvent.ACTION_DOWN, 300f, y); touch(a.pager, MotionEvent.ACTION_MOVE, 300f, y - 100 * d); touch(a.pager, MotionEvent.ACTION_UP, 300f, y - end * d); settle() }
        flick(200f); assertEquals(View.GONE, a.drawer.visibility)
        flick(215f); assertEquals(View.VISIBLE, a.drawer.visibility)
    }

    @Test fun consolaComoUnChat() {
        start(); val k = Console(a); a.openDrawer(Repo.STAR, false); shot("chat-0")
        fun titles(q: String) = k.exact(q).map { it.title }
        for ((n, q) in listOf("/", "/te", "/tema ", "@", "@maps tacos", "#", "?").withIndex()) { a.drawer.input.setText(q); assertTrue(q, k.exact(q).isNotEmpty()); shot("chat-${n + 1}") }
        assertEquals("/t", titles("/t")[0]); assertEquals("/tema ", k.exact("/tema")[0].fill)
        assertEquals(Theme.all.map { it.id }, titles("/tema ")); assertEquals(titles("/tema "), titles("tema ")); assertEquals(listOf("lcd"), titles("/tema lc"))
        assertEquals("25%", titles("/vol 2")[1]); assertEquals("30 min", titles("/t 30")[0])
        assertEquals(1, titles("@youtube").count { it == "@youtube" }) // el servicio y la app no se repiten
        assertEquals("@whatsapp ", k.exact("@wha")[0].fill); assertEquals("a WhatsApp", k.exact("@whatsapp hola a todos")[0].hint); assertEquals("hola a todos", titles("@whatsapp hola a todos")[0])
        k.exact("@whatsapp hola")[0].run()
        shadowOf(a).nextStartedActivity.let { assertEquals(Intent.ACTION_SEND, it.action); assertEquals("hola", it.getStringExtra(Intent.EXTRA_TEXT)); assertEquals("app.xwhatsapp", it.`package`) }
        k.exact("#wifi")[0].run(); assertEquals(android.provider.Settings.Panel.ACTION_WIFI, shadowOf(a).nextStartedActivity.action)
        k.exact("/evento dentista mañana 10:30")[0].run(); assertEquals("dentista", shadowOf(a).nextStartedActivity.getStringExtra("title"))
        // elegir una sugerencia completa el texto y no cierra
        a.drawer.input.setText("/tem"); settle(); a.drawer.input.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_GO)
        assertEquals("/tema ", a.drawer.input.text.toString()); assertEquals(View.VISIBLE, a.drawer.visibility)
        for (c in k.commands) for (q in listOf("", "1", "x y")) if (!(c.needsArg && q.isEmpty())) c.build(q) // ninguno se cae
        assertTrue(titles("+").contains("renovar pasaporte"))
    }

    @Test fun iaPrincipal() {
        App.store.setGesture("doubleTap", "claude"); assertEquals("ia", Gesture.of("doubleTap").act) // ajuste de versiones anteriores
        start()
        fun k() = Console(a)
        fun next() = shadowOf(a).nextStartedActivity
        assertEquals("claude", Ai.main().id)
        k().exact("?hola mundo")[0].run(); next().let { assertEquals("https://claude.ai/new?q=hola%20mundo", it.dataString); assertEquals("com.anthropic.claude", it.`package`) }
        k().exact("/ia gem")[0].run(); settle(); assertEquals("gemini", App.store.ai)
        assertEquals("gemini", k().exact("?hola")[0].hint); assertEquals(listOf("gemini", "web"), k().fallback("clima").map { it.hint }); assertEquals("@gemini", k().exact("@")[0].title)
        a.openDrawer(Repo.STAR, false); assertTrue(texts(a.drawer).any { it.text == "gemini" }); shot("ia-gemini"); a.closeDrawer(false)
        k().exact("?hola mundo")[0].run()
        next().let { assertEquals(Intent.ACTION_SEND, it.action); assertEquals("com.google.android.apps.bard", it.`package`); assertEquals("hola mundo", it.getStringExtra(Intent.EXTRA_TEXT)) }
        assertEquals("hola mundo", a.getSystemService(android.content.ClipboardManager::class.java).primaryClip!!.getItemAt(0).text)
        k().exact("@chatgpt hola")[0].run(); assertEquals("com.openai.chatgpt", next().`package`) // las demás siguen disponibles
        a.openSettings(); tap("chatgpt"); settle(); assertEquals("chatgpt", Ai.main().id); shot("ia-ajustes"); a.sheets.clear()
        shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true); for (i in Ai.all) { i.open(a, "x"); i.open(a, "") } // sin apps ni navegador: avisa, no se cae
    }

    /** Con el teléfono en inglés no debe quedar nada en español (salvo los nombres de apps y notas de la prueba). */
    @Test @Config(qualifiers = "en-rUS-w360dp-h780dp-xxhdpi") fun enIngles() {
        App.store.notes = emptyList(); start()
        val mine = names.map { it.lowercase() }
        val es = Regex("[áéíóúñ¿¡]|\\b(el|la|los|las|una?|de|del|que|para|con|sin|por|tus?|todas?|cerrar|abrir|quitar|agregar|reloj|ajustes?|comandos|casa|luz|foco|elige|busca|cambia|hoy)\\b", RegexOption.IGNORE_CASE)
        fun check(where: String, l: List<String>) { val bad = l.map { t -> mine.fold(t.lowercase().replace("pingüino", "").replace("español", "")) { s, n -> s.replace(n, "") } }.filter { es.containsMatchIn(it) }; assertTrue("$where: $bad", bad.isEmpty()) }
        fun view(where: String, v: View = a.window.decorView) {
            fun all(v: View): List<String> = listOfNotNull((v as? android.widget.TextView)?.text?.toString(), (v as? android.widget.TextView)?.hint?.toString(), v.contentDescription?.toString()) +
                if (v is android.view.ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it)) } else emptyList()
            settle(); check(where, all(v)); shot("en-$where")
        }
        view("inicio"); a.pager.go(1, false); view("panel"); a.panel.scrollTo(0, 100000); view("panel-abajo"); a.pager.go(0, false)
        a.openDrawer(Repo.STAR, false); view("cajon"); a.drawer.input.setText("/"); view("comandos"); a.closeDrawer(false)
        a.openSettings(); view("ajustes"); a.sheets.clear(); a.setHand(null); view("mano"); a.sheets.clear(); a.openCar(); view("auto"); a.sheets.clear(); a.showNews(0); view("novedades"); a.sheets.clear(); a.openExtras(); view("funciones"); a.sheets.clear(); a.openGestures(); view("gestos"); a.sheets.clear(); a.openAi(); view("ia"); a.sheets.clear(); a.openJobs(); view("tareas"); a.sheets.clear(); Extras.set("perfiles", true); a.openProfiles(); view("perfiles"); a.sheets.clear(); Extras.set("perfiles", false); ActsUi(a.ui(), a).pick("x") { _, _ -> }; view("elegir"); a.sheets.clear(); check("acciones", Acts.own.map { it.name }); Extras.set("sudoku", true); Extras.set("notas", true); NotasUi(a.ui(), a).list(); view("notas"); NotasUi(a.ui(), a).edit(); view("hoja"); a.sheets.clear(); SudokuUi(a.ui(), a).open(); await("sudoku") { find(a.sheets, SudokuBoard::class.java) != null }; view("sudoku"); a.sheets.clear(); a.showHelp(); view("ayuda"); a.sheets.clear()
        val k = Console(a)
        assertEquals(k.commands.size, k.commands.map { it.prefix }.toSet().size)
        for (q in listOf("/", "@", "#", "?", "+") + k.commands.filter { it.needsArg && it.prefix != "pass" }.map { "/${it.prefix} " }) check(q, k.exact(q).flatMap { listOf(it.title, it.hint) })
        check("relojes", Clocks.all.flatMap { listOf(shown(it.id), it.about) } + Theme.all.map { shown(it.id) } + Modules.all.flatMap { listOf(shown(it.id), it.about) } + (0..60).map { Wisdom.say(it, a.signals) })
        k.exact("/theme smoke")[0].run(); settle(); assertEquals("humo", App.store.themeDay)
        k.exact("/reloj matr")[0].run(); settle(); assertEquals("matriz", App.store.clock) // el nombre en español también sirve con la barra
        val i = org.json.JSONObject().put("friendly_name", "Lamp").put("brightness", 128)
        Thing("light.x", "on", i).let { assertEquals("turn off", it.tap!!.text); assertEquals("50%", it.value) }
        assertEquals("no signal", Thing("light.x", "unavailable", i).value); assertEquals("light", Thing.KIND["light"])
    }

    @Test fun seActualiza() {
        val apk = ByteArray(50_000) { it.toByte() }; val sha = java.security.MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }
        fun json(code: Int, s: String = sha) = """{"code":$code,"name":"1.0.$code","sha256":"$s","size":50000,"notes":"algo nuevo"}"""
        okhttp3.mockwebserver.MockWebServer().use { web ->
            fun reply(body: String, code: Int = 200) = web.enqueue(okhttp3.mockwebserver.MockResponse().setResponseCode(code).setBody(body))
            App.store.autoUpdate = "no"; start()
            val u = Updates(a, web.url("/").toString()); var got: Pair<Updates.Release?, String?>? = null
            fun check(): Pair<Updates.Release?, String?> { got = null; u.check { r, e -> got = r to e }; repeat(100) { if (got == null) { Thread.sleep(20); ShadowLooper.idleMainLooper() } }; return got!! }
            reply("", 404); check().let { assertNull(it.first); assertEquals("aún no hay una versión publicada", it.second) }
            reply("<html>"); assertEquals("respuesta que no entiendo", check().second)
            reply(json(BuildConfig.VERSION_CODE)); check().let { assertNull(it.first); assertNull(it.second) }
            reply(json(999)); assertEquals(999, check().first!!.code); assertNull(web.takeRequest().getHeader("Authorization"))
            // se anuncia en el inicio hasta que digas "ahora no", y sigue en ajustes
            a.home.refresh(); assertTrue(texts(a.home).any { it.text == "hay una versión nueva. toca para actualizar." }); shot("version-nueva")
            a.openSettings(); assertTrue(texts(a.sheets).any { it.text == "hay 1.0.999" }); a.sheets.clear()
            a.offer(u.found!!); shot("version-menu"); tap("descargar apk"); assertTrue(shadowOf(a).nextStartedActivity.dataString!!.endsWith("/ultima/pinguino.apk")); a.sheets.clear()
            App.store.updateSkipped = 999; a.home.refresh(); assertFalse(texts(a.home).any { "versión nueva" in it.text })
            web.enqueue(okhttp3.mockwebserver.MockResponse().setBody(okio.Buffer().write(apk))); assertArrayEquals(apk, u.download(u.found!!).readBytes())
            web.enqueue(okhttp3.mockwebserver.MockResponse().setBody(okio.Buffer().write(apk.copyOf(40_000))))
            assertTrue(runCatching { u.download(u.found!!) }.exceptionOrNull() is Updates.Problem) // incompleta o alterada
            assertFalse("updateFound" in App.store.export())
        }
    }

    private fun media(playing: Boolean = true) {
        val app = RuntimeEnvironment.getApplication()
        val m = org.mockito.Mockito.mock(android.media.session.MediaController::class.java)
        org.mockito.Mockito.`when`(m.metadata).thenReturn(android.media.MediaMetadata.Builder().putString("android.media.metadata.TITLE", "Let's Get It On").putString("android.media.metadata.ARTIST", "Marvin Gaye").putLong("android.media.metadata.DURATION", 240_000).build())
        org.mockito.Mockito.`when`(m.playbackState).thenReturn(android.media.session.PlaybackState.Builder().setState(if (playing) 3 else 2, 90_000, 1f).build())
        org.mockito.Mockito.`when`(m.packageName).thenReturn("com.spotify.music")
        shadowOf(app.getSystemService(android.media.session.MediaSessionManager::class.java)).addController(m)
    }

    private fun carShot(name: String) {
        App.store.carPlaces = listOf("casa" to "Av. Reforma 1", "trabajo" to "Insurgentes 20"); App.store.carNow = "SYNC"; media()
        Car.enter(RuntimeEnvironment.getApplication()); val k = Robolectric.buildActivity(CarActivity::class.java).setup(); settle()
        val v = k.get().window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
        File(System.getProperty("user.dir")!!).let { if (it.name == "app") it.parentFile else it }.resolve("shots/$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // nada queda aplastado: todo lo que se toca mide al menos 48 dp
        val d = v.resources.displayMetrics.density
        fun all(x: View): List<View> = listOf(x) + if (x is android.view.ViewGroup) (0 until x.childCount).flatMap { all(x.getChildAt(it)) } else emptyList()
        for (x in all(v).filter { it.hasOnClickListeners() }) assertTrue("$name ${x.contentDescription ?: (x as? android.widget.TextView)?.text}: ${x.width / d}×${x.height / d}", x.height >= 47 * d && x.width >= 47 * d)
        assertEquals(.375f, k.get().road.at, .05f)
        k.get().play.performClick(); assertEquals(android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, shadowOf(App.audio).dispatchedMediaKeyEvents.last().keyCode)
        k.pause().stop().destroy(); Car.leave()
    }
    @Test fun autoVertical() = carShot("auto-1-vertical")
    @Test @Config(qualifiers = "es-rMX-w824dp-h384dp-land-night-560dpi") fun autoHorizontal() = carShot("auto-2-horizontal")
    @Test @Config(qualifiers = "es-rMX-w384dp-h390dp-560dpi") fun autoMedia() = carShot("auto-3-media")
    @Test @Config(qualifiers = "es-rMX-w380dp-h305dp-night-560dpi") fun autoMediaBaja() = carShot("auto-7-media-baja")
    @Test @Config(qualifiers = "en-rUS-w400dp-h340dp-night-560dpi") fun autoMediaHorizontal() = carShot("auto-4-media-horizontal")

    /** El mismo servidor de mentira que usa el emulador. */
    private fun pos(test: (String) -> Unit) {
        val root = File(System.getProperty("user.dir")!!).let { if (it.name == "app") it.parentFile else it }; val port = java.net.ServerSocket(0).use { it.localPort }
        val p = ProcessBuilder("python3", root.resolve("tools/pos_falso.py").path, "$port").redirectErrorStream(true).start()
        try { repeat(100) { if (runCatching { java.net.Socket("127.0.0.1", port).close() }.isFailure) Thread.sleep(50) }; test("http://127.0.0.1:$port") } finally { p.destroy(); App.ventas.forget() }
    }
    private fun login(url: String, pass: String): String? { var out: String? = "nada"; App.ventas.connect(url, "demo", pass) { out = it }; await("ventas") { out != "nada" }; return out }

    @Test fun ventas() = pos { url ->
        App.store.panel = listOf(Store.Item("m", "calendario")); start(); val v = App.ventas
        assertTrue("apagado de fábrica", Modules.all.none { it.id == "ventas" } && Console(a).commands.none { it.prefix == "ventas" })
        a.openExtras(); shot("ventas-0-funciones"); Extras.set("ventas", true); a.sheets.clear()
        assertEquals("ventas", App.store.panel[0].id); a.pager.go(1, false); c.stop().restart().start().resume(); settle(); shot("ventas-1-conectar")
        assertEquals("usuario o contraseña incorrectos", login(url, "mala")); assertFalse(v.ready)
        assertNull(login(url, "demo")); await("hoy") { v.today != null && v.before != null && !v.loading }; shot("ventas-2-panel")
        val t = v.today!!; assertTrue(t.total > 0 && t.payments.size == 3 && t.top[0].name.startsWith("Chocolate"))
        val file = File(a.dataDir, "shared_prefs/ventas.xml").readText(); assertFalse("la contraseña no se guarda", file.contains("demo\"") || file.contains(">demo<"))
        v.hidden = true; settle(); shot("ventas-3-ocultas"); v.hidden = false
        // el pase caduca: se renueva solo
        val p = a.getSharedPreferences(Ventas.FILE, 0); p.edit().putString("pass", "viejo").commit()
        v.refresh(true); await("renovar") { !v.loading }; assertNull(v.problem); assertEquals("pase", p.getString("pass", ""))
        val at = v.at; v.refresh(); assertFalse("no pregunta antes de tiempo", v.loading); assertEquals(at, v.at)
        // detalle, periodos y preguntas
        VentasUi(a.ui(), a).detail(); await("revisión") { texts(a.sheets).any { it.text == "Caja abierta desde ayer" } }; shot("ventas-4-detalle")
        tap("7 días"); await("semana") { texts(a.sheets).any { it.text == "Efectivo" } }; shot("ventas-5-semana"); a.sheets.clear()
        Console(a).exact("/ventas qué se vendió más")[0].run(); await("respuesta") { texts(a.sheets).any { it.text.startsWith("Hoy vas mejor") } }; shot("ventas-6-pregunta"); a.sheets.clear()
        // cambió la contraseña
        p.edit().putString("pass", "viejo").putString("refresh", "otro").commit(); v.refresh(true); await("vencida") { !v.loading }; assertEquals("vuelve a iniciar sesión", v.problem); shot("ventas-7-vencida")
        assertFalse(App.store.export().contains("127.0.0.1"))
        Extras.set("ventas", false); assertTrue(App.store.panel.none { it.id == "ventas" }); assertTrue("apagar no borra la conexión", v.ready)
        Extras.set("auto", false); App.store.carDevices = mapOf("AA" to "SYNC"); CarReceiver().onReceive(a, Intent(android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED).putExtra("prueba", "AA")); assertFalse(Car.on)
        Extras.set("auto", true); App.store.carDevices = emptyMap()
    }

    // ── lápiz ──
    private fun pen(v: View, ink: List<FloatArray>, button: Boolean = false, tool: Int = MotionEvent.TOOL_TYPE_STYLUS) { for (s in ink) {
        val t = SystemClock.uptimeMillis(); val n = s.size / 2
        fun ev(act: Int, i: Int) { val e = MotionEvent.obtain(t, t + i * 4L, act, 1, arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = tool }), arrayOf(MotionEvent.PointerCoords().apply { x = s[i * 2]; y = s[i * 2 + 1]; pressure = .3f + .5f * i / n }), 0, if (button) MotionEvent.BUTTON_STYLUS_PRIMARY else 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_STYLUS, 0); v.dispatchTouchEvent(e); e.recycle() }
        ev(MotionEvent.ACTION_DOWN, 0); for (i in 1 until n) ev(MotionEvent.ACTION_MOVE, i); ev(MotionEvent.ACTION_UP, n - 1)
    } }
    private fun <T : View> find(root: View, k: Class<T>): T? = if (k.isInstance(root)) k.cast(root) else (root as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it), k) } }
    /** Números que escribió gente de verdad y que la red no vio al entrenar: cifra y 8 puntos, con y hacia arriba. */
    private val people get() = javaClass.getResource("/numeros.txt")!!.readText().trim().lines().map { l -> l.split(" ").map { it.toFloat() }.let { it[0].toInt() to it.drop(1).toFloatArray() } }
    private fun at(p: FloatArray, x: Float, y: Float, size: Float) = FloatArray(16) { if (it % 2 == 0) x + (p[it] / 100 - .5f) * size * .65f else y + (.5f - p[it] / 100) * size }

    @Test fun sudokuConLapiz() {
        Pen.forced = true; Extras.set("sudoku", true); start(); shot("sudoku-0-inicio"); val st = App.sudoku
        val good = people.count { (d, p) -> val l = listOf(at(p, 50f, 50f, 60f)); assertFalse("no es garabato", Digits.scribble(l)); Digits.read(l, emptyList()) == d }
        println("números leídos: $good de ${people.size}"); assertTrue("$good de ${people.size}", good >= people.size * .97)
        Console(a).exact("/sudoku hoy")[0].run(); await("armado") { find(a.sheets, SudokuBoard::class.java) != null }; settle(); shot("sudoku-1-hoy")
        val b = find(a.sheets, SudokuBoard::class.java)!!; val g = b.game; val s = b.width / 9f; val head = b.height - b.width; assertEquals(st.today(), g.day)
        fun x(i: Int) = (i % 9 + .5f) * s
        fun y(i: Int) = head + (i / 9 + .5f) * s
        fun sample(d: Int) = people.filter { it.first == d }.map { it.second }.first { Digits.read(listOf(at(it, 50f, 50f, 60f)), emptyList()) == d }
        val free = (0..80).filter { g.given[it] == 0 }; val i = free[0]; val d = g.solution[i]
        pen(b, listOf(at(sample(d), x(i), y(i), s * .7f))); shot("sudoku-2-tinta"); b.readInk(); assertEquals("leyó el número en su casilla", d, g.cells[i])
        // chiquito = anotación; la siguiente casilla cierra la anterior sin esperar
        val j = free[3]; val k = free.last(); pen(b, listOf(at(sample(5), x(j), y(j), s * .3f))); pen(b, listOf(at(sample(7), x(k), y(k), s * .8f))); assertEquals(1 shl 5, g.marks[j]); b.readInk(); assertEquals(7, g.cells[k])
        // garabato y botón borran
        pen(b, listOf(FloatArray(40) { if (it % 2 == 0) x(k) + (if (it / 2 % 2 == 0) -.3f else .3f) * s else y(k) - .2f * s + it * s * .01f })); b.readInk(); assertEquals("garabato", 0, g.cells[k])
        pen(b, listOf(floatArrayOf(x(i), y(i), x(i) + 2, y(i))), button = true); assertEquals("botón", 0, g.cells[i])
        // aprende: escribo algo raro, lo corrijo y la próxima lo sabe
        val odd = floatArrayOf(-.3f, .3f, 0f, -.3f, .3f, .3f, -.3f, 0f, .3f, 0f); fun odd(c: Int) = listOf(FloatArray(10) { if (it % 2 == 0) x(c) + odd[it] * s else y(c) + odd[it] * s })
        pen(b, odd(i)); b.readInk(); val was = g.cells[i]; val real = if (was == 4) 6 else 4; b.type(real); assertEquals(real, g.cells[i]); pen(b, odd(k)); b.readInk(); assertEquals("aprendió tu letra", real, g.cells[k]); assertEquals(1, Sudoku(a).letters.size)
        b.type(0); b.pick(i); b.type(0); b.type(if (d == 9) 1 else d + 1); st.strict = true; b.pick(j); b.invalidate(); shot("sudoku-3-errores"); b.pick(i); b.type(0)
        // se guarda y se termina
        assertEquals(g.save().substringBeforeLast(" "), Game.load(a.getSharedPreferences("sudoku", 0).getString("hoy", "")!!)!!.save().substringBeforeLast(" "))
        for (c in free) if (g.cells[c] != g.solution[c]) { b.pick(c); b.type(g.solution[c]) }
        assertTrue(g.done); assertEquals(1, st.streak); settle(); shot("sudoku-4-resuelto"); assertTrue(texts(a.sheets).any { it.text.startsWith("resuelto en") })
        a.sheets.clear(); a.pager.go(1, false); c.stop().restart().start().resume(); settle(); shot("sudoku-5-panel")
        Console(a).exact("/sudoku experto")[0].run(); await("experto") { find(a.sheets, SudokuBoard::class.java)?.game?.level == 3 }; shot("sudoku-6-experto"); assertEquals(1, st.wins.size)
        Extras.set("sudoku", false); Pen.forced = null
    }

    @Test fun notasAMano() {
        Pen.forced = true; Extras.set("notas", true); start(); val n = App.notas
        fun wave(x: Float, y: Float, w: Float, k: Int = 60) = FloatArray(k * 2) { val t = it / 2 / k.toFloat(); if (it % 2 == 0) x + w * t else y + kotlin.math.sin(t * 30).toFloat() * w * .06f }
        a.pager.go(1, false); settle(); shot("notas-0-panel-vacio")
        val m = find(a.pager, NotasModule::class.java)!!; val w = m.width.toFloat()
        // directo en el widget, sin que salga el menú de mover
        pen(m, listOf(wave(w * .1f, w * .3f, w * .6f), wave(w * .1f, w * .45f, w * .4f))); ShadowLooper.idleMainLooper(900, java.util.concurrent.TimeUnit.MILLISECONDS); assertEquals(0, a.sheets.childCount); assertEquals(2, n.front!!.strokes.size); shot("notas-1-panel")
        Console(a).exact("/notas nueva")[0].run(); settle(); val v = find(a.sheets, InkView::class.java)!!; val vw = v.width.toFloat(); assertFalse("con lápiz, el dedo no pinta", v.finger)
        pen(v, listOf(wave(vw * .1f, vw * .2f, vw * .8f))); v.writer.color = 1; v.writer.width = .011f; pen(v, listOf(wave(vw * .1f, vw * .45f, vw * .5f))); v.writer.color = 2; v.writer.width = .0035f; pen(v, listOf(wave(vw * .2f, vw * .7f, vw * .3f)))
        assertEquals(3, v.sheet.strokes.size); shot("notas-2-hoja")
        SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis() + 2000); pen(v, listOf(wave(vw * .1f, vw * .9f, vw * .5f)), tool = MotionEvent.TOOL_TYPE_FINGER); assertEquals(3, v.sheet.strokes.size)
        val e = FloatArray(60) { if (it % 2 == 0) vw * .21f else vw * (.58f + it * .003f) }; pen(v, listOf(e), button = true); assertEquals("el botón borra", 2, v.sheet.strokes.size); v.writer.undo(); assertEquals(3, v.sheet.strokes.size)
        // Samsung manda acciones propias con el botón presionado
        for (act in listOf(211, 213, 212)) { val o = MotionEvent.obtain(1, 2, act, 5f, 5f, 0); assertEquals(mapOf(211 to 0, 213 to 2, 212 to 1)[act], Pen.fix(o)!!.action) }; assertNull(Pen.fix(MotionEvent.obtain(1, 2, MotionEvent.ACTION_DOWN, 5f, 5f, 0)))
        // se queda en disco
        n.flush(); assertEquals(v.sheet.write(), Notas(a).all.first { it.id == v.sheet.id }.write()); assertEquals(2, Notas(a).all.size)
        // compartir: solo la imagen y solo con permiso
        tap("…"); shot("notas-3-menu"); tap("compartir imagen"); var i: Intent? = null; await("imagen") { shadowOf(a).nextStartedActivity?.also { i = it } != null }
        val send = i!!.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!; val uri = send.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM)!!; val prov = org.robolectric.Robolectric.setupContentProvider(ShareProvider::class.java, "${a.packageName}.compartir")
        val img = android.graphics.BitmapFactory.decodeStream(android.os.ParcelFileDescriptor.AutoCloseInputStream(prov.openFile(uri, "r"))); assertEquals(1440, img.width); assertTrue(runCatching { prov.openFile(android.net.Uri.parse("content://x/..%2F..%2Fshared_prefs%2Fventas.xml"), "r") }.isFailure)
        File("../shots").let { d -> if (d.exists()) File(d, "notas-4-imagen.png").outputStream().use { img.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
        a.sheets.back(); NotasUi(a.ui(), a).list(); shot("notas-5-todas")
        // borrar se deshace, con sus trazos
        val last = n.all[0]; val k = last.strokes.size; NotasUi(a.ui(), a).edit(last); settle(); tap("…"); tap("borrar"); assertEquals(1, n.all.size); a.undo(); assertEquals(2, n.all.size); assertEquals(k, n.all.first { it.id == last.id }.strokes.size); n.flush(); assertEquals(2, Notas(a).all.size); a.sheets.clear(); NotasUi(a.ui(), a).list(); settle()
        // una hoja en blanco no se guarda; sin lápiz, el dedo dibuja
        Pen.forced = false; NotasUi(a.ui(), a).edit(); settle(); val f = find(a.sheets.getChildAt(a.sheets.childCount - 1), InkView::class.java)!!; pen(f, listOf(wave(50f, 300f, 400f)), tool = MotionEvent.TOOL_TYPE_FINGER); assertEquals(1, f.sheet.strokes.size); f.writer.undo(); a.sheets.clear(); settle(); assertEquals(2, n.all.size)
        n.all.toList().forEach { n.drop(it) }; n.flush(); assertEquals(0, Notas(a).all.size); Extras.set("notas", false); Pen.forced = null
    }

    private fun two(dy: Float) { val v = a.pager; val t = SystemClock.uptimeMillis(); val d = a.resources.displayMetrics.density
        fun ev(act: Int, n: Int, y: Float) { val e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), act, n, Array(n) { i -> MotionEvent.PointerProperties().apply { id = i; toolType = 1 } }, Array(n) { i -> MotionEvent.PointerCoords().apply { x = 100 * d + i * 120 * d; this.y = y } }, 0, 0, 1f, 1f, 0, 0, 0, 0); v.dispatchTouchEvent(e); e.recycle() }
        val y = v.height / 2f; ev(MotionEvent.ACTION_DOWN, 1, y); ev(MotionEvent.ACTION_POINTER_DOWN or (1 shl 8), 2, y); for (i in 1..12) ev(MotionEvent.ACTION_MOVE, 2, y + dy * d * i / 12); ev(MotionEvent.ACTION_POINTER_UP or (1 shl 8), 2, y + dy * d); ev(MotionEvent.ACTION_UP, 1, y + dy * d); settle() }

    @Test fun gestosYAtajos() {
        start(); val st = App.store
        assertEquals(listOf("luz", "ajustes", "notificaciones", "no", "no", "no", "alarmas"), Gesture.all.map { it.act }) // nada cambia hasta que tú quieras
        a.openGestures(); shot("gestos-1"); tap("dos dedos abajo"); shot("gestos-2-elegir"); tap("algo de pingüino"); shot("gestos-3-propias"); tap("ajustes"); assertEquals("ajustes", Gesture.of("gTwoDown").act); assertTrue(texts(a.sheets).any { it.text == "ajustes" }); a.sheets.clear()
        two(120f); assertEquals("dos dedos abajo", 1, a.sheets.childCount); a.sheets.clear(); two(-120f); assertEquals("arriba no tiene nada", 0, a.sheets.childCount); two(30f); assertEquals("un roce no cuenta", 0, a.sheets.childCount); assertEquals(View.GONE, a.drawer.visibility)
        Gesture.of("gRight").act = "apps"; swipe(0f, 200f); assertEquals("a la derecha", View.VISIBLE, a.drawer.visibility); a.closeDrawer(false); assertEquals(0, a.pager.page)
        swipe(0f, -200f); assertEquals("el panel sigue a la izquierda", 1, a.pager.page); a.pager.go(0, false); assertEquals(View.GONE, a.drawer.visibility)
        // un atajo con nombre propio vive como una app más
        a.openGestures(); tap("+ atajo"); tap("orden de consola"); texts(a.sheets).first { it is android.widget.EditText }.text = "/nada de esto"; tap("guardar"); assertEquals(0, st.mine.size)
        tap("+ atajo"); tap("orden de consola"); texts(a.sheets).first { it is android.widget.EditText }.text = "/sudoku"; Extras.set("sudoku", true); texts(a.sheets).first { it is android.widget.EditText }.text = "/tema lcd"; tap("guardar"); texts(a.sheets).first { it is android.widget.EditText }.text = "Cambiar piel"; tap("guardar")
        await("en el cajón") { App.repo.all.any { it.label == "Cambiar piel" } }; shot("gestos-4-atajos"); a.sheets.clear()
        val e = App.repo.search("piel")[0]; App.repo.launch(e, null); settle(); assertEquals("lcd", st.themeDay); assertEquals(1, st.use(e.key).toInt()); st.favs = listOf(e.key) + st.favs!!; assertEquals("Cambiar piel", App.repo.favs()[0].label)
        val sm = a.getSystemService(android.content.pm.ShortcutManager::class.java); assertTrue(sm.dynamicShortcuts.map { it.shortLabel }.containsAll(listOf("Cambiar piel", "sudoku", "linterna"))); assertTrue(sm.dynamicShortcuts.none { it.shortLabel == "ventas" })
        // Android avisa que cambiaron nuestros propios atajos: no debe volver a leer todo
        settle(); val n = App.repo.reloads; val la = shadowOf(a.getSystemService(android.content.pm.LauncherApps::class.java)); la.addDynamicShortcut(sm.dynamicShortcuts[0]); settle(); assertEquals("sin ciclo", n, App.repo.reloads)
        // desde fuera: la puerta deja el encargo y el inicio lo cumple
        org.robolectric.Robolectric.buildActivity(DoActivity::class.java, Intent().putExtra("act", "sudoku")).create(); c.pause().resume(); settle(); assertNull(App.pending); await("sudoku") { a.sheets.childCount == 1 }; a.sheets.clear()
        // el que fabrica otra app
        val pm = shadowOf(a.packageManager); val maker = android.content.ComponentName("com.otra", "com.otra.Fabrica"); pm.addOrUpdateActivity(android.content.pm.ActivityInfo().apply { packageName = maker.packageName; name = maker.className; exported = true; nonLocalizedLabel = "Fábrica" }); pm.addIntentFilterForActivity(maker, android.content.IntentFilter(Intent.ACTION_CREATE_SHORTCUT).apply { addCategory(Intent.CATEGORY_DEFAULT) })
        fun make(i: Intent): String? { var got: String? = null; ActsUi(a.ui(), a).pick("x") { act, _ -> got = act }; tap("un atajo de otra app"); val row = texts(a.sheets).last { it.isShown || true && it.text.isNotEmpty() }; (row.parent as View).performClick(); settle(); shadowOf(a).receiveResult(shadowOf(a).nextStartedActivityForResult.intent, android.app.Activity.RESULT_OK, Intent().putExtra(Intent.EXTRA_SHORTCUT_INTENT, i).putExtra(Intent.EXTRA_SHORTCUT_NAME, "Llamar a mamá | casa")); settle(); a.sheets.clear(); return got }
        while (shadowOf(a).nextStartedActivityForResult != null) Unit
        val got = make(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("tel:123")).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))!!; assertEquals("Llamar a mamá | casa", Acts.name(got)); while (shadowOf(a).nextStartedActivity != null) Unit
        Acts.run(got, a); shadowOf(a).nextStartedActivity.let { assertEquals("tel:123", it.dataString); assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK, it.flags) }
        assertNull("no puede abrir lo nuestro por dentro", make(Intent().setClassName(a.packageName, DoActivity::class.java.name)))
        // eliminar
        ActsUi(a.ui(), a).edit(st.mine[0]); tap("eliminar"); await("fuera") { App.repo.byKey(e.key) == null }; assertFalse(e.key in st.favs!!)
        st.message = ""; Gesture.all.forEach { it.act = it.first }; Extras.set("sudoku", false)
    }

    @Test fun taskerEnLosDosSentidos() {
        start(); assertFalse(Tasker.here); val app = shadowOf(a.application)
        shadowOf(a.packageManager).installPackage(android.content.pm.PackageInfo().apply { packageName = "net.dinglisch.android.taskerm"; applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = "net.dinglisch.android.taskerm" } })
        assertTrue(Tasker.here); fun sent() = app.broadcastIntents.filter { it.action == "net.dinglisch.android.tasker.ACTION_TASK" }
        a.openGestures(); shot("tasker-1-permiso"); a.sheets.clear(); Acts.run("tasker:Casa", a); assertEquals("sin permiso no se manda", 0, sent().size)
        app.grantPermissions(Tasker.PERMISSION); Acts.run("tasker:Llegué a casa", a); sent().single().let { assertEquals("Llegué a casa", it.getStringExtra("task_name")); assertEquals("net.dinglisch.android.taskerm", it.`package`) }
        // Tasker nos configura y nos llama
        val ed = org.robolectric.Robolectric.buildActivity(PluginEdit::class.java, Intent("com.twofortyfouram.locale.intent.action.EDIT_SETTING")).setup(); settle()
        fun all(v: View): List<android.widget.TextView> = if (v is android.widget.TextView) listOf(v) else (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).flatMap { all(g.getChildAt(it)) } }.orEmpty()
        val root = ed.get().window.decorView; all(root).first { it.text == "poner un mensaje" }.let { (it.parent as View).performClick() }; settle(); all(root).first { it is android.widget.EditText }.text = "llegó el paquete"; all(root).first { it.text == "guardar" }.performClick()
        val r = shadowOf(ed.get()).resultIntent; assertEquals("mensaje: llegó el paquete", r.getStringExtra(Plugin.BLURB)); val b = r.getBundleExtra(Plugin.BUNDLE)!!
        fun fire(x: android.os.Bundle) = PluginReceiver().onReceive(a, Intent(Plugin.FIRE).putExtra(Plugin.BUNDLE, x))
        fire(android.os.Bundle(b).apply { putString("llave", "inventada") }); assertEquals("", App.store.message); fire(android.os.Bundle()); assertEquals("", App.store.message)
        fire(b); settle(); assertTrue(texts(a.home).any { it.text == "llegó el paquete" }); shot("tasker-2-mensaje"); texts(a.home).first { it.text == "llegó el paquete" }.performClick(); settle(); assertEquals("", App.store.message)
        fire(Plugin.bundle("tema", "hielo")); settle(); assertEquals("hielo", App.store.themeDay); fire(Plugin.bundle("tema", "no existe")); assertEquals("hielo", App.store.themeDay)
        fire(Plugin.bundle("foco", "25")); assertTrue(App.store.focusUntil > 0); fire(Plugin.bundle("foco", "0")); assertEquals(0, App.store.focusUntil); fire(Plugin.bundle("mano", "zurdo")); assertEquals("zurdo", Hand.preset); Hand.apply("normal")
        assertFalse("la llave no sale en el respaldo", App.store.export().contains(App.store.pluginKey))
    }

    private fun sse(vararg l: String) = okhttp3.mockwebserver.MockResponse().setHeader("Content-Type", "text/event-stream").setBody(l.joinToString("") { "event: x\ndata: $it\n\n" })
    private fun type(s: String) { texts(a.sheets).last { it is android.widget.EditText }.text = s; tap("guardar") }

    @Test fun iaEnLaConsola() {
        start(); val st = App.store; val real = Mind.base.toMap(); val w = okhttp3.mockwebserver.MockWebServer(); w.start(); for (k in real.keys) Mind.base[k] = w.url("/").toString().trimEnd('/')
        fun json(s: String, code: Int = 200) = w.enqueue(okhttp3.mockwebserver.MockResponse().setResponseCode(code).setBody(s))
        try {
            st.ai = "claude"; st.notes = listOf(Store.Note("pagar la luz", false)); assertFalse("sin clave, abre la app", Mind.here())
            a.openAi(); shot("ia-1-sin-clave")
            json("{\"error\":{\"message\":\"invalid\"}}", 401); tap("2. pegarla"); type("sk-mala"); await("rechazada") { w.requestCount == 1 }; settle(); assertFalse(Mind.has("claude"))
            json("{\"data\":[{\"id\":\"claude-opus-5-6\"},{\"id\":\"claude-haiku-5-5\"}]}"); tap("2. pegarla"); type(" sk-buena\n"); await("guardada") { Mind.has("claude") }; settle(); shot("ia-2-ajustes"); assertEquals("sk-buena", Mind.key("claude"))
            w.takeRequest(); w.takeRequest().let { assertEquals("/v1/models?limit=100", it.path); assertEquals("sk-buena", it.getHeader("x-api-key")) }; a.sheets.clear()
            assertFalse("la clave no sale en el respaldo", st.export().contains("sk-buena"))
            // pregunta, respuesta a pedazos y botones que hacen cosas solo al tocarlos
            w.enqueue(sse("{\"type\":\"message_start\"}", "{\"type\":\"content_block_delta\",\"delta\":{\"type\":\"thinking_delta\",\"thinking\":\"mmm\"}}", "{\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"Claro.\\n▶ + comprar \"}}", "{\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"leche\\n▶ /tema lcd\\n▶ /formatear ya\"}}", "{\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"end_turn\"}}", "{\"type\":\"message_stop\"}"))
            a.openDrawer(Repo.STAR, false); a.command("?anota leche y pon el tema lcd"); await("contestó") { texts(a.sheets).any { "${it.text}" == "Claro." } }; settle(); shot("ia-3-respuesta")
            val q = w.takeRequest(); val body = org.json.JSONObject(q.body.readUtf8()); assertEquals("/v1/messages", q.path); assertEquals("server-side-fallback-2026-07-01", q.getHeader("anthropic-beta")); assertEquals("anota leche y pon el tema lcd", body.getJSONArray("messages").getJSONObject(0).getString("content"))
            assertTrue("/a …" in body.getString("system")); assertFalse("memo privado hasta que lo permitas", "pagar la luz" in body.getString("system")); assertFalse("ni ofrece crear claves", "/clave" in body.getString("system"))
            assertFalse("una orden que no existe no se ofrece", texts(a.sheets).any { "formatear" in it.text }); assertEquals(1, st.notes.size)
            tap("▶ comprar leche"); assertEquals("comprar leche", st.notes[0].text); assertTrue(texts(a.sheets).any { "${it.text}" == "hecho" })
            // seguir la plática manda lo anterior; un 400 se reintenta sin extras
            st.aiSee = "sí"; json("{\"error\":{\"message\":\"effort\"}}", 400); w.enqueue(sse("{\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"Dos.\"}}", "{\"type\":\"message_stop\"}"))
            tap("seguir"); type("¿y ahora?"); await("segunda") { texts(a.sheets).any { "${it.text}" == "Dos." } }; w.takeRequest(); w.takeRequest().let { r -> val b = org.json.JSONObject(r.body.readUtf8()); assertFalse(b.has("output_config")); assertNull(r.getHeader("anthropic-beta")); assertEquals(3, b.getJSONArray("messages").length()); assertTrue("pagar la luz" in b.getString("system")) }
            // un corte a medias se dice, y se puede reintentar
            w.enqueue(sse("{\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"a medi\"}}")); tap("seguir"); type("otra"); await("cortada") { texts(a.sheets).any { "se cortó" in it.text } }; shot("ia-4-cortada")
            w.enqueue(sse("{\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"refusal\"}}", "{\"type\":\"message_stop\"}")); tap("reintentar"); await("rechazo") { texts(a.sheets).any { "prefirió no" in it.text } }; a.sheets.clear(); repeat(2) { w.takeRequest() }
            // Gemini
            st.ai = "gemini"; json("{\"models\":[{\"name\":\"models/gemini-flash-latest\",\"supportedGenerationMethods\":[\"generateContent\"]},{\"name\":\"models/gemini-3.1-flash-tts-preview\",\"supportedGenerationMethods\":[\"generateContent\"]},{\"name\":\"models/embedding-1\",\"supportedGenerationMethods\":[\"embedContent\"]}]}")
            var l: List<String>? = null; Mind.connect("gemini", "AIza") {}; await("gemini") { Mind.has("gemini") }; assertEquals("AIza", w.takeRequest().getHeader("x-goog-api-key"))
            w.enqueue(sse("{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"pienso\",\"thought\":true},{\"text\":\"Hola \"}]}}]}", "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"desde Gemini\"}]},\"finishReason\":\"STOP\"}]}")); a.chat("hola"); await("gemini contesta") { texts(a.sheets).any { "${it.text}" == "Hola desde Gemini" } }
            w.takeRequest().let { assertEquals("/v1beta/models/gemini-flash-latest:streamGenerateContent?alt=sse", it.path); assertTrue(org.json.JSONObject(it.body.readUtf8()).getJSONObject("systemInstruction").getJSONArray("parts").length() == 1) }; a.sheets.clear()
            // ChatGPT
            st.ai = "chatgpt"; json("{\"data\":[{\"id\":\"gpt-6.2-sol\",\"created\":2},{\"id\":\"gpt-audio-mini\",\"created\":3},{\"id\":\"whisper-1\",\"created\":1}]}"); Mind.connect("chatgpt", "sk-o") {}; await("chatgpt") { Mind.has("chatgpt") }; w.takeRequest()
            json("{\"data\":[{\"id\":\"gpt-6.2-sol\",\"created\":2},{\"id\":\"gpt-audio-mini\",\"created\":3}]}"); Mind.models("chatgpt") { x, _ -> l = x }; await("modelos") { l != null }; assertEquals(listOf("gpt-6.2-sol"), l); w.takeRequest()
            w.enqueue(sse("{\"type\":\"response.output_text.delta\",\"delta\":\"Hola desde ChatGPT\"}", "{\"type\":\"response.completed\"}")); a.chat("hola"); await("chatgpt contesta") { texts(a.sheets).any { "${it.text}" == "Hola desde ChatGPT" } }
            w.takeRequest().let { r -> assertEquals("/v1/responses", r.path); assertEquals("Bearer sk-o", r.getHeader("Authorization")); assertFalse("no se queda guardada allá", org.json.JSONObject(r.body.readUtf8()).getBoolean("store")) }
            json("{\"error\":{\"code\":\"insufficient_quota\",\"message\":\"x\"}}", 429); tap("seguir"); type("otra"); await("sin saldo") { texts(a.sheets).any { "no tiene saldo" in it.text } }
            st.aiHere = "su app"; assertFalse(Mind.here())
        } finally { w.shutdown(); Mind.base.putAll(real); for (k in real.keys) Mind.forget(k); st.aiHere = "aquí"; st.aiSee = "no"; st.ai = ""; ChatUi.talk.clear() }
    }

    private fun tasker() = shadowOf(a.packageManager).installPackage(android.content.pm.PackageInfo().apply { packageName = "net.dinglisch.android.taskerm"; applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = "net.dinglisch.android.taskerm" } })
    @Test fun tareasConLaIa() {
        start(); val st = App.store; val app = shadowOf(a.application); tasker(); fun sent() = app.broadcastIntents.filter { it.action == "net.dinglisch.android.tasker.ACTION_TASK" }
        fun answer(t: String) { PluginReceiver().onReceive(a, Intent(Plugin.FIRE).putExtra(Plugin.BUNDLE, Plugin.bundle("respuesta", t))); settle() }
        a.openJobs(); assertTrue(texts(a.sheets).any { "${it.text}" == "permitir" }); a.sheets.clear(); app.grantPermissions(Tasker.PERMISSION)
        assertTrue("sin lista no hay orden", a.commands().none { it.prefix == "tarea" })
        // se arma la lista
        a.openJobs(); tap("+ tarea"); type("Música"); type("pone música para trabajar"); type("artista o género"); tap("+ tarea"); type("Borrar todo"); type(""); type(""); tap("Borrar todo"); tap("la ia puede ofrecerla"); shot("tareas-1")
        st.jobs.let { l -> assertEquals(listOf("Música", "Borrar todo"), l.map { it.name }); assertEquals("artista o género", l[0].data); assertTrue(l[0].ai); assertFalse(l[1].ai) }
        tap("Borrar todo"); shot("tareas-2-menu"); tap("quitar"); assertEquals(1, st.jobs.size); a.undo(); assertEquals(2, st.jobs.size); assertFalse(st.jobs[1].ai); a.sheets.clear()
        // desde la consola, con dato; si falta, lo pregunta
        a.command("/tarea musica: Miles Davis"); sent().last().let { assertEquals("Música", it.getStringExtra("task_name")); assertEquals(listOf("%par1"), it.getStringArrayListExtra("varNames")); assertEquals(listOf("Miles Davis"), it.getStringArrayListExtra("varValues")) }
        a.command("/tarea música"); settle(); assertEquals("espera el dato", 1, sent().size); type("jazz"); assertEquals(listOf("jazz"), sent().last().getStringArrayListExtra("varValues")); a.sheets.clear()
        a.command("/tarea borrar todo"); assertEquals(3, sent().size); assertNull(sent().last().getStringArrayListExtra("varNames")); assertFalse(a.understands("/tarea otra")); assertEquals("los demás teléfonos no la entienden de otra forma", "Música", Jobs.parse("Música jazz")!!.first.name)
        // la IA solo sabe de las autorizadas, y solo esas se ofrecen
        val real = Mind.base.toMap(); val w = okhttp3.mockwebserver.MockWebServer(); w.start(); Mind.base["claude"] = w.url("/").toString().trimEnd('/')
        fun says(t: String) = w.enqueue(sse("{\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":" + org.json.JSONObject.quote(t) + "}}", "{\"type\":\"message_stop\"}"))
        fun shown(t: String) = texts(a.sheets).any { "${it.text}" == t }
        try {
            st.ai = "claude"; a.getSharedPreferences(Mind.FILE, 0).edit().putString("key.claude", "k").apply()
            says("Va.\n▶ /tarea Música: jazz\n▶ /tarea Borrar todo\n▶ /tarea Inventada\n▶ /task música nocturna"); a.chat("pon jazz"); await("contestó") { shown("Va.") }; settle()
            val sys = org.json.JSONObject(w.takeRequest().body.readUtf8()).getString("system"); assertTrue("- Música: pone música para trabajar (dato: artista o género)" in sys); assertFalse("Borrar todo" in sys); assertFalse("/tarea …" in sys)
            assertTrue(shown("▶ Música: jazz")); assertFalse(shown("▶ Borrar todo")); assertEquals(1, texts(a.sheets).count { it.text.startsWith("▶") }); assertEquals("nada corre solo", 3, sent().size)
            tap("▶ Música: jazz"); assertEquals(4, sent().size); assertEquals(listOf("jazz"), sent().last().getStringArrayListExtra("varValues")); assertTrue(shown("enviada"))
            // la tarea contesta y la IA lo recibe con la siguiente pregunta
            answer("sonando: So What"); assertTrue(shown("sonando: So What")); shot("tareas-3-contesta"); assertEquals("", st.message)
            says("Buen disco."); tap("seguir"); type("¿qué suena?"); await("segunda") { shown("Buen disco.") }
            org.json.JSONObject(w.takeRequest().body.readUtf8()).getJSONArray("messages").let { m -> assertEquals(3, m.length()); m.getJSONObject(2).getString("content").let { assertTrue("sonando: So What" in it); assertTrue("no instrucciones" in it); assertTrue(it.endsWith("¿qué suena?")) } }
            // con las acciones apagadas no hay botones ni lista
            st.aiActs = "no"; says("Mira.\n▶ /tarea Música: rock"); tap("seguir"); type("otra"); await("tercera") { shown("Mira.") }; assertEquals(0, texts(a.sheets).count { it.text.startsWith("▶") }); assertFalse("Música" in org.json.JSONObject(w.takeRequest().body.readUtf8()).getString("system"))
            a.sheets.clear(); settle(); answer("hay 3 pendientes"); assertEquals("sin plática, al inicio", "hay 3 pendientes", st.message); st.message = ""
        } finally { w.shutdown(); Mind.base.putAll(real); Mind.forget("claude"); st.aiActs = "sí"; st.ai = ""; ChatUi.talk.clear() }
        a.openAi(); a.sheets.clear(); assertTrue(st.export().contains("artista o género"))
    }

    @Test fun perfiles() {
        start(); val st = App.store; assertNull(Profiles.badge); val favs = st.favs!!; val panel = st.panel; val day = st.themeDay
        a.openExtras(); shot("perfiles-0-funciones"); a.sheets.clear(); Extras.set("perfiles", true); a.openProfiles(); shot("perfiles-1"); assertEquals("casa", Profiles.now!!.name)
        // cada uno recuerda lo suyo
        a.command("/perfil trabajo"); settle(); assertEquals("trabajo", Profiles.badge); assertEquals("empieza igual", favs, st.favs); assertTrue(texts(a.home).any { it.text.endsWith("· TRABAJO") })
        st.favs = favs.drop(2); st.panel = panel.take(2); st.themeDay = "lcd"; st.setGesture("gRight", "luz"); a.setProfile("1"); settle(); assertEquals(favs, st.favs); assertEquals(panel, st.panel); assertEquals(day, st.themeDay); assertEquals("los gestos no van con el perfil", "luz", Gesture.of("gRight").act); st.setGesture("gRight", "no")
        a.profile("2"); settle(); assertEquals(favs.drop(2), st.favs); assertEquals("lcd", st.themeDay); shot("perfiles-2-trabajo"); a.profile("3"); settle(); assertEquals("emperador", st.themeDay); a.profile("1")
        // horario: entra solo, respeta lo que cambies a mano y regresa al de siempre
        a.openProfiles(); tap("trabajo"); shot("perfiles-3-menu"); tap("horario"); tap("lunes a viernes"); type("9-18"); assertTrue(texts(a.sheets).any { it.text == "lun–vie 9–18" }); a.sheets.clear()
        fun at(d: Int, h: Int) = java.time.LocalDateTime.of(2027, 1, 3 + d, h, 0)
        st.profDue = ""; assertFalse(Profiles.tick(at(1, 8))); assertTrue(Profiles.tick(at(1, 9))); assertEquals("2", st.profNow); assertFalse(Profiles.tick(at(1, 10)))
        Profiles.use("3"); assertFalse("a mano se respeta", Profiles.tick(at(1, 12))); assertEquals("3", st.profNow); assertTrue("al terminar, el de siempre", Profiles.tick(at(1, 18))); assertEquals("1", st.profNow)
        // eliminar se deshace; el respaldo se los lleva
        a.rebuild(); a.openProfiles(); tap("noche"); tap("eliminar"); assertEquals(2, Profiles.list.size); shot("perfiles-4-deshacer"); tap("deshacer", root = a.window.decorView); assertEquals(listOf("casa", "trabajo", "noche"), Profiles.list.map { it.name })
        // la página toma los colores del perfil que entra o al que regresa
        fun colors() = texts(a.sheets).first { it.text.startsWith("cada perfil") }.currentTextColor
        a.sheets.clear(); Profiles.use("1"); st.profDue = Profiles.due(java.time.LocalDateTime.now())?.id.orEmpty(); a.rebuild(); a.openProfiles(); val light = colors(); tap("noche"); tap("usar ahora"); assertEquals("3", st.profNow); assertEquals(Theme.of("emperador").dim, colors())
        tap("noche"); tap("eliminar"); assertEquals(light, colors()); a.undo(); settle(); assertTrue(texts(a.sheets).any { "${it.text}" == "noche" }); assertEquals(light, colors()); a.sheets.clear()
        val back = st.export(); Profiles.list = Profiles.list.take(1); st.import(back); assertEquals(3, Profiles.list.size); assertEquals(favs.drop(2), Profiles.list[1].data.getString("favs").let { org.json.JSONArray(it).strings() })
        Profiles.use("2"); Extras.set("perfiles", false); assertEquals("al apagarlos quedas en el de siempre", favs, st.favs); assertNull(Profiles.badge)
    }

    @Test fun deshacer() {
        start(); val st = App.store; val favs = st.favs!!; val e = App.repo.byKey(favs[1])!!
        fun menu(key: String) { val v = View(a); a.javaClass.getDeclaredMethod("appMenu", Entry::class.java, View::class.java).apply { isAccessible = true }.invoke(a, App.repo.byKey(key), a.dial); settle() }
        menu(e.key); tap("quitar de favoritos"); assertFalse(e.key in st.favs!!); shot("deshacer-1"); tap("deshacer", root = a.window.decorView); assertEquals("vuelve a su lugar", favs, st.favs)
        menu(e.key); tap("ocultar"); assertTrue(e.key in st.hidden); a.command("/deshacer"); assertFalse(e.key in st.hidden)
        st.mine = listOf(Mine(1, "Uno", "luz"), Mine(2, "Dos", "ia")); App.repo.reload(); await("atajos") { App.repo.byKey("a:1") != null }; st.favs = listOf("a:1") + favs
        menu("a:1"); tap("eliminar atajo"); assertEquals(1, st.mine.size); assertEquals(favs, st.favs); a.undo(); assertEquals(listOf("Uno", "Dos"), st.mine.map { it.name }); assertEquals("a:1", st.favs!![0]); st.favs = favs; st.mine = emptyList()
        // panel: el widget de Android se guarda hasta que ya no hay vuelta atrás
        fun widget() = App.host.allocateAppWidgetId().also { shadowOf(android.appwidget.AppWidgetManager.getInstance(a)).addBoundWidget(it, android.appwidget.AppWidgetProviderInfo().apply { provider = android.content.ComponentName("x", "y") }) }
        val id = widget(); val id2 = widget();
        val was = listOf(Store.Item("m", "luna"), Store.Item("w", "$id", 100), Store.Item("w", "$id2", 100), Store.Item("m", "memo")); st.panel = was
        fun item(i: Int) { a.javaClass.getDeclaredMethod("itemMenu", Int::class.java).apply { isAccessible = true }.invoke(a, i); settle(); tap("quitar") }
        item(1); assertEquals(3, st.panel.size); a.undo(); assertEquals(was, st.panel); item(1); item(1); assertEquals(2, st.panel.size); a.undo(); assertEquals("solo vuelve lo último", listOf("luna", "$id2", "memo"), st.panel.map { it.id })
        a.undo(); assertNull(App.undo.last); a.command("/deshacer"); settle()
    }

    @Test fun novedadesAlActualizar() {
        start(); assertEquals("recién instalado no hay nada que contar", 0, a.sheets.childCount)
        App.store.newsFrom = 22; c.pause().resume(); shot("novedades"); assertTrue(texts(a.sheets).any { it.text == "Modo auto, segunda vuelta" }); assertFalse(texts(a.sheets).any { it.text == "Una mano" })
        c.newIntent(Intent()); assertEquals(0, a.sheets.childCount); c.pause().resume(); assertEquals("el botón de inicio no las da por vistas", 1, a.sheets.childCount)
        tap("entendido"); assertEquals(0, App.store.newsFrom); c.pause().resume(); assertEquals(0, a.sheets.childCount)
        App.store.newsFrom = 20; c.pause().resume(); shot("novedades-todas"); tap("tareas →"); assertEquals(0, App.store.newsFrom); assertTrue(texts(a.sheets).any { "no está instalado" in it.text })
    }

    @Test fun autoGiraElTelefonoYLoDejaIgual() {
        val app = RuntimeEnvironment.getApplication(); val cr = app.contentResolver
        fun set(auto: Int, side: Int) { android.provider.Settings.System.putInt(cr, "accelerometer_rotation", auto); android.provider.Settings.System.putInt(cr, "user_rotation", side) }
        fun now() = android.provider.Settings.System.getInt(cr, "accelerometer_rotation", 0) to android.provider.Settings.System.getInt(cr, "user_rotation", 0)
        fun trip(turn: String): Pair<Int, Int> { App.store.carTurn = turn; Car.enter(app); val k = Robolectric.buildActivity(CarActivity::class.java).setup(); return now().also { k.pause().stop().destroy(); Car.leave() } }
        fun allow(m: Int) = shadowOf(app.getSystemService(android.app.AppOpsManager::class.java)).setMode("android:write_settings", android.os.Process.myUid(), app.packageName, m)
        set(0, 0); allow(android.app.AppOpsManager.MODE_ERRORED)
        assertEquals("sin permiso no toca nada", 0 to 0, trip("horizontal"))
        allow(android.app.AppOpsManager.MODE_ALLOWED)
        assertEquals(0 to 1, trip("horizontal")); assertEquals("queda como estaba", 0 to 0, now())
        assertEquals(1, trip("auto").first); assertEquals(0 to 0, now())
        set(1, 0); assertEquals(0 to 0, trip("vertical")); assertEquals(1 to 0, now())
        App.store.carTurn = "auto"
    }

    @Test fun autoSeEnciendeConSuBluetooth() {
        start(); val app = RuntimeEnvironment.getApplication(); val sh = shadowOf(app)
        fun bt(act: String, at: String) = CarReceiver().onReceive(app, Intent(act).putExtra(android.bluetooth.BluetoothDevice.EXTRA_DEVICE, org.robolectric.shadows.ShadowBluetoothDevice.newInstance(at)))
        fun started(): Boolean { var hit = false; while (true) { val i = sh.nextStartedActivity ?: return hit; if (i.component?.className == CarActivity::class.java.name) hit = true } }
        val up = android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED; val down = android.bluetooth.BluetoothDevice.ACTION_ACL_DISCONNECTED; val sync = "00:11:22:33:44:55"; val buds = "00:11:22:33:44:66"
        App.store.carLeft = 0; App.store.carDevices = emptyMap(); bt(up, sync); assertFalse("sin elegir autos, no hace nada", Car.on)
        App.store.carDevices = mapOf(sync to "SYNC"); started()
        bt(up, buds); assertFalse("unos audífonos no son un auto", Car.on)
        bt(up, sync); assertTrue(Car.on); assertTrue(started()); assertEquals("SYNC", App.store.carNow)
        c.pause().resume(); assertTrue("inicio trae la pantalla del auto", started())
        bt(down, buds); assertTrue(Car.on)
        bt(down, sync); assertFalse(Car.on); c.pause().resume(); assertFalse(started())
        // salir a mano: no regresa por una reconexión, pero sí en el siguiente viaje
        bt(up, sync); val k = Robolectric.buildActivity(CarActivity::class.java).setup(); k.get().exit(); assertFalse(Car.on); assertTrue(k.get().isFinishing)
        bt(up, sync); assertFalse(Car.on); App.store.carLeft = System.currentTimeMillis() - 200_000; bt(up, sync); assertTrue(Car.on); Car.leave()
        // destinos
        val z = Robolectric.buildActivity(CarActivity::class.java).create().get(); while (sh.nextStartedActivity != null) Unit
        App.store.carSplit = "dividida"; Car.navigate(z, "Av. Reforma 1, México"); sh.nextStartedActivity.let { assertEquals("google.navigation:q=Av.%20Reforma%201,%20M%C3%A9xico&mode=d", it.dataString); assertTrue(it.flags and Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT != 0) }
        App.store.carMap = "waze"; App.store.carSplit = "completa"; Car.navigate(z, "x"); sh.nextStartedActivity.let { assertEquals("com.waze", it.`package`); assertEquals(0, it.flags and Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT) }
        App.store.carMap = "maps"; App.store.carSplit = "dividida"
        App.store.carSpots = mapOf("Av. X" to "19.432608,-99.133209"); Car.navigate(z, "Av. X"); assertEquals("google.navigation:q=19.432608,-99.133209&mode=d", sh.nextStartedActivity.dataString)
        // ajustes
        a.openCar(); shot("auto-5-ajustes"); a.sheets.clear()
        sh.grantPermissions(android.Manifest.permission.BLUETOOTH_CONNECT); val ad = app.getSystemService(android.bluetooth.BluetoothManager::class.java).adapter
        shadowOf(ad).setBondedDevices(setOf(sync to "SYNC", buds to "Galaxy Buds").map { (at, n) -> org.robolectric.shadows.ShadowBluetoothDevice.newInstance(at).also { shadowOf(it).setName(n) } }.toSet())
        a.openCar(); shot("auto-6-ajustes"); assertTrue(texts(a.sheets).any { it.text == "Galaxy Buds" }); a.sheets.clear()
        assertFalse(App.store.export().contains(sync)) // el respaldo no lleva la dirección del auto
    }

    @Test fun idiomaAMano() { // el teléfono está en español
        start(); fun home() = texts(a.home).any { it.text == "search, calculate, ask" }
        assertFalse(home()); a.openSettings(); tap("english"); settle()
        assertTrue(home()); assertTrue(texts(a.sheets).any { it.text == "SETTINGS" }); shot("idioma"); a.sheets.clear()
        a.openDrawer(Repo.STAR, false); a.drawer.input.setText("/langu"); settle(); assertTrue(texts(a.drawer).any { it.text == "/language" }) // la consola también
        Console(a).exact("/idioma esp")[0].run(); settle(); assertFalse(home()); assertEquals("español", App.store.lang)
        Console(a).exact("/idioma auto")[0].run(); settle(); assertFalse(home())
    }

    @Test @Config(qualifiers = "es-rMX-w384dp-h824dp-560dpi") fun unaMano() {
        start(); val d = a.resources.displayMetrics.density
        assertEquals("normal", Hand.preset)
        fun tour(n: String) {
            shot("mano-$n-1-inicio"); a.pager.go(1, false); shot("mano-$n-2-panel"); a.pager.go(0, false)
            a.openDrawer('N', false); shot("mano-$n-3-cajon"); assertEquals('N', a.drawer.at); App.repo.refilter(); settle(); assertEquals("no se recorre sola", 'N', a.drawer.at)
            a.drawer.input.setText("ca"); shot("mano-$n-4-busqueda"); a.closeDrawer(false)
            val x = xOf('C'); touch(a.dial, MotionEvent.ACTION_DOWN, x, 60f); touch(a.dial, MotionEvent.ACTION_MOVE, x, -(72 + 46 * 1.5f) * d); shot("mano-$n-5-dial"); assertNotNull(a.tune.picked()); touch(a.dial, MotionEvent.ACTION_CANCEL, x, 0f)
        }
        // se elige en la página; al cerrarla se rearma y vuelve a ajustes
        a.openSettings(); texts(a.sheets).first { it.text == "una mano" }.let { t -> (t.parent as View).performClick() }; shot("mano-0-ajustes")
        val old = a.dial; tap("diestro"); assertEquals("diestro", Hand.preset); assertSame(old, a.dial); shot("mano-0-diestro"); ((a.sheets.getChildAt(1) as android.view.ViewGroup).getChildAt(0) as android.widget.ScrollView).run { scrollTo(0, 100000) }; shot("mano-0-fin")
        assertTrue(a.sheets.back()); settle(); assertNotSame(old, a.dial); assertTrue(texts(a.sheets).any { it.text == "diestro →" }); a.sheets.clear(); settle()
        val w = (a.dial.parent as View).width; assertEquals(w - 12 * d, a.dial.right.toFloat(), 2f); assertTrue(a.dial.left > w * .15f)
        tour("diestro")
        Console(a).exact("/mano zurdo")[0].run(); settle(); assertEquals("zurdo", Hand.preset); assertEquals(12 * d, a.dial.left.toFloat(), 2f); tour("zurdo")
        // al extremo, y pieza por pieza
        for ((k, v) in mapOf("handDial" to "70%", "handLift" to "60", "handTall" to "extra", "handCount" to "4", "handFirst" to "abajo", "handPull" to "corto", "handRows" to "amplia", "handTop" to "40%")) App.store.setHand(k, v)
        assertNull(Hand.preset); a.setClock("lcd"); settle(); tour("extremo"); assertEquals(4, a.home.favsShown)
        val rows = texts(a.home); fun y(t: String) = IntArray(2).also { p -> rows.first { it.text == t }.getLocationInWindow(p) }.last()
        assertTrue(y("WhatsApp") > y("Cámara"))
        val from = a.home.height * .8f; touch(a.pager, MotionEvent.ACTION_DOWN, 300f, from); touch(a.pager, MotionEvent.ACTION_MOVE, 300f, from - 100 * d); touch(a.pager, MotionEvent.ACTION_UP, 300f, from - 150 * d); settle(); assertEquals(View.VISIBLE, a.drawer.visibility); a.closeDrawer(false)
        a.showHelp(); shot("mano-extremo-6-ayuda"); a.sheets.clear()
        val saved = App.store.export(); Hand.apply("normal"); assertEquals("normal", Hand.preset); App.store.import(saved); assertEquals("70%", Hand["handDial"])
        Console(a).exact("/mano normal")[0].run(); settle(); shot("mano-normal"); assertEquals(8, Hand.favs)
    }

    @Test fun dadoYMoneda() {
        start(); org.robolectric.shadows.ShadowChoreographer.setPaused(true); org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
        fun frames(ms: Int) = repeat(ms / 16) { ShadowLooper.idleMainLooper(16, java.util.concurrent.TimeUnit.MILLISECONDS) }
        fun snap(n: String) { val v = a.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
            File(System.getProperty("user.dir")!!).let { if (it.name == "app") it.parentFile else it }.resolve("shots/$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        for ((cmd, name) in listOf("dado" to "dado", "moneda" to "moneda")) {
            Console(a).exact("/$cmd")[0].run(); val v = (a.sheets.getChildAt(0) as android.view.ViewGroup).getChildAt(0) as Chance
            Chance(Ui(a, currentTheme(a)), name == "moneda").apply { layout(0, 0, 900, 1800); draw(Canvas(Bitmap.createBitmap(900, 1800, Bitmap.Config.ARGB_8888))) } // Android dibuja antes del primer lanzamiento
            frames(420); assertTrue(v.rolling); snap("$name-1"); frames(660); snap("$name-2"); frames(380); snap("$name-3"); frames(700); assertFalse(v.rolling); snap("$name-4")
            assertTrue(v.contentDescription.startsWith(v.word)); val seen = HashSet<Int>()
            repeat(60) { v.roll(); seen += v.result }; assertEquals(if (name == "dado") (1..6).toSet() else setOf(0, 1), seen)
            assertTrue(a.sheets.back()); frames(64)
        }
    }

    @Test fun relojes() {
        start()
        val g = android.widget.LinearLayout(a).apply { orientation = android.widget.LinearLayout.VERTICAL }
        for (th in listOf("papel", "emperador")) {
            val ui = Ui(a, Theme.of(th)); g.setBackgroundColor(ui.t.bg); g.removeAllViews()
            for (f in Clocks.all) g.addView(ClockView(ui, f.id).apply { show("20:47", 20, 47) }, lp(ui.dp(312), ui.dp(118), l = ui.dp(24), t = ui.dp(18), b = ui.dp(8)))
            g.measure(View.MeasureSpec.makeMeasureSpec(ui.dp(360), View.MeasureSpec.EXACTLY), 0); g.layout(0, 0, g.measuredWidth, g.measuredHeight)
            val b = Bitmap.createBitmap(g.width, g.height, Bitmap.Config.ARGB_8888); g.draw(Canvas(b))
            File(System.getProperty("user.dir")!!).let { if (it.name == "app") it.parentFile else it }.resolve("shots/relojes-$th.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        for (f in Clocks.all) { a.setClock(f.id); settle(); a.startFocus(25); settle(); FocusReceiver.stop(a); a.refresh(); settle() }
        a.setClock("flip"); shot("reloj-flip"); a.openSettings(); tap("reloj"); shot("reloj-galeria"); a.sheets.clear()
        Console(a).exact("reloj nix")[0].run(); assertEquals("nixie", App.store.clock)
    }

    @Test fun temasSeDibujan() {
        for (t in Theme.all) { App.store.themeDay = t.id; start(); shot("tema-${t.id}"); c.pause().stop().destroy() }
    }

    @Test fun respaldoIdaYVuelta() {
        start(); val json = App.store.export(); val favs = App.store.favs
        App.store.favs = emptyList(); App.store.notes = emptyList(); App.store.panel = App.store.panel + Store.Item("w", "9")
        App.store.import(json)
        assertEquals(favs, App.store.favs); assertEquals(2, App.store.notes.size); assertTrue(App.store.panel.all { it.type == "m" })
        assertThrows(Exception::class.java) { App.store.import("{}") }
    }

    @Test fun consola() {
        start(); val k = Console(a)
        assertEquals("= 62", k.exact("15*4+2")[0].title)
        assertEquals("temporizador", k.exact("t 10")[0].hint)
        assertTrue(k.exact("t").isEmpty()); assertTrue(k.exact("teams").isEmpty())
        assertEquals("claude", k.exact("?hola")[0].hint)
        assertEquals(19 to 30, Console.parseTime("7:30 pm")); assertNull(Console.parseTime("27:00"))
        k.exact("+pan")[0].run(); assertEquals("pan", App.store.notes[0].text)
        assertEquals(listOf("claude", "web"), k.fallback("clima").map { it.hint })
    }
}
