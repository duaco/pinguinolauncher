package com.duaco.pinguino

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaMetadata
import android.media.RingtoneManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.CalendarContract.Instances
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** Cuenta notificaciones por app y da acceso a la música que suena. No guarda ni lee su contenido. */
class NotifService : NotificationListenerService() {
    override fun onListenerConnected() { live = true; recount() }
    override fun onListenerDisconnected() { live = false; counts = emptyMap(); changed() }
    override fun onNotificationPosted(n: StatusBarNotification) {
        if (n.notification.category == Notification.CATEGORY_TRANSPORT) changed() // cambió la canción
        recount()
    }
    override fun onNotificationRemoved(n: StatusBarNotification) = recount()

    private fun recount() {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        val next = active.filter { it.isClearable && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
            .groupingBy { it.packageName }.eachCount()
        if (next != counts) { counts = next; changed() }
    }

    companion object {
        var counts: Map<String, Int> = emptyMap(); internal set
        var live = false; private set
        var listener: (() -> Unit)? = null
        private fun changed() { App.main.post { listener?.invoke() } }
        fun component(c: Context) = ComponentName(c, NotifService::class.java)
    }
}

/** Fin de una sesión de foco: vibra y suena una vez. */
class FocusReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val alarm = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
        @Suppress("DEPRECATION") // la variante con VibrationAttributes exige Android 13
        c.getSystemService(VibratorManager::class.java).defaultVibrator.vibrate(
            VibrationEffect.createWaveform(longArrayOf(0, 180, 120, 180, 120, 420), -1), alarm)
        runCatching {
            RingtoneManager.getRingtone(c, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)).apply { audioAttributes = alarm }.play()
        }
        App.store.focusUntil = 0
    }

    companion object {
        private fun intent(c: Context) = PendingIntent.getBroadcast(c, 1, Intent(c, FocusReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun start(c: Context, minutes: Int) {
            val end = System.currentTimeMillis() + minutes * 60_000L
            App.store.focusUntil = end
            val am = c.getSystemService(AlarmManager::class.java)
            if (am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, intent(c))
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, intent(c))
        }
        fun stop(c: Context) { App.store.focusUntil = 0; c.getSystemService(AlarmManager::class.java).cancel(intent(c)) }
    }
}

/** Lo que el launcher sabe del momento. Solo se consulta con la pantalla encendida y el launcher visible. */
class Signals(private val c: Context) {
    class Event(val title: String, val at: Long)
    class Media(val title: String, val artist: String, val playing: Boolean, val ctl: MediaController)

    private val bm = c.getSystemService(BatteryManager::class.java)
    val battery get() = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
    val charging get() = bm.isCharging
    val nextAlarm: Long? get() = c.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime?.takeIf { it > System.currentTimeMillis() }

    fun canReadCalendar() = c.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
    fun events(from: Long, to: Long): List<Event> {
        if (!canReadCalendar()) return emptyList()
        return runCatching {
            Instances.query(c.contentResolver, arrayOf(Instances.TITLE, Instances.BEGIN, Instances.ALL_DAY), from, to)?.use { q ->
                val out = ArrayList<Event>()
                while (q.moveToNext()) if (q.getInt(2) == 0 && q.getLong(1) >= from) out += Event(q.getString(0) ?: tr("evento", "event"), q.getLong(1))
                out.sortedBy { it.at }
            }
        }.getOrNull().orEmpty()
    }

    fun media(): Media? = runCatching {
        c.getSystemService(MediaSessionManager::class.java).getActiveSessions(NotifService.component(c)).firstNotNullOfOrNull { m ->
            val title = m.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)?.ifBlank { null } ?: return@firstNotNullOfOrNull null
            val st = m.playbackState?.state
            if (st != PlaybackState.STATE_PLAYING && st != PlaybackState.STATE_PAUSED) return@firstNotNullOfOrNull null
            Media(title, m.metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty(), st == PlaybackState.STATE_PLAYING, m)
        }
    }.getOrNull() // sin permiso de notificaciones, no hay música: normal
}
