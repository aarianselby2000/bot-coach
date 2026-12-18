package com.botcoach

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class State { OFF, ASK, ON, PERSON }

/** One good move: its score, the move, and how play could go on. */
class Option(val score: String, val whiteAhead: Boolean, val san: String, val rest: String)

/** What the floating button and its card show. Made on the worker, shown on the main thread. */
class Shown(
    val state: State, val note: String = "", val foe: String? = null, val sign: Sign = Sign.NONE,
    val score: String = "", val whiteAhead: Boolean = true, val yours: Boolean = false, val move: String? = null, val piece: Int = 0, val result: String? = null,
    val options: List<Option> = emptyList(), val last: String? = null, val grade: Grade? = null, val better: String? = null,
    val accuracy: Int? = null, val counts: Map<Grade, Int> = emptyMap(), val help: Help = Help.ARROW, val marks: Marks? = null, val failed: Boolean = false, val simple: Boolean = false, val busy: Boolean = false,
    val hand: Hand? = null, val byHand: Boolean = false,          // moves are tapped in, because Bot Coach can't see the game
    val real: Real? = null,                                        // ...on Chess.com's own board
    val lining: android.graphics.RectF? = null,                    // the line-up grid is up, starting here
)

/** The same, with the line-up grid up. */
fun Shown.copyLining(r: android.graphics.RectF) = Shown(state, note, foe, sign, score, whiteAhead, yours, move, piece, result, options, last, grade, better,
    accuracy, counts, help, null, failed, simple, busy, hand, byHand, real, r)

class Ui { var shown by mutableStateOf(Shown(State.OFF)); var open by mutableStateOf(false) }

class Acts(
    val tap: () -> Unit = {}, val drag: (Float, Float) -> Unit = { _, _ -> }, val yes: () -> Unit = {}, val no: () -> Unit = {},
    val start: () -> Unit = {}, val stop: () -> Unit = {}, val reset: () -> Unit = {}, val share: () -> Unit = {}, val help: (Help) -> Unit = {}, val report: () -> Unit = {},
    val hand: () -> Unit = {}, val color: (Boolean) -> Unit = {}, val square: (Int) -> Unit = {}, val promote: (Int) -> Unit = {}, val undo: () -> Unit = {}, val size: () -> Unit = {},
    val hold: () -> Unit = {}, val catch: () -> Unit = {}, val real: (Int) -> Unit = {}, val other: () -> Unit = {}, val line: () -> Unit = {}, val mini: () -> Unit = {},
    val lined: (android.graphics.RectF) -> Unit = {}, val unline: () -> Unit = {},
    val unlock: () -> Unit = {}, val lock: () -> Unit = {}, val relock: () -> Unit = {}, val brush: (Int) -> Unit = {}, val setup: () -> Unit = {}, val next: (Boolean) -> Unit = {},
    val erase: (Int) -> Unit = {},
)

