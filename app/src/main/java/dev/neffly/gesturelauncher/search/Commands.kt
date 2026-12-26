package dev.neffly.gesturelauncher.search

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.text.format.DateFormat
import android.widget.Toast
import androidx.annotation.StringRes
import dev.neffly.gesturelauncher.R
import dev.neffly.gesturelauncher.data.Prefs
import dev.neffly.gesturelauncher.drawer.AppInfo
import java.text.Normalizer
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Calendar
import java.util.Locale

/** Something the search bar can do for a query that starts with its keyword — see [Commands]. */
sealed class Command {

    abstract val kind: CommandKind

    /** `alarm 7:30am weekdays gym`. Whatever isn't a time or a day name is the label. */
    data class Alarm(val time: LocalTime?, val days: Set<DayOfWeek>, val label: String) : Command() {
        override val kind get() = CommandKind.ALARM
    }

    /** `timer 10 min pasta`. A bare number is minutes. */
    data class Timer(val length: Duration?, val label: String) : Command() {
        override val kind get() = CommandKind.TIMER
    }

    /**
     * `event team discussion next mon 8pm`, `event dentist tomorrow 9-9:30am`, `event trip 21 sep`.
     * [date] with no [start] is an all-day event; [start] is never set without a [date], since a
     * bare time is read as today, or tomorrow once it has passed.
     *
     * A [length] rather than an end time, because an end time can't say which day it falls on:
     * "9am for 25h" ends the next morning, and as a bare 10:00 it read as a one-hour event.
     */
    data class Event(
        val title: String,
        val date: LocalDate?,
        val start: LocalTime?,
        val length: Duration?
    ) : Command() {
        override val kind get() = CommandKind.EVENT

        /** The clock time it ends at, whichever day that is. */
        val end: LocalTime? get() = length?.let { start?.plus(it) }
    }

    /** `web how tall is k2`, `web docs.google.com`. [url] is set when the query is an address. */
    data class Web(val query: String, val url: String?) : Command() {
        override val kind get() = CommandKind.WEB
    }

    /** `map petrol station near me`, or `map home` for the route to a saved [place]. */
    data class Map(val query: String) : Command() {
        override val kind get() = CommandKind.MAP
        val place: MapSearch.Place? get() = MapSearch.place(query)
    }

    /** `ask Claude how tall is K2` — read by [Assistants], which knows which apps are assistants. */
    data class Ask(val prompt: String, val assistant: AppInfo) : Command() {
        override val kind get() = CommandKind.ASK
    }
}

/**
 * Turns a query into a [Command] when it starts with one of the keywords, and fires it.
 *
 * No model: each command is a fixed verb with a few typed slots, and Android already has an
 * intent for every one of them. `web` and `map` have one slot, the rest of the line. The slots are read by removal — the date, time and length phrases
 * are matched anywhere in the query and cut out, and whatever is left is the title — so the
 * words can come in any order, and the row shows the reading it arrived at before anything is
 * done with it. Every partial reading is still a valid action: an alarm with no time opens the
 * clock app at its new-alarm screen, an event with only a title opens the calendar editor.
 *
 * The keyword and a space after it are the whole trigger. Everything else the bar does stays
 * quiet unless the query is unmistakably for it; here the user asks by name, which is what lets
 * "event" be followed by free text without the row appearing under ordinary searches — and the
 * space is what keeps the keyword itself, typed to find the app of that name, an ordinary search.
 */
object Commands {

    /**
     * [query]'s command, or null when it doesn't start with a keyword *followed by a space*.
     *
     * The space is the opt-in. Without it, "maps" typed to open Google Maps put an empty "search
     * on Maps" row above the app itself, and "alarm" and "timer" did the same to their apps — the
     * commonest way to reach those apps was answered with a command nobody had asked for. Which
     * is why the query is trimmed at the start only: the trailing space is the signal, and it has
     * to survive normalization to be seen.
     */
    fun parse(query: String, clock: Clock = Clock.systemDefaultZone()): Command? {
        val q = Normalizer.normalize(query, Normalizer.Form.NFKC).replace(WHITESPACE, " ").trimStart()
        if (q.length > MAX_LENGTH) return null
        val m = KEYWORD.matchEntire(q) ?: return null
        val slots = Slots(m.groupValues[2])
        return when (m.groupValues[1].lowercase(Locale.ROOT)) {
            "alarm" -> alarm(slots)
            "timer" -> timer(slots)
            "event" -> event(slots, ZonedDateTime.now(clock))
            "web" -> typedRest(query).let { Command.Web(it, WebSearch.detectUrl(it)) }
            else -> Command.Map(typedRest(query))
        }
    }

