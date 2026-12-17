package com.botcoach

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import kotlin.math.hypot

/** What to draw on the board. Squares are screen squares (0 = top-left). */
class Marks(
    val board: RectF, val from: Int? = null, val to: Int? = null,   // the suggested move (to = null: only which piece)
    val badgeAt: Int? = null, val grade: Grade? = null, val whiteWin: Float? = null,
)

/** A see-through layer over the board. Touches go straight through to Chess.com. */
class BoardView(c: Context) : View(c) {
    var marks: Marks? = null
        set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val loc = IntArray(2)

    override fun onDraw(cv: Canvas) {
        val m = marks ?: return
        getLocationOnScreen(loc)
        cv.translate(-loc[0].toFloat(), -loc[1].toFloat())
        val s = m.board.width() / 8
        fun cx(i: Int) = m.board.left + ((i and 7) + 0.5f) * s
        fun cy(i: Int) = m.board.top + ((i shr 3) + 0.5f) * s
        m.whiteWin?.let { w ->
            val h = 5 * resources.displayMetrics.density; val y = m.board.top - h
            p.style = Paint.Style.FILL
            p.color = 0xFF2B2926.toInt(); cv.drawRect(m.board.left, y, m.board.right, m.board.top, p)
            p.color = Color.WHITE; cv.drawRect(m.board.left, y, m.board.left + m.board.width() * w, m.board.top, p)
        }
        if (m.from != null) {
            p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.07f; p.color = 0xE03FA34D.toInt()
            cv.drawCircle(cx(m.from), cy(m.from), s * 0.45f, p)
            if (m.to != null) {
                val x0 = cx(m.from); val y0 = cy(m.from); val x1 = cx(m.to); val y1 = cy(m.to)
                val d = hypot(x1 - x0, y1 - y0); val ux = (x1 - x0) / d; val uy = (y1 - y0) / d
                val w = s * 0.09f; val hd = s * 0.36f; val bx = x1 - ux * hd; val by = y1 - uy * hd
                val sx = x0 + ux * s * 0.45f; val sy = y0 + uy * s * 0.45f
                p.style = Paint.Style.FILL; p.color = 0xC83FA34D.toInt()
                cv.drawPath(Path().apply {
                    moveTo(sx - uy * w, sy + ux * w); lineTo(bx - uy * w, by + ux * w); lineTo(bx - uy * w * 2.6f, by + ux * w * 2.6f)
                    lineTo(x1, y1); lineTo(bx + uy * w * 2.6f, by - ux * w * 2.6f); lineTo(bx + uy * w, by - ux * w); lineTo(sx + uy * w, sy - ux * w); close()
                }, p)
            }
        }
        if (m.badgeAt != null && m.grade != null) {
            val r = s * 0.2f
            val x = (cx(m.badgeAt) + s * 0.4f).coerceAtMost(m.board.right - r); val y = (cy(m.badgeAt) - s * 0.4f).coerceAtLeast(m.board.top + r)
            p.style = Paint.Style.FILL; p.color = m.grade.color; cv.drawCircle(x, y, r, p)
            p.color = Color.WHITE; p.textSize = r * 1.25f; p.typeface = Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.CENTER
            cv.drawText(m.grade.mark, x, y + r * 0.45f, p)
        }
    }
}
