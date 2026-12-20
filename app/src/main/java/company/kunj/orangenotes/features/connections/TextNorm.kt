package company.kunj.orangenotes.features.connections

/**
 * Text normalisation shared by the mention matcher and the related-notes index. Pure Kotlin, on-device only.
 *
 * "Word characters" are letters, digits, '_' and the combining marks / joiners that Indic scripts (Malayalam, Hindi …)
 * use inside a word, so a boundary never falls between a consonant and its vowel sign.
 */
internal object TextNorm {

    fun isWordChar(c: Char): Boolean {
        if (c.isLetterOrDigit() || c == '_') return true
        if (c == '\u200C' || c == '\u200D') return true // ZWNJ / ZWJ (Malayalam chillu, Hindi conjuncts)
        return when (Character.getType(c).toByte()) {
            Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
            else -> false
        }
    }

    /**
     * Length-preserving per-char lower-casing with whitespace runs collapsed to one space.
     * Returns the normalised text and, for every normalised index, the index in [text] it came from.
     */
    fun normalizeWithMap(text: String): Pair<CharArray, IntArray> {
        val out = CharArray(text.length)
        val map = IntArray(text.length)
        var n = 0
        var prevSpace = false
        for (i in text.indices) {
            val c = text[i]
            if (c.isWhitespace()) {
                if (prevSpace) continue
                out[n] = ' '; map[n] = i; n++; prevSpace = true
            } else {
                out[n] = c.lowercaseChar(); map[n] = i; n++; prevSpace = false
            }
        }
        return out.copyOf(n) to map.copyOf(n)
    }

    /** Lower-case, whitespace-collapsed, trimmed of surrounding punctuation. Same transform as [normalizeWithMap]. */
    fun normalizeTitle(raw: String): String {
        val (chars, _) = normalizeWithMap(raw)
        var a = 0
        var b = chars.size
        while (a < b && !isWordChar(chars[a])) a++
        while (b > a && !isWordChar(chars[b - 1])) b--
        return String(chars, a, b - a)
    }

    /**
     * The key a title is matched by in other notes' text, or null when the title is too short, too generic
     * ("New Note", "Todo", a single common word) or just a date — such titles would create noise, not connections.
     */
    fun mentionKey(title: String): String? {
        val k = normalizeTitle(title)
        if (k.length < 4 || k.length > 80) return null
        if (k.none { it.isLetter() }) return null
        if (k in GENERIC_TITLES) return null
        val words = k.split(' ', '-', '/', '.', ',', ':').filter { it.isNotEmpty() }
        if (words.size == 1 && (k in Tokenizer.STOP_WORDS || k in COMMON_WORDS)) return null
        if (words.all { it in Tokenizer.STOP_WORDS || it in COMMON_WORDS }) return null
        if (isDateLike(k)) return null
        return k
    }

    private val ORDINAL = Regex("\\d{1,4}(st|nd|rd|th)?")
    private val MONTHS = listOf("january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december")
    private val DAYS = listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")
    private val DATE_WORDS = setOf("today", "tomorrow", "yesterday", "daily", "note", "notes", "journal", "log", "week", "weekly", "of", "the", "on")

    private fun isCalendarWord(w: String): Boolean {
        if (w.isEmpty()) return true
        if (ORDINAL.matches(w)) return true
        if (w in DATE_WORDS) return true
        if (w.length >= 3 && (MONTHS.any { it.startsWith(w) } || DAYS.any { it.startsWith(w) })) return true
        if (w == "sept" || w == "tues" || w == "thur" || w == "thurs") return true
        return false
    }

    /** "2026-12-21", "21/12", "Dec 21, 2026", "Monday, 21 December", "Daily Note 21 Dec" … */
    fun isDateLike(normalized: String): Boolean {
        val words = normalized.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        if (words.all { isCalendarWord(it) } && words.any { ORDINAL.matches(it) || MONTHS.any { m -> m.startsWith(it) && it.length >= 3 } || DAYS.any { d -> d.startsWith(it) && it.length >= 3 } || it in DATE_WORDS }) return true
        return false
    }

    val GENERIC_TITLES = setOf(
        "new note", "untitled", "untitled note", "note", "notes", "my notes", "quick note", "quick notes", "todo", "to do", "to-do",
        "todos", "to dos", "to-dos", "todo list", "to do list", "to-do list", "tasks", "task list", "ideas", "idea", "list", "lists",
        "journal", "diary", "draft", "drafts", "shopping", "shopping list", "groceries", "grocery list", "grocery", "work", "home",
        "personal", "misc", "miscellaneous", "random", "test", "testing", "test note", "things", "stuff", "reminder", "reminders",
        "meeting", "meetings", "meeting notes", "daily", "weekly", "monthly", "plan", "plans", "project", "projects", "links",
        "books", "movies", "recipes", "thoughts", "scratch", "scratchpad", "inbox", "log", "summary", "agenda", "checklist",
        "notes app", "orange notes", "new folder", "important", "later", "read later", "watch later", "bookmarks", "passwords",
    )

