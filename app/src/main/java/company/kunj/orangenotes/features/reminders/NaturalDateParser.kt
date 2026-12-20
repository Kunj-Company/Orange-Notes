package company.kunj.orangenotes.features.reminders

import company.kunj.orangenotes.core.data.ReminderRepeat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * A date/time found in free text.
 * @param spans character ranges (inclusive) of the matched phrase(s) in the original text.
 * @param dueAt epoch millis; for [allDay] results local midnight of [date].
 */
data class ParsedReminderDate(
    val spans: List<IntRange>,
    val dueAt: Long,
    val allDay: Boolean,
    val repeat: ReminderRepeat,
    val confidence: Float,
    val date: LocalDate,
    val time: LocalTime?,
) {
    /** The matched words, e.g. "tomorrow at 5pm". */
    fun phrase(text: String): String = spans.sortedBy { it.first }.joinToString(" ") { text.substring(it.first, it.last + 1).trim() }
}

/**
 * On-device English date/time parser for reminders (no network, no ML). Handles relative days ("tomorrow", "tmrw",
 * "tonight"), weekdays ("next Monday", "by Fri"), durations ("in 2 hours"), absolute dates (day-first: "25/12", "25 Dec",
 * "Dec 25th 2026"), times ("5pm", "9.30am", "at 9:30", "noon") and repeats ("every Monday", "daily", "every month on the 1st").
 *
 * Rules: a date without a time is all-day; a time without a date is today, or tomorrow once that time has passed;
 * a bare weekday is its next occurrence; a bare hour 1–6 means PM and 7–11 AM unless that time already passed today.
 */
object NaturalDateParser {

    fun parse(text: String, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): ParsedReminderDate? =
        parse(text, Instant.ofEpochMilli(nowMillis).atZone(zone))

    fun parse(text: String, now: ZonedDateTime): ParsedReminderDate? {
        if (text.isBlank()) return null
        val groups = groups(text).filter { g -> g.none { it is Blocker } }
        val usable = groups.filter { g -> g.any { it is DateC || it is TimeC || it is RepeatC || it is DurC } }
        if (usable.isEmpty()) return null
        val best = usable.maxWith(compareBy<List<Comp>> { score(it) }.thenBy { it.size })
        var merged = best
        // "Call mom tomorrow about the trip at 5pm": a date group and a time group further apart still belong together.
        val hasDate = best.any { it is DateC || it is RepeatC || it is DurC }
        val hasTime = best.any { it is TimeC || it is DurC && it.unit.isTimeBased }
        if (!hasDate) usable.firstOrNull { g -> g !== best && g.any { it is DateC || it is RepeatC } && g.none { it is TimeC || it is DurC } }?.let { merged = merged + it }
        if (!hasTime) usable.firstOrNull { g -> g !== best && g.all { it is TimeC || it is PartC } && g.any { it is TimeC } }?.let { merged = merged + it }
        return resolve(merged.sortedBy { it.range.first }, now)
    }

    /** True when the text talks about the past ("yesterday", "last Monday", "3 days ago"). */
    fun hasPastReference(text: String): Boolean = groups(text).any { g -> g.any { it is Blocker && it.past } }

    /** [text] with [spans] cut out and dangling prepositions / punctuation tidied ("Pay rent on 25 Dec" -> "Pay rent"). */
    fun stripSpans(text: String, spans: List<IntRange>): String {
        val sb = StringBuilder()
        var i = 0
        for (s in spans.sortedBy { it.first }) {
            if (s.first < i) continue
            sb.append(text, i, s.first.coerceAtMost(text.length)).append(' ')
            i = (s.last + 1).coerceAtMost(text.length)
        }
        if (i < text.length) sb.append(text, i, text.length)
        return tidy(sb.toString())
    }

    internal fun tidy(s: String): String {
        var t = s.replace(Regex("\\s+"), " ").replace(Regex("\\s+([,.;:!?])"), "$1").trim()
        val dangling = Regex("(?i)(?:[\\s,;:\\-–]+|\\s+(?:on|at|by|for|from|the|in|till|until|before|around|starting|@|and))+$")
        val leading = Regex("(?i)^(?:(?:on|at|by|the|in|from|,|-|–|:)\\s+)+")
        repeat(3) { t = t.replace(dangling, "").replace(leading, "").trim() }
        t = t.trim(',', ';', ':', '-', '–', ' ', '.')
        return t
    }

