package com.botcoach

import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.abs

class Setup(
    val on: Boolean, val engine: String, val update: String, val checking: Boolean,
    val help: Help, val bar: Boolean, val badges: Boolean, val arrow: Int, val simple: Boolean = false, val report: Boolean = false,
    val onBoard: Boolean = true, val lined: Boolean = false, val sides: Boolean = true, val pieces: String = "neo",
)

class SetupActs(
    val access: () -> Unit = {}, val info: () -> Unit = {}, val test: () -> Unit = {}, val chess: () -> Unit = {}, val update: () -> Unit = {},
    val help: (Help) -> Unit = {}, val bar: (Boolean) -> Unit = {}, val badges: (Boolean) -> Unit = {}, val arrow: (Int) -> Unit = {}, val simple: (Boolean) -> Unit = {}, val report: () -> Unit = {},
    val onBoard: (Boolean) -> Unit = {}, val forget: () -> Unit = {}, val sides: (Boolean) -> Unit = {}, val pieces: (String) -> Unit = {},
)

@Composable
fun SettingsScreen(s: Setup, a: SetupActs) = Box(Modifier.fillMaxSize().background(Tone.Back)) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PieceIcon(2, 46.dp, Tone.Green)
            Column {
                Text("Bot Coach", color = Tone.Text, fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.ExtraBold)
                Text("Move help for Chess.com's bots", color = Tone.Soft, fontSize = 14.sp)
            }
        }

        if (s.on) LipButton("Open Chess.com", Modifier.fillMaxWidth(), big = true, onClick = a.chess)
        else Panel("Turn on Bot Coach") {
            Note("In Accessibility settings, open Installed apps and switch on Bot Coach.")
            LipButton("Open Accessibility settings", Modifier.fillMaxWidth(), big = true, onClick = a.access)
            Note("Android says \"restricted setting\"? Open App info, tap ⋮, choose Allow restricted settings, then try again.", Tone.Faint)
            LipButton("Open App info", Modifier.fillMaxWidth(), main = false, onClick = a.info)
        }

        Panel("During a game") {
            Preview(s)
            Toggle("Just Stockfish's move", s.simple, a.simple)
            if (s.simple) Note("Passes the game to Stockfish and shows its move. Turn this off for grades, the winning bar and less help.")
            else {
                Choice(Help.entries.map { it.label }, s.help.ordinal) { a.help(Help.entries[it]) }
                Note(s.help.note)
            }
            if (s.simple || s.help != Help.RATE) Toggle("Arrows in each side's color", s.sides, a.sides)
            if (s.sides) Note("Your move is shown in your pieces' color, and the bot's last move in its own.")
            if ((s.simple || s.help != Help.RATE) && !s.sides) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Marker color", color = Tone.Text, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Prefs.ARROWS.forEachIndexed { i, c ->
                    val ring = if (i == s.arrow) Color.White else Color.Transparent
                    Box(Modifier.size(38.dp).clip(CircleShape).clickable { a.arrow(i) }.border(2.5.dp, ring, CircleShape).padding(6.dp).background(Color(c), CircleShape))
                }
            }
            if (!s.simple) {
                Toggle("Show who's winning", s.bar, a.bar)
                Toggle("Mark my moves on the board", s.badges, a.badges)
            }
        }

        Panel("When Chess.com blocks the screen") {
            Toggle("Use Chess.com's own board", s.onBoard, a.onBoard)
            Note(if (s.onBoard) "Stockfish's move is drawn on Chess.com's board. After the bot replies, tap the floating button, then the two squares of its move. You line the board up once."
                else "You tap the moves into a small board of Bot Coach's own.")
            if (s.onBoard) {
                Text("Chess.com piece set", color = Tone.Text, fontSize = 15.sp)
                Note("Pick the one you use in Chess.com (Settings, Board and Pieces), so ghost pieces match it. Its pictures load from Chess.com the first time.", Tone.Faint)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Sprites.SETS.forEach { n ->
                        val on = n == s.pieces
                        Box(Modifier.clip(RoundedCornerShape(8.dp)).background(if (on) Tone.Green else Tone.Raised).clickable { a.pieces(n) }.padding(horizontal = 10.dp, vertical = 7.dp)) {
                            Text(n.replace('_', ' ').replaceFirstChar { it.uppercase() }, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            if (s.onBoard && s.lined) LipButton("Line up the board again", Modifier.fillMaxWidth(), main = false, onClick = a.forget)
        }

        Panel("Bots only") {
            Note("Bot Coach asks before every game and waits for your yes. Help against a person is cheating and can get your account closed.")
        }

        Panel("Engine") {
            Note(s.engine)
            LipButton("Test the engine", Modifier.fillMaxWidth(), main = false, onClick = a.test)
        }

        if (s.report) Panel("Last report") {
            Note("Saved in Downloads, in the ${Report.FOLDER} folder: a picture of the Chess.com screen and how it was read.")
            LipButton("Share it", Modifier.fillMaxWidth(), main = false, onClick = a.report)
        }

        Panel("Updates") {
            Note(s.update)
            LipButton("Check for update", Modifier.fillMaxWidth(), main = false, enabled = !s.checking, onClick = a.update)
        }

        Text("Uses Stockfish 19, free software under the GNU GPL v3. Source: github.com/official-stockfish/Stockfish", color = Tone.Faint, fontSize = 12.sp, lineHeight = 16.sp)
    }
}

/** The lower half of a small board that shows your choices as they'll look in a game. */
@Composable
private fun Preview(s: Setup) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val d = LocalDensity.current
    val px = with(d) { maxWidth.toPx() }; val top = with(d) { 13.dp.toPx() }
    Box(Modifier.fillMaxWidth().height(with(d) { (top + px / 2).toDp() }).clip(RoundedCornerShape(6.dp))) {
        DemoBoard(Pos.parse("r1bqkb1r/pppp1ppp/2n2n2/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4"), 4, 4, top, null)
        AndroidView({ BoardView(it, true) }, Modifier.fillMaxSize(), update = { v ->
            fun at(sq: Int) = Vision.screen(sq, true) - 32                // counted from the half's own corner
            v.marks = Marks(
                RectF(0f, top, px, top + px), if (!s.simple && s.help == Help.RATE) null else at(1), if (s.simple || s.help == Help.ARROW) at(18) else null,
                if (s.badges && !s.simple) at(26) else null, if (s.badges && !s.simple) Grade.BEST else null, if (s.bar && !s.simple) 0.58f else null, "+0.4", if (s.sides) Prefs.WHITE else Prefs.ARROWS[s.arrow],
            )
        })
    }
}

/** Draws part of a position: [rows] rows starting at screen row [first]. Used here and to check the overlay's look. */
@Composable
fun DemoBoard(p: Pos, first: Int, rows: Int, top: Float, last: Pair<Int, Int>?) = Canvas(Modifier.fillMaxSize()) {
    val s = size.width / 8
    for (i in first * 8 until (first + rows) * 8) {
        val at = Offset((i and 7) * s, top + ((i shr 3) - first) * s); val q = Vision.screen(i, true)
        val light = ((i and 7) + (i shr 3)) % 2 == 0
        val moved = last != null && (q == last.first || q == last.second)
        val c = if (moved) (if (light) 0xFFF5F682 else 0xFFB9CA43) else if (light) 0xFFEBECD0 else 0xFF739552
        drawRect(Color(c), at, Size(s + 1, s + 1))
        val t = p.b[q].toInt()
        if (t != 0) with(Pieces) {
            piece(abs(t), at + Offset(s * 0.06f, s * 0.06f), s * 0.88f, Color(if (t > 0) 0xFFF9F9F9 else 0xFF565352), Color(if (t > 0) 0xFF6B6966 else 0xFF2E2C2A))
        }
    }
}
