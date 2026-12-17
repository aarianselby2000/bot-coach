package com.botcoach

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** What to draw on the board. Squares are screen squares (0 = top-left). */
class Marks(
    val board: RectF, val from: Int? = null, val to: Int? = null,   // the suggested move (to = null: only which piece)
    val badgeAt: Int? = null, val grade: Grade? = null, val whiteWin: Float? = null, val score: String = "", val color: Int = Prefs.ARROWS[0],
    val bot: Int? = null, val botColor: Int = Prefs.GRAY,          // the bot's last move, as a move of screen squares
)

/** The round move marks: star, tick, ?!, ? and ??. */
object Badges {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    fun draw(cv: Canvas, x: Float, y: Float, r0: Float, g: Grade) {
        val r = r0 * 0.94f
        p.style = Paint.Style.FILL
        p.color = 0x66000000; cv.drawCircle(x, y + r0 * 0.06f, r, p)
        p.color = g.color; cv.drawCircle(x, y - r0 * 0.04f, r, p)
        p.color = Color.WHITE
        when (g) {
            Grade.BEST -> cv.drawPath(Path().apply {
                for (i in 0..9) {
                    val q = if (i % 2 == 0) r * 0.66f else r * 0.29f; val a = -PI / 2 + i * PI / 5
                    val px = x + (q * cos(a)).toFloat(); val py = y - r0 * 0.02f + (q * sin(a)).toFloat()
                    if (i == 0) moveTo(px, py) else lineTo(px, py)
                }
                close()
            }, p)
            Grade.GOOD -> {
                p.style = Paint.Style.STROKE; p.strokeWidth = r * 0.26f; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
                cv.drawPath(Path().apply { moveTo(x - r * 0.42f, y); lineTo(x - r * 0.1f, y + r * 0.32f); lineTo(x + r * 0.44f, y - r * 0.36f) }, p)
            }
            else -> {
                p.typeface = Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.CENTER; p.textSize = r * if (g.mark.length > 1) 1.15f else 1.4f
                cv.drawText(g.mark, x, y - r0 * 0.04f + p.textSize * 0.36f, p)
            }
        }
    }
}

