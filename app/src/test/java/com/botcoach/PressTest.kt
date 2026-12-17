package com.botcoach

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/** Presses the question's buttons with real touch events, while new pictures keep arriving like they do on the phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xhdpi")
class PressTest {
    private var yes = 0
    private val squares = mutableListOf<String>()
    private val ui = Ui().apply { shown = Shown(State.ASK); open = true }
    private lateinit var v: View
    private val main get() = shadowOf(Looper.getMainLooper())

    private fun setup() {
        ShadowChoreographer.setPaused(true); ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val acts = Acts(yes = { yes++ }, square = { squares += sq(it) })
        a.setContent { Box(Modifier0) { Overlay(ui, acts) } }
        v = a.window.decorView
        run(100)
        v.measure(MeasureSpec.makeMeasureSpec(824, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(1830, MeasureSpec.EXACTLY)); v.layout(0, 0, 824, 1830)
        run(100)
    }
    private val Modifier0 = androidx.compose.ui.Modifier.fillMaxSize()

    private fun run(ms: Long) { var t = 0L; while (t < ms) { main.idleFor(Duration.ofMillis(16)); t += 16; if (t % 480 == 0L) ui.shown = ui.shown.let { Shown(it.state, score = it.score, busy = it.busy, hand = it.hand) } } }

    private var down = 0L
    private fun touch(action: Int, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis(); if (action == MotionEvent.ACTION_DOWN) down = now
        val e = MotionEvent.obtain(down, now, action, x, y, 0); v.dispatchTouchEvent(e); e.recycle()
    }

    private fun press(ms: Long, jitter: Float = 0f) {
        val x = 270f; val y = 385f                          // the yes button, from the picture of this card
        touch(MotionEvent.ACTION_DOWN, x, y)
        var t = 0L
        while (t < ms) { run(48); t += 48; if (jitter > 0) touch(MotionEvent.ACTION_MOVE, x + if (t % 96 == 0L) jitter else -jitter, y) }
        touch(MotionEvent.ACTION_UP, x, y); run(300)
    }

    @Test(timeout = 60000) fun aTapIsEnough() { setup(); press(96); assertEquals(1, yes) }
    @Test(timeout = 60000) fun aLongPressWorksToo() { setup(); press(1500); assertEquals(1, yes) }
    @Test(timeout = 60000) fun oneTapWhileReading() { ui.shown = Shown(State.ASK, busy = true); setup(); press(96); assertEquals(0, yes) }

    /** Every square of the small board takes a tap, in every size, seen from either side. */
    @Test(timeout = 240000) fun squaresTakeTaps() {
        for (size in 0..2) for (white in listOf(true, false)) {
            ui.shown = Shown(State.ON, score = "+0.4", hand = Hand(Pos.START.b, white, 12, 28, size = size)); squares.clear(); setup()
            val cell = Hand.WIDTHS[size] * 2 / 8f                          // 2 pixels per dp here
            // The board starts under the floating button (4 + 39 + 6), the card's edge (14), a 21 to 23 dp title and a gap (12).
            for (i in 0..63 step 7) { val x = 2 * 18 + ((i and 7) + 0.5f) * cell; val y = 2 * 97 + ((i shr 3) + 0.5f) * cell
                touch(MotionEvent.ACTION_DOWN, x, y); run(48); touch(MotionEvent.ACTION_UP, x, y); run(48) }
            assertEquals("size $size white $white", (0..63 step 7).map { sq(Vision.screen(it, white)) }, squares)
        }
    }
}
