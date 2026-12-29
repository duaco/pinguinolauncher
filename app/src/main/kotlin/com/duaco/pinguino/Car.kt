package com.duaco.pinguino

import android.annotation.SuppressLint
import android.app.Activity
import android.app.KeyguardManager
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Canvas
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.speech.RecognizerIntent
import android.view.Gravity
import android.view.KeyEvent
import android.view.Surface
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.LinearLayout
import java.lang.ref.WeakReference
import java.util.Calendar

/** Modo auto: se enciende al conectarse el Bluetooth de tu auto (o con /auto) y se apaga al desconectarse. */
object Car {
    /** ¿Estamos en modo auto? Si Android cerró el launcher a medio camino, solo sigue si aún suena por Bluetooth. */
    var on: Boolean = false
        get() { if (!read) { read = true; field = App.store.carOn == "sí" && onBluetooth(); if (!field) { App.store.carOn = "no"; Turn.release() } }; return field }
        private set(v) { read = true; field = v; App.store.carOn = if (v) "sí" else "no" }
    private var read = false
    internal var screen: WeakReference<CarActivity>? = null

    private fun onBluetooth() = App.audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }

    fun enter(c: Context, connected: Boolean = false) { on = true; show(c, connected && App.store.carPlay == "sí") }
    /** Android puede negarlo si estás en otra app; entonces aparece al tocar inicio. */
    fun show(c: Context, play: Boolean = false) {
        runCatching { c.startActivity(Intent(c, CarActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION).putExtra(PLAY, play)) }
    }
    fun leave() { on = false; Turn.release(); screen?.get()?.finishAndRemoveTask(); screen = null }

    // ── destinos ──
    /** Abre el mapa; con destino, empieza a navegar. */
    fun navigate(a: Activity, to: String?) = unlocked(a) {
        Turn.hold(a)
        if (App.store.carSplit == "dividida" && App.store.turnTold == "no" && !Turn.can(a) && !Turn.free() && a.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            App.store.turnTold = "sí"; App.repo.toast(tr("Para que el mapa no se ponga vertical: ajustes → modo auto → girar también el mapa", "To keep the map in landscape: settings → car mode → rotate the map too"))
        }
        val spot = to?.let { App.store.carSpots[it] }
        val waze = App.store.carMap == "waze"; val pkg = if (waze) "com.waze" else "com.google.android.apps.maps"
        val i = if (to == null) a.packageManager.getLaunchIntentForPackage(pkg)
            else Intent(Intent.ACTION_VIEW, Uri.parse(if (waze) "https://waze.com/ul?navigate=yes&" + (spot?.let { "ll=$it" } ?: ("q=" + Uri.encode(to))) else "google.navigation:q=" + (spot ?: Uri.encode(to, ",")) + "&mode=d")).setPackage(pkg)
        val split = if (App.store.carSplit == "dividida") Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT else 0
        if (i == null || runCatching { a.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or split)) }.isFailure)
            App.repo.toast(if (waze) tr("Waze no está instalado", "Waze isn't installed") else tr("Google Maps no está instalado", "Google Maps isn't installed"))
    }
    /** Sobre la pantalla bloqueada se controla la música; para abrir otra app, primero se desbloquea. */
    fun unlocked(a: Activity, go: () -> Unit) {
        val k = a.getSystemService(KeyguardManager::class.java)
        if (!k.isKeyguardLocked) return go()
        k.requestDismissKeyguard(a, object : KeyguardManager.KeyguardDismissCallback() { override fun onDismissSucceeded() = go() })
    }

    const val PLAY = "play"
}

/**
 * El giro de todo el teléfono mientras dura el modo auto. En pantalla dividida algunos teléfonos (Samsung) ignoran lo que pide cada app
 * y manda el ajuste: con el giro bloqueado, el mapa vuelve a vertical. Con tu permiso se cambia ese ajuste y al salir queda como estaba.
 */
