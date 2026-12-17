package com.botcoach

import java.io.BufferedReader
import java.io.Writer
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.exp

/** One line of play the engine found. cp and mate are for the side to move. */
class Line(val cp: Int, val mate: Int?, val pv: List<String>)

class Eval(val depth: Int, val lines: List<Line>) {
    val best get() = lines.firstOrNull()
}

object Score {
    /** Chance of winning, 0 to 100, for the side the score belongs to (the curve Lichess publishes). */
    fun win(l: Line): Double = if (l.mate != null) (if (l.mate > 0) 100.0 else 0.0) else 50 + 50 * (2 / (1 + exp(-0.00368208 * l.cp)) - 1)

    fun text(l: Line, flip: Boolean): String {
        val s = if (flip) -1 else 1
        if (l.mate != null) return (if (l.mate * s >= 0) "" else "-") + "M" + abs(l.mate)
        return String.format(java.util.Locale.US, "%+.1f", l.cp * s / 100.0)
    }

    /** Accuracy of one move from the winning chance it lost (Lichess's formula). */
    fun accuracy(loss: Double) = (103.1668 * exp(-0.04354 * loss) - 3.1669).coerceIn(0.0, 100.0)
}

enum class Grade(val label: String, val mark: String, val color: Int) {
    BEST("Best move", "\u2605", 0xFF3FA34D.toInt()), GOOD("Good", "\u2713", 0xFF6BAA4A.toInt()),
    INACCURACY("Inaccuracy", "?!", 0xFFE0A82E.toInt()), MISTAKE("Mistake", "?", 0xFFE07B2E.toInt()),
    BLUNDER("Blunder", "??", 0xFFD03B3B.toInt());

    companion object {
        fun of(best: Boolean, loss: Double) = when {
            best || loss < 1 -> BEST
            loss < 5 -> GOOD
            loss < 10 -> INACCURACY
            loss < 15 -> MISTAKE
            else -> BLUNDER
        }
    }
}

/** Stockfish, run as its own program and spoken to over UCI (plain text in and out). One search at a time. */
class Engine(private val path: String) {
    private var proc: Process? = null
    private lateinit var out: Writer
    private lateinit var inp: BufferedReader
    val known = ConcurrentHashMap<String, Eval>()

    private fun send(s: String) = synchronized(this) { out.write(s + "\n"); out.flush() }
    private fun until(word: String) { while (true) { val l = inp.readLine() ?: error("engine stopped"); if (l.startsWith(word)) return } }

    private fun ready() {
        if (proc?.isAlive == true) return
        val p = ProcessBuilder(path).redirectErrorStream(true).start()
        out = p.outputStream.writer(); inp = p.inputStream.bufferedReader(); proc = p
        send("uci"); until("uciok")
        send("setoption name Threads value ${(Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)}")
        send("setoption name Hash value 64")
        send("setoption name MultiPV value 3")
        send("isready"); until("readyok")
    }

    /** Ends the search now running, so a new position is looked at straight away. */
    fun hurry() { if (proc?.isAlive == true) try { send("stop") } catch (_: Exception) {} }

    /** Call when another game starts. */
    fun newGame() { another = true; known.clear() }
    @Volatile private var another = false

    /** Gives Stockfish a game (a UCI position command, ending at [p]) and lets it think for [ms] milliseconds (blocks). */
    fun search(game: String, p: Pos, ms: Int): Eval {
        known[game]?.let { if (it.depth >= 12) return it }
        if (p.over) return Eval(99, listOf(Line(0, if (p.check) 0 else null, emptyList()))).also { known[game] = it }
        ready()
        if (another) { another = false; send("ucinewgame"); send("isready"); until("readyok") }
        send(game); send("go movetime $ms")
        val lines = sortedMapOf<Int, Line>(); var depth = 0
        while (true) {
            val l = inp.readLine() ?: error("engine stopped")
            if (l.startsWith("bestmove")) break
            parse(l)?.let { (d, n, line) -> depth = maxOf(depth, d); lines[n] = line }
        }
        val e = Eval(depth, lines.values.toList())
        if (known.size > 400) known.clear()
        if (e.lines.isNotEmpty()) known[game] = e
        return e
    }

    fun close() { proc?.destroy(); proc = null }

    companion object {
        fun parse(s: String): Triple<Int, Int, Line>? {
            if (!s.startsWith("info ") || " pv " !in s || " score " !in s || "bound" in s) return null
            val t = s.split(' ')
            fun after(w: String) = t.indexOf(w).let { if (it < 0) null else t.getOrNull(it + 1) }
            val i = t.indexOf("score"); val v = t.getOrNull(i + 2)?.toIntOrNull() ?: return null
            val mate = if (t[i + 1] == "mate") v else null
            return Triple(after("depth")?.toIntOrNull() ?: 0, after("multipv")?.toIntOrNull() ?: 1,
                Line(if (mate == null) v else 0, mate, t.subList(t.indexOf("pv") + 1, t.size)))
        }
    }
}
