package com.botcoach

/**
 * Tells a live game from a bot game by what's written beside the board: games against people have a clock
 * (5:00, 0:41.2) or days left to move (2 days, 1d 4h). If there is one, Bot Coach stays off.
 */
object Guard {
    private val CLOCK = Regex("""(?<![\d:.])\d{1,2}\s?:\s?[0-5]\d(\.\d)?(?![\d:])""")
    private val DAYS = Regex("""\b\d{1,2}\s?(d|day|days|h|hr|hrs|hours?)\b""", RegexOption.IGNORE_CASE)

    fun clock(text: String): String? = (CLOCK.find(text) ?: DAYS.find(text))?.value?.trim()

    /** The opponent's name from the text above the board, for the question "Is ... a bot?". */
    fun name(lines: List<String>): String? = lines.map { it.trim() }.firstOrNull { l -> l.count { it.isLetter() } >= 3 }?.take(28)
}
