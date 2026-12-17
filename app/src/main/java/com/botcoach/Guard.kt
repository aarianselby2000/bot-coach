package com.botcoach

/** What the Chess.com app's own words say about who you're playing. */
enum class Sign { BOT, PERSON, NONE }

/**
 * Bot games and games against people use different screens. A clock says nothing: bots can have one too.
 * This only helps with the question. You always answer it yourself, unless the screen says it's a person.
 */
object Guard {
    private val MODES = listOf("challenge", "friendly", "assisted", "custom")      // how you set up a bot game
    private val HELP = Regex("""\b(hint|hints|undo)\b""")                           // buttons only bot games have
    private val PEOPLE = Regex("""searching for|finding (an )?opponent|waiting for (an )?opponent|challenge sent|offer(ed)? (a )?draw|draw offer""")

    fun sign(text: String): Sign {
        val t = text.lowercase()
        return when {
            HELP.containsMatchIn(t) || MODES.count { Regex("\\b$it\\b").containsMatchIn(t) } >= 2 -> Sign.BOT
            PEOPLE.containsMatchIn(t) -> Sign.PERSON
            else -> Sign.NONE
        }
    }

    /** The words that say it's a person, to show you why Bot Coach stays off. */
    fun why(text: String): String? = PEOPLE.find(text.lowercase())?.value

    private val CLOCK = Regex("""\d{1,2}\s?:\s?\d\d(\.\d)?""")

    /** The opponent's name from the text above the board, for the question "Is ... a bot?". */
    fun name(lines: List<String>): String? =
        lines.map { it.replace(CLOCK, "").trim() }.firstOrNull { l -> l.count { it.isLetter() } >= 3 }?.take(24)?.trim()
}