    /**
     * What follows the keyword, as typed. The folding [parse] does is for reading times and dates
     * typed on a CJK keyboard; a search or a prompt is free text, and folding it would send
     * "x²" as "x2" or "Room ①" as "Room 1". The keyword itself has already been matched on the
     * folded text, so this only has to find where it ends.
     */
    internal fun typedRest(query: String): String =
        TYPED_REST.find(query)?.groupValues?.get(1)?.replace(TYPED_SPACE, " ")?.trim().orEmpty()

    private fun alarm(slots: Slots): Command.Alarm {
        // A time that says it is one wins over a bare hour, wherever each sits: in "take 2 pills
        // 8am" the 2 is part of the label. A bare hour still counts when it is all there is.
        val time = slots.take(STATED_TIME, ::readStatedTime)
            ?: slots.take(ALARM_TIME) { Times.parse(it.groupValues[1].lowercase(Locale.ROOT)) }
        val days = HashSet<DayOfWeek>()
        while (true) {
            val found = slots.take(ALARM_DAYS) { it.groupValues[1].lowercase(Locale.ROOT) } ?: break
            days += when (found) {
                "weekdays" -> WEEKDAYS
                "weekends" -> WEEKENDS
                "daily", "everyday", "every day" -> DayOfWeek.entries
                else -> listOf(Dates.weekday(found))
            }
        }
        // An alarm is always for the next time its hour comes round, which is what "tomorrow"
        // means at any hour someone types it — so the word is understood rather than kept as
        // a label.
        slots.take(ALARM_DAY_WORDS) { true }
        return Command.Alarm(time, days, slots.rest())
    }

    /** A length outside what AlarmClock.EXTRA_LENGTH accepts (1 s to 24 h) isn't read, so the row
     *  shows the words it couldn't use rather than a timer the clock app would refuse. */
    private fun timer(slots: Slots): Command.Timer {
        val length = slots.take(TIMER_LENGTH) {
            Times.duration(it.groupValues[1].lowercase(Locale.ROOT))?.takeIf(::isTimerLength)
        } ?: slots.take(BARE_NUMBER) {
            Duration.ofMinutes(it.groupValues[1].toLong()).takeIf(::isTimerLength)
        }
        return Command.Timer(length, slots.rest())
    }

    private fun isTimerLength(length: Duration): Boolean = length.seconds in 1..MAX_TIMER_SECONDS

    private fun event(slots: Slots, now: ZonedDateTime): Command.Event {
        val range = slots.take(EVENT_RANGE) { m ->
            val (startText, endText) = m.destructured
            range(startText.lowercase(Locale.ROOT), endText.lowercase(Locale.ROOT))
        }
        val length = slots.take(EVENT_LENGTH) { Times.duration(it.groupValues[1].lowercase(Locale.ROOT)) }
        val start = range?.first ?: slots.take(STATED_TIME, ::readStatedTime)
        var date = slots.take(EVENT_DATE) {
            Dates.resolve(it.groupValues[1].lowercase(Locale.ROOT), now.toLocalDate())
        }
        if (start != null && date == null) {
            date = if (start.isAfter(now.toLocalTime())) now.toLocalDate() else now.toLocalDate().plusDays(1)
        }
        return Command.Event(slots.rest(), date, start, range?.let { span(it.first, it.second) } ?: length.takeIf { start != null })
    }

    /** From [start] to [end], ending the next day when [end] isn't after [start]: "11pm-1am". */
    private fun span(start: LocalTime, end: LocalTime): Duration {
        val length = Duration.between(start, end)
        return if (length.isNegative || length.isZero) length.plusDays(1) else length
    }

