package com.botcoach

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Sits next to Chess.com without standing out: warm charcoal, one green, chunky buttons with a lip. */
object Tone {
    val Back = Color(0xFF302E2B)
    val Panel = Color(0xFF262421)
    val Raised = Color(0xFF3A3835)
    val Line = Color(0xFF4B4844)
    val Text = Color(0xFFFFFFFF)
    val Soft = Color(0xFFC9C6C2)
    val Faint = Color(0xFF9E9A95)
    val Green = Color(0xFF81B64C)
    val GreenLip = Color(0xFF4F7A36)
    val Amber = Color(0xFFF2B33D)
    val Red = Color(0xFFE0574A)
}

/** Piece shapes drawn for this app, on a 100 x 100 square. 1 pawn to 6 king, like the board code. */
object Pieces {
    private fun p(d: String) = PathParser().parsePathString(d).toPath()
    val shape: List<Path> by lazy {
        listOf(
            Path(),
            p("M50 14A14 14 0 0 1 59 38.700L65 45H56.500C57 58 62 66 70 74V85H30V74C38 66 43 58 43.500 45H35L41 38.700A14 14 0 0 1 50 14Z"),
            p("M34 85H77V75C79 50 75 31 60 22C57 20 54 19 51 18.500L48 10L40 20C33 24 29 32 26 40L18 52C15 57 19 63 25 62L34 58C39 57 43 55 47 51C47 60 38 63 34 71C32 75 32 80 34 85Z"),
            p("M50 9A5.500 5.500 0 0 1 54 18.400C64 26 69 36 67 45C66 50 62 54 58 56.500L62 68L72 75V85H28V75L38 68L42 56.500C38 54 34 50 33 45C31 36 36 26 46 18.400A5.500 5.500 0 0 1 50 9Z"),
            p("M27 17H38V25H45V17H55V25H62V17H73V37L65 43L67 68L75 75V85H25V75L33 68L35 43L27 37Z"),
            p("M50 14L58 42L71 22L71 48L85 34L73 66L75 75V85H25V75L27 66L15 34L29 48L29 22L42 42Z"),
            p("M46 7H54V13H61V21H54V29C59 29 62 32 62.500 36C75 30 87 38 85 50C83 60 75 63 73 68L75 75V85H25V75L27 68C25 63 17 60 15 50C13 38 25 30 37.500 36C38 32 41 29 46 29V21H39V13H46Z"),
        )
    }
    val TIPS = listOf(Offset(50f, 12f), Offset(71f, 20f), Offset(86f, 32f), Offset(29f, 20f), Offset(14f, 32f))

    fun DrawScope.piece(type: Int, at: Offset, side: Float, fill: Color, line: Color? = null) = translate(at.x, at.y) {
        scale(side / 100f, side / 100f, Offset.Zero) {
            val edge = Stroke(5f, join = androidx.compose.ui.graphics.StrokeJoin.Round)
            if (line != null) { drawPath(shape[type], line, style = edge); if (type == 5) TIPS.forEach { drawCircle(line, 7f, it) } }
            drawPath(shape[type], fill)
            if (type == 5) TIPS.forEach { drawCircle(fill, 5f, it) }
            val cut = line ?: Tone.Panel
            if (type == 2) drawCircle(cut, 3f, Offset(41f, 34f))
            if (type == 3) drawLine(cut, Offset(52f, 26f), Offset(59f, 38f), 4f)
            if (type in 3..6) drawLine(cut, Offset(33f, 74f), Offset(67f, 74f), 3f)
        }
    }
}

@Composable
fun PieceIcon(type: Int, side: Dp, color: Color = Color.White) = Canvas(Modifier.size(side)) { with(Pieces) { piece(type, Offset.Zero, size.width, color) } }

/** "Nf3" with the knight drawn instead of the letter. */
@Composable
fun Move(san: String, size: TextUnit, color: Color = Tone.Text, weight: FontWeight = FontWeight.Bold) {
    val t = " PNBRQK".indexOf(san.firstOrNull() ?: ' ')
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (t >= 2) PieceIcon(t, (size.value * 1.3f).dp, color)
        Text(if (t >= 2) san.drop(1) else san, color = color, fontSize = size, fontWeight = weight, maxLines = 1)
    }
}

