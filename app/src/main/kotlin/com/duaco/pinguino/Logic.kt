package com.duaco.pinguino

import java.text.Normalizer
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sqrt

/** Lógica pura, sin Android: fácil de probar y de extender. */

private val MARKS = Regex("\\p{Mn}+")

/** "Cámara" → "camara" */
fun normalize(s: String): String =
    MARKS.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "").lowercase(Locale.ROOT).trim()

fun sectionOf(norm: String): Char = norm.firstOrNull { it.isLetterOrDigit() }?.takeIf { it in 'a'..'z' }?.uppercaseChar() ?: '#'

/** Menor es mejor; null si no coincide. Acepta prefijos, iniciales ("gm" → Google Maps) y letras salteadas. */
fun matchScore(name: String, query: String): Int? {
    if (query.isEmpty()) return null
    if (name == query) return 0
    if (name.startsWith(query)) return 1
    val words = name.split(' ', '-', '.', '_').filter { it.isNotEmpty() }
    if (words.any { it.startsWith(query) }) return 2
    if (words.size > 1 && words.joinToString("") { it.take(1) }.startsWith(query)) return 3
    if (query in name) return 4
    if (query.length < 3) return null
    var i = 0
    for (c in name) if (i < query.length && c == query[i]) i++
    return if (i == query.length) 5 else null
}

/** Calculadora de la consola: + - * / ^ % ( ) raiz() pi, con coma o punto decimal. */
object Calc {
    private val OPS = Regex("[-+*/^%x×÷(]")

    fun eval(input: String): String? {
        val forced = input.startsWith("=")
        val s = input.removePrefix("=").lowercase(Locale.ROOT).replace(" ", "").replace(',', '.')
            .replace("raiz", "r").replace("sqrt", "r").replace("pi", "p").replace('x', '*').replace('×', '*').replace('÷', '/')
        if (s.isEmpty() || s.none { it.isDigit() || it == 'p' }) return null
        if (!forced && (!s.first().let { it.isDigit() || it in "(-.r" } || OPS.find(s.drop(1)) == null)) return null
        if (s.any { !it.isDigit() && it !in "+-*/^%().rp" }) return null
        return runCatching { Parser(s).run() }.getOrNull()?.takeIf { it.isFinite() }?.let(::format)
    }

    fun format(v: Double): String =
        if (v == Math.rint(v) && abs(v) < 1e15) v.toLong().toString()
        else String.format(Locale.ROOT, "%.8f", v).trimEnd('0').trimEnd('.')

    private class Parser(val s: String) {
        var i = 0
        fun run(): Double { val v = sum(); require(i == s.length); return v }
        fun eat(c: Char) = (i < s.length && s[i] == c).also { if (it) i++ }
        fun sum(): Double { var v = product(); while (true) v = if (eat('+')) v + product() else if (eat('-')) v - product() else return v }
        fun product(): Double {
            var v = unary()
            while (true) v = when {
                eat('*') -> v * unary()
                eat('/') -> v / unary()
                else -> return v
            }
        }
        fun unary(): Double = if (eat('-')) -unary() else power()
        fun power(): Double { val b = postfix(); return if (eat('^')) b.pow(unary()) else b }
        fun postfix(): Double { var v = atom(); while (eat('%')) v /= 100; return v }
        fun atom(): Double {
            if (eat('(')) { val v = sum(); require(eat(')')); return v }
            if (eat('r')) return sqrt(atom())
            if (eat('p')) return PI
            val from = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            return s.substring(from, i).toDouble()
        }
    }
}

/** Fase lunar aproximada (error < 1 día). phase: 0 nueva, 0.5 llena. */
class Moon(ms: Long) {
    val phase: Double = (((ms - NEW_MOON) / 86_400_000.0) / SYNODIC).let { it - Math.floor(it) }
    val lit: Int = Math.round((1 - cos(2 * PI * phase)) / 2 * 100).toInt()
    val name: String = (if (spanish) NAMES else NAMES_EN)[Math.floor(phase * 8 + .5).toInt() % 8]

