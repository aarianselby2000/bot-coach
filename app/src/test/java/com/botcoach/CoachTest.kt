package com.botcoach

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import kotlin.random.Random

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.Config(sdk = [34])
class CoachTest {
    private fun perft(p: Pos, d: Int): Long = if (d == 0) 1 else if (d == 1) p.legal.size.toLong() else p.legal.sumOf { perft(p.play(it), d - 1) }

    @Test fun rules() {
        assertEquals(197281, perft(Pos.START, 4))
        assertEquals(97862, perft(Pos.parse("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1"), 3))
        assertEquals(43238, perft(Pos.parse("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1"), 4))
        assertEquals(9467, perft(Pos.parse("r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1"), 3))
        assertEquals(62379, perft(Pos.parse("rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8"), 3))
    }

    @Test fun notation() {
        var p = Pos.START; val s = mutableListOf<String>()
        for (u in "e2e4 e7e5 g1f3 b8c6 f1c4 g8f6 f3g5 d7d5 e4d5 f6d5 g5f7 e8f7 d1f3 f7e6 b1c3 c6b4 e1g1".split(' ')) {
            val m = p.find(u)!!; s += p.san(m); p = p.play(m)
        }
        assertEquals("e4 e5 Nf3 Nc6 Bc4 Nf6 Ng5 d5 exd5 Nxd5 Nxf7 Kxf7 Qf3+ Ke6 Nc3 Nb4 O-O", s.joinToString(" "))
        assertEquals("r1bq1b1r/ppp3pp/4k3/3np3/1nB5/2N2Q2/PPPP1PPP/R1B2RK1 b - - 7 9".split(' ')[0], p.fen().split(' ')[0])
    }

    private fun load(f: String) = ByteBuffer.wrap(javaClass.getResourceAsStream(f)!!.readBytes()).let { b -> IntArray(b.remaining() / 4) { b.int } }
    private val sets by lazy { listOf(load("/sprites.bin"), load("/sprites2.bin")) }          // two piece styles
    private var use = 1
    private val sp get() = sets[use - 1]

    private class Theme(val light: Int, val dark: Int, val mark: Int, val noise: Int = 0)
    private val themes = listOf(Theme(0xEBECD0, 0x739552, 0xF5F682), Theme(0xF0D9B5, 0xB58863, 0xCDD26A), Theme(0xEAE9D2, 0x4B7399, 0x73BBD8), Theme(0xDCDCDC, 0xABABAB, 0x99CCDD), Theme(0xE8C9A0, 0xA5713F, 0xE0D060, 9))

    private fun mix(a: Int, b: Int, t: Int): Int { fun c(s: Int) = ((a shr s and 255) * (255 - t) + (b shr s and 255) * t) / 255 shl s
        return c(16) or c(8) or c(0) }

    internal fun screen(p: Pos, wb: Boolean, theme: Int) = draw(p, wb, themes[theme])
    internal fun style(n: Int) { use = n }

    /** A phone-like screen with the board on it: highlights, coordinates, move dots, and other stuff around it. */
    private fun draw(p: Pos, wb: Boolean, t: Theme, top: Int = 620, last: Int? = null, dots: List<Int> = emptyList()): Img {
        val sp = sp; val W = 1080; val H = 2316; val S = 135; val r = Random(5)
        val px = IntArray(W * H) { i -> val y = i / W; if (y < 300) 0x262421 else if (y > 1900 && (i % W / 180) % 2 == 0) 0x3C3A37 else 0x302E2B }
        for (i in 0..63) {
            val c = i and 7; val rr = i shr 3; val sq = Vision.screen(i, wb)
            val bg = if (last != null && (last.from == sq || last.to == sq)) t.mark else if ((c + rr) % 2 == 0) t.light else t.dark
            val pc = p.b[sq].toInt(); val off = if (pc == 0) -1 else ((if (pc > 0) pc - 1 else 5 - pc) * S * S)
            for (y in 0 until S) for (x in 0 until S) {
                var v = bg
                if (t.noise > 0) { val n = r.nextInt(-t.noise, t.noise + 1); fun k(s: Int) = ((v shr s and 255) + n).coerceIn(0, 255) shl s
                    v = k(16) or k(8) or k(0) }
                if (c == 0 && x in 6..20 && y in 6..30) v = t.dark
                if (rr == 7 && x in 112..128 && y in 105..129) v = t.light
                if (off >= 0) { val q = sp[off + y * S + x]; v = mix(v, q and 0xFFFFFF, q ushr 24) }
                else if (sq in dots && (x - 67) * (x - 67) + (y - 67) * (y - 67) < 22 * 22) v = mix(v, 0, 36)
                px[(top + rr * S + y) * W + c * S + x] = v
            }
        }
        return Img(W, H, px)
    }

