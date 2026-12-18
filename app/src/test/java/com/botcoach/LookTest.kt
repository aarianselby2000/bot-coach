package com.botcoach

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.os.Looper
import android.view.View.MeasureSpec
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** Draws the screens into build/look, to check the look without a phone. Not the "Thinking" state: its spinner never ends, which hangs this. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xhdpi")
class LookTest {
    private fun shot(name: String, h: Int = 1830, ui: @Composable () -> Unit) {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        a.setContent { ui() }
        shadowOf(Looper.getMainLooper()).idle()
        val v = a.window.decorView; val w = 824
        repeat(2) {
            v.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)); v.layout(0, 0, w, h)
            shadowOf(Looper.getMainLooper()).idle()
        }
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
        File("build/look").mkdirs(); FileOutputStream("build/look/$name.png").use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val p = Pos.parse("r1bqkb1r/pppp1ppp/2n2n2/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4")

    private fun game(name: String, s: Shown, from: String?, to: String?, badge: String?, g: Grade?, win: Float?, open: Boolean, bot: String? = null, black: Boolean = false, dock: Boolean = false) = shot(name) {
        fun n(q: String) = Vision.screen((q[1] - '1') * 8 + (q[0] - 'a'), true)
        Box(Modifier.fillMaxSize().background(Tone.Back)) {
            DemoBoard(p, 0, 8, 420f, 62 to 45)
            AndroidView({ BoardView(it, true) }, Modifier.fillMaxSize(), update = {
                it.marks = Marks(RectF(0f, 420f, 824f, 1244f), from?.let(::n), to?.let(::n), badge?.let(::n), g, win, s.score, if (bot == null) Prefs.ARROWS[0] else if (black) Prefs.BLACK else Prefs.WHITE,
                    bot?.let { mv(n(it.take(2)), n(it.drop(2))) }, if (black) Prefs.WHITE else Prefs.BLACK)
            })
            Box(Modifier.offset(8.dp, 40.dp)) { Overlay(Ui().apply { shown = s; this.open = open }, Acts()) }
            if (dock) Box(Modifier.offset(236.dp, 624.dp).width(173.dp)) { Dock(Acts()) }
        }
    }

    @Test(timeout = 240000) fun look() {
        val opts = listOf(Option("+0.4", true, "Ng5", "d5 exd5 Na5 Bb5+"), Option("+0.3", true, "d3", "Bc5 c3 d6 O-O"), Option("-0.1", false, "Nc3", "Nxe4 Nxe4 d5 Bd3"))
        val on = Shown(State.ON, score = "+0.4", yours = true, move = "Ng5", piece = 2, options = opts, last = "Bc4", grade = Grade.INACCURACY, better = "Bb5",
            accuracy = 87, counts = mapOf(Grade.BEST to 9, Grade.GOOD to 5, Grade.INACCURACY to 2, Grade.BLUNDER to 1))
        game("playing", on, "f3", "g5", "c4", Grade.BEST, 0.56f, false)
        game("card", on, "c4", "f7", null, null, 0.56f, true)
        game("simple", Shown(State.ON, score = "+0.4", yours = true, move = "Ng5", piece = 2, options = opts.take(1), simple = true), "f3", "g5", null, null, null, true)
        game("ask_bot", Shown(State.ASK, foe = "Martin", sign = Sign.BOT), null, null, null, null, null, true)
        game("ask_unknown", Shown(State.ASK), null, null, null, null, null, true)
        fun hand(yours: Boolean, size: Int, from: Int?, to: Int?, pick: Int, promote: Boolean = false, white: Boolean = true) = Hand(p.b, white, from, to, mv(57, 42), pick,
            if (pick < 0) emptyList() else Pos(p.b, yours == white, 15, -1).legal.filter { it.from == pick }.map { it.to }, promote, true, size)
        game("tap_yours", Shown(State.ON, score = "+0.4", yours = true, move = "Ng5", piece = 2, simple = true, hand = hand(true, 1, 21, 38, -1)), null, null, null, null, null, true)
        game("tap_bot", Shown(State.ON, score = "+0.4", simple = true, hand = hand(false, 1, null, null, 45)), null, null, null, null, null, true)
        game("tap_small", Shown(State.ON, score = "+0.4", simple = true, hand = hand(false, 0, null, null, -1, true, false)), null, null, null, null, null, true)
        val rr = Real(RectF(0f, 420f, 824f, 1244f), false, false)
        game("real_arrow", Shown(State.ON, score = "+0.4", yours = true, move = "Ng5", piece = 2, simple = true, hand = hand(true, 1, 21, 38, -1), real = rr), "f3", "g5", null, null, null, false, "g8f6", dock = true)
        game("real_arrow_black", Shown(State.ON, score = "+0.4", yours = true, move = "Ng5", piece = 2, simple = true, real = rr), "f3", "g5", null, null, null, false, "g8f6", true)
        game("real_card", Shown(State.ON, score = "+0.4", yours = true, move = "Ng5", piece = 2, simple = true, hand = hand(true, 1, 21, 38, -1), real = rr), "f3", "g5", null, null, null, true)
        val catching = Real(rr.board, true, false, Vision.screen(62, true), true, p.b.copyOf().also { it[62] = it[45]; it[45] = 0 }, false)          // before the bot's Nf6
        shot("real_catch") {
            Box(Modifier.fillMaxSize().background(Tone.Back)) {
                DemoBoard(p, 0, 8, 420f, 62 to 45)
                Box(Modifier.offset(0.dp, 210.dp).size(412.dp)) { Catcher(catching, {}) }
                Box(Modifier.offset(8.dp, 40.dp)) { Overlay(Ui().apply { shown = Shown(State.ON, score = "+0.4", simple = true, hand = hand(false, 1, null, null, -1), real = catching) }, Acts()) }
            }
        }
        val unlocked = Real(rr.board, false, false, Vision.screen(45, true), true, p.b.copyOf().also { it[62] = it[45]; it[45] = 0; it[3] = 0 }, true, true, -2, true)
        shot("real_unlocked") {
            Box(Modifier.fillMaxSize().background(Tone.Back)) {
                DemoBoard(p, 0, 8, 420f, 62 to 45)
                Box(Modifier.offset(0.dp, 210.dp).size(412.dp)) { Catcher(unlocked, {}) }
                Box(Modifier.offset(8.dp, 40.dp)) { Overlay(Ui().apply { shown = Shown(State.ON, score = "+0.4", simple = true, hand = hand(false, 1, null, null, -1), real = unlocked) }, Acts()) }
                Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.BottomCenter) { EditBar(unlocked, "", Acts()) }
            }
        }
        shot("lineup") { Box(Modifier.fillMaxSize().background(Tone.Back)) { DemoBoard(p, 0, 8, 420f, null); LineUp(RectF(40f, 370f, 800f, 1130f), 824f, {}, {}) } }
        game("ask_hand", Shown(State.ASK, byHand = true), null, null, null, null, null, true)
        game("failed", Shown(State.OFF, "I couldn't read the pieces on this board. Tap below to try again, or send a report so it can be fixed.", failed = true), null, null, null, null, null, true)
        game("person", Shown(State.PERSON, "The screen says \"offer draw\", which only games against people have, so Bot Coach stays off. If this really is a bot, wait 20 seconds and tap Check again, or send a report so it can be fixed."), null, null, null, null, null, true)
        game("off", Shown(State.OFF), null, null, null, null, null, true)
        game("piece", Shown(State.ON, score = "-3.2", whiteAhead = false, yours = true, piece = 2, help = Help.PIECE), "b1", null, "c4", Grade.BLUNDER, 0.2f, false)
        val c = org.robolectric.RuntimeEnvironment.getApplication(); val b = Bitmap.createBitmap(324, 324, Bitmap.Config.ARGB_8888)
        for (d in intArrayOf(R.drawable.ic_launcher_bg, R.drawable.ic_launcher_fg)) c.getDrawable(d)!!.apply { setBounds(0, 0, 324, 324); draw(Canvas(b)) }
        File("build/look").mkdirs(); FileOutputStream("build/look/icon.png").use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val s = Setup(true, "Stockfish 19 runs on the phone, so it works without internet.", "Version 1.1 (build 2)", false, Help.ARROW, true, true, 0)
        shot("settings_simple", 3100) { SettingsScreen(Setup(true, s.engine, s.update, false, Help.ARROW, true, true, 0, true, true), SetupActs()) }
        shot("settings", 3100) { SettingsScreen(s, SetupActs()) }
        shot("settings_off", 3500) { SettingsScreen(Setup(false, s.engine, s.update, false, Help.PIECE, true, true, 1), SetupActs()) }
    }
}