@Composable
fun Overlay(ui: Ui, a: Acts) = Column(Modifier.padding(4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { Pill(ui.shown, a); Action(ui.shown, a) }
    if (ui.open) Column(
        Modifier.width((ui.shown.hand?.takeIf { ui.shown.real == null }?.let { Hand.WIDTHS[it.size] + 28 } ?: 304).dp).background(Tone.Back, RoundedCornerShape(14.dp)).border(1.dp, Tone.Line, RoundedCornerShape(14.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (ui.shown.state) { State.ASK -> Ask(ui.shown, a); State.ON -> ui.shown.hand?.let { h -> ui.shown.real?.let { RealCard(ui.shown, h, it, a) } ?: TapCard(ui.shown, h, a) } ?: Coaching(ui.shown, a); else -> Off(ui.shown, a) }
    }
}

@Composable
private fun Pill(s: Shown, a: Acts) {
    val shape = RoundedCornerShape(11.dp)
    val color = when (s.state) { State.ASK -> Color(0xFFB9791A); State.PERSON -> Color(0xFF9C3A31); else -> if (s.real?.catching == true && s.result == null) Side.face(s.real.moverWhite) else Tone.Panel }
    Box(
        Modifier.background(Color(0xFF151412), shape).padding(bottom = 3.dp).background(color, shape).border(1.dp, Color(0x40FFFFFF), shape)
            .pointerInput(a) { detectTapGestures(onLongPress = { a.hold() }) { a.tap() } }
            .pointerInput(a) { detectDragGestures { c, d -> c.consume(); a.drag(d.x, d.y) } }
            .padding(horizontal = 10.dp),
    ) {
        Row(Modifier.height(36.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (s.state) {
                State.OFF -> { PieceIcon(1, 20.dp, Tone.Faint); Say("Off") }
                State.PERSON -> { PieceIcon(1, 20.dp); Say("Off") }
                State.ASK -> { PieceIcon(1, 20.dp); Say("Is this a bot?") }
                State.ON -> when {
                    s.result == null && s.real?.edit == true -> { PieceIcon(4, 20.dp, Tone.Green); Say("Unlocked") }
                    s.result == null && s.real?.catching == true -> { val w = s.real.moverWhite; PieceIcon(1, 20.dp, Side.ink(w)); Say("Tap ${if (w) "White" else "Black"}'s move", Side.ink(w)) }
                    s.result != null -> { PieceIcon(6, 20.dp, if (s.result == "You won!") Tone.Green else Tone.Soft); Say(s.result) }
                    s.score.isEmpty() -> { Spinner(16.dp); Say("Thinking") }
                    else -> {
                        ScoreTag(s.score, s.whiteAhead, 13.sp)
                        if (!s.yours) Say("Bot's turn", Tone.Soft)
                        else if (s.move != null && s.help == Help.ARROW) Move(s.move, 16.sp)
                        else if (s.piece > 0 && s.help == Help.PIECE) { PieceIcon(s.piece, 20.dp); Say("Move this") }
                        else Say("Your turn")
                    }
                }
            }
        }
    }
}

/** The one button that matters on Chess.com's board, next to the floating button: Bot moved (in the bot's color), Cancel, or Lock. */
@Composable
private fun Action(s: Shown, a: Acts) {
    val r = s.real ?: return; if (s.state != State.ON || s.result != null) return
    val shape = RoundedCornerShape(11.dp)
    val (text, face, ink) = when {
        r.edit -> Triple("Lock", Tone.Green, Color.White)
        r.catching -> Triple("Cancel", Tone.Panel, Color.White)
        else -> Triple("Bot moved", Side.face(!r.whiteBottom), Side.ink(!r.whiteBottom))
    }
    Box(
        Modifier.background(Color(0xFF151412), shape).padding(bottom = 3.dp).background(face, shape).border(1.dp, Color(0x40FFFFFF), shape)
            .clickable { if (r.edit) a.lock() else a.catch() }.height(36.dp).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

@Composable private fun Say(t: String, c: Color = Color.White) = Text(t, color = c, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)

@Composable
internal fun Spinner(side: Dp) {
    val turn by rememberInfiniteTransition(label = "turn").animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "turn")
    Canvas(Modifier.size(side)) {
        val w = 2.5.dp.toPx(); val box = Size(size.width - w, size.height - w)
        drawArc(Tone.Line, 0f, 360f, false, Offset(w / 2, w / 2), box, style = Stroke(w))
        drawArc(Tone.Green, turn, 100f, false, Offset(w / 2, w / 2), box, style = Stroke(w, cap = StrokeCap.Round))
    }
}

@Composable private fun Head(t: String) = Text(t, color = Tone.Text, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold)

@Composable
private fun Ask(s: Shown, a: Acts) {
    val bot = s.sign == Sign.BOT
    Head(if (s.foe != null) "Is ${s.foe} a bot?" else "Is this game against a bot?")
    Row(
        Modifier.fillMaxWidth().background(Tone.Panel, RoundedCornerShape(10.dp)).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GradeBadge(if (bot) Grade.GOOD else Grade.INACCURACY, 24.dp)
        Note(if (bot) "This looks like a bot game." else "I can't tell from the screen, so check before you answer.")
    }
    if (s.byHand) {
        Note("Chess.com doesn't let me see this game. I'll show Stockfish's move, and you tap in the bot's replies.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LipButton("Yes, I'm White", Modifier.weight(1f)) { a.color(true) }
            LipButton("Yes, I'm Black", Modifier.weight(1f)) { a.color(false) }
        }
    } else LipButton(if (s.busy) "Reading the board\u2026" else "Yes, it's a bot", Modifier.fillMaxWidth(), big = true, enabled = !s.busy, onClick = a.yes)
    LipButton("No, it's a person", Modifier.fillMaxWidth(), main = false, onClick = a.no)
    Text("Help against a person is cheating and can get your account closed.", color = Tone.Faint, fontSize = 12.sp, lineHeight = 16.sp)
}

@Composable
private fun Off(s: Shown, a: Acts) {
    Head(if (s.state == State.PERSON) "This looks like a person" else "Bot Coach is off")
    Note(s.note.ifEmpty { "Start a bot game and I'll ask. Already in one? Tap the green button." })
    LipButton(
        if (s.busy) "Looking for the board\u2026" else if (s.state == State.PERSON) "Check again" else if (s.failed) "Try again" else "I'm playing a bot",
        Modifier.fillMaxWidth(), main = s.state == State.OFF, enabled = !s.busy, onClick = a.start,
    )
    if (s.failed && s.state == State.OFF) LipButton("Tap the moves in instead", Modifier.fillMaxWidth(), main = false, onClick = a.hand)
    ResetRow(a)
    Text("Reset forgets this game and starts over. A report saves a picture of this Chess.com screen and how Bot Coach read it.", color = Tone.Faint, fontSize = 12.sp, lineHeight = 16.sp)
}

@Composable
private fun ResetRow(a: Acts) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    LipButton("Reset", Modifier.weight(1f), main = false, onClick = a.reset)
    LipButton("Send a report", Modifier.weight(1f), main = false, onClick = a.report)
}

@Composable
private fun Coaching(s: Shown, a: Acts) {
    if (s.last != null && s.grade != null) Row(
        Modifier.fillMaxWidth().background(Tone.Panel, RoundedCornerShape(10.dp)).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GradeBadge(s.grade, 30.dp)
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Move(s.last, 16.sp)
                Text(s.grade.label, color = Color(s.grade.color), fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            if (s.better != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Better was", color = Tone.Soft, fontSize = 13.sp); Move(s.better, 13.sp, Tone.Soft)
            }
        }
    }
    if (s.options.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        s.options.forEach { o ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.width(48.dp)) { ScoreTag(o.score, o.whiteAhead) }
                Move(o.san, 15.sp)
                Text(o.rest, color = Tone.Faint, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    if (s.note.isNotEmpty()) Note(s.note)
    if (!s.simple) Choice(Help.entries.map { it.label }, s.help.ordinal) { a.help(Help.entries[it]) }
    if (s.accuracy != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column {
            Text("${s.accuracy}%", color = Tone.Text, fontSize = 22.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
            Text("accuracy", color = Tone.Faint, fontSize = 12.sp)
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween) {
            Grade.entries.forEach { g ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    GradeBadge(g, 20.dp)
                    Text("${s.counts[g] ?: 0}", color = Tone.Soft, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LipButton("Share game", Modifier.weight(1f), main = false, onClick = a.share)
        LipButton("Stop", Modifier.weight(1f), main = false, onClick = a.stop)
    }
    ResetRow(a)
}