object Turn {
    private const val AUTO = Settings.System.ACCELEROMETER_ROTATION; private const val SIDE = Settings.System.USER_ROTATION
    private fun get(k: String) = Settings.System.getInt(App.me.contentResolver, k, 0)
    private fun put(k: String, v: Int) { if (get(k) != v) Settings.System.putInt(App.me.contentResolver, k, v) }
    fun can(c: Context) = Settings.System.canWrite(c)
    /** ¿Ya gira solo? */
    fun free() = get(AUTO) == 1

    fun hold(a: Activity) {
        if (!Car.on || !can(a)) return
        if (App.store.turnWas.isEmpty()) App.store.turnWas = "${get(AUTO)},${get(SIDE)}"
        val sides = setOf(Surface.ROTATION_90, Surface.ROTATION_270)
        runCatching { when (App.store.carTurn) {
            "auto" -> put(AUTO, 1)
            "vertical" -> { put(SIDE, Surface.ROTATION_0); put(AUTO, 0) }
            // de qué lado quedó acostado el teléfono: el que ya se ve, o el último
            else -> { put(SIDE, a.getSystemService(android.hardware.display.DisplayManager::class.java).getDisplay(0)?.rotation?.takeIf { it in sides } ?: get(SIDE).takeIf { it in sides } ?: Surface.ROTATION_90); put(AUTO, 0) }
        } }
    }
    fun release() {
        val was = App.store.turnWas.split(','); if (was.size != 2) return
        App.store.turnWas = ""
        runCatching { put(SIDE, was[1].toInt()); put(AUTO, was[0].toInt()) }
    }
}

/** Conexión y desconexión de Bluetooth. Solo le importan los autos que elegiste. */
class CarReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        @Suppress("DEPRECATION") // la variante con clase exige Android 13
        val at = i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)?.address ?: i.getStringExtra("prueba") ?: return // estas acciones solo las puede mandar el sistema
        if (at !in App.store.carDevices || !Extras.on("auto")) return
        when (i.action) {
            // si saliste a mano hace un momento, una reconexión no te regresa
            BluetoothDevice.ACTION_ACL_CONNECTED -> if (System.currentTimeMillis() - App.store.carLeft !in 0..120_000L) { App.store.carNow = App.store.carDevices.getValue(at); Car.enter(c, true) }
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> if (App.store.carNow == App.store.carDevices[at]) Car.leave()
        }
    }
}

