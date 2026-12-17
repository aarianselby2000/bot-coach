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
}
