package com.botcoach

import kotlin.math.abs

/** A move packed in an Int: from | to shl 6 | promotion piece shl 12 (2 N, 3 B, 4 R, 5 Q). Squares: a1 = 0, h8 = 63. */
fun mv(from: Int, to: Int, promo: Int = 0) = from or (to shl 6) or (promo shl 12)
val Int.from get() = this and 63
val Int.to get() = (this shr 6) and 63
val Int.promo get() = this shr 12
fun sq(i: Int) = "${'a' + (i and 7)}${'1' + (i shr 3)}"
fun uci(m: Int) = sq(m.from) + sq(m.to) + (if (m.promo > 0) " pnbrq"[m.promo].toString() else "")

/** A position. Pieces: 1 P, 2 N, 3 B, 4 R, 5 Q, 6 K; negative for black. castle bits: 1 K, 2 Q, 4 k, 8 q. */
class Pos(val b: ByteArray, val white: Boolean, val castle: Int, val ep: Int, val half: Int = 0, val full: Int = 1) {

    val legal: List<Int> by lazy { pseudo().filter { !play(it).attackedKing(white) } }
    val check get() = attackedKing(white)
    val mate get() = legal.isEmpty() && check
    val over get() = legal.isEmpty()

    /** What each square shows: 0 empty, 1 white, -1 black. */
    val occ: ByteArray by lazy { ByteArray(64) { Integer.signum(b[it].toInt()).toByte() } }

    fun attackedKing(whiteKing: Boolean): Boolean {
        val k = b.indexOf((if (whiteKing) 6 else -6).toByte())
        return k < 0 || attacked(k, !whiteKing)
    }

    fun attacked(s: Int, byWhite: Boolean): Boolean {
        val c = if (byWhite) 1 else -1
        val f = s and 7; val r = s shr 3
        fun at(ff: Int, rr: Int) = if (ff in 0..7 && rr in 0..7) b[rr * 8 + ff].toInt() * c else 0
        if (at(f - 1, r - c) == 1 || at(f + 1, r - c) == 1) return true
        for ((x, y) in KN) if (at(f + x, r + y) == 2) return true
        for ((i, d) in DIRS.withIndex()) {
            var x = f + d.first; var y = r + d.second; var n = 1
            while (x in 0..7 && y in 0..7) {
                val p = b[y * 8 + x].toInt()
                if (p != 0) {
                    val q = p * c
                    if (q == 5 || (q == 4 && i < 4) || (q == 3 && i >= 4) || (q == 6 && n == 1)) return true
                    break
                }
                x += d.first; y += d.second; n++
            }
        }
        return false
    }

    private fun pseudo(): List<Int> {
        val out = ArrayList<Int>(48)
        val c = if (white) 1 else -1
        for (s in 0..63) {
            val p = b[s] * c
            if (p <= 0) continue
            val f = s and 7; val r = s shr 3
            when (p) {
                1 -> {
                    fun add(t: Int) { if (t shr 3 == (if (white) 7 else 0)) for (q in 5 downTo 2) out += mv(s, t, q) else out += mv(s, t) }
                    val one = s + 8 * c
                    if (one in 0..63 && b[one].toInt() == 0) {
                        add(one)
                        if (r == (if (white) 1 else 6) && b[one + 8 * c].toInt() == 0) out += mv(s, one + 8 * c)
                    }
                    for (df in intArrayOf(-1, 1)) if (f + df in 0..7 && r + c in 0..7) {
                        val t = one + df
                        if (b[t] * c < 0 || t == ep) add(t)
                    }
                }
                2 -> for ((x, y) in KN) step(f + x, r + y, s, c, out)
                6 -> {
                    for ((x, y) in DIRS) step(f + x, r + y, s, c, out)
                    val k = if (white) 4 else 60
                    if (s == k && !attacked(k, !white)) {
                        val ks = castle and (if (white) 1 else 4) != 0; val qs = castle and (if (white) 2 else 8) != 0
                        fun e(i: Int) = b[i].toInt() == 0
                        if (ks && e(k + 1) && e(k + 2) && !attacked(k + 1, !white)) out += mv(k, k + 2)
                        if (qs && e(k - 1) && e(k - 2) && e(k - 3) && !attacked(k - 1, !white)) out += mv(k, k - 2)
                    }
                }
                else -> for (i in (if (p == 3) 4 else 0)..(if (p == 4) 3 else 7)) {
                    val (dx, dy) = DIRS[i]
                    var x = f + dx; var y = r + dy
                    while (step(x, y, s, c, out)) { x += dx; y += dy }
                }
            }
        }
        return out
    }