    // ------------------------------------------------------------------ components

    private enum class Mer { AM, PM }
    internal enum class Part(val hour: Int) { MORNING(9), AFTERNOON(14), EVENING(18), NIGHT(20) }

    private sealed interface DateSpec
    private data class Rel(val days: Long) : DateSpec
    private data class Wd(val dow: DayOfWeek, val next: Boolean) : DateSpec
    private data class Abs(val day: Int, val month: Int, val year: Int?) : DateSpec
    private data class Dom(val day: Int) : DateSpec
    private data class Weekend(val next: Boolean) : DateSpec
    private data class NextUnit(val unit: ChronoUnit) : DateSpec
    private data class EndOf(val unit: ChronoUnit) : DateSpec

    private sealed interface Comp { val range: IntRange; val score: Float }
    private data class DateC(override val range: IntRange, override val score: Float, val spec: DateSpec, val part: Part? = null, val needsSupport: Boolean = false) : Comp
    private data class TimeC(override val range: IntRange, override val score: Float, val hour: Int, val minute: Int, val mer: Mer?, val explicit24: Boolean = false, val nextDay: Boolean = false) : Comp
    private data class PartC(override val range: IntRange, override val score: Float, val part: Part) : Comp
    private data class RepeatC(override val range: IntRange, override val score: Float, val repeat: ReminderRepeat, val dow: DayOfWeek? = null, val dom: Int? = null, val part: Part? = null) : Comp
    private data class DurC(override val range: IntRange, override val score: Float, val amount: Long, val unit: ChronoUnit) : Comp
    /** Consumes text that must not be read as a date: past references, possessives ("Monday's notes"). */
    private data class Blocker(override val range: IntRange, val past: Boolean) : Comp { override val score = 0f }

    private const val L = "(?<![\\p{L}\\p{N}_])"
    private const val R = "(?![\\p{L}\\p{N}_])"
    private const val WD_FULL = "monday|tuesday|wednesday|thursday|friday|saturday|sunday"
    private const val WD_ABBR = "tues|tue|wed|thurs|thur|thu|fri|sat|sun|mon"
    private const val MONTHS = "january|february|march|april|may|june|july|august|september|october|november|december|sept|jan|feb|mar|apr|jun|jul|aug|sep|oct|nov|dec"
    private const val ORD = "(?:st|nd|rd|th)"
    private const val TMRW = "tomorrow|tomorow|tommorow|tmrw|tmrrw|tmr|tmw|tomo|2moro|2morrow"
    private const val PREP = "(?:(?:on|by|till|until|before|from|for|starting|upto|up\\s+to)\\s+(?:the\\s+)?)?"
    private const val PREP_T = "(?:(?:at|@|by|around|before|till|until|from)\\s*)?"
    private const val NUMWORD = "\\d{1,3}|a|an|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|fifteen|twenty|thirty|forty[- ]five|a\\s+couple\\s+of|couple\\s+of|half\\s+an?"
    private val UNIT_WORDS = setOf(
        "km", "kms", "kg", "kgs", "g", "gm", "mg", "ml", "l", "litre", "litres", "liter", "liters", "percent", "people", "persons",
        "person", "rs", "rupees", "inr", "usd", "dollars", "items", "pcs", "pieces", "times", "x", "minutes", "mins", "hours",
        "degrees", "mbps", "gb", "mb", "cm", "mm", "m", "lakh", "lakhs", "crore", "k", "members", "rows", "pages", "points",
    )

    private class Matcher(pattern: String, val make: (MatchResult, String) -> Comp?) {
        val regex = Regex(pattern, RegexOption.IGNORE_CASE)
    }

    private fun wd(s: String): DayOfWeek? {
        val k = s.lowercase().trimEnd('.')
        return when {
            k.startsWith("mon") -> DayOfWeek.MONDAY
            k.startsWith("tue") -> DayOfWeek.TUESDAY
            k.startsWith("wed") -> DayOfWeek.WEDNESDAY
            k.startsWith("thu") -> DayOfWeek.THURSDAY
            k.startsWith("fri") -> DayOfWeek.FRIDAY
            k.startsWith("sat") -> DayOfWeek.SATURDAY
            k.startsWith("sun") -> DayOfWeek.SUNDAY
            else -> null
        }
    }