/** La pantalla del auto: pocas cosas, enormes. Se acomoda en vertical, en horizontal y en media pantalla junto al mapa. */
class CarActivity : Activity() {
    private lateinit var ui: Ui
    private lateinit var signals: Signals
    private var clock: ClockView? = null; private var time: android.widget.TextView? = null
    private lateinit var title: android.widget.TextView; private lateinit var artist: android.widget.TextView
    lateinit var road: Road; private set
    lateinit var play: Glyph; private set
    private val tick = object : Runnable { override fun run() { refresh(); App.main.postDelayed(this, 1000 - System.currentTimeMillis() % 1000) } }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Car.screen = WeakReference(this); signals = Signals(this)
        setShowWhenLocked(App.store.carLock == "sí"); setTurnScreenOn(true)
        requestedOrientation = when (App.store.carTurn) {
            "vertical" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT; "horizontal" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        }
        build(); wantPlay(intent)
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); wantPlay(i) }
    private fun wantPlay(i: Intent) {
        if (!i.getBooleanExtra(Car.PLAY, false)) return
        i.removeExtra(Car.PLAY)
        App.main.postDelayed({ if (Car.on && signals.media()?.playing != true) key(KeyEvent.KEYCODE_MEDIA_PLAY) }, 4000) // el auto tarda en abrir su canal de audio
    }
    override fun onResume() { super.onResume(); if (!Car.on) return finishAndRemoveTask(); Turn.hold(this); App.main.removeCallbacks(tick); tick.run(); NotifService.listener = ::refresh }
    override fun onStop() { super.onStop(); App.main.removeCallbacks(tick) }
    override fun onPause() { super.onPause(); NotifService.listener = null }
    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); build(); refresh() }
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = Unit // un gesto sin querer no te saca

    fun exit() {
        App.store.carLeft = System.currentTimeMillis(); Car.leave()
        startActivity(Intent(this, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    // ── música ──
    private fun key(code: Int) { for (a in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) App.audio.dispatchMediaKeyEvent(KeyEvent(a, code)) }
    /** Con permiso de notificaciones se le habla a la app que suena; sin él, van las teclas de siempre. */
    private fun control(code: Int) {
        val m = signals.media(); val t = m?.ctl?.transportControls
        when {
            t == null -> key(code)
            code == KeyEvent.KEYCODE_MEDIA_NEXT -> t.skipToNext(); code == KeyEvent.KEYCODE_MEDIA_PREVIOUS -> t.skipToPrevious()
            m.playing -> t.pause(); else -> t.play()
        }
        App.main.postDelayed({ if (!isDestroyed) refresh() }, 400)
    }
    private fun openMusic() = Car.unlocked(this) {
        val pkg = signals.media()?.ctl?.packageName ?: App.store.carMusic
        val i = packageManager.getLaunchIntentForPackage(pkg)
        if (i != null) startActivity(i) else App.repo.toast(tr("Elige tu app de música en ajustes → modo auto", "Pick your music app in settings → car mode"))
    }

    private fun askWhere() = Car.unlocked(this) {
        runCatching {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, uiLocale.toLanguageTag()).putExtra(RecognizerIntent.EXTRA_PROMPT, tr("¿A dónde vamos?", "Where to?")), VOICE)
        }.onFailure { Car.navigate(this, null) } // sin dictado, el mapa
    }
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        if (req == VOICE && res == RESULT_OK) data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { Car.navigate(this, it) }
    }

    fun refresh() {
        val c = Calendar.getInstance(); val h24 = c.get(Calendar.HOUR_OF_DAY); val m = c.get(Calendar.MINUTE)
        val h = if (android.text.format.DateFormat.is24HourFormat(this)) h24 else (h24 + 11) % 12 + 1
        clock?.show("%02d:%02d".format(h, m), h24, m); time?.text = "%d:%02d".format(h, m)
        val s = signals.media()
        title.text = s?.title ?: tr("sin música", "no music"); artist.text = s?.artist ?: tr("toca ► para seguir donde ibas", "tap ► to pick up where you left off")
        play.art = if (s?.playing == true) Glyph.PAUSE else Glyph.PLAY; play.contentDescription = if (s?.playing == true) tr("pausa", "pause") else tr("reproducir", "play")
        road.follow(s)
        val stay = App.store.carAwake == "siempre" || App.store.carAwake == "cargando" && signals.charging
        window.run { if (stay) addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    private fun build() {
        ui = Ui(this, currentTheme(this)); clock = null; time = null
        val w = resources.configuration.screenWidthDp; val h = resources.configuration.screenHeightDp
        val wide = w > h * 1.1f && w >= 480; val half = !wide && h < 480; val low = half && h < 330 // teléfono acostado y pantalla dividida
        val gap = ui.dp(10)
        fun block(s: String, on: Boolean = false, size: Float = 18f, go: () -> Unit) = ui.tv(s, size, if (on) ui.t.bg else ui.t.ink, ui.pixel).apply {
            background = ui.box(if (on) ui.t.ink else ui.t.panel, 16f); gravity = Gravity.CENTER; setPadding(ui.dp(4), 0, ui.dp(4), 0); setOnClickListener { ui.tick(it, true); go() }
        }
        fun line(vararg v: View) = ui.row().apply { v.forEachIndexed { i, x -> addView(x, lp(0, MATCH, 1f, l = if (i == 0) 0 else gap)) } }

        val exit = ui.label(tr("salir ×", "exit ×"), ui.t.ink).apply { gravity = Gravity.CENTER_VERTICAL; minHeight = ui.dp(48); setPadding(ui.dp(28), 0, ui.dp(8), 0); setOnClickListener { ui.tick(it, true); exit() } }
        val name = App.store.carNow.let { tr("modo auto", "car mode") + if (it.isEmpty()) "" else " · $it" }
        val head = if (half) ui.row(ui.tv("", 26f, ui.t.ink, ui.pixel).also { time = it; it.layoutParams = lp(0, WRAP, 1f) }, exit) else ui.row(ui.label(name).apply { layoutParams = lp(0, WRAP, 1f) }, exit)

        title = ui.tv("", if (half) 22f else 27f).apply { maxLines = if (half) 1 else 2 }; artist = ui.tv("", 16f, ui.t.dim)
        road = Road(ui)
        play = Glyph(ui, Glyph.PLAY, true).apply { setOnClickListener { ui.tick(it, true); control(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) } }
        val prev = Glyph(ui, Glyph.PREV).apply { contentDescription = tr("anterior", "previous"); setOnClickListener { ui.tick(it, true); control(KeyEvent.KEYCODE_MEDIA_PREVIOUS) } }
        val next = Glyph(ui, Glyph.NEXT).apply { contentDescription = tr("siguiente", "next"); setOnClickListener { ui.tick(it, true); control(KeyEvent.KEYCODE_MEDIA_NEXT) } }
        val music = ui.col().apply {
            background = ui.box(ui.t.panel, 20f); val p = ui.dp(if (low) 10 else if (half) 14 else 18); setPadding(p, p, p, p)
            addView(title, lp(MATCH, WRAP)); if (!low) addView(artist, lp(MATCH, WRAP, t = ui.dp(6))); addView(View(context), lp(MATCH, 0, .2f))
            addView(road, lp(MATCH, ui.dp(if (low) 36 else if (half) 46 else 58), b = ui.dp(if (low) 8 else 12))); addView(line(prev, play, next), lp(MATCH, 0, 1f))
        }
        val where = block(tr("¿a dónde?", "where to?"), true, if (low) 15f else 24f, ::askWhere).apply { contentDescription = tr("Decir un destino", "Say a destination") }
        val places = App.store.carPlaces.filter { it.second.isNotBlank() }.take(4).map { (n, q) -> block(shown(n), size = 17f) { Car.navigate(this, q) } }
        val apps = line(block(tr("mapa", "map")) { Car.navigate(this, null) }, block(tr("llamar", "call")) { Car.unlocked(this) { runCatching { startActivity(Intent(Intent.ACTION_DIAL)) } } }, block(tr("música", "music"), go = ::openMusic))

        val root = ui.col().apply {
            setBackgroundColor(ui.t.bg); isMotionEventSplittingEnabled = false
            addView(head, lp(MATCH, ui.dp(48)))
        }
        fun face() = ClockView(ui, App.store.clock).also { clock = it }
        when {
            half -> { root.addView(music, lp(MATCH, 0, 1f)); root.addView(line(where, *places.take(if (low) 2 else 1).toTypedArray()), lp(MATCH, ui.dp(if (low) 52 else 58), t = if (low) ui.dp(8) else gap)) }
            wide -> root.addView(ui.row(
                ui.col().apply {
                    addView(face(), lp(MATCH, 0, 1.2f, b = gap)); addView(where, lp(MATCH, 0, 1.1f, b = gap))
                    if (places.isNotEmpty()) addView(line(*places.toTypedArray()), lp(MATCH, 0, .9f, b = gap)); addView(apps, lp(MATCH, 0, .9f))
                    layoutParams = lp(0, MATCH, 1f, r = ui.dp(16))
                }, music.apply { layoutParams = lp(0, MATCH, 1f) }), lp(MATCH, 0, 1f))
            else -> {
                root.addView(face(), lp(MATCH, ui.dp(104), t = ui.dp(4), b = ui.dp(20))); root.addView(where, lp(MATCH, ui.dp(84), b = gap))
                if (places.isNotEmpty()) root.addView(line(*places.toTypedArray()), lp(MATCH, ui.dp(66), b = gap))
                root.addView(music, lp(MATCH, 0, 1f, b = gap)); root.addView(apps, lp(MATCH, ui.dp(66)))
            }
        }
        root.setOnApplyWindowInsetsListener { v, i ->
            val b = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()); val e = ui.dp(if (half) 12 else 16)
            v.setPadding(b.left + e, b.top, b.right + e, b.bottom + ui.dp(12)); WindowInsets.CONSUMED
        }
        setContentView(root); paintBars(window, ui.t)
    }

    private companion object { const val VOICE = 1 }
}

