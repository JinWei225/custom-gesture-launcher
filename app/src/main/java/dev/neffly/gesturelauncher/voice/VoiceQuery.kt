package dev.neffly.gesturelauncher.voice

import dev.neffly.gesturelauncher.drawer.AppInfo
import dev.neffly.gesturelauncher.search.Assistants
import dev.neffly.gesturelauncher.search.Command
import dev.neffly.gesturelauncher.search.CommandKind
import dev.neffly.gesturelauncher.search.Commands
import dev.neffly.gesturelauncher.search.SearchScoring

/**
 * Turns what was said into what the search bar would have been typed.
 *
 * Spoken requests are phrased as sentences ("set a timer for ten minutes", "open Spotify") where
 * typed ones are keywords, so a few lead-ins are rewritten onto the keywords
 * [dev.neffly.gesturelauncher.search.Commands] already answers to, and everything else is searched
 * exactly as heard. The search bar then does what it always does with the text: the action row and
 * app matches appear and the user picks one.
 *
 * "Open …" is the exception, because it says outright what to do: when the name is one installed
 * app, or clearly closest to one, it is launched straight away. The match is deliberately stricter
 * than the search bar's fuzzy one — launching without a look at the results is only right when the
 * name really is the app's, give or take a misheard letter — and a name that fits several apps equally (two apps both called "Authenticator") is searched,
 * so the user picks. "Ask Claude …" and "navigate to …" go straight to their app too — see
 * [resolve].
 *
 * Unmatched speech is still only searched here. Quick search, which can see whether the text found
 * anything, turns a search with no results into a web search — see QuickSearchActivity.
 */
object VoiceQuery {

    /** [query] is the text for the search bar; [open] is set when the speaker asked to open it. */
    data class Spoken(val query: String, val open: Boolean)

    sealed interface Resolution {
        data class Launch(val app: AppInfo) : Resolution
        data class Search(val query: String) : Resolution

        /** A request that names what to do as plainly as "open" does — see [resolve]. */
        data class Perform(val command: Command) : Resolution
    }

    /**
     * What [candidates], the recognizer's hypotheses best first, ask for. The best guess at an
     * unusual name or a mumbled command is often an ordinary word, with the right one further down
     * the list, so when the best guess makes no sense here the others are tried in turn. With none
     * of them any better, the best guess is searched.
     *
     * A best guess of "open …" asks for an app whatever the name was heard as, so only the other
     * "open …" hypotheses are looked at. The first to name an installed app launches it, or
     * searches for the name when it fits several. Failing that, the best guess launches the one app
     * whose name is close to it — see [closeApps]. A close name further down the list is a guess at
     * a guess, and isn't acted on.
     *
     * Hypotheses containing one of the user's [words] are taken first. Those are the words the
     * user has said the recognizer gets wrong — "Ollama" heard as "Obama" — so when the
     * recognizer's own alternatives include the right one, it is the one meant.
     *
     * A command not in [commands] is one the user has turned off, and asking for it is ordinary
     * speech to search for.
     */
    fun resolve(
        candidates: List<String>,
        apps: List<AppInfo>,
        words: List<String> = emptyList(),
        commands: Set<CommandKind> = CommandKind.ALL
    ): Resolution {
        val spoken = candidates
            .sortedByDescending { c -> words.any { c.contains(it, ignoreCase = true) } }
            .map { read(it, apps, commands) }
        val best = spoken.first()
        if (best.open) {
            return spoken.filter { it.open }.firstNotNullOfOrNull { open(matchingApps(apps, it.query), it.query) }
                ?: open(closeApps(apps, best.query), best.query)
                ?: Resolution.Search(best.query)
        }
        return request(best, apps, commands)
            ?: Resolution.Search(best.query).takeIf { matchingApps(apps, best.query).isNotEmpty() }
            ?: spoken.drop(1).firstNotNullOfOrNull { if (it.open) openExactly(it.query, apps) else request(it, apps, commands) }
            ?: Resolution.Search(best.query)
    }

    private fun open(matches: List<AppInfo>, name: String): Resolution? = when (matches.size) {
        0 -> null
        1 -> Resolution.Launch(matches.single())
        else -> Resolution.Search(name)
    }

    /**
     * For an "open …" the best guess didn't hear: only a whole name will do. "open a" further down
     * the list for "Opera" is the recognizer reaching, not a second opinion.
     */
    private fun openExactly(name: String, apps: List<AppInfo>): Resolution? =
        open(matchingApps(apps, name).filter { isNamed(it, name) }, name)

    private fun isNamed(app: AppInfo, name: String): Boolean =
        listOfNotNull(app.normalizedTag, app.normalizedLabel).any { tier(it, compact(name)) == 0 }

