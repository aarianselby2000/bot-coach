package com.botcoach

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.graphics.asAndroidPath
import kotlin.math.abs
import kotlin.math.max

/**
 * Tells pieces apart by outline alone, for joining a game before your piece style has been learned from a starting
 * position. The outlines it compares with are Bot Coach's own drawings, so it works on ordinary piece sets only.
 */
object Shapes {
    private const val N = 40          // samples across a square
    private const val M = 24          // size an outline is scaled to
    class Outline(val grid: BooleanArray, val height: Float, val width: Float)

    /** The piece's outline on one screen square: everything that isn't background, with holes filled in. */
    fun outline(g: Img, b: Board, i: Int): Outline? {
        val x = b.x + (i and 7) * b.s; val y = b.y + (i shr 3) * b.s
        val bg = Vision.ground(g, x, y, b.s)
        // Not the outer rim: if the board's edge is a pixel or two off, a line of the next square there would close around the piece.
        return outline(BooleanArray(N * N) { k -> k % N in 2 until N - 2 && k / N in 2 until N - 2 && Vision.dist(g.soft((x + b.s * ((k % N) + 0.5f) / N).toInt(), (y + b.s * ((k / N) + 0.5f) / N).toInt()), bg) > 40 })
    }

    private fun outline(m: BooleanArray): Outline? {
        // Fill holes: whatever background can't be reached from the edge is inside the piece.
        val out = BooleanArray(N * N); val todo = ArrayDeque<Int>()
        fun near(k: Int, f: (Int) -> Unit) { val c = k % N; if (c > 0) f(k - 1); if (c < N - 1) f(k + 1); if (k >= N) f(k - N); if (k < N * N - N) f(k + N) }
        for (k in 0 until N * N) if ((k % N == 0 || k % N == N - 1 || k < N || k >= N * N - N) && !m[k]) { out[k] = true; todo += k }
        while (todo.isNotEmpty()) near(todo.removeFirst()) { if (!m[it] && !out[it]) { out[it] = true; todo += it } }
        // Keep the biggest blob, so coordinates in the corners don't count.
        val seen = BooleanArray(N * N); var best: List<Int> = emptyList()
        for (k in 0 until N * N) if (!out[k] && !seen[k]) {
            val blob = mutableListOf(k); seen[k] = true; var n = 0
            while (n < blob.size) near(blob[n++]) { if (!out[it] && !seen[it]) { seen[it] = true; blob += it } }
            if (blob.size > best.size) best = blob
        }
        if (best.size < N * N / 16) return null
        val x0 = best.minOf { it % N }; val x1 = best.maxOf { it % N }; val y0 = best.minOf { it / N }; val y1 = best.maxOf { it / N }
        val h = y1 - y0 + 1; val mid = (x0 + x1 + 1) / 2f; val on = best.toHashSet()
        return Outline(BooleanArray(M * M) { k ->
            val u = (mid + ((k % M) + 0.5f - M / 2f) * h / M).toInt(); val v = (y0 + ((k / M) + 0.5f) * h / M).toInt()
            u in 0 until N && v in 0 until N && (v * N + u) in on
        }, h / N.toFloat(), (x1 - x0 + 1) / N.toFloat())
    }

