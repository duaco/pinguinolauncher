package com.duaco.pinguino

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Herramientas de la consola, sin Android. */
object Tools {
    // ── unidades: factor respecto a la unidad base de su grupo ──
    private val GROUPS = listOf(
        mapOf("mm" to .001, "cm" to .01, "m" to 1.0, "km" to 1000.0, "in" to .0254, "pulg" to .0254, "ft" to .3048, "pies" to .3048, "yd" to .9144, "mi" to 1609.344, "millas" to 1609.344, "miles" to 1609.344, "feet" to .3048, "inches" to .0254),
        mapOf("mg" to 1e-6, "g" to .001, "kg" to 1.0, "t" to 1000.0, "oz" to .028349523125, "lb" to .45359237, "lbs" to .45359237),
        mapOf("ml" to .001, "l" to 1.0, "tz" to .2365882365, "taza" to .2365882365, "cup" to .2365882365, "cups" to .2365882365, "gal" to 3.785411784, "floz" to .0295735295625),
        mapOf("km/h" to 1 / 3.6, "kmh" to 1 / 3.6, "mph" to .44704, "m/s" to 1.0, "nudos" to .514444, "knots" to .514444),
        mapOf("kb" to 1e3, "mb" to 1e6, "gb" to 1e9, "tb" to 1e12, "kib" to 1024.0, "mib" to 1048576.0, "gib" to 1073741824.0),
        mapOf("s" to 1.0, "min" to 60.0, "h" to 3600.0, "d" to 86400.0, "dias" to 86400.0, "days" to 86400.0, "sem" to 604800.0, "weeks" to 604800.0),
        mapOf("m2" to 1.0, "ft2" to .09290304, "ha" to 10000.0, "acres" to 4046.8564224),
    )
    private val CONV = Regex("(-?[\\d.,]+)\\s*°?([a-z/]+2?)\\s+(?:a\\s+|en\\s+|to\\s+|in\\s+)?°?([a-z/]+2?)")

    /** "10 km a mi" → "6.2137 mi" */
    fun convert(s: String): String? {
        val (n, a, b) = CONV.matchEntire(normalize(s))?.destructured ?: return null
        val v = n.replace(',', '.').toDoubleOrNull() ?: return null
        val r = if (a in "cfk" && b in "cfk") {
            val c = when (a) { "c" -> v; "f" -> (v - 32) / 1.8; "k" -> v - 273.15; else -> return null }
            when (b) { "c" -> c; "f" -> c * 1.8 + 32; "k" -> c + 273.15; else -> return null }
        } else { val g = GROUPS.firstOrNull { a in it && b in it } ?: return null; v * g.getValue(a) / g.getValue(b) }
        return Calc.format(if (Math.abs(r) >= 1) Math.round(r * 1e4) / 1e4 else r) + " " + b
    }

