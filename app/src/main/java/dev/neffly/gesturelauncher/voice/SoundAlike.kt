package dev.neffly.gesturelauncher.voice

/**
 * How alike two names are to the ear, whatever they are spelled like: a recognizer that doesn't
 * know a name writes the everyday words it hears in it, so Obtainium comes back as "up tanium" and
 * Komi Store as "call me store".
 *
 * Each name is respelled roughly as English says it, with its word breaks gone, and the two are
 * compared letter by letter, where a slip the ear makes easily (one vowel for another, "b" for "p")
 * counts for less than a different sound. A phonetic code such as Metaphone won't do instead: it
 * drops the vowels, which leaves a short name like "Komi" too little to be told apart by.
 */
internal object SoundAlike {

    /** From 0, nothing alike, to 1, the same to the ear. Both names are lowercase words. */
    fun similarity(a: List<String>, b: List<String>): Double {
        val x = respell(a)
        val y = respell(b)
        if (x == y && x.length >= MIN_SAME) return 1.0
        // One sound turns too many short names into another: Line, Lime.
        if (minOf(x.length, y.length) < MIN_CLOSE) return 0.0
        return 1 - distance(x, y) / maxOf(x.length, y.length)
    }

    private fun respell(words: List<String>): String =
        words.joinToString("") { word -> SPELLINGS.fold(word) { w, (spelling, sound) -> w.replace(spelling, sound) } }
            .replace(DOUBLED, "$1")

    /** The least it costs to add, drop or change sounds to turn [a] into [b]. */
    private fun distance(a: String, b: String): Double {
        var previous = DoubleArray(b.length + 1)
        for (j in b.indices) previous[j + 1] = previous[j] + missing(b[j])
        for (x in a) {
            val row = DoubleArray(b.length + 1)
            row[0] = previous[0] + missing(x)
            for (j in b.indices) {
                row[j + 1] = minOf(
                    previous[j] + changed(x, b[j]),
                    previous[j + 1] + missing(x),
                    row[j] + missing(b[j])
                )
            }
            previous = row
        }
        return previous[b.length]
    }

    private fun changed(a: Char, b: Char): Double = when {
        a == b -> 0.0
        a in VOWELS && b in VOWELS -> 0.35
        CONFUSED.any { a in it && b in it } -> 0.5
        else -> 1.0
    }

    /** Vowels, and the consonants that melt into them ("call me" for "Komi"), are easily missed. */
    private fun missing(sound: Char): Double = if (sound in VOWELS || sound in "hwlr") 0.5 else 1.0

    private const val MIN_SAME = 3
    private const val MIN_CLOSE = 4

    private const val VOWELS = "aeiou"

    /** Consonants heard for one another. Capitals are the sounds [SPELLINGS] writes with two letters. */
    private val CONFUSED = listOf("bp", "dt", "gk", "vf", "vw", "sz", "sS", "SC", "Cj", "jg", "tT", "dT", "fT", "mn")

    private val DOUBLED = Regex("""(.)\1+""")

    /** Applied to each word in order: C is "ch", S is "sh" and T is "th". */
    private val SPELLINGS = listOf(
        "^kn" to "n",
        "^wr" to "r",
        "^wh" to "w",
        "tch" to "C",
        "sch" to "sk",
        "ch" to "C",
        "sh" to "S",
        "th" to "T",
        "ph" to "f",
        "^gh" to "g",
        "gh" to "",
        "ck" to "k",
        "qu" to "kw",
        "q" to "k",
        "x" to "ks",
        "c(?=[eiy])" to "s",
        "c" to "k",
        // The silent "e" of "store", but not the only vowel of "me".
        "(?<=[aeiouy])([^aeiouy]+)e$" to "$1",
        "ee|ea|ie" to "i",
        "oo|ou" to "u",
        "y" to "i"
    ).map { (spelling, sound) -> Regex(spelling) to sound }
}