    /** Frequent English words of 4+ letters that are not useful as single-word note titles to auto-link. */
    val COMMON_WORDS = setOf(
        "about", "above", "after", "again", "also", "always", "another", "anything", "around", "away", "back", "because", "been",
        "before", "being", "below", "best", "better", "between", "both", "call", "came", "come", "could", "data", "days", "does",
        "done", "down", "during", "each", "else", "even", "ever", "every", "everything", "first", "from", "give", "goes", "going",
        "good", "great", "have", "having", "help", "here", "high", "home", "idea", "ideas", "into", "just", "keep", "kind", "know",
        "last", "late", "later", "left", "less", "life", "like", "line", "list", "little", "long", "look", "made", "make", "many",
        "maybe", "more", "most", "much", "must", "name", "need", "never", "next", "nothing", "note", "notes", "once", "only", "open",
        "other", "over", "part", "people", "place", "plan", "point", "really", "right", "same", "should", "show", "since", "some",
        "something", "soon", "start", "still", "such", "sure", "take", "tell", "than", "that", "their", "them", "then", "there",
        "these", "they", "thing", "things", "think", "this", "those", "though", "time", "times", "todo", "today", "together", "tomorrow",
        "under", "until", "very", "want", "well", "went", "were", "what", "when", "where", "which", "while", "will", "with", "without",
        "work", "would", "year", "years", "yesterday", "your", "yours", "week", "weeks", "month", "months", "test", "task", "tasks",
        "stuff", "item", "items", "page", "text", "draft", "info", "other", "random", "thanks", "okay", "done", "check", "email",
        "message", "number", "people", "person", "world", "small", "large", "big", "new", "old", "next", "last", "free", "full",
    )
}

/** Tokeniser for the related-notes index: lower-case words, no stop words, light English stemming. */
internal object Tokenizer {

    /** Words of [text] as (stem, surface) pairs, in order. Tokens shorter than 3 chars and pure numbers are dropped. */
    fun tokens(text: String): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        val sb = StringBuilder()
        fun flush() {
            if (sb.isEmpty()) return
            val w = sb.toString(); sb.setLength(0)
            if (w.length < 3 || w.length > 40) return
            if (w.all { it.isDigit() || it == '_' }) return
            if (w in STOP_WORDS) return
            val s = stem(w)
            if (s.length < 3 || s in STOP_WORDS) return
            out += s to w
        }
        for (c in text) {
            if (TextNorm.isWordChar(c) && c != '_') sb.append(c.lowercaseChar()) else flush()
        }
        flush()
        return out
    }

    private fun isAsciiWord(w: String) = w.all { it in 'a'..'z' }
    private fun isVowel(c: Char) = c in "aeiou"

    /** A deliberately light suffix stripper (plural, -ing, -ed, -ly, trailing e) for ASCII words only. */
    fun stem(word: String): String {
        if (!isAsciiWord(word) || word.length <= 3) return word
        var w = word
        when {
            w.endsWith("sses") -> w = w.dropLast(2)
            w.endsWith("ies") && w.length > 4 -> w = w.dropLast(3) + "y"
            w.endsWith("s") && !w.endsWith("ss") && !w.endsWith("us") && !w.endsWith("is") && w.length > 3 -> w = w.dropLast(1)
        }
        var stripped = false
        when {
            w.endsWith("ing") && w.length > 5 && w.dropLast(3).any(::isVowel) -> { w = w.dropLast(3); stripped = true }
            w.endsWith("ed") && w.length > 5 && w.dropLast(2).any(::isVowel) -> { w = w.dropLast(2); stripped = true }
            w.endsWith("ly") && w.length > 5 -> w = w.dropLast(2)
        }
        if (stripped && w.length > 3 && w[w.lastIndex] == w[w.lastIndex - 1] && !isVowel(w.last()) && w.last() !in "lsz") w = w.dropLast(1)
        if (stripped && w.length > 3 && w.endsWith("ll")) w = w.dropLast(1)
        if (w.endsWith("e") && !w.endsWith("ee") && w.length > 3) w = w.dropLast(1)
        return w
    }

    val STOP_WORDS: Set<String> = (
        "a about above after again against all also am an and any are aren't as at be because been before being below between both " +
            "but by can cannot could did didn't do does doesn't doing don't down during each few for from further had has have having he her " +
            "here hers herself him himself his how i if in into is isn't it its itself just let me more most my myself no nor not now of off on " +
            "once only or other ought our ours ourselves out over own same she should so some such than that the their theirs them themselves " +
            "then there these they this those through to too under until up very was we were what when where which while who whom why will " +
            "with would you your yours yourself yourselves also get got gets like one two three may might must shall yet via per etc " +
            "www http https com org net html amp nbsp lol okay yes yeah ill ive youre dont cant wont thats theres its im id " +
            "new note notes untitled thing things stuff really much many make made want need going go went come came see saw know"
        ).split(' ').filter { it.isNotEmpty() }.toSet()
}