    private companion object {
        const val SYNODIC = 29.530588853
        const val NEW_MOON = 947_182_440_000L // 2000-01-06 18:14 UTC
        val NAMES = arrayOf("luna nueva", "luna creciente", "cuarto creciente", "gibosa creciente",
            "luna llena", "gibosa menguante", "cuarto menguante", "luna menguante")
        val NAMES_EN = arrayOf("new moon", "waxing crescent", "first quarter", "waxing gibbous", "full moon", "waning gibbous", "last quarter", "waning crescent")
    }
}

/** "7 h 19 min", "3 d 4 h" */
fun duration(ms: Long): String {
    val m = (ms + 59_999) / 60_000
    return when {
        m < 60 -> "$m min"
        m < 1440 -> "${m / 60} h" + if (m % 60 > 0) " ${m % 60} min" else ""
        else -> "${m / 1440} d" + if (m / 60 % 24 > 0) " ${m / 60 % 24} h" else ""
    }
}

/** Días seguidos marcados. Hoy sin marcar no rompe la racha. */
fun streak(done: Set<Long>, today: Long): Int {
    var d = if (today in done) today else today - 1
    var n = 0
    while (d-- in done) n++
    return n
}

/** El juego de la vida de Conway sobre un toroide. */
class Life(val cols: Int, val rows: Int) {
    var cells = BooleanArray(cols * rows); private set
    fun seed(seed: Long) { val r = java.util.Random(seed); cells = BooleanArray(cols * rows) { r.nextInt(100) < 28 } }
    fun step() {
        cells = BooleanArray(cells.size) { i ->
            val x = i % cols; val y = i / cols
            var n = 0
            for (dy in -1..1) for (dx in -1..1)
                if ((dx != 0 || dy != 0) && cells[(y + dy + rows) % rows * cols + (x + dx + cols) % cols]) n++
            n == 3 || n == 2 && cells[i]
        }
    }
}

private val NUMS = ("cero,una,dos,tres,cuatro,cinco,seis,siete,ocho,nueve,diez,once,doce,trece,catorce,quince,dieciséis,diecisiete,dieciocho,diecinueve,veinte," +
    "veintiuno,veintidós,veintitrés,veinticuatro,veinticinco,veintiséis,veintisiete,veintiocho,veintinueve").split(",")

private val NUMS_EN = "zero,one,two,three,four,five,six,seven,eight,nine,ten,eleven,twelve,thirteen,fourteen,fifteen,sixteen,seventeen,eighteen,nineteen".split(",")

/** La hora como se dice: ("son las tres", "y cuarto", "de la tarde"). */
fun spoken(h: Int, m: Int): Triple<String, String, String> {
    val n = (h + 11) % 12 + 1
    if (!spanish) {
        fun say(v: Int) = if (v < 20) NUMS_EN[v] else listOf("twenty", "thirty", "forty", "fifty")[v / 10 - 2] + if (v % 10 == 0) "" else "-" + NUMS_EN[v % 10]
        return Triple("it's ${NUMS_EN[n]}", when (m) { 0 -> "o'clock"; in 1..9 -> "oh " + say(m); else -> say(m) },
            when (h) { in 0..11 -> "in the morning"; in 12..16 -> "in the afternoon"; in 17..20 -> "in the evening"; else -> "at night" })
    }
    fun min(v: Int): String = when {
        v == 1 -> "uno"; v < 30 -> NUMS[v]
        else -> listOf("treinta", "cuarenta", "cincuenta")[v / 10 - 3] + if (v % 10 == 0) "" else " y " + min(v % 10)
    }
    return Triple(if (n == 1) "es la una" else "son las ${NUMS[n]}",
        when (m) { 0 -> "en punto"; 15 -> "y cuarto"; 30 -> "y media"; else -> "y " + min(m) },
        when (h) { in 0..5 -> "de la madrugada"; in 6..11 -> "de la mañana"; in 12..18 -> "de la tarde"; else -> "de la noche" })
}
