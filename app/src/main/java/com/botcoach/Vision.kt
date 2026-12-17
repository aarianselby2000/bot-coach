package com.botcoach

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A picture as plain pixels, so all of this can be tested off the phone. */
class Img(val w: Int, val h: Int, val px: IntArray) {
    fun at(x: Int, y: Int) = px[min(max(y, 0), h - 1) * w + min(max(x, 0), w - 1)]

    /** The average of 3 x 3 spread-out pixels, so a textured board (wood, marble) doesn't throw a reading off. */
    fun soft(x: Int, y: Int): Int {
        var r = 0; var g = 0; var b = 0
        for (dy in -2..2 step 2) for (dx in -2..2 step 2) { val c = at(x + dx, y + dy); r += c shr 16 and 255; g += c shr 8 and 255; b += c and 255 }
        return (r / 9 shl 16) or (g / 9 shl 8) or (b / 9)
    }
}

data class Board(val x: Float, val y: Float, val size: Float) { val s get() = size / 8 }

/** One square as seen: how much of it a piece covers, how bright the piece is, and its shape (16 x 16, -1 = background). */
class Seen(val cover: Float, val lum: Float, val patch: IntArray) {
    /**
     * Is there a piece? Every piece has a head or base well outside the middle; a "you can move here" dot doesn't,
     * and the coordinates are only in the corners.
     */
    val full: Boolean by lazy {
        var out = 0
        for (v in 0..15) for (u in 0..15) if (patch[v * 16 + u] >= 0) {
            val dx = u - 7.5f; val dy = v - 7.5f
            if (dx * dx + dy * dy > 4.2f * 4.2f && !(abs(dx) > 4 && abs(dy) > 4)) out++
        }
        cover > 0.10f && out >= 10
    }
}

