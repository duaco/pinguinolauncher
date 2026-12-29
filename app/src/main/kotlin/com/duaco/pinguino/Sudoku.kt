package com.duaco.pinguino

import android.content.Context
import java.time.LocalDate
import java.util.Random

/** Reglas, armado y solución. Una casilla vacía vale 0. */
object SudokuRules {
    /** Las 20 casillas que comparten fila, columna o cuadro con cada una. */
    val peers = Array(81) { a -> (0..80).filter { b -> a != b && (a / 9 == b / 9 || a % 9 == b % 9 || a / 27 == b / 27 && a % 9 / 3 == b % 9 / 3) }.toIntArray() }
    private val units = (0..8).flatMap { i -> listOf(IntArray(9) { i * 9 + it }, IntArray(9) { it * 9 + i }, IntArray(9) { i / 3 * 27 + i % 3 * 3 + it / 3 * 9 + it % 3 }) }

    /** Lo que cabe en una casilla: el bit d está encendido si el número d se puede. */
    fun room(g: IntArray, i: Int): Int { var m = 0x3FE; for (p in peers[i]) m = m and (1 shl g[p]).inv(); return m }

    /** Cuenta soluciones hasta max; deja la primera en out. */
    fun solve(g: IntArray, max: Int, out: IntArray? = null, r: Random? = null): Int {
        var at = -1; var m = 0; var few = 10
        for (i in 0..80) if (g[i] == 0) { val k = room(g, i); val n = Integer.bitCount(k); if (n < few) { few = n; at = i; m = k; if (n < 2) break } }
        if (at < 0) { out?.let { if (it[0] == 0) g.copyInto(it) }; return 1 }
        val d = (1..9).filter { m shr it and 1 == 1 }.toIntArray()
        if (r != null) shuffle(d, r)
        var n = 0
        for (v in d) { g[at] = v; n += solve(g, max - n, out, r); if (n >= max) break }
        g[at] = 0
        return n
    }

    /** ¿Sale sin suponer nada? Solo buscando la casilla con un único número, o el número con un único lugar. */
    fun gentle(given: IntArray): Boolean {
        val g = given.copyOf()
        while (true) {
            var moved = false
            for (i in 0..80) if (g[i] == 0) { val m = room(g, i); if (Integer.bitCount(m) == 1) { g[i] = Integer.numberOfTrailingZeros(m); moved = true } }
            for (u in units) for (d in 1..9) if (u.none { g[it] == d }) u.filter { g[it] == 0 && room(g, it) shr d and 1 == 1 }.let { if (it.size == 1) { g[it[0]] = d; moved = true } }
            if (!moved) return g.none { it == 0 }
        }
    }

    private fun shuffle(a: IntArray, r: Random) { for (i in a.size - 1 downTo 1) { val j = r.nextInt(i + 1); val t = a[i]; a[i] = a[j]; a[j] = t } }

    /** La misma semilla da el mismo sudoku en cualquier teléfono. level: 0 fácil … 3 experto. Siempre con una sola solución. */
    fun make(level: Int, seed: Long): IntArray {
        val r = Random(seed * 31 + level); var best = IntArray(81)
        repeat(12) {
            val full = IntArray(81); solve(IntArray(81), 1, full, r)
            val g = full.copyOf(); var left = 81; val order = IntArray(41) { it }; shuffle(order, r)
            for (i in order) { // en parejas opuestas: quedan simétricos
                val j = 80 - i; val a = g[i]; val b = g[j]; val n = if (i == j) 1 else 2
                if (left - n < CLUES[level]) continue
                g[i] = 0; g[j] = 0
                if (if (level < 3) gentle(g) else solve(g.copyOf(), 2) == 1) left -= n else { g[i] = a; g[j] = b }
            }
            best = g
            if (level < 3 || !gentle(g)) return g
        }
        return best
    }
    private val CLUES = intArrayOf(40, 33, 26, 23)
}

/** Una partida. day = el día del sudoku diario, o 0 si es libre. */
class Game(val level: Int, val day: Long, val given: IntArray, val cells: IntArray = given.copyOf(), val marks: IntArray = IntArray(81), var seconds: Int = 0, var hints: Int = 0) {
    val solution = IntArray(81).also { SudokuRules.solve(given.copyOf(), 1, it) }
    private val past = ArrayList<Pair<IntArray, IntArray>>()
    val done get() = cells.contentEquals(solution)
    val filled get() = cells.count { it > 0 }
    val canUndo get() = past.isNotEmpty() && !done
    private fun remember() { past += cells.copyOf() to marks.copyOf(); if (past.size > 300) past.removeAt(0) }
    private fun free(i: Int) = given[i] == 0 && !done