    /**
     * `8-9pm`, `8:30 to 9pm`, `11-1pm`, `9am-5`, `20:00-21:00`. One side has to carry a colon or a
     * meridiem, or "8-9" in a title would be read as a time. A side with no meridiem takes the
     * other's, unless that would put the start after the end — "11-1pm" is 11 in the morning.
     */
    private fun range(startText: String, endText: String): Pair<LocalTime, LocalTime>? {
        val startStrict = STRICT.matches(startText)
        val endStrict = STRICT.matches(endText)
        if (!startStrict && !endStrict) return null
        var start = Times.parse(startText) ?: return null
        var end = Times.parse(endText) ?: return null
        val startMeridiem = MERIDIEM.containsMatchIn(startText)
        val endMeridiem = MERIDIEM.containsMatchIn(endText)
        if (!startMeridiem && endMeridiem && start.hour in 1..12) {
            val pm = end.hour >= 12
            start = start.withHour(start.hour % 12 + if (pm) 12 else 0)
            if (!start.isBefore(end)) start = start.withHour((start.hour + 12) % 24)
        } else if (startMeridiem && !endMeridiem && end.hour in 1..12) {
            // The other way round: "9am-5" ends at five in the afternoon, not the next morning.
            end = end.withHour(end.hour % 12 + if (start.hour >= 12) 12 else 0)
            if (!end.isAfter(start)) end = end.plusHours(12)
        }
        return start to end
    }

    // --- display ------------------------------------------------------------

    /** The row's title: the thing that will be created, with the part most worth checking. */
    fun title(context: Context, command: Command): String = when (command) {
        is Command.Alarm -> command.time?.let {
            context.getString(R.string.search_alarm_at, Times.formatter(context).format(it))
        } ?: context.getString(R.string.search_alarm)
        is Command.Timer -> command.length?.let {
            context.getString(R.string.search_timer_for, length(context, it))
        } ?: context.getString(R.string.search_timer)
        is Command.Event -> command.title.ifEmpty { context.getString(R.string.search_event_new) }
        is Command.Web -> command.query.ifEmpty { context.getString(Prefs.searchEngine(context).label) }
        is Command.Map -> command.place?.let { context.getString(it.label) }
            ?: command.query.ifEmpty { context.getString(MapSearch.app(context).label) }
        is Command.Ask -> context.getString(R.string.search_ask, command.assistant.label)
    }

    /** The row's subtitle: the rest of the reading, or, with nothing read yet, what to type. */
    fun detail(context: Context, command: Command): String = when (command) {
        is Command.Alarm -> listOfNotNull(days(context, command.days), command.label.ifEmpty { null })
            .joinToString(SEPARATOR).ifEmpty { context.getString(R.string.search_alarm_hint) }
        is Command.Timer -> command.label.ifEmpty { context.getString(R.string.search_timer_hint) }
        is Command.Event -> eventDetail(context, command)
        is Command.Web -> when {
            command.query.isEmpty() -> context.getString(R.string.search_web_hint)
            command.url != null -> context.getString(R.string.search_open_url_subtitle)
            else -> context.getString(
                R.string.search_engine_subtitle, context.getString(Prefs.searchEngine(context).label)
            )
        }
        is Command.Map -> when {
            command.query.isEmpty() -> context.getString(R.string.search_map_hint)
            command.place != null ->
                context.getString(R.string.search_map_route, context.getString(MapSearch.app(context).label))
            else -> context.getString(R.string.search_map_subtitle, context.getString(MapSearch.app(context).label))
        }
        is Command.Ask ->
            if (command.prompt.isEmpty()) context.getString(R.string.search_ask_hint)
            else context.getString(R.string.search_ask_prompt, command.prompt)
    }

    private fun eventDetail(context: Context, event: Command.Event): String {
        val date = event.date ?: return context.getString(R.string.search_event_hint)
        val start = event.start
            ?: return day(context, date) + SEPARATOR + context.getString(R.string.search_event_all_day)
        val time = Times.formatter(context)
        val span = event.length?.let {
            // The end's day too when it isn't the start's, or "9am for 25h" would read as an hour.
            val end = date.atTime(start).plus(it)
            val endText = if (end.toLocalDate() == date) time.format(end) else day(context, end.toLocalDate()) + " " + time.format(end)
            context.getString(R.string.search_event_span, time.format(start), endText)
        } ?: time.format(start)
        return day(context, date) + SEPARATOR + span
    }