    // ── fechas ──
    private val DM = Regex("(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}))?")
    /** "25/12", "hoy", "mañana", "viernes" (o en inglés). Sin año: la próxima vez que ocurra. En Estados Unidos el mes va primero; si así no existe, al revés. */
    fun date(s: String, today: LocalDate): LocalDate? {
        val n = normalize(s)
        when (n) { "hoy", "today" -> return today; "manana", "tomorrow" -> return today.plusDays(1); "navidad", "christmas" -> return date("25/12", today) }
        val dow = maxOf(listOf("lunes", "martes", "miercoles", "jueves", "viernes", "sabado", "domingo").indexOf(n),
            listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday").indexOf(n))
        if (dow >= 0) return today.plusDays(((dow + 1 - today.dayOfWeek.value + 6) % 7 + 1).toLong())
        val (p, q, y) = DM.matchEntire(n)?.destructured ?: return null
        fun day(d: Int, m: Int) = runCatching {
            if (y.isNotEmpty()) LocalDate.of(y.toInt(), m, d)
            else (today.year..today.year + 8).firstNotNullOf { yy -> runCatching { LocalDate.of(yy, m, d) }.getOrNull()?.takeIf { !it.isBefore(today) } }
        }.getOrNull()
        val x = p.toInt(); val z = q.toInt()
        return if (Locale.getDefault().country == "US" && !spanish) day(z, x) ?: day(x, z) else day(x, z) ?: day(z, x)
    }
    fun until(d: LocalDate, today: LocalDate): String {
        val n = ChronoUnit.DAYS.between(today, d)
        return when { n == 0L -> tr("hoy", "today"); n == 1L -> tr("mañana", "tomorrow"); n > 1 -> tr("en $n días", "in $n days"); n == -1L -> tr("ayer", "yesterday"); else -> tr("hace ${-n} días", "${-n} days ago") }
    }

    class Event(val title: String, val day: LocalDate?, val time: LocalTime?)
    /** "dentista mañana 10:30": las palabras del final que sean día u hora se separan del título. */
    fun event(s: String, today: LocalDate): Event {
        val w = s.trim().split(Regex("\\s+")).toMutableList(); var day: LocalDate? = null; var time: LocalTime? = null
        while (w.size > 1) {
            val x = w.last()
            val d = if (day == null) date(x, today) else null
            val t = if (time == null && x.any { !it.isDigit() }) Console.parseTime(x) else null
            if (d != null) day = d else if (t != null) time = LocalTime.of(t.first, t.second) else break
            w.removeAt(w.size - 1)
            while (w.size > 1 && normalize(w.last()) in setOf("el", "a", "las", "on", "at")) w.removeAt(w.size - 1)
        }
        return Event(w.joinToString(" "), day, time)
    }

    // ── hora en el mundo, sin internet ──
    private val ALIAS = mapOf("cdmx" to "America/Mexico_City", "mexico" to "America/Mexico_City", "nueva york" to "America/New_York", "londres" to "Europe/London", "tokio" to "Asia/Tokyo",
        "japon" to "Asia/Tokyo", "japan" to "Asia/Tokyo", "spain" to "Europe/Madrid", "beijing" to "Asia/Shanghai", "antarctica" to "Antarctica/McMurdo",
        "japon" to "Asia/Tokyo", "berlin" to "Europe/Berlin", "roma" to "Europe/Rome", "seul" to "Asia/Seoul", "pekin" to "Asia/Shanghai", "china" to "Asia/Shanghai", "california" to "America/Los_Angeles",
        "san francisco" to "America/Los_Angeles", "moscu" to "Europe/Moscow", "india" to "Asia/Kolkata", "sidney" to "Australia/Sydney", "espana" to "Europe/Madrid", "argentina" to "America/Argentina/Buenos_Aires",
        "colombia" to "America/Bogota", "chile" to "America/Santiago", "peru" to "America/Lima", "antartida" to "Antarctica/McMurdo", "utc" to "UTC")
    fun clock(city: String, now: ZonedDateTime): String? {
        val n = normalize(city); if (n.length < 3) return null
        val id = ALIAS[n] ?: ZoneId.getAvailableZoneIds().filter { '/' in it && !it.startsWith("Etc") && !it.startsWith("SystemV") }.sorted()
            .firstOrNull { normalize(it.substringAfterLast('/').replace('_', ' ')).startsWith(n) } ?: ALIAS.entries.firstOrNull { it.key.startsWith(n) }?.value ?: return null
        val t = now.withZoneSameInstant(ZoneId.of(id))
        val day = ChronoUnit.DAYS.between(now.toLocalDate(), t.toLocalDate())
        return t.format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)) + (if (day > 0) tr(" de mañana", " tomorrow") else if (day < 0) tr(" de ayer", " yesterday") else "") + " · " + id.substringAfterLast('/').replace('_', ' ')
    }

    // ── nerd ──
    fun hex(s: String): String? {
        val t = s.trim().lowercase()
        return if (t.startsWith("0x") || t.startsWith("#") || t.any { it in 'a'..'f' }) t.removePrefix("0x").removePrefix("#").toLongOrNull(16)?.toString()
        else t.toLongOrNull()?.let { "0x" + it.toString(16).uppercase() }
    }
    fun base64(s: String): String? {
        val t = s.trim()
        // si ya es base64 legible, lo decodifica
        if (t.length >= 8 && t.length % 4 == 0) runCatching { String(java.util.Base64.getDecoder().decode(t)) }.getOrNull()?.takeIf { d -> d.all { it >= ' ' && it != '\uFFFD' } }?.let { return it }
        return java.util.Base64.getEncoder().encodeToString(t.toByteArray())
    }
    fun password(n: Int, r: java.util.Random = java.security.SecureRandom()): String {
        val sets = listOf("abcdefghijkmnpqrstuvwxyz", "ABCDEFGHJKLMNPQRSTUVWXYZ", "23456789", "!#%*+-=?@_") // sin caracteres que se confunden
        val all = sets.joinToString("")
        while (true) { val p = String(CharArray(n) { all[r.nextInt(all.length)] }); if (sets.all { s -> p.any { it in s } }) return p }
    }
}
