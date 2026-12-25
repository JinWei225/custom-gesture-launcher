package dev.neffly.gesturelauncher.voice

import java.util.Locale

/**
 * Rewrites the numbers of a spoken timer, alarm or event as the digits the typed commands read:
 * "timer ten minutes" → "timer 10 minutes", "alarm half past seven" → "alarm 7:30". Whether a
 * recognizer writes digits by itself varies between services, and even between utterances.
 *
 * Only for those three keywords. Anywhere else a number word is part of a name or a search —
 * "Two Dots", "web three body problem" — and is left as heard.
 */
internal object SpokenNumbers {

    fun toDigits(query: String): String {
        val (keyword, rest) = COMMAND.matchEntire(query)?.destructured ?: return query
        // Read as "1 hundred 20", it would be a 20-minute timer. Better no length than a wrong one.
        if (HUNDRED.containsMatchIn(rest)) return query
        var s = rest
        for ((pattern, minutes) in PARTS_OF_AN_HOUR) s = s.replace(pattern, "$minutes minutes")
        if (!keyword.equals("timer", ignoreCase = true)) {
            s = s.replace(CLOCK) { "${value(it.groupValues[1])}:%02d".format(Locale.ROOT, value(it.groupValues[2])) }
        }
        // An event is mostly its title, so there a number needs a unit to be read as one.
        val number = if (keyword.equals("event", ignoreCase = true)) NUMBER_WITH_UNIT else NUMBER
        s = s.replace(number) { value(it.value).toString() }
            .replace(SINGLE_UNIT, "1 ")
        if (!keyword.equals("timer", ignoreCase = true)) {
            s = s.replace(FRACTION_FROM_HOUR, ::fromHour)
        }
        if (keyword.equals("alarm", ignoreCase = true)) s = s.replace(MINUTES_FROM_HOUR, ::fromHour)
        s = s.replace(O_CLOCK, "$1:00")
            .replace(AND_A_HALF, "$1.5 ")
            .replace(HOUR_AND_A_HALF, "$1h30m")
            .replace(HOUR_AND_MINUTES, "$1 ")
        return "$keyword $s"
    }

    /** "half past 7" → "7:30", "10 to 1" → "12:50". */
    private fun fromHour(m: MatchResult): String {
        val (amount, direction, hourText) = m.destructured
        val hour = hourText.toIntOrNull() ?: value(hourText)
        val minutes = when (amount.lowercase()) {
            "half" -> 30
            "quarter" -> 15
            else -> amount.toInt()
        }
        return if (direction.equals("past", ignoreCase = true)) "$hour:%02d".format(Locale.ROOT, minutes)
        else "${if (hour == 1) 12 else hour - 1}:${60 - minutes}"
    }

    /** The sum of the number words in [words]: "twenty-five" is 25, "oh five" is 5. */
    private fun value(words: String): Int =
        words.lowercase().split(' ', '-').sumOf { VALUES[it] ?: 0 }

    private val ONES = listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine")
    private val TEENS = listOf(
        "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen"
    )
    private val TENS = listOf("twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
    private val VALUES: Map<String, Int> =
        (ONES + TEENS).withIndex().associate { (i, word) -> word to i + 1 } +
            TENS.withIndex().associate { (i, word) -> word to (i + 2) * 10 }

    private val ONE = ONES.joinToString("|")
    private val TEEN = TEENS.joinToString("|")
    private val TEN = TENS.joinToString("|")
    private val HOUR = (ONES + TEENS.take(3)).joinToString("|")
    private val CARDINAL = """\b(?:(?:$TEN)(?:[ -](?:$ONE))?|$TEEN|$ONE)\b"""
    private const val LENGTH_UNIT = """(?:hours?|hrs?|minutes?|mins?|seconds?|secs?)\b"""

    private val COMMAND = Regex("""(timer|alarm|event) (.*)""", RegexOption.IGNORE_CASE)
    private val HUNDRED = Regex("""\bhundred\b""", RegexOption.IGNORE_CASE)

    /** In order: "quarter of an hour" is also the end of "three quarters of an hour". */
    private val PARTS_OF_AN_HOUR = listOf(
        Regex("""\bthree[ -]quarters of an hour\b""", RegexOption.IGNORE_CASE) to 45,
        Regex("""\b(?:a )?quarter of an hour\b""", RegexOption.IGNORE_CASE) to 15,
        Regex("""\bhalf an hour\b""", RegexOption.IGNORE_CASE) to 30
    )

    /** "seven thirty", "nine oh five" — but not "two thirty minute calls". */
    private val CLOCK = Regex(
        """\b($HOUR)[ -]((?:oh[ -](?:$ONE))|(?:twenty|thirty|forty|fifty)(?:[ -](?:$ONE))?|$TEEN)\b(?![ -]$LENGTH_UNIT)""",
        RegexOption.IGNORE_CASE
    )
    private val NUMBER = Regex(CARDINAL, RegexOption.IGNORE_CASE)
    private val NUMBER_WITH_UNIT =
        Regex("""$CARDINAL(?= (?:$LENGTH_UNIT|[ap]m\b|o'?clock\b|and a half $LENGTH_UNIT))""", RegexOption.IGNORE_CASE)
    private val SINGLE_UNIT = Regex("""\ban? (?=(?:hour|minute|second)\b)""", RegexOption.IGNORE_CASE)

    private val FRACTION_FROM_HOUR =
        Regex("""\b(?:a )?(half|quarter) (past|to) (\d{1,2}|$HOUR)\b""", RegexOption.IGNORE_CASE)

    /** Only the minutes people say this way, so "9 to 5" stays a range. */
    private val MINUTES_FROM_HOUR =
        Regex("""\b(5|10|20|25)(?: minutes)? (past|to) (\d{1,2})\b""", RegexOption.IGNORE_CASE)
    private val O_CLOCK = Regex("""\b(\d{1,2}) o'?clock\b""", RegexOption.IGNORE_CASE)
    private val AND_A_HALF = Regex("""\b(\d+) and a half (?=$LENGTH_UNIT)""", RegexOption.IGNORE_CASE)
    private val HOUR_AND_A_HALF = Regex("""\b(\d+) hours? and a half\b""", RegexOption.IGNORE_CASE)
    private val HOUR_AND_MINUTES = Regex("""\b(\d+ hours?) and (?=\d+ $LENGTH_UNIT)""", RegexOption.IGNORE_CASE)
}