    /** Pone un número (0 borra). Sus vecinos dejan de anotarlo. */
    fun put(i: Int, d: Int): Boolean {
        if (!free(i) || cells[i] == d && (d > 0 || marks[i] == 0)) return false
        remember(); cells[i] = d; marks[i] = 0
        if (d > 0) for (p in SudokuRules.peers[i]) marks[p] = marks[p] and (1 shl d).inv()
        return true
    }
    fun mark(i: Int, d: Int): Boolean { if (!free(i) || cells[i] > 0) return false; remember(); marks[i] = marks[i] xor (1 shl d); return true }
    fun undo() { if (canUndo) past.removeAt(past.size - 1).let { (c, m) -> c.copyInto(cells); m.copyInto(marks) } }
    /** Pone el correcto en la casilla elegida o, si no hay, en la que menos opciones tiene. */
    fun hint(at: Int): Int {
        val i = at.takeIf { it >= 0 && free(it) && cells[it] != solution[it] } ?: (0..80).filter { cells[it] != solution[it] }.minByOrNull { Integer.bitCount(SudokuRules.room(cells, it)) } ?: return -1
        put(i, solution[i]); hints++; return i
    }
    fun clash(i: Int) = cells[i] > 0 && SudokuRules.peers[i].any { cells[it] == cells[i] }
    fun restart() { remember(); given.copyInto(cells); marks.fill(0) }

    fun save() = listOf(level, day, given.joinToString(""), cells.joinToString(""), marks.joinToString(","), seconds, hints).joinToString(" ")
    companion object {
        fun load(s: String) = runCatching { s.split(" ").let { p -> Game(p[0].toInt(), p[1].toLong(), nums(p[2]), nums(p[3]), p[4].split(",").map { it.toInt() }.toIntArray(), p[5].toInt(), p[6].toInt()) } }.getOrNull()
        private fun nums(s: String) = IntArray(81) { s[it] - '0' }
    }
}

/** Tus partidas: la del día y una libre, tus tiempos y tu letra. */
class Sudoku(ctx: Context) {
    private val p = ctx.getSharedPreferences("sudoku", Context.MODE_PRIVATE)
    val levels get() = listOf(tr("fácil", "easy"), tr("medio", "medium"), tr("difícil", "hard"), tr("experto", "expert"))
    /** Empieza suave el lunes y termina bravo el domingo. */
    fun levelOf(day: Long) = intArrayOf(0, 0, 1, 1, 2, 2, 3)[LocalDate.ofEpochDay(day).dayOfWeek.value - 1]
    fun today() = LocalDate.now().toEpochDay()

    private val open = HashMap<Boolean, Game>()
    /** La partida guardada; null si hay que armarla. */
    fun game(daily: Boolean): Game? = (open[daily] ?: Game.load(p.getString(key(daily), "")!!)?.also { open[daily] = it })?.takeIf { !daily || it.day == today() }
    private fun key(daily: Boolean) = if (daily) "hoy" else "libre"

    /** Armar uno experto tarda un instante: va fuera del hilo principal. */
    fun start(daily: Boolean, level: Int, done: (Game) -> Unit) {
        val day = if (daily) today() else 0
        App.repo.io.execute {
            val g = Game(if (daily) levelOf(day) else level, day, SudokuRules.make(if (daily) levelOf(day) else level, if (daily) day else System.nanoTime()))
            App.main.post { open[daily] = g; keep(g); done(g) }
        }
    }
    fun keep(g: Game) { p.edit().putString(key(g.day > 0), g.save()).apply(); watch() }
    /** Quien muestra el avance en el panel. */
    var watch = {}

    val wins: Set<Long> get() = p.getString("wins", "")!!.split(",").mapNotNull { it.toLongOrNull() }.toSet()
    val streak get() = streak(wins, today())
    fun best(level: Int) = p.getInt("best$level", 0)
    /** Devuelve si fue tu mejor tiempo. Con pistas no cuenta para récord. */
    fun won(g: Game): Boolean {
        keep(g)
        if (g.day > 0) p.edit().putString("wins", (wins + g.day).sorted().takeLast(400).joinToString(",")).apply()
        val b = best(g.level); val record = g.hints == 0 && (b == 0 || g.seconds < b)
        if (record) p.edit().putInt("best${g.level}", g.seconds).apply()
        return record
    }
    /** Marcar todo lo equivocado, o solo lo que choca a la vista. */
    var strict: Boolean get() = p.getBoolean("strict", false); set(v) = p.edit().putBoolean("strict", v).apply()

    /** Números que le corregiste al lector: cinco por cifra. */
    var letters: List<Pair<Int, FloatArray>> = p.getString("letters", "")!!.split(";").mapNotNull { l -> runCatching { l.split(",").let { n -> n[0].toInt() to FloatArray(16) { n[it + 1].toInt() / 100f } } }.getOrNull() }; private set
    fun learn(d: Int, shape: FloatArray) = write(letters + (d to shape))
    fun forget() = write(emptyList())
    private fun write(l: List<Pair<Int, FloatArray>>) {
        letters = l.groupBy { it.first }.flatMap { it.value.takeLast(5) }
        p.edit().putString("letters", letters.joinToString(";") { (d, s) -> "$d," + s.joinToString(",") { "${Math.round(it * 100)}" } }).apply()
    }
    companion object { fun clock(s: Int) = if (s < 3600) "%d:%02d".format(s / 60, s % 60) else "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) }
}