/** Botón enorme con un símbolo de píxeles. */
@SuppressLint("ViewConstructor")
class Glyph(private val ui: Ui, art: List<String>, hot: Boolean = false) : View(ui.ctx) {
    var art = art; set(v) { if (field !== v) { field = v; invalidate() } }
    private val p = ui.paint(if (hot) ui.t.bg else ui.t.ink)
    init { background = ui.box(if (hot) ui.t.accent else ui.t.bg, 16f); isClickable = true }
    override fun onDraw(c: Canvas) {
        val px = minOf(height * .5f / art.size, width * .5f / art[0].length).coerceAtMost(ui.dp(5f)); val x = (width - px * art[0].length) / 2; val y = (height - px * art.size) / 2
        Penguin.draw(c, art, x, y, px, p, p, p)
    }
    companion object {
        val PLAY = listOf("KK.......", "KKKK.....", "KKKKKK...", "KKKKKKKK.", "KKKKKKKKK", "KKKKKKKK.", "KKKKKK...", "KKKK.....", "KK.......")
        val PAUSE = List(9) { "KKK...KKK" }
        val NEXT = listOf("K....K..KK", "KK...KK.KK", "KKK..KKKKK", "KKKK.KKKKK", "KKKKKKKKKK", "KKKK.KKKKK", "KKK..KKKKK", "KK...KK.KK", "K....K..KK")
        val PREV = NEXT.map { it.reversed() }
    }
}