    @Test fun findsBoards() {
        for (t in themes) for (top in intArrayOf(333, 620, 901)) {
            val b = Vision.find(draw(Pos.START, true, t, top))
            assertNotNull("theme ${themes.indexOf(t)} top $top", b)
            assertEquals(0f, b!!.x, 4f); assertEquals(top.toFloat(), b.y, 4f)
        }
        assertNull(Vision.find(Img(1080, 2316, IntArray(1080 * 2316) { 0x302E2B })))
        val r = Random(1)
        assertNull(Vision.find(Img(1080, 2316, IntArray(1080 * 2316) { r.nextInt(0x1000000) })))
    }

    /** The same screen with the board smaller and moved, e.g. next to an evaluation bar. */
    private fun shrink(g: Img, top: Int, part: Float, x0: Int, y0: Int): Img {
        val n = (1080 * part).toInt(); val px = IntArray(g.w * g.h) { 0x302E2B }
        for (y in 0 until n) for (x in 0 until n) px[(y0 + y) * g.w + x0 + x] = g.px[(top + (y / part).toInt()) * g.w + (x / part).toInt()]
        return Img(g.w, g.h, px)
    }

    /** Wood or marble: the colour of a square drifts across the board. */
    private fun grain(g: Img, by: Int) = Img(g.w, g.h, IntArray(g.px.size) { i ->
        val n = (by * (kotlin.math.sin(i % g.w / 37.0 + i / g.w / 190.0) + kotlin.math.sin(i / g.w / 23.0)) / 2).toInt(); val c = g.px[i]
        fun k(s: Int): Int = ((c shr s and 255) + n).coerceIn(0, 255) shl s
        (k(16) or k(8)) or k(0)
    })