    /** The command [spoken] is, or null when it isn't one or its time or length can't be read. */
    private fun request(spoken: Spoken, apps: List<AppInfo>, commands: Set<CommandKind>): Resolution? {
        // "Ask Claude …" names the app as plainly as "open" does, and opening it only types the
        // prompt — sending it is still the user's tap — so it goes straight there. It needs one
        // assistant: named, or the only one installed.
        val asks = if (CommandKind.ASK in commands) Assistants.parse(spoken.query, Assistants.installed(apps)) else null
        if (asks != null) {
            asks.singleOrNull()?.takeIf { it.prompt.isNotEmpty() }?.let { return Resolution.Perform(it) }
            return Resolution.Search(spoken.query)
        }
        val understood = when (val command = Commands.parse(spoken.query)?.takeIf { it.kind in commands }) {
            // "Navigate to …" is usually said while driving, so it goes straight to the maps app
            // rather than waiting on a tap here. Home and work start the route, since the saved
            // place is the one answer; any other place opens on the app's results, as its first
            // may not be it.
            is Command.Map -> if (command.query.isNotEmpty()) return Resolution.Perform(command) else true
            // Words left over with no time among them are most likely the time, misheard.
            is Command.Timer -> command.length != null || command.label.isEmpty()
            is Command.Alarm -> command.time != null || command.label.isEmpty()
            null -> false
            else -> true
        }
        return if (understood) Resolution.Search(spoken.query) else null
    }

    /**
     * What to steer the recognizer toward: the user's own [words] first, then app names and
     * aliases — an alias like "hok" is no word it would otherwise write. Format characters are
     * dropped — they are invisible, and the recognizer is matching sounds, not code points.
     */
    fun vocabulary(apps: List<AppInfo>, words: List<String> = emptyList()): List<String> =
        (words + apps.flatMap { listOfNotNull(it.label, it.tag) })
            .map { name -> name.filterNot { Character.getType(it) == Character.FORMAT.toInt() }.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    /**
     * An utterance that is itself the name of one of [apps] is searched as heard, before any
     * lead-in is looked for: "Google Maps" and "Search Console" are apps being asked for, not
     * requests to google "maps" or search for "console".
     */
    fun read(
        utterance: String,
        apps: List<AppInfo> = emptyList(),
        commands: Set<CommandKind> = CommandKind.ALL
    ): Spoken {
        val text = utterance
            .replace(SPOKEN_MERIDIEM, "$1m")
            .trim()
            .trimEnd('.', '!', '?', '。', '！', '？')
            .trim()
        if (matchingApps(apps, text).isNotEmpty()) return Spoken(text, open = false)
        for ((pattern, kind) in REWRITES) {
            if (kind !in commands) continue
            pattern.matchEntire(text)?.let { match ->
                // The space after the keyword is what makes it a command, even with nothing after.
                return Spoken(SpokenNumbers.toDigits("${kind.keyword} ${match.groupValues.last().trim()}"), open = false)
            }
        }
        OPEN.matchEntire(text)?.let { return Spoken(it.groupValues[1].trim(), open = true) }
        return Spoken(SpokenNumbers.toDigits(text), open = false)
    }

    /**
     * The apps [name] fits best, or none. Compared with spaces and punctuation removed, since a
     * recognizer writes "WhatsApp" as "what's app" and an alias spelled out letter by letter as
     * "h o k": an exact name first, then a name that starts with what was said ("keep" → "Keep
     * Notes"), then one with a later word that does ("calendar" → "Google Calendar"). Only the best
     * tier is returned, so "camera" is Camera alone even with Camera Raw installed. The user's
     * alias for an app counts the same as its label.
     */
    internal fun matchingApps(apps: List<AppInfo>, name: String): List<AppInfo> {
        val q = compact(name)
        if (q.isEmpty()) return emptyList()
        val tiers = apps.mapNotNull { app ->
            listOfNotNull(app.normalizedTag, app.normalizedLabel)
                .mapNotNull { tier(it, q) }
                .minOrNull()
                ?.let { app to it }
        }
        val best = tiers.minOfOrNull { it.second } ?: return emptyList()
        return tiers.filter { it.second == best }.map { it.first }
    }

    private fun tier(normalizedName: String, q: String): Int? {
        val words = wordsOf(normalizedName)
        if (words.joinToString("") == q) return 0
        // A letter or two starts too many names to stand for one of them: "a" is not Amazon.
        if (q.length < MIN_PREFIX) return null
        for (i in words.indices) {
            if (words.drop(i).joinToString("").startsWith(q)) return if (i == 0) 1 else 2
        }
        return null
    }

    /**
     * The apps whose name is nearly [name], or none: "ghostie" for Ghostty, "calender" for Google
     * Calendar. Apps about as close as the closest are all returned, so that one is launched only
     * when it is clearly the one meant.
     */
    internal fun closeApps(apps: List<AppInfo>, name: String): List<AppInfo> {
        val said = wordsOf(SearchScoring.normalize(name))
        val scored = apps.mapNotNull { app ->
            listOfNotNull(app.normalizedTag, app.normalizedLabel)
                .maxOf { closeness(said, wordsOf(it)) }
                .takeIf { it >= MIN_CLOSENESS }
                ?.let { app to it }
        }
        val best = scored.maxOfOrNull { it.second } ?: return emptyList()
        return scored.filter { it.second > best - CLOSENESS_MARGIN }.map { it.first }
    }

    /** How alike [said] is to the most similar run of words in [name], from 0 to 1. */
    private fun closeness(said: List<String>, name: List<String>): Double =
        name.indices.maxOfOrNull { from ->
            (from + 1..name.size).maxOf { to -> similarity(said, name.subList(from, to)) }
        } ?: 0.0

    /**
     * Compared without the words they start or end with in common: "Google Maps" and "Google Meet"
     * are mostly the same letters, but the part that tells them apart is nothing alike.
     */
    private fun similarity(a: List<String>, b: List<String>): Double {
        val start = a.zip(b).takeWhile { (x, y) -> x == y }.size
        val restA = a.drop(start)
        val restB = b.drop(start)
        val end = restA.asReversed().zip(restB.asReversed()).takeWhile { (x, y) -> x == y }.size
        val x = sound(restA.dropLast(end).joinToString(""))
        val y = sound(restB.dropLast(end).joinToString(""))
        // One letter turns too many short names into another: Line, Lime.
        if (minOf(x.length, y.length) < MIN_CLOSE_LENGTH) return 0.0
        return 1 - editDistance(x, y).toDouble() / maxOf(x.length, y.length)
    }

    /** Spelled nearer to how it is said: a recognizer writes "KLIA Express" for KLIA Ekspres. */
    private fun sound(word: String): String = word.replace("x", "ks").replace(DOUBLED, "$1")

    /** Levenshtein: the letters to add, drop or change to turn [a] into [b]. */
    private fun editDistance(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val row = IntArray(b.length + 1)
            row[0] = i + 1
            for (j in b.indices) {
                val change = previous[j] + if (a[i] == b[j]) 0 else 1
                row[j + 1] = minOf(change, previous[j + 1] + 1, row[j] + 1)
            }
            previous = row
        }
        return previous[b.length]
    }