    private fun month(s: String): Int? = when (s.lowercase().take(3)) {
        "jan" -> 1; "feb" -> 2; "mar" -> 3; "apr" -> 4; "may" -> 5; "jun" -> 6
        "jul" -> 7; "aug" -> 8; "sep" -> 9; "oct" -> 10; "nov" -> 11; "dec" -> 12; else -> null
    }

    private fun part(s: String?): Part? = when (s?.lowercase()) {
        "morning" -> Part.MORNING; "afternoon" -> Part.AFTERNOON; "evening" -> Part.EVENING; "night", "tonight", "nightly" -> Part.NIGHT; else -> null
    }

    private fun num(s: String): Double? {
        val k = s.lowercase().replace(Regex("\\s+"), " ").trim()
        return k.toDoubleOrNull() ?: when (k) {
            "a", "an", "one" -> 1.0; "two" -> 2.0; "three" -> 3.0; "four" -> 4.0; "five" -> 5.0; "six" -> 6.0; "seven" -> 7.0
            "eight" -> 8.0; "nine" -> 9.0; "ten" -> 10.0; "eleven" -> 11.0; "twelve" -> 12.0; "fifteen" -> 15.0; "twenty" -> 20.0
            "thirty" -> 30.0; "forty-five", "forty five" -> 45.0; "a couple of", "couple of" -> 2.0; "half a", "half an" -> 0.5
            else -> null
        }
    }

    private fun MatchResult.r(): IntRange = range
    private fun MatchResult.g(i: Int): String? = groups[i]?.value

    /** Next word after [end] (exclusive index) in lowercase, or null at end / before punctuation. */
    private fun nextWord(text: String, end: Int): String? {
        var i = end
        while (i < text.length && text[i] == ' ') i++
        if (i >= text.length || !(text[i].isLetterOrDigit() || text[i] == '%')) return if (i < text.length && text[i] == '%') "%" else null
        val start = i
        while (i < text.length && (text[i].isLetter())) i++
        return if (i == start) null else text.substring(start, i).lowercase()
    }

