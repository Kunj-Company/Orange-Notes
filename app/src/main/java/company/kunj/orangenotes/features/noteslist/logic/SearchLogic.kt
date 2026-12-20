package company.kunj.orangenotes.features.noteslist.logic

import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.data.NoteSummary

/** The "Suggested" search filters that work without a cloud account. */
enum class SuggestedFilter(val label: String) {
    LOCKED("Locked Notes"),
    CHECKLISTS("Notes with Checklists"),
    TAGS("Notes with Tags"),
    DRAWINGS("Notes with Drawings"),
    SCANS("Notes with Scanned Documents"),
    ATTACHMENTS("Notes with Attachments");

    fun matches(n: NoteSummary): Boolean = when (this) {
        LOCKED -> n.locked
        CHECKLISTS -> n.checkedCount + n.uncheckedCount > 0
        TAGS -> n.tagList.isNotEmpty()
        DRAWINGS -> AttachmentKind.DRAWING.name in n.attachmentKindList
        SCANS -> AttachmentKind.SCAN.name in n.attachmentKindList
        ATTACHMENTS -> n.attachmentKindList.isNotEmpty()
    }
}

data class SearchResults(val topHits: List<NoteSummary>, val notes: List<NoteSummary>) {
    val isEmpty get() = topHits.isEmpty() && notes.isEmpty()
    val count get() = topHits.size + notes.size
}

object SearchHighlight {
    /** Same tokenisation as NotesRepository.search: whitespace-separated, letters/digits/underscore only. */
    fun tokens(query: String): List<String> =
        query.trim().split(Regex("\\s+")).map { it.filter { c -> c.isLetterOrDigit() || c == '_' } }.filter { it.isNotEmpty() }

    /** Ranges of [text] to highlight: every word that starts with a query token (case-insensitive), merged and sorted. */
    fun ranges(text: String, query: String): List<IntRange> {
        val found = ArrayList<IntRange>()
        for (t in tokens(query)) {
            var from = 0
            while (from <= text.length - t.length) {
                val i = text.indexOf(t, from, ignoreCase = true)
                if (i < 0) break
                if (i == 0 || !(text[i - 1].isLetterOrDigit() || text[i - 1] == '_')) found += i until i + t.length
                from = i + 1
            }
        }
        if (found.isEmpty()) return found
        found.sortBy { it.first }
        val merged = ArrayList<IntRange>()
        for (r in found) {
            val last = merged.lastOrNull()
            if (last != null && r.first <= last.last + 1) merged[merged.size - 1] = last.first..maxOf(last.last, r.last) else merged += r
        }
        return merged
    }

    fun hasMatch(text: String, query: String): Boolean = ranges(text, query).isNotEmpty()

    /** The line of [text] holding the first match, trimmed so the match is visible in a one-line snippet; null when nothing matches. */
    fun excerpt(text: String, query: String, maxLength: Int = 140, lead: Int = 28): String? {
        val first = ranges(text, query).firstOrNull() ?: return null
        val lineStart = text.lastIndexOf('\n', first.first - 1).let { if (it < 0) 0 else it + 1 }
        val lineEnd = text.indexOf('\n', first.first).let { if (it < 0) text.length else it }
        val line = text.substring(lineStart, lineEnd)
        val at = first.first - lineStart
        if (at <= lead) return line.trim().take(maxLength)
        var cut = at - lead
        val space = line.indexOf(' ', cut)
        if (space in cut until at) cut = space + 1
        return "…" + line.substring(cut).trim().take(maxLength)
    }
}

object SearchLogic {
    const val TOP_HITS = 3

    /** Top Hits = the best title matches (only split out when there is more than a handful of results); the rest are "Notes". */
    fun partition(results: List<NoteSummary>, query: String): SearchResults {
        if (query.isBlank() || results.size <= TOP_HITS) return SearchResults(emptyList(), results)
        val top = results.filter { SearchHighlight.hasMatch(it.title, query) }.take(TOP_HITS)
        val ids = top.mapTo(HashSet()) { it.id }
        return SearchResults(top, results.filter { it.id !in ids })
    }

    /** Applies the suggested-filter token and the folder scope to a candidate list. */
    fun refine(candidates: List<NoteSummary>, token: SuggestedFilter?, scopeIds: Set<String>?): List<NoteSummary> =
        candidates.filter { n -> (token == null || token.matches(n)) && (scopeIds == null || n.id in scopeIds) }
}