    private fun days(context: Context, days: Set<DayOfWeek>): String? = when {
        days.isEmpty() -> null
        days.size == 7 -> context.getString(R.string.search_alarm_every_day)
        days == WEEKDAYS -> context.getString(R.string.search_alarm_weekdays)
        days == WEEKENDS -> context.getString(R.string.search_alarm_weekends)
        else -> days.sorted().joinToString(", ") {
            it.getDisplayName(TextStyle.SHORT, Locale.getDefault())
        }
    }

    private fun length(context: Context, length: Duration): String {
        // Split by hand: Duration's own part accessors only arrived on Android 12.
        val total = length.seconds
        val hours = total / 3600
        val minutes = total % 3600 / 60
        val seconds = total % 60
        val parts = ArrayList<String>(3)
        if (hours > 0) parts += context.getString(R.string.search_time_hours, hours)
        if (minutes > 0) parts += context.getString(R.string.search_time_minutes, minutes)
        if (seconds > 0) parts += context.getString(R.string.search_time_seconds, seconds)
        return parts.joinToString(" ")
    }

    /** "Mon, 21 Sep" in the device's own order, with the year once it isn't this one. */
    private fun day(context: Context, date: LocalDate): String {
        val skeleton = if (date.year == LocalDate.now().year) "EEEdMMM" else "EEEdMMMy"
        val locale = Locale.getDefault()
        return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
            .format(date)
    }

    // --- intents ------------------------------------------------------------

    /** Starts the clock or calendar app on [command], prefilled, and says so if there is none. */
    fun open(context: Context, command: Command) {
        if (runCatching { context.startActivity(intentFor(context, command)) }.isFailure) {
            Toast.makeText(context, failureMessage(command), Toast.LENGTH_SHORT).show()
        }
    }

    @StringRes
    fun failureMessage(command: Command): Int = when (command) {
        is Command.Alarm, is Command.Timer -> R.string.clock_app_missing
        is Command.Event -> R.string.calendar_app_missing
        is Command.Web -> R.string.web_search_failed
        is Command.Map -> R.string.map_search_failed
        is Command.Ask -> R.string.ask_failed
    }