    private val matchers: List<Matcher> = listOf(
        // ---- blockers: past references and possessives
        Matcher("${L}(?:day\\s+before\\s+yesterday|yesterday)$R") { m, _ -> Blocker(m.r(), true) },
        Matcher("${L}last\\s+(?:week|month|year|night|weekend|$WD_FULL|$WD_ABBR)$R") { m, _ -> Blocker(m.r(), true) },
        Matcher("${L}(?:$NUMWORD|few)\\s+(?:minutes?|mins?|hours?|hrs?|days?|weeks?|months?|years?)\\s+ago$R") { m, _ -> Blocker(m.r(), true) },
        Matcher("${L}(?:$WD_FULL|today|tomorrow)['’]s$R") { m, _ -> Blocker(m.r(), false) },

        // ---- repeats
        Matcher("${L}(?:every\\s+(?:single\\s+)?day|everyday|daily)$R") { m, _ -> RepeatC(m.r(), 0.85f, ReminderRepeat.DAILY) },
        Matcher("${L}(?:every\\s+(morning|afternoon|evening|night)|(nightly))$R") { m, _ -> RepeatC(m.r(), 0.85f, ReminderRepeat.DAILY, part = part(m.g(1) ?: m.g(2))) },
        Matcher("${L}(?:every\\s+(?:weekday|working\\s+day|work\\s+day)|(?:on\\s+)?weekdays)$R") { m, _ -> RepeatC(m.r(), 0.85f, ReminderRepeat.WEEKDAYS) },
        Matcher("${L}(?:every\\s+week|weekly)$R") { m, _ -> RepeatC(m.r(), 0.85f, ReminderRepeat.WEEKLY) },
        Matcher("${L}(?:every\\s+($WD_FULL|$WD_ABBR)s?|on\\s+($WD_FULL)s)$R") { m, _ -> RepeatC(m.r(), 0.9f, ReminderRepeat.WEEKLY, dow = wd(m.g(1) ?: m.g(2)!!)) },
        Matcher("${L}(?:every\\s+month|monthly)(?:\\s+on\\s+(?:the\\s+)?(\\d{1,2})$ORD?)?$R") { m, _ ->
            val d = m.g(1)?.toIntOrNull()
            if (d != null && d !in 1..31) null else RepeatC(m.r(), 0.85f, ReminderRepeat.MONTHLY, dom = d)
        },
        Matcher("${L}(?:on\\s+)?(?:the\\s+)?(\\d{1,2})$ORD\\s+(?:of\\s+)?every\\s+month$R") { m, _ ->
            val d = m.g(1)!!.toInt()
            if (d !in 1..31) null else RepeatC(m.r(), 0.9f, ReminderRepeat.MONTHLY, dom = d)
        },
        Matcher("${L}(?:every\\s+year|yearly|annually)$R") { m, _ -> RepeatC(m.r(), 0.85f, ReminderRepeat.YEARLY) },

        // ---- relative days
        Matcher("${L}(?:the\\s+)?day\\s+after\\s+(?:$TMRW)$R") { m, _ -> DateC(m.r(), 0.9f, Rel(2)) },
        Matcher("${L}(?:$TMRW)$R") { m, _ -> DateC(m.r(), 0.9f, Rel(1)) },
        Matcher("${L}(?:later\\s+)?(?:today|tdy)$R") { m, _ -> DateC(m.r(), 0.85f, Rel(0)) },
        Matcher("${L}(?:tonight|tonite|2nite)$R") { m, _ -> DateC(m.r(), 0.9f, Rel(0), Part.NIGHT) },
        Matcher("${L}this\\s+(morning|afternoon|evening)$R") { m, _ -> DateC(m.r(), 0.85f, Rel(0), part(m.g(1))) },
        Matcher("${L}(?:(?:in|on)\\s+the\\s+|at\\s+|this\\s+)?(morning|afternoon|evening|night)$R") { m, _ -> PartC(m.r(), 0.3f, part(m.g(1))!!) },

        // ---- weeks, weekends, months, ends of periods
        Matcher("${L}next\\s+(week|month|year)$R") { m, _ ->
            DateC(m.r(), 0.8f, NextUnit(when (m.g(1)!!.lowercase()) { "week" -> ChronoUnit.WEEKS; "month" -> ChronoUnit.MONTHS; else -> ChronoUnit.YEARS }))
        },
        Matcher("${L}(?:(this|next|the|on\\s+the|over\\s+the|by\\s+the)\\s+)weekend$R") { m, _ -> DateC(m.r(), 0.8f, Weekend(m.g(1)!!.lowercase() == "next")) },
        Matcher("${L}(?:(?:by|at|before|till|until)\\s+)?(?:the\\s+)?(?:end\\s+of\\s+(?:the\\s+|this\\s+)?(day|week|month|year)|(month|year)[-\\s]?end|(eod|eow|eom|eoy))$R") { m, _ ->
            val u = (m.g(1) ?: m.g(2) ?: m.g(3))!!.lowercase()
            DateC(m.r(), 0.8f, EndOf(when (u) { "day", "eod" -> ChronoUnit.DAYS; "week", "eow" -> ChronoUnit.WEEKS; "month", "eom" -> ChronoUnit.MONTHS; else -> ChronoUnit.YEARS }))
        },

        // ---- weekdays
        Matcher("$L(?:(next|this|coming|on|by|till|until|before|upto|up\\s+to|from)\\s+(?:the\\s+)?)?($WD_FULL|$WD_ABBR)\\.?$R(?!['’]s)") { m, text ->
            val prefix = m.g(1)?.lowercase()
            val name = m.g(2)!!.lowercase()
            val abbr = name.length <= 5 && name !in setOf("friday", "monday", "sunday")
            val conf = when { prefix != null && !abbr -> 0.85f; !abbr -> 0.75f; prefix != null -> 0.7f; else -> 0.6f }
            DateC(m.r(), conf, Wd(wd(name)!!, prefix == "next"), needsSupport = abbr && prefix == null && nextWord(text, m.range.last + 1)?.firstOrNull()?.isDigit() != true)
        },

        // ---- durations
        Matcher("$L(?:in|after|within)\\s+($NUMWORD)\\s*(minutes?|mins?|hours?|hrs?|hr|days?|weeks?|wks?|months?|years?)$R") { m, _ ->
            val n = num(m.g(1)!!) ?: return@Matcher null
            val u = m.g(2)!!.lowercase()
            when {
                u.startsWith("min") -> if (n < 5 || n > 600) null else DurC(m.r(), 0.85f, n.toLong(), ChronoUnit.MINUTES)
                u.startsWith("h") -> if (n > 72) null else if (n < 1) DurC(m.r(), 0.85f, (n * 60).toLong(), ChronoUnit.MINUTES) else DurC(m.r(), 0.85f, n.toLong(), ChronoUnit.HOURS)
                n < 1 -> null
                u.startsWith("d") -> DurC(m.r(), 0.85f, n.toLong(), ChronoUnit.DAYS)
                u.startsWith("w") -> DurC(m.r(), 0.85f, n.toLong(), ChronoUnit.WEEKS)
                u.startsWith("mo") -> DurC(m.r(), 0.8f, n.toLong(), ChronoUnit.MONTHS)
                else -> DurC(m.r(), 0.75f, n.toLong(), ChronoUnit.YEARS)
            }
        },
        Matcher("${L}in\\s+half\\s+an\\s+hour$R") { m, _ -> DurC(m.r(), 0.85f, 30, ChronoUnit.MINUTES) },

        // ---- absolute dates
        Matcher("$L$PREP(\\d{1,2})$ORD?(?:\\s+of)?[\\s\\-]*($MONTHS)\\.?(?:,?[\\s\\-]+(\\d{4}))?$R") { m, _ ->
            DateC(m.r(), if (m.g(3) != null) 0.92f else 0.9f, Abs(m.g(1)!!.toInt(), month(m.g(2)!!)!!, m.g(3)?.toInt())).takeIf { valid(it.spec as Abs) }
        },
        Matcher("$L$PREP($MONTHS)\\.?\\s+(\\d{1,2})$ORD?(?:,?\\s+(\\d{4}))?$R(?![:.]\\d)") { m, _ ->
            DateC(m.r(), if (m.g(3) != null) 0.92f else 0.85f, Abs(m.g(2)!!.toInt(), month(m.g(1)!!)!!, m.g(3)?.toInt())).takeIf { valid(it.spec as Abs) }
        },
        Matcher("$L(?<![/.\\-])((?:on|by|till|until|before|from|due)\\s+)?(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}|\\d{2}))?(?![\\p{L}\\p{N}/])") { m, text ->
            val d = m.g(2)!!.toInt(); val mo = m.g(3)!!.toInt()
            val y = m.g(4)?.toInt()?.let { if (it < 100) 2000 + it else it }
            if (y == null && d == 24 && mo == 7) return@Matcher null // "24/7"
            val spec = Abs(d, mo, y)
            if (!valid(spec)) return@Matcher null
            val prefixed = m.g(1) != null
            val unit = nextWord(text, m.range.last + 1)
            if (y == null && unit != null && unit in UNIT_WORDS) return@Matcher null
            // "3/4" or "1/2 cup" are fractions unless something says it is a date.
            DateC(m.r(), if (y != null) 0.85f else if (prefixed) 0.75f else 0.65f, spec, needsSupport = y == null && !prefixed && d <= 12)
        },
        Matcher("$L(?<![/.\\-])$PREP(\\d{1,2})([.\\-])(\\d{1,2})\\2(\\d{4})(?![\\p{L}\\p{N}.\\-])") { m, _ ->
            val spec = Abs(m.g(1)!!.toInt(), m.g(3)!!.toInt(), m.g(4)!!.toInt())
            if (valid(spec)) DateC(m.r(), 0.85f, spec) else null
        },
        Matcher("$L(?:(on|by|till|until|before|from)\\s+)?(the\\s+)?(\\d{1,2})$ORD$R") { m, text ->
            val prefixed = m.g(1) != null
            if (!prefixed && m.g(2) == null) return@Matcher null
            val d = m.g(3)!!.toInt()
            if (d !in 1..31) return@Matcher null
            val next = nextWord(text, m.range.last + 1)
            // "the 3rd floor", "the 2nd time" are not dates.
            if (!prefixed && next != null && next !in setOf("at", "morning", "afternoon", "evening", "night", "by", "from")) return@Matcher null
            if (next != null && next.first().isDigit().not() && next in setOf("floor", "time", "row", "place", "attempt", "round", "edition")) return@Matcher null
            DateC(m.r(), if (prefixed) 0.75f else 0.65f, Dom(d))
        },

        // ---- times
        Matcher("$L$PREP_T(\\d{1,2})(?:[:.](\\d{2}))?\\s*(a\\.?m\\.?|p\\.?m\\.?)(?![\\p{L}\\p{N}])") { m, _ ->
            val h = m.g(1)!!.toInt(); val min = m.g(2)?.toInt() ?: 0
            if (h !in 1..12 || min > 59) return@Matcher null
            TimeC(m.r(), 0.85f, h, min, if (m.g(3)!!.lowercase().startsWith("a")) Mer.AM else Mer.PM)
        },
        Matcher("$L(?<![\\d:.])$PREP_T([01]?\\d|2[0-3]):([0-5]\\d)(?![\\p{N}:])(?!\\s*(?:a\\.?m|p\\.?m))(?:\\s*(?:hrs|hours|h)$R)?") { m, _ ->
            val hs = m.groupValues[1]
            TimeC(m.r(), 0.75f, hs.toInt(), m.groupValues[2].toInt(), null, explicit24 = hs.length == 2 && (hs.startsWith("0") || hs.toInt() >= 13) || hs == "0")
        },
        Matcher("$L(?:at|@)\\s*(\\d{1,2})(?![\\p{N}:.,/%])$R") { m, text ->
            val h = m.g(1)!!.toInt()
            if (h > 23) return@Matcher null
            val next = nextWord(text, m.range.last + 1)
            if (next != null && (next in UNIT_WORDS || next == "%")) return@Matcher null
            TimeC(m.r(), 0.6f, h, 0, null, explicit24 = h >= 13 || h == 0)
        },
        Matcher("$L$PREP_T(\\d{1,2})\\s*o['’]?\\s*clock$R") { m, _ ->
            val h = m.g(1)!!.toInt()
            if (h !in 1..12) null else TimeC(m.r(), 0.75f, h, 0, null)
        },
        Matcher("$L$PREP_T(noon|midday|mid-day|midnight|mid-night)$R") { m, _ ->
            if (m.g(1)!!.lowercase().startsWith("mid") && m.g(1)!!.lowercase().contains("night")) TimeC(m.r(), 0.8f, 0, 0, null, explicit24 = true, nextDay = true)
            else TimeC(m.r(), 0.8f, 12, 0, null, explicit24 = true)
        },
    )