    private fun wordsOf(normalized: String): List<String> = normalized.split(NON_WORD).filter { it.isNotEmpty() }

    private fun compact(s: String): String = SearchScoring.normalize(s).filter { it.isLetterOrDigit() }

    private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")

    private val DOUBLED = Regex("""(.)\1+""")

    private const val MIN_PREFIX = 3
    private const val MIN_CLOSE_LENGTH = 5
    private const val MIN_CLOSENESS = 0.7
    private const val CLOSENESS_MARGIN = 0.1

    /** "7 a.m." → "7 am": the dots would otherwise be left behind in an alarm's label. */
    private val SPOKEN_MERIDIEM = Regex("""\b([ap])\.m\.?""", RegexOption.IGNORE_CASE)

    private val OPEN = Regex("""(?:open|launch)\s+(?:the\s+|my\s+)?(.+?)(?:\s+app)?""", RegexOption.IGNORE_CASE)

    /** Checked before [OPEN] and in order; the last group of each is the rest of the request. */
    private val REWRITES = listOf(
        Regex("""(?:set|start)\s+(?:an?\s+|the\s+)?timer\s*(?:for\s+)?(.*)""", RegexOption.IGNORE_CASE) to CommandKind.TIMER,
        Regex("""(?:set|add)\s+(?:an?\s+|the\s+)?alarm\s*(?:for\s+|at\s+)?(.*)""", RegexOption.IGNORE_CASE) to CommandKind.ALARM,
        Regex("""(?:add|create|new|schedule)\s+(?:an?\s+|new\s+)?event\s*(.*)""", RegexOption.IGNORE_CASE) to CommandKind.EVENT,
        Regex("""(?:search|google|look\s+up)\s+(?:the\s+web\s+)?(?:for\s+)?(.+)""", RegexOption.IGNORE_CASE) to CommandKind.WEB,
        Regex("""(?:navigate|directions|take\s+me)\s+to\s+(.+)""", RegexOption.IGNORE_CASE) to CommandKind.MAP,
        // Home and work are often asked for without "to": "take me home", "go home".
        Regex("""(?:navigate|directions|take\s+me|go)\s+((?:my\s+)?(?:home|work))""", RegexOption.IGNORE_CASE) to CommandKind.MAP
    )
}