private fun dist(a: Int, b: Int) = Vision.dist(a, b)
private fun apart(a: Int, b: Int) = abs((a shr 16 and 255) - (b shr 16 and 255)) + abs((a shr 8 and 255) - (b shr 8 and 255)) + abs((a and 255) - (b and 255))
private fun lum(c: Int) = ((c shr 16 and 255) * 299 + (c shr 8 and 255) * 587 + (c and 255) * 114) / 1000
private fun median(cs: IntArray): Int {
    fun ch(sh: Int): Int { val v = IntArray(cs.size) { cs[it] shr sh and 255 }; v.sort(); return (v[(v.size - 1) / 2] + v[v.size / 2]) / 2 }
    return (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
}

object Vision {
    private const val INSET = 0.07f

    fun dist(a: Int, b: Int) = apart(a, b)
    fun ground(g: Img, x: Float, y: Float, s: Float) = ground(corners(g, x, y, s))

    /**
     * Finds the chessboard: 8 x 8 squares in two colours. Null if there isn't one. First across (nearly) the whole width;
     * with [hard] also smaller and anywhere on the screen, which takes longer.
     */
    fun find(g: Img, last: Board? = null, hard: Boolean = true): Board? {
        if (last != null && last.x + last.size <= g.w + 1 && last.y + last.size <= g.h + 1 && score(g, last.x, last.y, last.size) > 0) return last
        return (if (g.h < g.w) null else wide(g)) ?: if (hard) anywhere(g) else null
    }

    private fun wide(g: Img): Board? {
        var best: Board? = null; var top = 0
        var m = 0f
        while (m <= g.w * 0.06f) {
            val size = g.w - 2 * m; val step = size / 8 / 12
            var y = g.h * 0.04f
            while (y + size <= g.h) {
                val v = score(g, m, y, size)
                if (v > top) { top = v; best = Board(m, y, size) }
                y += step
            }
            m += g.w * 0.0025f
        }
        return best?.let { settle(g, it) }
    }

    /** Where four squares meet, opposite ones match and neighbours don't. Four raw pixels, so it's quick enough to try everywhere. */
    private fun cross(g: Img, x: Float, y: Float, d: Float): Boolean {
        val a = g.at((x - d).toInt(), (y - d).toInt()); val b = g.at((x + d).toInt(), (y - d).toInt())
        val c = g.at((x - d).toInt(), (y + d).toInt()); val e = g.at((x + d).toInt(), (y + d).toInt())
        val far = minOf(dist(a, b), dist(a, c))
        return far > 30 && dist(a, e) * 2 < far && dist(b, c) * 2 < far
    }

    private fun anywhere(g: Img): Board? {
        var best: Board? = null; var top = 0
        val most = min(g.w, g.h).toFloat(); var size = most
        while (size >= most * 0.5f) {
            val s = size / 8; val step = s / 14; val d = s * 0.1f
            var y = 0f
            while (y + size <= g.h + 0.5f) {
                var x = 0f
                while (x + size <= g.w + 0.5f) {
                    var n = 0
                    if (cross(g, x + 4 * s, y + 4 * s, d)) n++
                    if (cross(g, x + 2 * s, y + 4 * s, d)) n++
                    if (n > 0 && cross(g, x + 6 * s, y + 4 * s, d)) n++
                    if (n == 1 && cross(g, x + 4 * s, y + 2 * s, d)) n++
                    if (n >= 2) { val v = score(g, x, y, size); if (v > top) { top = v; best = Board(x, y, size) } }
                    x += step
                }
                y += step
            }
            size *= 0.988f
        }
        return best?.let { settle(g, it) }
    }

    /** Moves the edges to the pixel: the lines between squares should be exactly where the colour changes. Left edge and size together, then the top. */
    private fun settle(g: Img, b: Board): Board {
        fun sharp(x: Float, y: Float, s: Float, across: Boolean): Int {
            var v = 0
            for (k in 1..7) for (j in 0..7) for (o in floatArrayOf(INSET, 1 - INSET)) {
                val p = (j + o) * s; val l = k * s
                v += if (across) dist(g.at((x + l - 2).toInt(), (y + p).toInt()), g.at((x + l + 2).toInt(), (y + p).toInt()))
                    else dist(g.at((x + p).toInt(), (y + l - 2).toInt()), g.at((x + p).toInt(), (y + l + 2).toInt()))
            }
            return v
        }
        val r = (b.s / 8).toInt()
        val xs = (-r..r).flatMap { dx -> (-12..12).map { ds -> Triple(dx, ds, sharp(b.x + dx, b.y, b.s + ds * b.size * 0.00125f / 8, true)) } }
        val hi = xs.maxOf { it.third }; val near = xs.filter { it.third >= hi * 0.98 }
        val x = b.x + near.map { it.first }.average().toFloat(); val size = b.size * (1 + near.map { it.second }.average().toFloat() * 0.00125f)
        val ys = (-r..r).map { it to sharp(x, b.y + it, size / 8, false) }; val hy = ys.maxOf { it.second }
        return Board(x, b.y + ys.filter { it.second >= hy * 0.98 }.map { it.first }.average().toFloat(), size)
    }

    /** For a report: the place that looked most like a board, and how far off it was. */
    fun nearest(g: Img): String {
        var best = "nothing like a board"; var top = 0; val size = g.w.toFloat(); var y = 0f
        while (y + size <= g.h) {
            val f = fit(g, 0f, y, size)
            if (f.ok > top) { top = f.ok; best = "closest at y ${y.toInt()}: ${f.ok} of 64 squares, light %06x, dark %06x".format(f.light, f.dark) }
            y += size / 96
        }
        return best
    }

    private fun corners(g: Img, x: Float, y: Float, s: Float): IntArray {
        val d = s * INSET
        return intArrayOf(g.soft((x + d).toInt(), (y + d).toInt()), g.soft((x + s - d).toInt(), (y + d).toInt()),
            g.soft((x + d).toInt(), (y + s - d).toInt()), g.soft((x + s - d).toInt(), (y + s - d).toInt()))
    }

    /** The square's own colour from its corners. Coordinates sit top-left and bottom-right, so the other two win ties. */
    private fun ground(c: IntArray): Int {
        var best = c[1]; var most = 0
        for (i in intArrayOf(1, 2, 0, 3)) { val n = c.count { dist(it, c[i]) < 30 }; if (n > most) { most = n; best = c[i] } }
        return best
    }

    /** 0 if it isn't a board; else higher for a better fit. Up to 12 squares may be odd (last move, check, marks). */
    private fun score(g: Img, x: Float, y: Float, size: Float): Int {
        val s = size / 8
        // A quick look at the top-left 2 x 2 rules most places out.
        if (dist(median(corners(g, x + 3 * s, y + 3 * s, s)), median(corners(g, x + 4 * s, y + 3 * s, s))) < 12 &&
            dist(median(corners(g, x + 5 * s, y + 4 * s, s)), median(corners(g, x + 6 * s, y + 4 * s, s))) < 12) return 0
        val f = fit(g, x, y, size)
        return if (f.ok >= 52) f.fit * 10 + f.ok else 0
    }

    private class Fit(val ok: Int, val fit: Int, val light: Int, val dark: Int)

    private fun fit(g: Img, x: Float, y: Float, size: Float): Fit {
        val s = size / 8
        val c = Array(64) { corners(g, x + (it and 7) * s, y + (it shr 3) * s, s) }
        val med = IntArray(64) { ground(c[it]) }
        val light = median(IntArray(32) { med[it * 2 + ((it * 2 shr 3) and 1)] })
        val dark = median(IntArray(32) { med[it * 2 + 1 - ((it * 2 shr 3) and 1)] })
        if (lum(light) <= lum(dark) || dist(light, dark) < 45) return Fit(0, 0, light, dark)
        val close = max(36, dist(light, dark) * 3 / 10)                  // wood and marble vary, but never as much as the two colours differ
        var ok = 0; var fit = 0
        for (i in 0..63) {
            val want = if (((i and 7) + (i shr 3)) % 2 == 0) light else dark
            val near = c[i].count { dist(it, want) < close }
            fit += near
            if (near >= 3) ok++
        }
        return Fit(ok, fit, light, dark)
    }

    /** Looks at all 64 squares, in screen order (top-left first). */
    fun read(g: Img, b: Board): Array<Seen> = Array(64) { i ->
        val x = b.x + (i and 7) * b.s; val y = b.y + (i shr 3) * b.s
        val bg = ground(corners(g, x, y, b.s))
        val patch = IntArray(256) { -1 }
        var n = 0; var sum = 0
        for (v in 0..15) for (u in 0..15) {
            val c = g.soft((x + b.s * (0.08f + 0.84f * (u + 0.5f) / 16)).toInt(), (y + b.s * (0.08f + 0.84f * (v + 0.5f) / 16)).toInt())
            if (dist(c, bg) > 40) { val l = lum(c); patch[v * 16 + u] = l; n++; sum += l }
        }
        Seen(n / 256f, if (n > 0) sum.toFloat() / n else 0f, patch)
    }

    /** The brightness between black and white pieces: the biggest gap among the pieces on the board. Null if unclear. */
    fun split(seen: Array<Seen>): Float? {
        val l = seen.filter { it.full }.map { it.lum }.sorted()
        if (l.size < 2) return null
        val i = (1 until l.size).maxByOrNull { l[it] - l[it - 1] }!!
        return if (l[i] - l[i - 1] < 30) null else (l[i] + l[i - 1]) / 2
    }

    fun occ(seen: Array<Seen>, split: Float, whiteBottom: Boolean) = ByteArray(64) {
        val s = seen[screen(it, whiteBottom)]
        if (!s.full) 0 else if (s.lum > split) 1 else -1
    }

    /** Where a board square is on screen (and back: it's its own inverse). */
    fun screen(sq: Int, whiteBottom: Boolean) = if (whiteBottom) sq xor 56 else sq xor 7
}

/** What each piece looks like with your piece style, learned from the starting position. */
class Looks(val of: MutableMap<Int, MutableList<IntArray>> = mutableMapOf()) {
    /** Filled outlines, pawn to king. Unlike [of] they look the same on light and dark squares. */
    var shapes: List<List<Shapes.Outline>>? = null

    fun learn(seen: Array<Seen>, p: Pos, whiteBottom: Boolean, g: Img? = null, b: Board? = null) {
        of.clear()
        if (g != null && b != null) shapes = (1..6).map { t ->
            (0..63).filter { abs(p.b[it].toInt()) == t }.mapNotNull { Shapes.outline(g, b, Vision.screen(it, whiteBottom)) }
        }.takeIf { l -> l.all { it.isNotEmpty() } }
        for (i in 0..63) if (p.b[i].toInt() != 0) of.getOrPut(p.b[i].toInt()) { mutableListOf() }.let { l ->
            if (l.size < 4) l += seen[Vision.screen(i, whiteBottom)].patch
        }
    }

    fun piece(s: Seen, sign: Int): Int = (1..6).minByOrNull { t -> of[t * sign]?.minOf { diff(it, s.patch) } ?: Float.MAX_VALUE }!! * sign

    private fun diff(a: IntArray, b: IntArray): Float {
        var d = 0f
        for (i in a.indices) d += if (a[i] < 0 && b[i] < 0) 0f else if (a[i] < 0 || b[i] < 0) 1f else abs(a[i] - b[i]) / 255f
        return d
    }

    fun saveShapes() = shapes?.joinToString(";") { l -> l.joinToString("|") { o -> "${o.height},${o.width}," + o.grid.joinToString("") { if (it) "1" else "0" } } } ?: ""
    fun loadShapes(s: String) {
        shapes = if (s.isBlank()) null else s.split(';').map { l -> l.split('|').map { o -> o.split(',').let { (h, w, g) -> Shapes.Outline(BooleanArray(g.length) { i -> g[i] == '1' }, h.toFloat(), w.toFloat()) } } }
    }

    fun save() = of.entries.joinToString(";") { (k, v) -> "$k:" + v.joinToString("|") { p -> p.joinToString(",") } }

    companion object {
        fun load(s: String) = Looks().apply {
            if (s.isNotBlank()) for (e in s.split(';')) {
                val (k, v) = e.split(':')
                of[k.toInt()] = v.split('|').map { p -> p.split(',').map { it.toInt() }.toIntArray() }.toMutableList()
            }
        }
    }
}

enum class Change { SAME, MOVED, TAKEBACK, NEW_GAME, LOST }

/** What makes two positions the same for the repetition rule. */
fun key(p: Pos) = p.fen().split(' ').take(3).joinToString(" ")

/** Follows one game from what the squares show, using the rules: only legal moves can explain a change. */
class Tracker(val whiteBottom: Boolean, val split: Float, first: Pos, plies: List<Int>, private val looks: Looks, val before: List<String> = emptyList()) {
    val pos = mutableListOf(first)
    val moves = mutableListOf<Int>()
    val now get() = pos.last()
    val yourTurn get() = now.white == whiteBottom
    private val base = first

    init { plies.forEach(::push) }
    private fun push(m: Int) { pos += now.play(m); moves += m }

    /** For moves tapped in by hand. */
    fun play(m: Int) = push(m)
    fun undo() { if (moves.isNotEmpty()) { pos.removeAt(pos.size - 1); moves.removeAt(moves.size - 1) } }

    /** The whole game up to position [i], the way Stockfish takes it. With the moves it can see a draw by repetition coming. */
    fun game(i: Int = moves.size) = (if (pos[0].fen() == Pos.START.fen()) "position startpos" else "position fen ${pos[0].fen()}") +
        (if (i > 0) " moves " + moves.take(i).joinToString(" ", transform = ::uci) else "")

    /** Every position so far, kept when the game has to be read again after a missed move. */
    fun past(i: Int = moves.size) = before + pos.take(i + 1).map(::key)

    /**
     * The engine's lines for position [i], best first, without throwing a win away: a move that allows a third repetition
     * counts as a draw, and while you're ahead a move back to an earlier position has to be clearly better to come first.
     */
    fun order(lines: List<Line>, i: Int = moves.size): List<Line> {
        if (lines.size < 2) return lines
        val n = past(i).groupingBy { it }.eachCount()
        val worth = lines.map { l ->
            val w = Score.win(l); val m = l.pv.firstOrNull()?.let { pos[i].find(it) } ?: return@map w
            val q = pos[i].play(m); val c = n[key(q)] ?: 0
            if (c >= 2 || q.legal.any { (n[key(q.play(it))] ?: 0) >= 2 }) 50.0 else if (c == 1 && w > 55) w - 5 else w
        }
        if (lines.indices.all { worth[it] == Score.win(lines[it]) }) return lines
        return lines.indices.sortedByDescending { worth[it] }.map { lines[it] }
    }

    fun update(seen: Array<Seen>): Change {
        val o = Vision.occ(seen, split, whiteBottom)
        if (o.contentEquals(now.occ)) return Change.SAME
        val fresh = Start.match(seen)?.let { it.plies.size <= 1 } == true
        if (fresh && (moves.size > 1 || base.fen() != Pos.START.fen())) return Change.NEW_GAME
        for (d in 1..2) path(now, o, d, seen)?.let { it.forEach(::push); return Change.MOVED }
        for (i in pos.size - 2 downTo 0) if (pos[i].occ.contentEquals(o)) {
            while (pos.size > i + 1) { pos.removeAt(pos.size - 1); moves.removeAt(moves.size - 1) }
            return Change.TAKEBACK
        }
        // Joined a game that was under way while it was the bot's turn: same pieces, other side to move.
        if (moves.isEmpty() && base.fen() != Pos.START.fen() && !now.attackedKing(now.white)) {
            val q = Pos(now.b, !now.white, now.castle, -1)
            path(q, o, 1, seen)?.let { pos[0] = q; it.forEach(::push); return Change.MOVED }
        }
        path(now, o, 3, seen)?.let { it.forEach(::push); return Change.MOVED }
        return Change.LOST
    }

    private fun path(p: Pos, o: ByteArray, d: Int, seen: Array<Seen>): List<Int>? {
        var off = 0
        for (i in 0..63) if (p.occ[i] != o[i]) off++
        if (off > 4 * d) return null
        for (m in p.legal) {
            val n = p.play(m)
            if (d == 1) {
                if (!n.occ.contentEquals(o)) continue
                if (m.promo == 0) return listOf(m)
                val t = if (looks.of.isEmpty()) 5 else abs(looks.piece(seen[Vision.screen(m.to, whiteBottom)], if (p.white) 1 else -1))
                return listOf(mv(m.from, m.to, if (t in 2..5) t else 5))
            }
            path(n, o, d - 1, seen)?.let { return listOf(m) + it }
        }
        return null
    }
}

/** A game that has just begun: the starting position, or up to one move by each side. */
class Start(val whiteBottom: Boolean, val split: Float, val plies: List<Int>) {
    companion object {
        private val ALL: List<Pair<List<Int>, ByteArray>> by lazy {
            val one = Pos.START.legal.map { listOf(it) to Pos.START.play(it) }
            listOf(emptyList<Int>() to Pos.START.occ) + one.map { it.first to it.second.occ } +
                one.flatMap { (l, p) -> p.legal.map { l + it to p.play(it).occ } }
        }

        fun match(seen: Array<Seen>): Start? {
            if (seen.count { it.full } !in 30..32) return null
            val sp = Vision.split(seen) ?: return null
            for (wb in booleanArrayOf(true, false)) {
                val o = Vision.occ(seen, sp, wb)
                ALL.firstOrNull { it.second.contentEquals(o) }?.let { return Start(wb, sp, it.first) }
            }
            return null
        }

        /**
         * A game already under way, read piece by piece: with your piece style if it's been learned, else by outline.
         * You are to move, unless the bot's king is in check.
         */
        fun midGame(seen: Array<Seen>, looks: Looks, whiteBottom: Boolean, g: Img? = null, r: Board? = null): Pos? {
            val o = Vision.occ(seen, Vision.split(seen) ?: return null, whiteBottom)
            if (g == null || r == null) return null
            looks.shapes?.let { l -> Shapes.match(g, r, o, whiteBottom, l)?.let { real(it, whiteBottom) } }?.let { return it }
            return Shapes.name(g, r, o, whiteBottom)?.let { real(it, whiteBottom) }
        }

        /** The position these pieces make, or null if it can't be a real one. */
        private fun real(b: ByteArray, whiteBottom: Boolean): Pos? {
            if (b.count { it.toInt() == 6 } != 1 || b.count { it.toInt() == -6 } != 1) return null
            var cs = 0
            if (b[4].toInt() == 6) { if (b[7].toInt() == 4) cs += 1; if (b[0].toInt() == 4) cs += 2 }
            if (b[60].toInt() == -6) { if (b[63].toInt() == -4) cs += 4; if (b[56].toInt() == -4) cs += 8 }
            val you = Pos(b, whiteBottom, cs, -1)
            val p = if (you.attackedKing(!whiteBottom)) Pos(b, !whiteBottom, cs, -1) else you
            return if (p.attackedKing(!p.white)) null else p
        }
    }
}