    private fun valid(a: Abs): Boolean {
        if (a.month !in 1..12 || a.day !in 1..31) return false
        if (a.year != null && a.year !in 1900..2200) return false
        val y = a.year ?: 2024 // leap year so 29 Feb is accepted
        return a.day <= LocalDate.of(y, a.month, 1).lengthOfMonth()
    }

    // ------------------------------------------------------------------ grouping

    private val CONNECTOR = Regex("(?i)^[\\s,]*(?:(?:at|on|by|the|of|in|from|around|@|-|–)[\\s,]*)*$")

    private fun components(text: String): List<Comp> {
        val all = ArrayList<Pair<Int, Comp>>()
        matchers.forEachIndexed { order, m ->
            for (mr in m.regex.findAll(text)) {
                // Leading whitespace swallowed by optional prefixes is trimmed off the range.
                var s = mr.range.first; val e = mr.range.last
                while (s < e && text[s].isWhitespace()) s++
                m.make(mr, text)?.let { c -> all += order to retarget(c, s..e) }
            }
        }
        // Longest match wins; ties go to the matcher listed first.
        val sorted = all.sortedWith(compareByDescending<Pair<Int, Comp>> { it.second.range.last - it.second.range.first }.thenBy { it.first }.thenBy { it.second.range.first })
        val taken = ArrayList<Comp>()
        for ((_, c) in sorted) if (taken.none { it.range.first <= c.range.last && c.range.first <= it.range.last }) taken += c
        return taken.sortedBy { it.range.first }
    }