    /** Pawn to king, drawn from the app's own piece shapes. */
    private val own: List<Outline> by lazy {
        (1..6).map { t ->
            val bmp = Bitmap.createBitmap(N, N, Bitmap.Config.ARGB_8888); val cv = Canvas(bmp); cv.scale(N / 100f, N / 100f)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL_AND_STROKE; strokeWidth = 4f }
            cv.drawPath(Pieces.shape[t].asAndroidPath(), p)
            if (t == 5) Pieces.TIPS.forEach { cv.drawCircle(it.x, it.y, 6f, p) }
            val px = IntArray(N * N); bmp.getPixels(px, 0, N, 0, 0, N, N); bmp.recycle()
            outline(BooleanArray(N * N) { px[it] ushr 24 > 127 })!!
        }
    }

    private fun cost(a: Outline, tallA: Float, t: Outline, tallT: Float): Float {
        var diff = 0; var all = 0
        for (k in a.grid.indices) { if (a.grid[k] != t.grid[k]) diff++; if (a.grid[k] || t.grid[k]) all++ }
        return diff / all.toFloat() + 0.4f * abs(a.height / tallA - t.height / tallT) + 0.6f * abs(a.width / a.height - t.width / t.height)
    }

    /** Names every piece by the outlines learned from your own piece style. Null if any of them is a poor match. */
    fun match(g: Img, b: Board, occ: ByteArray, whiteBottom: Boolean, learned: List<List<Outline>>): ByteArray? {
        val res = ByteArray(64)
        for (side in intArrayOf(1, -1)) {
            val c = (0..63).filter { occ[it].toInt() == side }.associateWith { i ->
                val o = outline(g, b, Vision.screen(i, whiteBottom)) ?: return null
                FloatArray(7) { t -> if (t == 0 || (t == 1 && (i < 8 || i > 55))) 9f else learned[t - 1].minOf { cost(o, 1f, it, 1f) } }
            }
            val king = c.keys.minByOrNull { i -> (c[i]!![6] + 0.02f) / ((1..5).minOf { t -> c[i]!![t] } + 0.02f) } ?: return null
            for ((i, f) in c) {
                val t = if (i == king) 6 else (1..5).minByOrNull { f[it] }!!
                if (f[t] > 0.2f) return null
                res[i] = (t * side).toByte()
            }
        }
        return res
    }

    /**
     * Names every piece. Pieces that look the same are grouped first, then whole groups are named together by outline and
     * by the rules: one king a side, no pawns on the last rows, rarely more than two of anything else. [occ] says whose
     * each board square is. Null if it can't be a real position.
     */
    fun name(g: Img, b: Board, occ: ByteArray, whiteBottom: Boolean): ByteArray? {
        val sq = (0..63).filter { occ[it].toInt() != 0 }
        val o = sq.associateWith { outline(g, b, Vision.screen(it, whiteBottom)) ?: return null }
        val tall = o.values.maxOf { it.height }; val tallOwn = own.maxOf { it.height }
        val far = Array(64) { FloatArray(64) }
        for (x in sq) for (y in sq) if (x < y) { far[x][y] = cost(o[x]!!, tall, o[y]!!, tall); far[y][x] = far[x][y] }

        val groups = sq.map { mutableListOf(it) }.toMutableList()
        while (groups.size > 1) {
            var bx = 0; var by = 0; var near = Float.MAX_VALUE
            for (x in groups.indices) for (y in x + 1 until groups.size) {
                val d = groups[x].sumOf { p -> groups[y].sumOf { q -> far[p][q].toDouble() } }.toFloat() / (groups[x].size * groups[y].size)
                if (d < near) { near = d; bx = x; by = y }
            }
            if (near > 0.1f && groups.size <= 8) break
            groups[bx] += groups[by]; groups.removeAt(by)
        }

        fun fit(m: List<Int>, t: Int): Float {
            val w = m.count { occ[it] > 0 }; val k = m.size - w
            val look = m.map { cost(o[it]!!, tall, own[t - 1], tallOwn) }.average().toFloat()
            return look + when (t) {
                6 -> if (w <= 1 && k <= 1) 0f else 9f
                1 -> (if (m.any { it < 8 || it > 55 }) 9f else 0f) + (if (w > 8 || k > 8) 9f else 0f) - if (m.size > 3) 0.1f * minOf(m.size, 6) else 0f
                5 -> 0.4f * (maxOf(w - 1, 0) + maxOf(k - 1, 0))
                else -> 0.4f * (maxOf(w - 2, 0) + maxOf(k - 2, 0))
            }
        }
        val fits = groups.map { m -> FloatArray(7) { t -> if (t == 0) 0f else fit(m, t) } }
        val white = groups.map { m -> m.count { occ[it] > 0 } }
        val gap = groups.map { x -> FloatArray(groups.size) { y -> x.sumOf { p -> groups[y].sumOf { q -> far[p][q].toDouble() } }.toFloat() / (x.size * groups[y].size) } }
        var best: IntArray? = null; var low = 9f                 // the best total wins; groups can share a kind if they look alike
        val pick = IntArray(groups.size)
        fun go(n: Int, used: Int, wk: Int, bk: Int, sum: Float) {
            if (sum - 0.1f * 6 >= low || wk > 1 || bk > 1) return
            if (n == groups.size) { if (wk == 1 && bk == 1 && sum < low) { low = sum; best = pick.copyOf() }; return }
            for (t in 1..6) {
                pick[n] = t; val k = t == 6
                var same = 0f
                if (used and (1 shl t) != 0) for (m in 0 until n) if (pick[m] == t) same += 1.5f * gap[m][n]
                go(n + 1, used or (1 shl t), if (k) wk + white[n] else wk, if (k) bk + groups[n].size - white[n] else bk,
                    sum + fits[n][t] + same)
            }
        }
        go(0, 0, 0, 0, 0f)
        val kinds = best ?: return null
        return ByteArray(64).also { r -> groups.forEachIndexed { n, m -> for (q in m) r[q] = (kinds[n] * occ[q]).toByte() } }
    }
}