    @Test fun findsOddBoards() {
        val rnd = Random(9); val bad = mutableListOf<String>(); var named = 0; val unnamed = mutableListOf<String>()
        fun test(what: String, p: Pos, g: Img, x: Float, y: Float, size: Float, reads: Boolean = true) {
            val t0 = System.nanoTime(); val b = Vision.find(g); val ms = (System.nanoTime() - t0) / 1000000
            if (b == null || kotlin.math.abs(b.x - x) > 7 || kotlin.math.abs(b.y - y) > 7 || kotlin.math.abs(b.size - size) > 12) { bad += "$what: $b, wanted $x $y $size"; return }
            val s = Vision.read(g, b); val o = Vision.split(s)?.let { Vision.occ(s, it, true) }
            if (reads && !p.over && p.white) {
                val m = Start.midGame(s, Looks(), true, g, b)
                named++; if (m == null || !m.b.contentEquals(p.b)) unnamed += what
            }
            if (reads && (o == null || !o.contentEquals(p.occ))) bad += "$what: found ($ms ms) but misread"
        }
        for (k in 0 until 10) {
            var p = Pos.START; for (n in 0 until k * 5) if (!p.over) p = p.play(p.legal.random(rnd))
            val t = themes[k % 5]; val g = draw(p, true, t)
            for ((part, x0) in listOf(0.95f to 54, 0.9f to 100, 0.88f to 64, 0.8f to 108, 0.72f to 10)) test("theme ${k % 5} size $part at $x0", p, shrink(g, 620, part, x0, 533), x0.toFloat(), 533f, 1080 * part)
            if (k % 5 != 3) for (n in listOf(8, 14)) test("theme ${k % 5} grain $n", p, grain(g, n), 0f, 620f, 1080f, reads = n == 8 && k % 5 != 4)          // theme 4 is textured already: found, but not always read
        }
        println("OUTLINE odd boards: pieces wrong on ${unnamed.size} of $named: $unnamed")
        assertTrue("$unnamed", unnamed.size * 9 <= named)
        println("MISS " + bad.size + " " + bad.joinToString(" / ")); assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun joinsWithoutLearning() {
        val a = outlines(1, ""); val b = outlines(2, "")
        assertTrue("$a $b", a > 0.9f && b > 0.9f)
    }

    private fun outlines(set: Int, what: String): Float {
        use = set; val rnd = Random(7); var right = 0; var all = 0; var clean = 0; var games = 0; val wrong = sortedMapOf<String, Int>()
        for (g in 0 until 60) {
            val t = themes[g % themes.size]; val wb = g % 2 == 0; var p = Pos.START
            for (k in 0 until 6 + g) { if (p.over) break; p = p.play(p.legal.random(rnd)) }
            if (p.over || p.white != wb) continue
            val img = draw(p, wb, t, last = null); val r = Vision.find(img)!!
            val m = Start.midGame(Vision.read(img, r), Looks(), wb, img, r); games++
            if (m == null || !m.b.contentEquals(p.b)) println("MISS set $set theme ${g % themes.size} pieces ${p.b.count { it.toInt() != 0 }} ${m?.fen()} was ${p.fen()}")
            if (m == null) continue
            var bad = 0
            for (i in 0..63) if (p.b[i].toInt() != 0) { all++; if (p.b[i] == m.b[i]) right++ else { bad++; wrong.merge("${p.b[i]}>${m.b[i]}", 1, Int::plus) } }
            if (bad == 0) clean++
        }
        println("OUTLINE $what set $set pieces $right/$all, perfect boards $clean/$games, mistakes $wrong"); use = 1
        return clean / games.toFloat()
    }

    @Test fun joinsOnTheBotsTurn() {
        val t = themes[0]; val p = Pos.parse("r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R b KQkq - 0 1"); val img = draw(p, true, t); val r = Vision.find(img)!!
        val s = Vision.read(img, r); val m = Start.midGame(s, Looks(), true, img, r)!!
        assertArrayEquals(p.b, m.b)
        val tr = Tracker(true, Vision.split(s)!!, m, emptyList(), Looks()); val n = p.play(p.find("g8f6")!!)
        val s2 = Vision.read(draw(n, true, t), r)
        assertEquals(Change.MOVED, tr.update(s2)); assertEquals(n.fen().split(" ").take(3), tr.now.fen().split(" ").take(3))
    }

    @Test fun followsGames() {
        val rnd = Random(42); var frames = 0; var mids = 0; val all = Looks()
        for (g in 0 until 20) {
            val t = themes[g % themes.size]; val wb = g % 2 == 0
            var p = Pos.START
            if (!wb) p = p.play(p.legal.random(rnd))          // the bot moved before you pressed yes
            var rect = Vision.find(draw(p, wb, t))!!
            val img0 = draw(p, wb, t); var seen = Vision.read(img0, rect)
            val st = Start.match(seen)
            assertNotNull("start game $g", st)
            assertEquals(wb, st!!.whiteBottom)
            all.learn(seen, p, wb, img0, rect)
            val tr = Tracker(wb, st.split, Pos.START, st.plies, all)
            assertEquals(p.fen(), tr.now.fen())
            val hist = mutableListOf(p); var pic: Img? = null
            for (n in 0 until 45) {
                var last = 0
                for (k in 0..(n % 2)) { if (p.over) break; last = p.legal.random(rnd); p = p.play(last); hist += p }
                val dots = (0..63).filter { p.b[it].toInt() == 0 && rnd.nextInt(5) == 0 }
                val img = draw(p, wb, t, last = last, dots = dots); pic = img
                rect = Vision.find(img, rect)!!
                seen = Vision.read(img, rect)
                val o = Vision.occ(seen, tr.split, wb)
                for (i in 0..63) if (o[i] != p.occ[i]) { val q = seen[Vision.screen(i, wb)]; println("BAD ${sq(i)} cover ${q.cover} lum ${q.lum} split ${tr.split} last ${uci(last)} dot ${i in dots} rect $rect\n" + q.patch.toList().chunked(16).joinToString("\n") { r -> r.joinToString("") { if (it < 0) "." else "#" } }) }
                assertArrayEquals("game $g move $n ${p.fen()}", p.occ, Vision.occ(seen, tr.split, wb))
                tr.update(seen); frames++
                if (n == 20) {                                  // take back two
                    val q = hist[hist.size - 3]
                    if (!q.occ.contentEquals(p.occ)) { tr.update(Vision.read(draw(q, wb, t), rect)); tr.update(seen) }
                }
                if (p.over || p.b.count { it.toInt() != 0 } < 4) break
            }
            assertArrayEquals("game $g ${p.fen()} vs ${tr.now.fen()}", p.occ, tr.now.occ)
            if (!p.over) {
                val mid = Start.midGame(seen, Looks.load(all.save()).apply { loadShapes(all.saveShapes()) }, wb, pic, rect)
                if (mid == null) println("UNREAD $g")
                if (mid != null) {
                    assertArrayEquals("pieces game $g", p.b, mid.b)
                    assertEquals(Change.NEW_GAME, Tracker(wb, tr.split, mid, emptyList(), all).update(Vision.read(draw(Pos.START, wb, t), rect)))
                    mids++
                }
            }
            assertEquals(Change.NEW_GAME, tr.update(Vision.read(draw(Pos.START, wb, t), rect)))
        }
        println("frames $frames mids $mids"); assertTrue(mids > 15)
    }
}

class GuardTest {
    @Test fun signs() {
        for (t in listOf("Martin\n5:00\nOptions\nHint\nUndo", "Challenge\nFriendly\nAssisted\nPlay", "Hints 2")) assertEquals(t, Sign.BOT, Guard.sign(t))
        for (t in listOf("Searching for opponent", "Waiting for opponent...", "Offer Draw\nResign")) assertEquals(t, Sign.PERSON, Guard.sign(t))
        for (t in listOf("Martin (250) 5:00", "Play Bots\nPlay Online\nPuzzles", "Challenge a friend", "")) assertEquals(t, Sign.NONE, Guard.sign(t))
        assertEquals("Martin (250)", Guard.name(listOf("10:00", "+3", "Martin (250) 9:58")))
    }