/** A see-through layer over the board. Touches go straight through to Chess.com. */
class BoardView(c: Context, private val local: Boolean = false) : View(c) {
    private var grow = 1f; private var pop = 1f; private var bar = 0.5f
    private var anim: ValueAnimator? = null
    var marks: Marks? = null
        set(v) {
            val o = field; field = v
            val arrow = v?.from != o?.from || v?.to != o?.to || v?.bot != o?.bot; val badge = v?.badgeAt != o?.badgeAt || v?.grade != o?.grade
            val b0 = bar; val b1 = v?.whiteWin ?: bar
            if (local || v == null) { grow = 1f; pop = 1f; bar = b1 }
            else if (arrow || badge || b0 != b1) {
                anim?.end()
                anim = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 260; interpolator = DecelerateInterpolator()
                    addUpdateListener { val t = it.animatedValue as Float; if (arrow) grow = t; if (badge) pop = t; bar = b0 + (b1 - b0) * t; invalidate() }
                    start()
                }
            }
            invalidate()
        }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val loc = IntArray(2)

    override fun onDraw(cv: Canvas) {
        val m = marks ?: return
        if (!local) { getLocationOnScreen(loc); cv.translate(-loc[0].toFloat(), -loc[1].toFloat()) }
        val s = m.board.width() / 8
        fun cx(i: Int) = m.board.left + ((i and 7) + 0.5f) * s
        fun cy(i: Int) = m.board.top + ((i shr 3) + 0.5f) * s
        if (m.whiteWin != null) bar(cv, m)
        m.bot?.let { b -> arrow(cv, cx(b.from), cy(b.from), cx(b.to), cy(b.to), s, m.botColor, 0xB0) }
        if (m.from != null) {
            // Corner brackets around the piece to move.
            p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
            val q = s * (0.46f + 0.10f * (1 - grow)); val l = s * 0.2f
            for ((w, col) in listOf(s * 0.115f to edge(m.color), s * 0.07f to m.color)) {
                p.strokeWidth = w; p.color = col
                for (dx in intArrayOf(-1, 1)) for (dy in intArrayOf(-1, 1)) {
                    val x = cx(m.from) + dx * q; val y = cy(m.from) + dy * q
                    cv.drawPath(Path().apply { moveTo(x - dx * l, y); lineTo(x, y); lineTo(x, y - dy * l) }, p)
                }
            }
            if (m.to != null) arrow(cv, cx(m.from), cy(m.from), cx(m.to), cy(m.to), s, m.color)
        }
        if (m.badgeAt != null && m.grade != null) {
            val r = s * 0.23f
            Badges.draw(cv, (cx(m.badgeAt) + s * 0.42f).coerceAtMost(m.board.right - r), (cy(m.badgeAt) - s * 0.42f).coerceAtLeast(m.board.top + r), r * (0.4f + 0.6f * pop), m.grade)
        }
    }

    /** Straight, or bent for a knight. One outlined shape, so it stays readable on every board colour. */
    /** A see-through outline that stands out from the arrow: dark around light colors, light around dark ones. */
    private fun edge(c: Int) = if (Color.red(c) * 0.3f + Color.green(c) * 0.59f + Color.blue(c) * 0.11f < 90) 0x99FFFFFF.toInt() else 0x73000000

    private fun arrow(cv: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, s: Float, color: Int, alpha: Int = 0xE0) {
        val dx = x1 - x0; val dy = y1 - y0
        val knight = abs(abs(dx) - abs(dy)) > s * 0.5f && minOf(abs(dx), abs(dy)) > s * 0.5f && hypot(dx, dy) < s * 2.5f
        val bx = if (!knight) x0 else if (abs(dx) > abs(dy)) x1 else x0
        val by = if (!knight) y0 else if (abs(dx) > abs(dy)) y0 else y1
        val d = hypot(x1 - bx, y1 - by); val ux = (x1 - bx) / d; val uy = (y1 - by) / d
        val head = s * 0.36f; val w = s * 0.085f
        val k = grow; val tipX = bx + (x1 - bx) * k; val tipY = by + (y1 - by) * k
        val ex = tipX - ux * head; val ey = tipY - uy * head
        val sx = if (knight) (bx - x0).let { if (it == 0f) 0f else it / abs(it) } else ux; val sy = if (knight) (by - y0).let { if (it == 0f) 0f else it / abs(it) } else uy
        val line = Path().apply { moveTo(x0 + sx * s * 0.34f, y0 + sy * s * 0.34f); if (knight) lineTo(bx, by); lineTo(ex, ey) }
        val body = Path(); p.style = Paint.Style.STROKE; p.strokeWidth = w * 2; p.strokeCap = Paint.Cap.BUTT; p.strokeJoin = Paint.Join.MITER
        p.getFillPath(line, body)
        val tip = Path().apply { moveTo(tipX, tipY); lineTo(ex - uy * w * 2.5f, ey + ux * w * 2.5f); lineTo(ex + uy * w * 2.5f, ey - ux * w * 2.5f); close() }
        body.op(tip, Path.Op.UNION)
        p.strokeWidth = s * 0.045f; p.strokeJoin = Paint.Join.ROUND; p.color = edge(color); cv.drawPath(body, p)
        p.style = Paint.Style.FILL; p.color = (color and 0xFFFFFF) or (alpha shl 24); cv.drawPath(body, p)
    }

    /** Who's winning: white's share from the left, with the score at the end of the side that's ahead. */
    private fun bar(cv: Canvas, m: Marks) {
        val dp = resources.displayMetrics.density; val h = 13 * dp; val r = RectF(m.board.left, m.board.top - h, m.board.right, m.board.top)
        p.style = Paint.Style.FILL
        p.color = 0xFF3B3835.toInt(); cv.drawRect(r, p)
        p.color = 0xFFF4F3F1.toInt(); cv.drawRect(r.left, r.top, r.left + r.width() * bar.coerceIn(0.04f, 0.96f), r.bottom, p)
        p.color = 0x66000000; cv.drawRect(r.centerX() - dp / 2, r.top, r.centerX() + dp / 2, r.bottom, p)
        if (m.score.isEmpty()) return
        val white = bar >= 0.5f
        p.typeface = Typeface.DEFAULT_BOLD; p.textSize = 10 * dp; p.textAlign = if (white) Paint.Align.LEFT else Paint.Align.RIGHT
        p.color = if (white) 0xFF262421.toInt() else Color.WHITE
        cv.drawText(m.score, if (white) r.left + 6 * dp else r.right - 6 * dp, r.centerY() + 3.5f * dp, p)
    }
}
