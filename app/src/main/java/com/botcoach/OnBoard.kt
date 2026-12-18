package com.botcoach

import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Bot Coach on Chess.com's own board, for games it isn't allowed to see. You line a grid up with the board once, the arrow
 * is drawn there, and you tap the bot's reply on the board itself. Only those taps go to Bot Coach: it never taps anything.
 */
class Real(
    val board: RectF, val catching: Boolean, val own: Boolean,   // catching: your next taps are a move; own: the first one is yours
    val first: Int? = null, val whiteBottom: Boolean = true,     // the square tapped first, as a screen square (0 = top-left)
    val ghost: ByteArray? = null,                                // where Bot Coach thinks the pieces are, drawn as half see-through pieces while catching
    val moverWhite: Boolean = true,                              // whose move the taps are: the frame takes that side's color
    val edit: Boolean = false, val brush: Int = 0, val editWhite: Boolean = true,   // unlocked: pieces go anywhere; brush: a piece to place, or ERASE
) { companion object { const val ERASE = 99 } }

/** The two sides' colors, for buttons and frames: a face and the ink on it. */
object Side {
    fun face(white: Boolean) = if (white) Color(0xFFF2F1EE) else Color(0xFF262421)
    fun ink(white: Boolean) = if (white) Color(0xFF262421) else Color(0xFFF2F1EE)
}

/** Where Chess.com's board is on the screen, saved with the screen size it was lined up on. */
object Spot {
    fun save(r: RectF, w: Int, h: Int) = "${r.left},${r.top},${r.width()},$w,$h"
    fun load(s: String, w: Int, h: Int): RectF? {
        val v = s.split(',').mapNotNull { it.toFloatOrNull() }
        if (v.size != 5 || v[3].toInt() != w || v[4].toInt() != h || v[2] < 100) return null      // turned sideways, or a new screen size: line up again
        return RectF(v[0], v[1], v[0] + v[2], v[1] + v[2])
    }
    /** Where to start the grid: the last place, or the full width a little above the middle, like Chess.com's board. */
    fun guess(w: Int, h: Int) = RectF(0f, (h - w) * 0.42f, w.toFloat(), (h - w) * 0.42f + w)

    /** The two squares tapped, in either order, as a move in [p]. King and rook squares also mean castling. */
    fun moves(p: Pos, a: Int, b: Int): List<Int> = p.legal.filter { m ->
        (m.from == a && m.to == b) || (m.from == b && m.to == a) || run {
            val king = kotlin.math.abs(p.b[m.from].toInt()) == 6 && kotlin.math.abs(m.to - m.from) == 2
            val rook = if (m.to > m.from) m.from + 3 else m.from - 4
            king && ((m.from == a && rook == b) || (m.from == b && rook == a))
        }
    }
}