    private fun tracker(p: Pos, before: List<String> = emptyList()) = Tracker(true, 128f, p, emptyList(), Looks(), before)
    private fun Tracker.play(u: String) { val m = now.find(u)!!; pos += now.play(m); moves += m }

    @Test fun sendsTheWholeGame() {
        val t = tracker(Pos.START); assertEquals("position startpos", t.game())
        for (u in listOf("g1f3", "g8f6", "f3g1")) t.play(u)
        assertEquals("position startpos moves g1f3 g8f6 f3g1", t.game()); assertEquals("position startpos moves g1f3", t.game(1))
        val f = "4k3/P7/8/8/8/8/8/R3K3 w Q - 0 1"; val u = tracker(Pos.parse(f)); u.play("a7a8q")
        assertEquals("position fen $f moves a7a8q", u.game())
    }

    /** An engine that likes shuffling its rook best, against a bot that shuffles its king: a draw unless the loop is broken. */
    private fun most(guard: Boolean, rejoin: Boolean): Int {
        var t = tracker(Pos.parse("7k/8/8/8/8/8/PPP5/R3K3 w - - 0 1")); val rnd = Random(3); var most = 1
        for (n in 0 until 24) {
            val shuffle = if (t.now.b[0].toInt() == 4) "a1b1" else "b1a1"
            val ls = (listOf(shuffle) + t.now.legal.map(::uci).filter { it != shuffle && it[0] in "abc" && it[1] == '2' }.shuffled(rnd).take(2))
                .filter { t.now.find(it) != null }.mapIndexed { i, u -> Line(900 - 20 * i, null, listOf(u)) }
            val m = (if (guard) t.order(ls) else ls).firstOrNull()?.pv?.first() ?: break
            t.play(m); t.play(t.now.legal.map(::uci).sorted().let { l -> if (t.now.b[63].toInt() == -6) l.first { it == "h8g8" } else if ("g8h8" in l) "g8h8" else l.first() })
            most = maxOf(most, t.past().groupingBy { it }.eachCount().values.max())
            if (m != shuffle) break
            if (rejoin) t = tracker(t.now, t.past().dropLast(1))
        }
        return most
    }

    @Test fun leavesALoopWhenWinning() {
        assertTrue(most(guard = false, rejoin = false) >= 3)
        assertTrue(most(guard = true, rejoin = false) < 3); assertTrue(most(guard = true, rejoin = true) < 3)
    }

    @Test fun takesADrawWhenLosing() {
        val t = tracker(Pos.parse("k7/8/8/8/8/8/q7/4K2R w - - 0 1"))
        repeat(2) { for (u in listOf("h1g1", "a2b2", "g1h1", "b2a2")) t.play(u) }
        val a = Line(-700, null, listOf("h1h2")); val b = Line(-750, null, listOf("h1g1"))
        assertEquals(b, t.order(listOf(a, b)).first())
        val c = Line(30, null, listOf("h1h2")); assertEquals(listOf(c), t.order(listOf(c)))
    }

    @Test fun engineText() {
        val (d, n, l) = Engine.parse("info depth 18 seldepth 25 multipv 2 score cp 31 nodes 123 nps 1 hashfull 2 tbhits 0 time 900 pv e2e4 e7e5 g1f3")!!
        assertEquals(18, d); assertEquals(2, n); assertEquals(31, l.cp); assertEquals(listOf("e2e4", "e7e5", "g1f3"), l.pv)
        assertEquals(-3, Engine.parse("info depth 5 multipv 1 score mate -3 pv a1a2")!!.third.mate)
        assertNull(Engine.parse("info depth 9 multipv 1 score cp 12 lowerbound nodes 5 pv e2e4"))
        assertEquals(0.0, Score.win(Line(0, 0, emptyList())), 0.0); assertEquals(50.0, Score.win(Line(0, null, emptyList())), 0.0)
        assertEquals(Grade.BLUNDER, Grade.of(false, 30.0)); assertEquals(Grade.BEST, Grade.of(true, 3.0))
    }
}
