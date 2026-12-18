package com.botcoach

import android.graphics.Bitmap
import android.graphics.Rect
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.random.Random

/** The real service, shown one picture of a game after another: from the question, through your yes, to coaching. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xhdpi")
class FlowTest {
    private val art = CoachTest()
    private val c = Robolectric.buildService(CoachService::class.java).create().get().apply { text = listOf("Martin") }

    private fun see(p: Pos, wb: Boolean = true, theme: Int = 0, n: Int = 2, spoil: (IntArray) -> Unit = {}) = repeat(n) {
        val g = art.screen(p, wb, theme); spoil(g.px)
        val b = Bitmap.createBitmap(g.px.map { it or (255 shl 24) }.toIntArray(), g.w, g.h, Bitmap.Config.ARGB_8888)
        c.look(b, Rect(0, 0, g.w, g.h), null); idle()
    }
    /** Only the looking thread. Drawing waits on the main one, whose spinner would never let this end. */
    private fun idle() = shadowOf(c.h.looper).idle()
    private fun yes() { c.acts.yes(); idle() }
    private fun after(n: Int, seed: Int, wb: Boolean): Pos {
        val rnd = Random(seed); var p = Pos.START
        while (true) { p = Pos.START; for (k in 0 until n + (if (wb) 0 else 1)) { if (p.over) break; p = p.play(p.legal.random(rnd)) }; if (!p.over && p.white == wb) return p }
    }

    @Test(timeout = 120000) fun fromTheStart() {
        see(Pos.START); assertEquals(State.ASK, c.state)
        yes(); see(Pos.START); assertEquals(c.note, State.ON, c.state)
    }

    @Test(timeout = 120000) fun movesMadeBeforeYes() {
        var p = Pos.START; see(p)
        for (u in listOf("e2e4", "e7e5", "g1f3", "b8c6")) { p = p.play(p.find(u)!!); see(p) }
        yes(); see(p); assertEquals(c.note, State.ON, c.state); assertEquals(4, c.track!!.moves.size)
    }

    @Test(timeout = 120000) fun joiningAGame() {
        var exact = 0
        for (i in 0 until 20) {
            val wb = i % 2 == 0; val p = after(20 + i * 2, i, wb)
            see(p, wb, i % 5); c.acts.start(); idle(); see(p, wb, i % 5); assertEquals("game $i ${c.note}", State.ASK, c.state)
            yes(); see(p, wb, i % 5); assertEquals("game $i ${c.note}", State.ON, c.state)
            assertEquals(wb, c.track!!.whiteBottom); if (p.b.contentEquals(c.track!!.now.b)) exact++
            c.acts.stop(); idle()
        }
        assertTrue("$exact of 20", exact >= 19)
    }

    /** Shapes learned wrong, or from another piece style, must not block a later game. */
    @Test(timeout = 120000) fun wrongShapesLearned() {
        val p = after(24, 5, true)
        see(Pos.START); c.acts.no(); idle()
        for (t in 0..4) { see(p, theme = t); c.acts.start(); idle(); see(p, theme = t); yes(); see(p, theme = t); assertArrayEquals(p.b, c.track!!.now.b); c.acts.stop(); idle() }
        art.style(2); see(p); c.acts.start(); idle(); see(p); yes(); see(p)
        assertEquals(c.note, State.ON, c.state); assertArrayEquals(p.b, c.track!!.now.b)
    }

    /** Something covers the board for a moment right after the yes. */
    @Test(timeout = 120000) fun brieflyCovered() {
        val p = after(24, 5, true)
        see(p); c.acts.start(); idle(); see(p); yes()
        see(p, n = 3) { px -> for (y in 800 until 1300) for (x in 200 until 800) px[y * 1080 + x] = 0x202020 }
        assertNotEquals(State.ON, c.state)
        see(p, n = 3); assertEquals(c.note, State.ON, c.state)
    }

    @Test(timeout = 120000) fun rematch() {
        val p = after(10, 2, true); var q = Pos.START
        see(q); for (u in listOf("e2e4", "e7e5", "g1f3", "b8c6")) { q = q.play(q.find(u)!!); see(q) }
        see(Pos.START); yes(); see(Pos.START, n = 4)          // a new game began while the question was still open
        assertEquals(c.note, State.ON, c.state); assertEquals(0, c.track!!.moves.size)
        assertTrue(p.b.isNotEmpty())
    }

    @Test(timeout = 120000) fun aPersonIsExplained() {
        c.text = listOf("Offer Draw"); see(Pos.START); assertEquals(State.PERSON, c.state); assertTrue(c.note, "offer draw" in c.note)
        c.text = listOf("Martin"); c.acts.start(); idle(); see(Pos.START); assertEquals(State.ASK, c.state)
        yes(); see(Pos.START); assertEquals(c.note, State.ON, c.state)
    }

    @Test(timeout = 120000) fun reset() {
        val p = after(24, 5, true)
        see(Pos.START); yes(); see(Pos.START); assertEquals(State.ON, c.state)
        see(p, n = 2); c.acts.reset(); idle(); assertEquals(State.OFF, c.state); assertNull(c.track)      // it was following something else entirely
        see(p); assertEquals(c.note, State.ASK, c.state); yes(); see(p)
        assertEquals(c.note, State.ON, c.state); assertArrayEquals(p.b, c.track!!.now.b)
        c.text = listOf("Offer Draw"); c.acts.reset(); idle(); see(p); assertEquals(State.PERSON, c.state)     // no way around the person check
    }

    private fun block(n: Int = 4) { repeat(n) { c.refused(6) }; idle() }
    private fun tap(vararg q: String) { for (u in q) { c.acts.square((u[1] - '1') * 8 + (u[0] - 'a')); idle() } }
    private fun played() = c.track!!.moves.joinToString(" ", transform = ::uci)
    /** Stands in for Stockfish, which doesn't run on the PC. */
    private fun says(u: String) { c.known[c.track!!.game()] = Eval(15, listOf(Line(30, null, listOf(u)))) }

    @Test(timeout = 120000) fun tappingMovesIn() {
        c.getSharedPreferences("coach", 0).edit().putBoolean("onBoard", false).commit()
        c.text = listOf("Martin"); block(); assertEquals(State.ASK, c.state)                       // asks by itself
        yes(); assertEquals("a plain yes isn't enough, the color is needed", State.ASK, c.state)
        c.acts.color(true); settle(); assertEquals(State.ON, c.state)
        tap("e7"); assertEquals("", played()); assertTrue(c.note, "thinking" in c.note)
        says("e2e4"); tap("e7", "e5"); assertEquals("e2e4 e7e5", played())                        // Stockfish's move was played, then the reply
        tap("g1", "f3"); assertEquals("e2e4 e7e5 g1f3", played())                                 // own move
        tap("b8", "b4"); assertEquals("not a legal move", 3, c.track!!.moves.size)
        tap("b8", "g8", "f6"); assertEquals("e2e4 e7e5 g1f3 g8f6", played())                       // changed their mind about the piece
        c.acts.undo(); idle(); assertEquals("e2e4 e7e5 g1f3", played())
        tap("b8"); c.acts.undo(); idle(); assertEquals("undo drops the picked piece first", "e2e4 e7e5 g1f3", played())
        says("f3e5"); tap("b8", "c6"); says("f3e5"); tap("e5"); assertEquals("the tapped piece was taken", "e2e4 e7e5 g1f3 b8c6 f3e5", played())
        tap("c6", "e5"); assertEquals("e2e4 e7e5 g1f3 b8c6 f3e5 c6e5", played())
    }

    @Test(timeout = 120000) fun tappingAsBlackCastlingAndPromoting() {
        block(); c.acts.color(false); idle(); assertFalse(c.track!!.whiteBottom)
        for ((a, b) in "g1f3 g8f6 g2g3 g7g6 f1g2 f8g7 e1g1 e8g8 h2h4 a7a5 h4h5 a5a4 h5g6 a4a3 g6h7 g8h8".split(' ').map { it.take(2) to it.drop(2) }) tap(a, b)
        assertEquals(16, c.track!!.moves.size); assertEquals(4, c.track!!.now.b[61].toInt() * -1)
        tap("g3", "g4", "b7", "b6"); tap("h7", "h8"); assertEquals("own king isn't a target", 18, c.track!!.moves.size)
        c.acts.reset(); idle(); block(); c.acts.color(true); idle()
        for ((a, b) in "a2a4 b7b5 a4b5 a7a6 b5a6 c8b7 a6b7 h7h6".split(' ').map { it.take(2) to it.drop(2) }) tap(a, b)
        tap("b7", "a8"); assertEquals(8, c.track!!.moves.size)
        c.acts.promote(2); idle(); assertTrue(played(), played().endsWith("b7a8n"))
    }

    /** Stockfish can't start on the PC: let that failure land before the test goes on, so it can't overwrite what comes next. */
    private fun settle() { idle(); Thread.sleep(400); idle() }
    private fun real(vararg q: String) { for (u in q) { c.acts.real((u[1] - '1') * 8 + (u[0] - 'a')); idle() } }
    private fun catch() { c.acts.catch(); idle() }

    /** Stockfish's arrow on Chess.com's own board, and the bot's reply tapped there. */
    @Test(timeout = 120000) fun onChessComsBoard() {
        val b = c.resources.displayMetrics.let { android.graphics.Rect(0, 0, it.widthPixels, it.heightPixels) }
        block(); c.acts.color(true); settle(); assertEquals(State.ON, c.state)
        says("e2e4"); catch(); assertEquals("not lined up yet: the grid comes first", "", played())
        c.acts.lined(android.graphics.RectF(0f, 500f, b.width().toFloat(), 500f + b.width())); idle()
        catch(); real("e5", "e7"); assertEquals("Stockfish's move, then the bot's in either order.", "e2e4 e7e5", played())
        c.acts.other(); idle(); real("g1", "f3"); assertEquals("e2e4 e7e5 g1f3", played())
        real("a1", "a5"); assertTrue(c.note, "isn't a move" in c.note); real("d7", "d7", "b8", "c6"); assertEquals("a second tap on a square drops it", "e2e4 e7e5 g1f3 b8c6", played())
        for ((sf, bot) in listOf("f1c4" to "g8f6", "d2d3" to "f8e7")) { says(sf); catch(); real(bot.take(2), bot.drop(2)) }
        says("c1g5"); catch(); real("h8", "e8"); assertTrue("king and rook castle: ${played()}", played().endsWith("c1g5 e8g8"))
        c.acts.undo(); idle(); real("e8", "g8"); assertTrue("after undo it waits for the bot's move again: ${played()}", played().endsWith("c1g5 e8g8"))
        catch(); catch(); assertEquals("a second tap on the button stops catching", 10, c.track!!.moves.size); real("g1", "h1"); assertEquals(10, c.track!!.moves.size)
        // You played something other than the arrow: your move is taken, then the bot's.
        says("a2a3"); catch(); real("h2", "h3"); assertTrue(c.note, "you played h3" in c.note); real("d7", "d6"); assertTrue(played(), played().endsWith("e8g8 h2h3 d7d6"))
        // Unlocked: pieces go anywhere, then Lock makes it the game.
        c.acts.unlock(); idle(); real("d1", "d5"); c.acts.brush(-5); idle(); real("a6"); c.acts.brush(Real.ERASE); idle(); real("h7"); c.acts.erase(52); idle()
        c.acts.next(false); idle(); c.acts.lock(); idle()
        val now = c.track!!.now; assertEquals(c.note, 5, now.b[35].toInt()); assertEquals(0, now.b[3].toInt()); assertEquals(-5, now.b[40].toInt()); assertEquals(0, now.b[55].toInt()); assertEquals(0, now.b[52].toInt())
        assertFalse("black to move", now.white); assertEquals(0, c.track!!.moves.size)
        real("g7", "g6"); assertEquals("locked: the bot's move is taken right away", 1, c.track!!.moves.size)
        c.acts.unlock(); idle(); c.acts.brush(6); idle(); real("a1"); c.acts.lock(); idle(); assertTrue(c.note, "one king" in c.note); c.acts.relock(); idle()
        assertNotNull(Spot.load(Spot.save(android.graphics.RectF(0f, 1f, 800f, 801f), 800, 1600), 800, 1600))
        assertNull("sideways: line up again", Spot.load(Spot.save(android.graphics.RectF(0f, 1f, 800f, 801f), 800, 1600), 1600, 800))
    }

    @Test(timeout = 120000) fun blockedMidGame() {
        var p = Pos.START; see(p); yes(); see(p)
        for (u in listOf("e2e4", "e7e5")) { p = p.play(p.find(u)!!); see(p) }
        block(); assertEquals(State.ON, c.state); assertEquals("e2e4 e7e5", played())              // the game carries on, tapped in
        tap("g1", "f3"); assertEquals("e2e4 e7e5 g1f3", played())
    }

    @Test(timeout = 120000) fun blockedAgainstAPerson() {
        c.text = listOf("Offer Draw"); block(); assertEquals(State.PERSON, c.state)
        c.acts.start(); idle(); block(); assertEquals(State.PERSON, c.state)
        c.acts.hand(); idle(); assertEquals(State.PERSON, c.state); c.acts.color(true); idle(); assertEquals(State.PERSON, c.state)
        c.text = listOf("Martin"); c.acts.start(); idle(); block(); assertEquals(State.ASK, c.state)
        c.acts.no(); idle(); assertEquals(State.OFF, c.state); block(); assertEquals("asks once a game", State.OFF, c.state)
        see(Pos.START, n = 4) { blank.copyInto(it) }; block(); assertEquals("a new game, a new question", State.ASK, c.state)
    }

    @Test(timeout = 120000) fun neverABoard() {
        c.acts.start(); idle(); see(Pos.START, n = 8) { blank.copyInto(it) }
        assertEquals(State.OFF, c.state); assertTrue(c.note, "can't see the board" in c.note)
    }

    private val blank = IntArray(1080 * 2316) { 0x302E2B }

    /** The board isn't on screen yet right after the tap (a menu closing, a screen sliding in). */
    @Test(timeout = 120000) fun boardComesLate() {
        val p = after(24, 5, true)
        c.acts.start(); idle(); see(p, n = 3) { blank.copyInto(it) }
        see(p, n = 3); assertEquals(c.note, State.ASK, c.state)
        yes(); see(p, n = 2); assertEquals(c.note, State.ON, c.state); assertArrayEquals(p.b, c.track!!.now.b)
    }

    private fun sent(): android.content.Intent? = shadowOf(org.robolectric.RuntimeEnvironment.getApplication()).nextStartedActivity
    private fun check(what: String) {
        val i = sent(); assertNotNull("$what: nothing opened, note: ${c.note}", i)
        val inner = i!!.getParcelableExtra(android.content.Intent.EXTRA_INTENT, android.content.Intent::class.java)!!
        assertEquals(what, 2, inner.getParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri::class.java)!!.size)
        assertTrue(c.note, "Report saved" in c.note)
    }

    @Test(timeout = 120000) fun reports() {
        val p = after(24, 5, true)
        see(p, n = 5) { blank.copyInto(it) }; c.acts.report(); idle(); see(p, n = 1) { blank.copyInto(it) }; check("no board")
        see(p); c.acts.report(); idle(); see(p, n = 1); check("board")
        c.text = listOf("Offer Draw"); c.acts.start(); idle(); see(p); assertEquals(State.PERSON, c.state); c.acts.report(); idle(); see(p, n = 1); check("person")
    }
}
