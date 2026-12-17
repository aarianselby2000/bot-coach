package com.botcoach

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import kotlin.random.Random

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

    private val sp: IntArray by lazy {
        val b = ByteBuffer.wrap(javaClass.getResourceAsStream("/sprites.bin")!!.readBytes()); IntArray(b.remaining() / 4) { b.int }
    }

    private class Theme(val light: Int, val dark: Int, val mark: Int, val noise: Int = 0)
    private val themes = listOf(Theme(0xEBECD0, 0x739552, 0xF5F682), Theme(0xF0D9B5, 0xB58863, 0xCDD26A), Theme(0xEAE9D2, 0x4B7399, 0x73BBD8), Theme(0xDCDCDC, 0xABABAB, 0x99CCDD), Theme(0xE8C9A0, 0xA5713F, 0xE0D060, 9))

    private fun mix(a: Int, b: Int, t: Int): Int { fun c(s: Int) = ((a shr s and 255) * (255 - t) + (b shr s and 255) * t) / 255 shl s
        return c(16) or c(8) or c(0) }

    /** A phone-like screen with the board on it: highlights, coordinates, move dots, and other stuff around it. */
    private fun draw(p: Pos, wb: Boolean, t: Theme, top: Int = 620, last: Int? = null, dots: List<Int> = emptyList()): Img {
        val W = 1080; val H = 2316; val S = 135; val r = Random(5)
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

    @Test fun followsGames() {
        val rnd = Random(42); var frames = 0; var mids = 0; val all = Looks()
        for (g in 0 until 20) {
            val t = themes[g % themes.size]; val wb = g % 2 == 0
            var p = Pos.START
            if (!wb) p = p.play(p.legal.random(rnd))          // the bot moved before you pressed yes
            var rect = Vision.find(draw(p, wb, t))!!
            var seen = Vision.read(draw(p, wb, t), rect)
            val st = Start.match(seen)
            assertNotNull("start game $g", st)
            assertEquals(wb, st!!.whiteBottom)
            all.learn(seen, p, wb)
            val tr = Tracker(wb, st.split, Pos.START, st.plies, all)
            assertEquals(p.fen(), tr.now.fen())
            val hist = mutableListOf(p)
            for (n in 0 until 45) {
                var last = 0
                for (k in 0..(n % 2)) { if (p.over) break; last = p.legal.random(rnd); p = p.play(last); hist += p }
                val dots = (0..63).filter { p.b[it].toInt() == 0 && rnd.nextInt(5) == 0 }
                val img = draw(p, wb, t, last = last, dots = dots)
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
                val mid = Start.midGame(seen, Looks.load(all.save()), wb)
                if (mid != null) {
                    assertArrayEquals("pieces game $g", p.b, mid.b)
                    assertEquals(Change.NEW_GAME, Tracker(wb, tr.split, mid, emptyList(), all).update(Vision.read(draw(Pos.START, wb, t), rect)))
                    mids++
                }
            }
            assertEquals(Change.NEW_GAME, tr.update(Vision.read(draw(Pos.START, wb, t), rect)))
        }
        println("frames $frames mids $mids"); assertTrue(mids > 5)
    }
}

class GuardTest {
    @Test fun signs() {
        for (t in listOf("Martin\n5:00\nOptions\nHint\nUndo", "Challenge\nFriendly\nAssisted\nPlay", "Hints 2")) assertEquals(t, Sign.BOT, Guard.sign(t))
        for (t in listOf("Searching for opponent", "Waiting for opponent...", "Offer Draw\nResign")) assertEquals(t, Sign.PERSON, Guard.sign(t))
        for (t in listOf("Martin (250) 5:00", "Play Bots\nPlay Online\nPuzzles", "Challenge a friend", "")) assertEquals(t, Sign.NONE, Guard.sign(t))
        assertEquals("Martin (250)", Guard.name(listOf("10:00", "+3", "Martin (250) 9:58")))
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
