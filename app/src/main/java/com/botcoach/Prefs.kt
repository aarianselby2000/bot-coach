package com.botcoach

import android.content.Context

enum class Help(val label: String, val note: String) {
    ARROW("Full move", "Shows the best move with an arrow."),
    PIECE("Piece only", "Shows which piece to move. You find the square."),
    RATE("Ratings", "No suggestions. Only tells you how good your moves were."),
}

/** Saved choices. The overlay follows changes made in the app right away. */
class Prefs(c: Context) {
    val p = c.getSharedPreferences("coach", Context.MODE_PRIVATE)
    var help: Help
        get() = Help.entries[p.getInt("help", 0).coerceIn(0, 2)]
        set(v) = p.edit().putInt("help", v.ordinal).apply()
    var bar: Boolean get() = p.getBoolean("bar", true); set(v) = p.edit().putBoolean("bar", v).apply()
    var badges: Boolean get() = p.getBoolean("badges", true); set(v) = p.edit().putBoolean("badges", v).apply()
    /** Only Stockfish's move: no grades, bar or help levels. */
    /** Where the last report is saved: its files, or empty. */
    var report: String get() = p.getString("report", "") ?: ""; set(v) = p.edit().putString("report", v).apply()
    var simple: Boolean get() = p.getBoolean("simple", true); set(v) = p.edit().putBoolean("simple", v).apply()
    /** Size of the board you tap moves into: small, medium or large. */
    var mini: Int get() = p.getInt("mini", 1).coerceIn(0, 2); set(v) = p.edit().putInt("mini", v).apply()
    /** Where Chess.com's board is on screen, lined up by you. Empty until then. */
    var spot: String get() = p.getString("spot", "") ?: ""; set(v) = p.edit().putString("spot", v).apply()
    /** Games Bot Coach can't see: the arrow and your taps on Chess.com's board (or else a small board of its own). */
    var onBoard: Boolean get() = p.getBoolean("onBoard", true); set(v) = p.edit().putBoolean("onBoard", v).apply()
    var arrow: Int get() = p.getInt("arrow", 0).coerceIn(0, ARROWS.size - 1); set(v) = p.edit().putInt("arrow", v).apply()

    companion object { val ARROWS = intArrayOf(0xFFFFAA00.toInt(), 0xFF4FB3F6.toInt(), 0xFF9BE04A.toInt(), 0xFFE36BD8.toInt()) }
}