    /** Adds the move if it's on the board and not onto an own piece; true when a slider may go on. */
    private fun step(x: Int, y: Int, s: Int, c: Int, out: MutableList<Int>): Boolean {
        if (x !in 0..7 || y !in 0..7) return false
        val q = b[y * 8 + x] * c
        if (q > 0) return false
        out += mv(s, y * 8 + x)
        return q == 0
    }

    fun play(m: Int): Pos {
        val n = b.copyOf(); val c = if (white) 1 else -1
        val p = b[m.from] * c
        val take = b[m.to].toInt() != 0
        n[m.to] = if (m.promo > 0) (m.promo * c).toByte() else n[m.from]
        n[m.from] = 0
        if (p == 1 && m.to == ep && !take && (m.from and 7) != (m.to and 7)) n[m.to - 8 * c] = 0
        if (p == 6 && abs(m.to - m.from) == 2) {
            val rf = if (m.to > m.from) m.from + 3 else m.from - 4
            n[(m.from + m.to) / 2] = n[rf]; n[rf] = 0
        }
        var cs = castle
        for (s in intArrayOf(m.from, m.to)) cs = cs and when (s) { 4 -> 12; 60 -> 3; 7 -> 14; 0 -> 13; 63 -> 11; 56 -> 7; else -> 15 }
        val e = if (p == 1 && abs(m.to - m.from) == 16) (m.from + m.to) / 2 else -1
        return Pos(n, !white, cs, e, if (p == 1 || take) 0 else half + 1, if (white) full else full + 1)
    }

    fun fen(): String {
        val sb = StringBuilder()
        for (r in 7 downTo 0) {
            var e = 0
            for (f in 0..7) {
                val p = b[r * 8 + f].toInt()
                if (p == 0) { e++; continue }
                if (e > 0) { sb.append(e); e = 0 }
                sb.append(if (p > 0) " PNBRQK"[p] else " pnbrqk"[-p])
            }
            if (e > 0) sb.append(e)
            if (r > 0) sb.append('/')
        }
        val cs = "KQkq".filterIndexed { i, _ -> castle and (1 shl i) != 0 }.ifEmpty { "-" }
        return "$sb ${if (white) 'w' else 'b'} $cs ${if (ep >= 0) sq(ep) else "-"} $half $full"
    }

    fun san(m: Int): String {
        val p = abs(b[m.from].toInt())
        val take = b[m.to].toInt() != 0 || (p == 1 && (m.from and 7) != (m.to and 7))
        val s = when {
            p == 6 && m.to - m.from == 2 -> "O-O"
            p == 6 && m.to - m.from == -2 -> "O-O-O"
            p == 1 -> (if (take) "${'a' + (m.from and 7)}x" else "") + sq(m.to) + (if (m.promo > 0) "=" + " PNBRQ"[m.promo] else "")
            else -> {
                val same = legal.filter { it.to == m.to && it.from != m.from && b[it.from] == b[m.from] }
                val who = when {
                    same.isEmpty() -> ""
                    same.none { it.from and 7 == m.from and 7 } -> sq(m.from).take(1)
                    same.none { it.from shr 3 == m.from shr 3 } -> sq(m.from).drop(1)
                    else -> sq(m.from)
                }
                " PNBRQK"[p] + who + (if (take) "x" else "") + sq(m.to)
            }
        }
        val n = play(m)
        return s + (if (n.mate) "#" else if (n.check) "+" else "")
    }

    fun find(u: String): Int? = legal.firstOrNull { uci(it) == u }

    companion object {
        private val KN = listOf(1 to 2, 2 to 1, 2 to -1, 1 to -2, -1 to -2, -2 to -1, -2 to 1, -1 to 2)
        private val DIRS = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1, 1 to 1, 1 to -1, -1 to 1, -1 to -1)
        val START = parse("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1")

        fun parse(fen: String): Pos {
            val t = fen.split(' ')
            val b = ByteArray(64); var r = 7; var f = 0
            for (ch in t[0]) when {
                ch == '/' -> { r--; f = 0 }
                ch.isDigit() -> f += ch - '0'
                else -> { val p = "PNBRQK".indexOf(ch.uppercaseChar()) + 1; b[r * 8 + f++] = (if (ch.isUpperCase()) p else -p).toByte() }
            }
            val ep = t.getOrElse(3) { "-" }
            return Pos(b, t[1] == "w", "KQkq".withIndex().sumOf { (i, c) -> if (c in t[2]) 1 shl i else 0 },
                if (ep == "-") -1 else (ep[1] - '1') * 8 + (ep[0] - 'a'),
                t.getOrNull(4)?.toIntOrNull() ?: 0, t.getOrNull(5)?.toIntOrNull() ?: 1)
        }
    }
}
