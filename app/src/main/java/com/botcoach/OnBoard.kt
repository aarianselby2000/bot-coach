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
)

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
    Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
        detectTransformGestures { c, pan, zoom, _ ->
            val s = (r.width() * zoom).coerceIn(size.width * 0.3f, size.width * 1.05f)
            val x = c.x - (c.x - r.left) * s / r.width() + pan.x; val y = c.y - (c.y - r.top) * s / r.width() + pan.y
            r = RectF(x, y, x + s, y + s)
        }
    }) {
        val q = r.width() / 8; val line = Color(0xFFB8A6FF); val w = 1.5.dp.toPx()
        for (i in 0..63) if (((i and 7) + (i shr 3)) % 2 == 1) drawRect(Color(0x337F77DD), Offset(r.left + (i and 7) * q, r.top + (i shr 3) * q), Size(q, q))
        for (i in 0..8) {
            drawLine(line, Offset(r.left + i * q, r.top), Offset(r.left + i * q, r.bottom), w)
            drawLine(line, Offset(r.left, r.top + i * q), Offset(r.right, r.top + i * q), w)
        }
        drawRect(Color(0xFF7F77DD), Offset(r.left, r.top), Size(r.width(), r.height()), style = Stroke(3.dp.toPx()))
        for (c in listOf(Offset(r.left, r.top), Offset(r.right, r.top), Offset(r.left, r.bottom), Offset(r.right, r.bottom))) {
            drawCircle(Color.White, 9.dp.toPx(), c); drawCircle(Color(0xFF7F77DD), 7.dp.toPx(), c)
        }
    }
    Column(
        Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp).fillMaxWidth()
            .background(Tone.Back, RoundedCornerShape(14.dp)).border(1.dp, Tone.Line, RoundedCornerShape(14.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Line up the board", color = Tone.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Note("Drag the grid and pinch it until each square sits on one of Chess.com's. Bot Coach remembers it, so this is once.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LipButton("Full width", Modifier.weight(1f), main = false) { r = RectF(0f, r.top, full, r.top + full) }
            LipButton("Cancel", Modifier.weight(1f), main = false, onClick = cancel)
            LipButton("Done", Modifier.weight(1f)) { done(r) }
        }
    }
}

/** Over Chess.com's board while you tap a move in: a blue frame, ghost pieces where Bot Coach thinks they are (only noticeable where Chess.com's don't match), and the first square you tapped. */
@Composable
fun Catcher(r: Real?, tap: (Int) -> Unit) = Canvas(Modifier.fillMaxSize().pointerInput(r?.whiteBottom) {
    detectTapGestures { p ->
        val x = (p.x * 8 / size.width).toInt().coerceIn(0, 7); val y = (p.y * 8 / size.height).toInt().coerceIn(0, 7)
        tap(Vision.screen(y * 8 + x, r?.whiteBottom ?: true))
    }
}) {
    val q = size.width / 8; val blue = Color(0xFF4FA3F7)
    r?.ghost?.let { g ->
        for (i in 0..63) {
            val t = g[Vision.screen(i, r.whiteBottom)].toInt(); if (t == 0) continue
            with(Pieces) {
                // Full size and in the piece's own colors, half see-through: over the same real piece it almost disappears,
                // and where Chess.com has no such piece it shows as a gray ghost.
                piece(kotlin.math.abs(t), Offset((i and 7) * q + q * 0.06f, (i shr 3) * q + q * 0.06f), q * 0.88f,
                    Color(if (t > 0) 0x80F9F9F9 else 0x80565352), Color(if (t > 0) 0x806B6966 else 0x802E2C2A))
            }
        }
    }
    r?.first?.let { f -> drawRect(Color(0x664FA3F7), Offset((f and 7) * q, (f shr 3) * q), Size(q, q)); drawRect(blue, Offset((f and 7) * q, (f shr 3) * q), Size(q, q), style = Stroke(3.dp.toPx())) }
    drawRect(blue, Offset.Zero, size, style = Stroke(4.dp.toPx()))
}

/** The card for a game on Chess.com's board: what to do now, and the less common buttons. Hold the floating button to open it. */
@Composable
fun RealCard(s: Shown, h: Hand, r: Real, a: Acts) {
    val title = when {
        s.result != null -> s.result
        h.promote -> "Promotes to"
        r.catching && r.own && s.yours -> "Tap your move on the board"
        r.catching -> "Tap the bot's move on the board"
        !s.yours -> "Tap the button, then the bot's move"
        s.move != null && s.help == Help.ARROW -> "Play ${s.move}, then tap the button"
        else -> "Your turn"
    }
    Text(title, color = Tone.Text, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
    if (h.promote) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (t in intArrayOf(5, 4, 3, 2)) Box(
            Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(Tone.Raised).clickable { a.promote(t) }.padding(8.dp), contentAlignment = Alignment.Center,
        ) { PieceIcon(t, 28.dp) }
    }
    Note(s.note.ifEmpty { "Tap the two squares Chess.com lights up for the move, in either order. To castle, tap the king and where it lands." }, Tone.Faint)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LipButton("I played another", Modifier.weight(1f), main = false, enabled = s.yours && s.result == null, onClick = a.other)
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