/** La canción como carretera: lo recorrido se apaga y el pingüino va manejando. */
@SuppressLint("ViewConstructor")
class Road(private val ui: Ui) : View(ui.ctx) {
    var at = 0f; private set // 0..1
    private var text = ""; private var known = false
    private val ink = ui.paint(ui.t.ink); private val past = ui.paint(ui.t.faint); private val hot = ui.paint(ui.t.accent); private val belly = ui.paint(ui.t.panel); private val txt = ui.paint(ui.t.dim, 11f)

    fun follow(m: Signals.Media?) {
        val s = m?.ctl?.playbackState; val total = m?.ctl?.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        known = s != null && total > 0
        val pos = if (!known) 0L else (s!!.position + if (s.state == PlaybackState.STATE_PLAYING) ((SystemClock.elapsedRealtime() - s.lastPositionUpdateTime) * s.playbackSpeed).toLong() else 0L).coerceIn(0L, total)
        at = if (known) pos.toFloat() / total else 0f
        text = if (known) mmss(pos) + " / " + mmss(total) else ""; invalidate()
    }
    private fun mmss(ms: Long) = "%d:%02d".format(ms / 60_000, ms / 1000 % 60)

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val px = ui.dp(2f); val cw = px * CAR[0].length; val base = height.toFloat(); val top = base - ui.dp(12f)
        val now = cw / 2 + (w - cw) * at; val n = 64; val bw = ui.dp(1.8f)
        for (i in 0 until n) { val x = i * (w - bw) / (n - 1); c.drawRect(x, top + if (i % 4 == 0) 0f else ui.dp(5f), x + bw, base, if (known && x < now) past else ink) }
        if (App.store.penguin == "sí") Penguin.draw(c, CAR, now - cw / 2, top - ui.dp(3f) - px * CAR.size, px, ink, belly, hot) else c.drawRect(now - bw, top - ui.dp(12f), now + bw, base, hot)
        val tw = txt.measureText(text); c.drawText(text, if (now < w / 2) w - tw else 0f, top - ui.dp(8f), txt)
    }
    private companion object {
        val CAR = listOf("......KKKK......", ".....KWKKWK.....", ".....KKOOKK.....", "..KKKKKKKKKKKK..", ".KKKKKKKKKKKKKO.", "KKKKKKKKKKKKKKKK", "KKKWWKKKKKKWWKKK", "...KK......KK...")
    }
}