/** The score on white or black, whichever side is ahead. */
@Composable
fun ScoreTag(score: String, whiteAhead: Boolean, size: TextUnit = 12.sp) = Text(
    score, color = if (whiteAhead) Color(0xFF262421) else Color.White, fontSize = size, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1,
    modifier = Modifier.background(if (whiteAhead) Color.White else Color(0xFF12110F), RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
)

@Composable
fun GradeBadge(g: Grade, side: Dp) = Canvas(Modifier.size(side)) {
    Badges.draw(drawContext.canvas.nativeCanvas, size.width / 2, size.height / 2, size.width / 2, g)
}

/** A button with a lip it sinks onto. With [hold] it must be held while it fills, so a yes is never a slip. */
@Composable
fun LipButton(text: String, modifier: Modifier = Modifier, main: Boolean = true, big: Boolean = false, enabled: Boolean = true, hold: Boolean = false, done: String = text, onClick: () -> Unit) {
    val face = if (!enabled) Tone.Raised else if (main) Tone.Green else Color(0xFF45423E)
    val lipC = if (!enabled) Tone.Raised else if (main) Tone.GreenLip else Color(0xFF1B1A18)
    val lip = 4.dp; val h = if (big) 54.dp else 44.dp; val shape = RoundedCornerShape(10.dp)
    val src = remember { MutableInteractionSource() }
    val tapped by src.collectIsPressedAsState()
    var held by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }        // shows at once that the press counted
    val fill = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val act = if (hold && enabled) Modifier.pointerInput(Unit) {
        detectTapGestures(onPress = {
            held = true
            val run = scope.launch { fill.animateTo(1f, tween(800, easing = LinearEasing)); sent = true; onClick(); delay(2500); sent = false; fill.snapTo(0f) }
            tryAwaitRelease()
            held = false
            if (!sent) { run.cancel(); scope.launch { fill.animateTo(0f, tween(150)) } }
        })
    } else Modifier.clickable(src, null, enabled = enabled, onClick = { sent = done != text; onClick() })
    Box(modifier.height(h).background(lipC, shape).then(act)) {
        Box(
            Modifier.fillMaxWidth().height(h - lip).offset(y = if (tapped || held) lip - 1.dp else 0.dp).clip(shape).background(face),
            contentAlignment = Alignment.Center,
        ) {
            if (hold) Box(Modifier.align(Alignment.CenterStart).fillMaxWidth(fill.value).height(h - lip).background(Color(0x55FFFFFF)))
            Text(if (sent) done else text, color = if (enabled) Color.White else Tone.Faint, fontSize = if (big) 18.sp else 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

/** Pick one of a few. */
@Composable
fun Choice(options: List<String>, picked: Int, onPick: (Int) -> Unit) = Row(
    Modifier.fillMaxWidth().background(Color(0xFF1B1A18), RoundedCornerShape(10.dp)).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp),
) {
    options.forEachIndexed { i, o ->
        val c by animateColorAsState(if (i == picked) Tone.Line else Color.Transparent, label = "pick")
        Text(
            o, color = if (i == picked) Color.White else Tone.Faint, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1,
            modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(c).clickable { onPick(i) }.padding(vertical = 9.dp),
        )
    }
}

@Composable
fun Panel(title: String? = null, body: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().background(Tone.Panel, RoundedCornerShape(12.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    if (title != null) Text(title, color = Tone.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    body()
}

@Composable
fun Note(text: String, color: Color = Tone.Soft) = Text(text, color = color, fontSize = 14.sp, lineHeight = 19.sp)

@Composable
fun Toggle(text: String, on: Boolean, set: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(text, color = Tone.Text, fontSize = 15.sp, modifier = Modifier.weight(1f))
    Switch(on, set, colors = SwitchDefaults.colors(
        checkedThumbColor = Color.White, checkedTrackColor = Tone.Green, checkedBorderColor = Tone.Green,
        uncheckedThumbColor = Tone.Soft, uncheckedTrackColor = Tone.Raised, uncheckedBorderColor = Tone.Line,
    ))
}