    /**
     * The platform intent for [command]. The receiving app's own UI is left on, so the alarm or
     * event is seen once more in the app that owns it before it exists — the row is a preview,
     * not a confirmation. NEW_TASK because the floating window lives in its own task.
     */
    fun intentFor(context: Context, command: Command, zone: ZoneId = ZoneId.systemDefault()): Intent {
        val intent = when (command) {
            is Command.Alarm -> Intent(AlarmClock.ACTION_SET_ALARM).apply {
                command.time?.let {
                    putExtra(AlarmClock.EXTRA_HOUR, it.hour)
                    putExtra(AlarmClock.EXTRA_MINUTES, it.minute)
                }
                if (command.label.isNotEmpty()) putExtra(AlarmClock.EXTRA_MESSAGE, command.label)
                if (command.days.isNotEmpty()) {
                    putIntegerArrayListExtra(
                        AlarmClock.EXTRA_DAYS, ArrayList(command.days.sorted().map { calendarDay(it) })
                    )
                }
            }
            is Command.Timer -> Intent(AlarmClock.ACTION_SET_TIMER).apply {
                command.length?.let { putExtra(AlarmClock.EXTRA_LENGTH, it.seconds.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()) }
                if (command.label.isNotEmpty()) putExtra(AlarmClock.EXTRA_MESSAGE, command.label)
            }
            is Command.Event -> Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                if (command.title.isNotEmpty()) putExtra(CalendarContract.Events.TITLE, command.title)
                val date = command.date ?: return@apply
                val start = command.start
                if (start == null) {
                    putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
                    // An all-day event's times are UTC midnights whatever zone the phone is in —
                    // the calendar editor reads this one in UTC, so local midnight east of UTC
                    // would be the evening of the day before.
                    putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, millis(date.atStartOfDay(), ZoneOffset.UTC))
                    return@apply
                }
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, millis(date.atTime(start), zone))
                command.length?.let {
                    putExtra(CalendarContract.EXTRA_EVENT_END_TIME, millis(date.atTime(start).plus(it), zone))
                }
            }
            is Command.Web -> WebSearch.intentFor(Prefs.searchEngine(context), command.query, command.url)
            is Command.Map -> MapSearch.intentFor(MapSearch.app(context), command.query, command.place)
            is Command.Ask -> Assistants.intent(command)
        }
        return intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun millis(at: LocalDateTime, zone: ZoneId): Long = at.atZone(zone).toInstant().toEpochMilli()

    /** java.time's Monday-first weekdays to the Sunday-first [Calendar] constants the extra wants. */
    private fun calendarDay(day: DayOfWeek): Int = day.value % 7 + Calendar.SUNDAY

    // --- grammar ------------------------------------------------------------

    /**
     * The query with the slots read so far cut out. Each [take] removes the first match its reader
     * accepts, so a phrase that looks like a date but isn't one — "31 feb" — falls through to the
     * title instead of vanishing.
     */
    private fun readStatedTime(m: MatchResult): LocalTime? =
        Times.parse(m.groupValues[1].ifEmpty { m.groupValues[2] }.lowercase(Locale.ROOT))

    private class Slots(private var text: String) {
        fun <T : Any> take(regex: Regex, read: (MatchResult) -> T?): T? {
            for (m in regex.findAll(text)) {
                val value = read(m) ?: continue
                text = text.removeRange(m.range)
                return value
            }
            return null
        }

        fun rest(): String = text.replace(WHITESPACE, " ").trim().trim(',', ';', '-', '–').trim()
    }

    private const val MAX_LENGTH = 120
    private const val MAX_TIMER_SECONDS = 24 * 60 * 60L

    /** The keyword, then everything after it — see [typedRest]. U+3000 is the CJK keyboard's
     *  space, which `\s` doesn't cover. */
    private val TYPED_REST = Regex("""^[\s\u3000]*[^\s\u3000]+[\s\u3000](.*)""", RegexOption.DOT_MATCHES_ALL)
    private val TYPED_SPACE = Regex("""[\s\u3000]+""")
    private const val SEPARATOR = " · "

    private val WHITESPACE = Regex("""\s+""")
    private val KEYWORD = Regex("""(alarm|timer|event|web|maps?) (.*)""", RegexOption.IGNORE_CASE)

    /** Token edges for a time: not glued to a word or another clock field. */
    private const val LEFT = """(?<![\w:])"""
    private const val RIGHT = """(?![\w:])"""

    private val WEEKDAYS: Set<DayOfWeek> = DayOfWeek.entries.take(5).toSet()
    private val WEEKENDS: Set<DayOfWeek> = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

    private val ALARM_TIME = Regex("""$LEFT(?:at )?(${Times.TIME})$RIGHT""", RegexOption.IGNORE_CASE)
    private val ALARM_DAYS = Regex(
        """\b(?:every |on )?(weekdays|weekends|daily|every ?day|${Dates.WEEKDAY})\b,?""", RegexOption.IGNORE_CASE
    )
    private val ALARM_DAY_WORDS = Regex("""\b(?:today|tomorrow|tmrw?)\b""", RegexOption.IGNORE_CASE)

    private val TIMER_LENGTH = Regex("""$LEFT(?:for )?(${Times.DURATION})""", RegexOption.IGNORE_CASE)
    /** Up to five digits — more minutes than any timer runs, and short enough never to overflow. */
    private val BARE_NUMBER = Regex("""$LEFT(\d{1,5})$RIGHT""")

    private val EVENT_RANGE = Regex(
        """$LEFT(?:from )?(${Times.TIME}) ?(?:-|–|to) ?(${Times.TIME})$RIGHT""", RegexOption.IGNORE_CASE
    )
    private val EVENT_LENGTH = Regex("""$LEFT(?:for )?(${Times.DURATION})""", RegexOption.IGNORE_CASE)
    /** A time that can't be mistaken for a number: a bare hour only after "at" — "8" alone is
     *  more likely part of an event's title or an alarm's label. */
    private val STATED_TIME = Regex(
        """$LEFT(?:at (${Times.TIME})|(${Times.TIME_STRICT}))$RIGHT""", RegexOption.IGNORE_CASE
    )
    private val EVENT_DATE = Regex("""\b(?:on )?(${Dates.DATE})""", RegexOption.IGNORE_CASE)

    private val STRICT = Regex(Times.TIME_STRICT)
    private val MERIDIEM = Regex("""[ap]\.?m""")
}
