package com.botcoach

import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.abs

/** The board you tap moves into, for games Bot Coach can't see. Squares are board squares (a1 = 0). */
class Hand(
    val b: ByteArray, val whiteBottom: Boolean, val from: Int? = null, val to: Int? = null,     // Stockfish's move
    val last: Int? = null, val pick: Int = -1, val targets: List<Int> = emptyList(), val promote: Boolean = false,
    val canUndo: Boolean = false, val size: Int = 1, val color: Int = Prefs.ARROWS[0], val botColor: Int = Prefs.GRAY,
) { companion object { val WIDTHS = intArrayOf(224, 280, 336) } }

@Composable
fun TapBoard(h: Hand, tap: (Int) -> Unit) = Box(
    Modifier.size(Hand.WIDTHS[h.size].dp).clip(RoundedCornerShape(6.dp)).pointerInput(h.whiteBottom, h.size) {
        detectTapGestures { p ->
            val x = (p.x * 8 / size.width).toInt().coerceIn(0, 7); val y = (p.y * 8 / size.height).toInt().coerceIn(0, 7)
            tap(Vision.screen(y * 8 + x, h.whiteBottom))
        }
    },
) {
    Canvas(Modifier.fillMaxSize()) {
        val s = size.width / 8
        for (i in 0..63) {
            val at = Offset((i and 7) * s, (i shr 3) * s); val q = Vision.screen(i, h.whiteBottom)
            val light = ((i and 7) + (i shr 3)) % 2 == 0; val lit = q == h.pick || (h.last != null && (q == h.last.from || q == h.last.to))
            drawRect(Color(if (lit) (if (light) 0xFFF5F682 else 0xFFB9CA43) else if (light) 0xFFEBECD0 else 0xFF739552), at, Size(s + 1, s + 1))
            val t = h.b[q].toInt()
            if (t != 0) with(Pieces) {
                piece(abs(t), at + Offset(s * 0.06f, s * 0.06f), s * 0.88f, Color(if (t > 0) 0xFFF9F9F9 else 0xFF565352), Color(if (t > 0) 0xFF6B6966 else 0xFF2E2C2A))
            }
            if (q in h.targets) drawCircle(Color(0x59000000), s * 0.17f, at + Offset(s / 2, s / 2))
        }
    }
    AndroidView({ BoardView(it, true) }, Modifier.fillMaxSize(), update = { v ->
        val w = Hand.WIDTHS[h.size] * v.resources.displayMetrics.density
        v.marks = Marks(RectF(0f, 0f, w, w), h.from?.let { Vision.screen(it, h.whiteBottom) }, h.to?.let { Vision.screen(it, h.whiteBottom) }, color = h.color,
            bot = h.last?.takeIf { m -> h.b[m.to] * (if (h.whiteBottom) 1 else -1) < 0 }?.let { m -> mv(Vision.screen(m.from, h.whiteBottom), Vision.screen(m.to, h.whiteBottom)) }, botColor = h.botColor)
    })
}

/** What to do now, the board, and the buttons under it. */
@Composable
fun TapCard(s: Shown, h: Hand, a: Acts) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        when {
            s.result != null -> Title(s.result)
            h.promote -> Title("Promotes to")
            !s.yours -> Title("Tap in the bot's move")
            s.move != null && s.help == Help.ARROW -> { Title("Play"); Move(s.move, 18.sp) }
            s.move != null -> { Title("Move this"); PieceIcon(s.piece, 22.dp) }
            s.help != Help.RATE && s.score.isEmpty() -> { Spinner(16.dp); Title("Thinking") }
            else -> Title("Tap in your move")
        }
    }
    if (h.promote) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (t in intArrayOf(5, 4, 3, 2)) Box(
            Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(Tone.Raised).clickable { a.promote(t) }.padding(8.dp), contentAlignment = Alignment.Center,
        ) { PieceIcon(t, 28.dp) }
    }
    TapBoard(h, a.square)
    val how = when {
        s.note.isNotEmpty() -> s.note
        s.result != null || h.promote -> ""
        !s.yours -> "Piece first, then its square."
        s.move != null && s.help == Help.ARROW -> "Then tap in the bot's reply. Played something else? Tap that in first."
        else -> "Piece first, then its square."
    }
    if (how.isNotEmpty()) Text(how, color = Tone.Faint, fontSize = 12.sp, lineHeight = 16.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LipButton("Undo", Modifier.weight(1f), main = false, enabled = h.canUndo, onClick = a.undo)
        LipButton("Size", Modifier.weight(1f), main = false, onClick = a.size)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LipButton("New game", Modifier.weight(1f), main = false, onClick = a.reset)
        LipButton("Share", Modifier.weight(1f), main = false, onClick = a.share)
    }
}

@Composable private fun Title(t: String) = Text(t, color = Tone.Text, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