/** The see-through grid you drag and pinch onto Chess.com's board. Screen pixels, since it fills the screen. */
@Composable
fun LineUp(start: RectF, full: Float, done: (RectF) -> Unit, cancel: () -> Unit) = Box(Modifier.fillMaxSize()) {
    var r by remember(start) { mutableStateOf(start) }
    val view = LocalView.current
    var origin by remember { mutableStateOf<IntArray?>(null) }        // where this window starts on screen: the saved place is in screen pixels
    fun step(dx: Float, dy: Float, ds: Float) { r = RectF(r.left + dx - ds / 2, r.top + dy - ds / 2, r.right + dx + ds / 2, r.bottom + dy + ds / 2) }
    Canvas(Modifier.fillMaxSize().onGloballyPositioned {
        if (origin == null) { val l = IntArray(2); view.getLocationOnScreen(l); origin = l; r = RectF(start).apply { offset(-l[0].toFloat(), -l[1].toFloat()) } }
    }.pointerInput(Unit) {
        detectTransformGestures { c, pan, zoom, _ ->
            val s = (r.width() * zoom).coerceIn(size.width * 0.3f, size.width * 1.05f)
            val x = c.x - (c.x - r.left) * s / r.width() + pan.x; val y = c.y - (c.y - r.top) * s / r.width() + pan.y
            r = RectF(x, y, x + s, y + s)
        }
    }) {
        // Hairlines, 1 pixel wide, with no shading, so you can see exactly where each one falls on Chess.com's squares.
        // The handles sit outside the corners so they never hide an edge.
        val q = r.width() / 8; val line = Color(0xFFFF2BD6)
        for (i in 0..8) {
            drawLine(line, Offset(r.left + i * q, r.top), Offset(r.left + i * q, r.bottom), 1f)
            drawLine(line, Offset(r.left, r.top + i * q), Offset(r.right, r.top + i * q), 1f)
        }
        val o = 14.dp.toPx(); val tick = 10.dp.toPx()
        for ((cx, cy) in listOf(-1 to -1, 1 to -1, -1 to 1, 1 to 1)) {
            val x = if (cx < 0) r.left else r.right; val y = if (cy < 0) r.top else r.bottom
            drawLine(line, Offset(x + cx * 3f, y), Offset(x + cx * (3f + tick), y), 1f); drawLine(line, Offset(x, y + cy * 3f), Offset(x, y + cy * (3f + tick)), 1f)
            drawCircle(Color.White, 6.dp.toPx(), Offset(x + cx * o, y + cy * o)); drawCircle(line, 4.5.dp.toPx(), Offset(x + cx * o, y + cy * o))
        }
    }
    Column(
        Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp).fillMaxWidth()
            .background(Tone.Back, RoundedCornerShape(14.dp)).border(1.dp, Tone.Line, RoundedCornerShape(14.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Line up the board", color = Tone.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Note("Drag the grid and pinch it until each square sits on one of Chess.com's, then fine-tune with the arrows. Bot Coach remembers it.")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val k = 1f
            for ((label, d) in listOf("\u2190" to Triple(-k, 0f, 0f), "\u2192" to Triple(k, 0f, 0f), "\u2191" to Triple(0f, -k, 0f), "\u2193" to Triple(0f, k, 0f), "\u2212" to Triple(0f, 0f, -k), "+" to Triple(0f, 0f, k)))
                LipButton(label, Modifier.weight(1f), main = false) { step(d.first, d.second, d.third) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LipButton("Full width", Modifier.weight(1f), main = false) { val o = origin?.get(0)?.toFloat() ?: 0f; r = RectF(-o, r.top, full - o, r.top + full) }
            LipButton("Cancel", Modifier.weight(1f), main = false, onClick = cancel)
            LipButton("Done", Modifier.weight(1f)) { val o = origin ?: intArrayOf(0, 0); done(RectF(r).apply { offset(o[0].toFloat(), o[1].toFloat()) }) }
        }
    }
}

/**
 * Over Chess.com's board while you tap a move in, or while it's unlocked. Tapping: a frame in the color of the side moving, and
 * ghost pieces in Chess.com's own look where Bot Coach thinks they are, half see-through, so only a mismatch shows. Unlocked:
 * Bot Coach's pieces drawn small in each square's corner, so you can see both and fix them.
 */
@Composable
fun Catcher(r: Real?, tap: (Int) -> Unit, hold: (Int) -> Unit = {}) = Canvas(Modifier.fillMaxSize().pointerInput(r?.whiteBottom) {
    fun at(p: Offset) = Vision.screen(((p.y * 8 / size.height).toInt().coerceIn(0, 7)) * 8 + (p.x * 8 / size.width).toInt().coerceIn(0, 7), r?.whiteBottom ?: true)
    detectTapGestures(onLongPress = { hold(at(it)) }) { tap(at(it)) }
}) {
    val q = size.width / 8
    r?.ghost?.let { g ->
        for (i in 0..63) {
            val t = g[Vision.screen(i, r.whiteBottom)].toInt(); if (t == 0) continue
            val x = (i and 7) * q; val y = (i shr 3) * q
            with(Sprites) {
                if (r.edit) { drawCircle(Color(0xB0807E7A), q * 0.25f, Offset(x + q * 0.74f, y + q * 0.74f)); square(t, Offset(x + q * 0.52f, y + q * 0.52f), q * 0.44f) }
                else square(t, Offset(x, y), q, 0.5f)
            }
        }
    }
    val face = if (r?.edit == true) Color(0xFF81B64C) else Side.face(r?.moverWhite ?: true); val ink = if (r?.edit == true) Color(0xFF1B1A18) else Side.ink(r?.moverWhite ?: true)
    r?.first?.let { f ->
        val o = Offset((f and 7) * q, (f shr 3) * q)
        drawRect(face.copy(alpha = 0.4f), o, Size(q, q)); drawRect(ink, o, Size(q, q), style = Stroke(5.dp.toPx())); drawRect(face, o, Size(q, q), style = Stroke(3.dp.toPx()))
    }
    drawRect(ink, Offset.Zero, size, style = Stroke(6.dp.toPx())); drawRect(face, Offset.Zero, size, style = Stroke(4.dp.toPx()))
}

/** Below the board while it's unlocked: pieces to place, who moves next, and Lock. */
@Composable
fun EditBar(r: Real, a: Acts) = Column(
    Modifier.navigationBarsPadding().padding(10.dp).fillMaxWidth()
        .background(Tone.Back, RoundedCornerShape(14.dp)).border(1.dp, Tone.Line, RoundedCornerShape(14.dp)).padding(10.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
) {
    Text("Tap a piece, then its square. Or pick one here and tap squares. Hold a square to empty it.", color = Tone.Faint, fontSize = 12.sp, lineHeight = 15.sp)
    for (white in listOf(true, false)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (k in 6 downTo 1) {
            val t = if (white) k else -k; val on = r.brush == t
            Box(Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(7.dp)).background(if (on) Color(0xFF81B64C) else Color(0xFFEBECD0)).clickable { a.brush(if (on) 0 else t) },
                contentAlignment = Alignment.Center) { Canvas(Modifier.size(32.dp)) { with(Sprites) { square(t, Offset.Zero, size.width) } } }
        }
        if (white) { val on = r.brush == Real.ERASE
            Box(Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(7.dp)).background(if (on) Color(0xFFCA3431) else Tone.Raised).clickable { a.brush(if (on) 0 else Real.ERASE) },
                contentAlignment = Alignment.Center) { Text("\u2715", color = Tone.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold) } }
        else Box(Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(7.dp)).background(Tone.Raised).clickable { a.setup() }, contentAlignment = Alignment.Center) {
            Text("Start", color = Tone.Text, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (white in listOf(true, false)) Box(
            Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(7.dp)).background(if (r.editWhite == white) Side.face(white) else Tone.Raised).clickable { a.next(white) },
            contentAlignment = Alignment.Center,
        ) { Text(if (white) "White next" else "Black next", color = if (r.editWhite == white) Side.ink(white) else Tone.Soft, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
        LipButton("Cancel", Modifier.weight(1f), main = false, onClick = a.relock)
        LipButton("Lock", Modifier.weight(1f), onClick = a.lock)
    }
}

/** The card for a game on Chess.com's board: what to do now, and the less common buttons. Hold the floating button to open it. */
@Composable
fun RealCard(s: Shown, h: Hand, r: Real, a: Acts) {
    val title = when {
        s.result != null -> s.result
        h.promote -> "Promotes to"
        r.edit -> "Unlocked"
        r.catching -> "Tap ${if (r.moverWhite) "White" else "Black"}'s move on the board"
        !s.yours -> "Tap Bot moved, then its move"
        s.move != null && s.help == Help.ARROW -> "Play ${s.move}, then tap Bot moved"
        else -> "Your turn"
    }
    Text(title, color = Tone.Text, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
    if (h.promote) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (t in intArrayOf(5, 4, 3, 2)) Box(
            Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(Tone.Raised).clickable { a.promote(t) }.padding(8.dp), contentAlignment = Alignment.Center,
        ) { PieceIcon(t, 28.dp) }
    }
    Note(s.note.ifEmpty { "Tap the two squares Chess.com lights up for the move, in either order. Played something other than the arrow? Tap your move first. To castle, tap the king and where it lands. Unlock moves any piece anywhere, for a custom start or to fix a mistake." }, Tone.Faint)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LipButton("Unlock board", Modifier.weight(1f), main = false, onClick = a.unlock)
        LipButton("Undo", Modifier.weight(1f), main = false, enabled = h.canUndo, onClick = a.undo)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LipButton("Line up board", Modifier.weight(1f), main = false, onClick = a.line)
        LipButton("Small board", Modifier.weight(1f), main = false, onClick = a.mini)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LipButton("New game", Modifier.weight(1f), main = false, onClick = a.reset)
        LipButton("Share", Modifier.weight(1f), main = false, onClick = a.share)
    }
}