    private fun retarget(c: Comp, r: IntRange): Comp = when (c) {
        is DateC -> c.copy(range = r); is TimeC -> c.copy(range = r); is PartC -> c.copy(range = r)
        is RepeatC -> c.copy(range = r); is DurC -> c.copy(range = r); is Blocker -> c.copy(range = r)
    }

    private fun groups(text: String): List<List<Comp>> {
        val out = ArrayList<MutableList<Comp>>()
        for (c in components(text)) {
            val cur = out.lastOrNull()
            val gap = cur?.let { text.substring(it.last().range.last + 1, c.range.first) }
            if (cur != null && gap != null && gap.length <= 14 && CONNECTOR.matches(gap)) cur += c else out += mutableListOf(c)
        }
        return out.mapNotNull { g ->
            val hasSupport = g.any { it is TimeC || it is RepeatC || it is DateC && !it.needsSupport }
            val kept = g.filter { !(it is DateC && it.needsSupport && !hasSupport) }
            // A part of the day ("morning") only means something next to a date or time.
            val meaningful = kept.filter { it !is PartC || kept.any { o -> o is DateC || o is TimeC || o is RepeatC } }
            meaningful.takeIf { it.isNotEmpty() }
        }
    }

    private fun score(g: List<Comp>): Float = ((g.maxOfOrNull { it.score } ?: 0f) + 0.08f * (g.count { it !is PartC } - 1).coerceAtLeast(0)).coerceAtMost(0.98f)

    // ------------------------------------------------------------------ resolution

    private fun resolve(g: List<Comp>, now: ZonedDateTime): ParsedReminderDate? {
        val zone = now.zone
        val today = now.toLocalDate()
        val nowT = now.toLocalDateTime()
        val dateC = g.firstOrNull { it is DateC } as DateC?
        val timeC = g.firstOrNull { it is TimeC } as TimeC?
        val repC = g.firstOrNull { it is RepeatC } as RepeatC?
        val durC = g.firstOrNull { it is DurC } as DurC?
        val part = (g.firstOrNull { it is PartC } as PartC?)?.part ?: dateC?.part ?: repC?.part
        val spans = g.map { it.range }
        val conf = score(g)
        val repeat = repC?.repeat ?: ReminderRepeat.NONE

        fun result(d: LocalDate, t: LocalTime?): ParsedReminderDate {
            val due = if (t == null) d.atStartOfDay(zone) else d.atTime(t).atZone(zone)
            return ParsedReminderDate(spans, due.toInstant().toEpochMilli(), t == null, repeat, conf, d, t)
        }

        if (durC != null && durC.unit.isTimeBased) {
            val at = nowT.plus(durC.amount, durC.unit).truncatedTo(ChronoUnit.MINUTES)
            return result(at.toLocalDate(), at.toLocalTime())
        }

        // Time of day.
        var ambiguous = false
        var time: LocalTime? = null
        var dayShift = 0L
        if (timeC != null) {
            var h = timeC.hour
            when {
                timeC.mer == Mer.AM -> h %= 12
                timeC.mer == Mer.PM -> h = h % 12 + 12
                timeC.explicit24 -> {}
                part == Part.MORNING -> h %= 12
                part != null -> if (h < 12) h += 12 else if (part == Part.NIGHT && h == 12) h = 0
                h in 1..6 -> h += 12
                h in 7..11 -> ambiguous = true
            }
            time = LocalTime.of(h.coerceIn(0, 23), timeC.minute)
            if (timeC.nextDay) dayShift = 1
        } else if (part != null) time = LocalTime.of(part.hour, 0)
        val eod = (dateC?.spec as? EndOf)?.unit == ChronoUnit.DAYS
        if (time == null && eod) time = LocalTime.of(18, 0)

        val wdTime = time
        fun weekdayDate(dow: DayOfWeek, next: Boolean): LocalDate {
            var d = today.with(TemporalAdjusters.nextOrSame(dow))
            if (d == today) {
                val laterToday = (wdTime != null && wdTime > nowT.toLocalTime()) || (wdTime == null && repC != null)
                if (!laterToday || next) d = d.plusWeeks(1)
            }
            if (next) {
                // "next Friday" said on a Wednesday is Friday of next week; said on a Saturday it is six days away.
                val endOfThisWeek = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
                if (!d.isAfter(endOfThisWeek)) d = d.plusWeeks(1)
            }
            return d
        }

        var date: LocalDate? = when (val s = dateC?.spec) {
            null -> null
            is Rel -> today.plusDays(s.days)
            is Wd -> weekdayDate(s.dow, s.next)
            is Abs -> {
                if (s.year != null) LocalDate.of(s.year, s.month, s.day.coerceAtMost(LocalDate.of(s.year, s.month, 1).lengthOfMonth()))
                else {
                    var y = today.year
                    fun mk(y: Int) = LocalDate.of(y, s.month, 1).let { it.withDayOfMonth(s.day.coerceAtMost(it.lengthOfMonth())) }
                    var d = mk(y)
                    if (d.isBefore(today)) { y++; d = mk(y) }
                    d
                }
            }
            is Dom -> {
                var d = today.withDayOfMonth(s.day.coerceAtMost(today.lengthOfMonth()))
                if (d.isBefore(today)) today.plusMonths(1).let { n -> d = n.withDayOfMonth(s.day.coerceAtMost(n.lengthOfMonth())) }
                d
            }
            is Weekend -> {
                val thisSat = when (today.dayOfWeek) {
                    DayOfWeek.SATURDAY -> today
                    DayOfWeek.SUNDAY -> today.minusDays(1)
                    else -> today.with(TemporalAdjusters.next(DayOfWeek.SATURDAY))
                }
                if (s.next) thisSat.plusWeeks(1) else if (today.dayOfWeek == DayOfWeek.SUNDAY) today else thisSat
            }
            is NextUnit -> when (s.unit) {
                ChronoUnit.WEEKS -> today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
                ChronoUnit.MONTHS -> today.plusMonths(1).withDayOfMonth(1)
                else -> today.plusYears(1).withDayOfYear(1)
            }
            is EndOf -> when (s.unit) {
                ChronoUnit.DAYS -> today
                ChronoUnit.WEEKS -> today.with(TemporalAdjusters.nextOrSame(DayOfWeek.FRIDAY))
                ChronoUnit.MONTHS -> today.with(TemporalAdjusters.lastDayOfMonth())
                else -> today.with(TemporalAdjusters.lastDayOfYear())
            }
        }
        if (durC != null) date = today.plus(durC.amount, durC.unit)

        if (date == null && repC != null) {
            date = when (repC.repeat) {
                ReminderRepeat.WEEKLY -> if (repC.dow != null) weekdayDate(repC.dow, false) else today
                ReminderRepeat.WEEKDAYS -> {
                    var d = today
                    while (d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY) d = d.plusDays(1)
                    d
                }
                ReminderRepeat.MONTHLY -> if (repC.dom != null) {
                    var d = today.withDayOfMonth(repC.dom.coerceAtMost(today.lengthOfMonth()))
                    if (d.isBefore(today)) today.plusMonths(1).let { n -> d = n.withDayOfMonth(repC.dom.coerceAtMost(n.lengthOfMonth())) }
                    d
                } else today
                else -> today
            }
            // A repeating time that already passed today starts at the next occurrence.
            if (time != null && date == today && !date.atTime(time).isAfter(nowT)) {
                date = when (repC.repeat) {
                    ReminderRepeat.WEEKLY -> date.plusWeeks(1)
                    ReminderRepeat.MONTHLY -> date.plusMonths(1)
                    ReminderRepeat.YEARLY -> date.plusYears(1)
                    ReminderRepeat.WEEKDAYS -> { var d = date.plusDays(1); while (d.dayOfWeek.value >= 6) d = d.plusDays(1); d }
                    else -> date.plusDays(1)
                }
            }
            return result(date.plusDays(dayShift), time)
        }

        if (date == null) {
            if (time == null) return null
            // Time only: today, the PM reading if the AM one passed ("at 8" at 10:00 -> 20:00), else tomorrow.
            var t = time
            if (!today.atTime(t).plusDays(dayShift).isAfter(nowT) && ambiguous && t.hour < 12) t = t.plusHours(12)
            val d = if (today.atTime(t).plusDays(dayShift).isAfter(nowT)) today else today.plusDays(1)
            return result(d.plusDays(dayShift), t)
        }
        if (time != null && ambiguous && date == today && !today.atTime(time).isAfter(nowT) && today.atTime(time.plusHours(12)).isAfter(nowT)) {
            time = time.plusHours(12)
        }
        return result(date.plusDays(dayShift), time)
    }

    /** Local date-time of [millis] (helper for callers and tests). */
    fun localDateTime(millis: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDateTime = Instant.ofEpochMilli(millis).atZone(zone).toLocalDateTime()
}
