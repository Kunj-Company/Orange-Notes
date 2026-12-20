package company.kunj.orangenotes.features.connections

import kotlin.math.ln
import kotlin.math.sqrt

/** One related note and why it is related. */
internal data class RelatedNote(
    val id: String,
    val score: Double,
    val cosine: Double,
    val sharedTags: List<String>,
    val sharedWords: List<String>,
    val sharedNeighbours: Int,
    val sameFolder: Boolean,
) {
    /** Short human reason: "Shares #travel", "Similar words: munnar, trek", "Linked to the same notes". */
    val reason: String
        get() = when {
            sharedTags.isNotEmpty() -> "Shares " + sharedTags.take(2).joinToString(" and ") { "#$it" }
            sharedWords.isNotEmpty() -> "Similar words: " + sharedWords.joinToString(", ")
            sharedNeighbours > 0 -> "Linked to the same notes"
            else -> "In the same folder"
        }
}

/**
 * TF-IDF + cosine similarity over note title + text, boosted by shared tags, shared link neighbours and same folder.
 * Pure Kotlin, on-device. Maintained incrementally: [update] replaces one note's term vector and adjusts document
 * frequencies; vector norms (which depend on every idf) are recomputed lazily, at most once per change, on the next query.
 * Scoring walks postings of the query note's strongest terms only, so a query touches a small slice of 5,000 notes.
 */
internal class RelatedIndex {
    private class Doc(
        val tf: HashMap<String, Int>,
        val surface: HashMap<String, String>,
        val tags: Set<String>,
        val tagDisplay: Map<String, String>,
        val folderId: String,
    ) { var norm = 0.0 }

    private val docs = HashMap<String, Doc>()
    private val df = HashMap<String, Int>()
    private val postings = HashMap<String, MutableSet<String>>()
    private val tagPostings = HashMap<String, MutableSet<String>>()
    private var version = 0L
    private var normsVersion = -1L
    private val cache = HashMap<String, Pair<Long, List<RelatedNote>>>()

    @Synchronized fun size() = docs.size
    @Synchronized fun contains(id: String) = id in docs

    @Synchronized fun update(id: String, title: String, text: String, tags: List<String>, folderId: String) {
        removeInternal(id)
        val tf = HashMap<String, Int>()
        val surface = HashMap<String, String>()
        // The title counts double: it says what the note is about.
        for ((stem, word) in Tokenizer.tokens(title)) { tf[stem] = (tf[stem] ?: 0) + 2; surface.putIfAbsent(stem, word) }
        // The body (plainText) starts with the title line again; skip that first line to not count it three times.
        val body = if (title.isNotBlank() && text.trimStart().startsWith(title.trim())) text.trimStart().substring(title.trim().length) else text
        for ((stem, word) in Tokenizer.tokens(body)) { tf[stem] = (tf[stem] ?: 0) + 1; surface.putIfAbsent(stem, word) }
        val tagDisplay = tags.associateBy { it.lowercase() }
        val d = Doc(tf, surface, tagDisplay.keys, tagDisplay, folderId)
        docs[id] = d
        for (t in tf.keys) { df[t] = (df[t] ?: 0) + 1; postings.getOrPut(t) { HashSet() } += id }
        for (t in d.tags) tagPostings.getOrPut(t) { HashSet() } += id
        version++
    }

    @Synchronized fun remove(id: String) { if (removeInternal(id)) version++ }

    @Synchronized fun clear() { docs.clear(); df.clear(); postings.clear(); tagPostings.clear(); cache.clear(); version++ }

    private fun removeInternal(id: String): Boolean {
        val d = docs.remove(id) ?: return false
        for (t in d.tf.keys) {
            val n = (df[t] ?: 1) - 1
            if (n <= 0) df.remove(t) else df[t] = n
            postings[t]?.let { it -= id; if (it.isEmpty()) postings.remove(t) }
        }
        for (t in d.tags) tagPostings[t]?.let { it -= id; if (it.isEmpty()) tagPostings.remove(t) }
        return true
    }

    private fun idf(term: String): Double {
        val n = docs.size.toDouble()
        val f = (df[term] ?: 0).toDouble()
        return ln((n + 1.0) / (f + 0.5))
    }

    private fun weight(tf: Int, term: String): Double = (1.0 + ln(tf.toDouble())) * idf(term)

    private fun ensureNorms() {
        if (normsVersion == version) return
        for (d in docs.values) {
            var s = 0.0
            for ((t, f) in d.tf) { val w = weight(f, t); s += w * w }
            d.norm = sqrt(s)
        }
        normsVersion = version
    }

    /**
     * Up to [limit] notes related to [id], best first. [neighbours] maps a note to the notes it links to or is linked from
     * (either direction). [exclude] = notes not to suggest (e.g. already shown as backlinks).
     */
    @Synchronized fun related(
        id: String,
        limit: Int = 5,
        neighbours: Map<String, Set<String>> = emptyMap(),
        exclude: Set<String> = emptySet(),
    ): List<RelatedNote> {
        val cached = cache[id]
        val all = if (cached != null && cached.first == version) cached.second else compute(id, neighbours).also { cache[id] = version to it }
        return all.asSequence().filter { it.id !in exclude }.take(limit).toList()
    }

    private fun compute(id: String, neighbours: Map<String, Set<String>>): List<RelatedNote> {
        val a = docs[id] ?: return emptyList()
        ensureNorms()
        val n = docs.size
        // The query's strongest, not-too-common terms.
        val maxDf = if (n >= 20) (n * 0.4).toInt().coerceAtLeast(3) else n
        val terms = a.tf.entries.asSequence()
            .filter { (df[it.key] ?: 0) in 2..maxDf }
            .map { it.key to weight(it.value, it.key) }
            .sortedByDescending { it.second }
            .take(48)
            .toList()
        val dot = HashMap<String, Double>()
        for ((t, wa) in terms) for (other in postings[t].orEmpty()) {
            if (other == id) continue
            val d = docs[other] ?: continue
            dot[other] = (dot[other] ?: 0.0) + wa * weight(d.tf[t] ?: continue, t)
        }
        val candidates = HashSet<String>(dot.keys)
        for (t in a.tags) candidates += tagPostings[t].orEmpty()
        val myNbrs = neighbours[id].orEmpty()
        for (nb in myNbrs) candidates += neighbours[nb].orEmpty()
        candidates -= id

        val out = ArrayList<RelatedNote>()
        for (cId in candidates) {
            val c = docs[cId] ?: continue
            val cos = if (a.norm > 0 && c.norm > 0) (dot[cId] ?: 0.0) / (a.norm * c.norm) else 0.0
            val sharedTags = a.tags.intersect(c.tags).map { a.tagDisplay[it] ?: it }.sorted()
            val sharedNbrs = if (myNbrs.isEmpty()) 0 else myNbrs.count { it != cId && it in neighbours[cId].orEmpty() }
            val sameFolder = a.folderId == c.folderId
            val score = cos + 0.12 * minOf(sharedTags.size, 2) + 0.1 * minOf(sharedNbrs, 2) + (if (sameFolder && (cos > 0.05 || sharedTags.isNotEmpty())) 0.03 else 0.0)
            val qualifies = cos >= MIN_COSINE || sharedTags.isNotEmpty() || sharedNbrs > 0
            if (!qualifies || score < MIN_SCORE) continue
            val words = terms.asSequence()
                .filter { (t, _) -> t in c.tf }
                .map { (t, wa) -> t to wa * weight(c.tf[t]!!, t) }
                .sortedByDescending { it.second }
                .take(3)
                .map { a.surface[it.first] ?: it.first }
                .toList()
            out += RelatedNote(cId, score, cos, sharedTags, if (cos >= MIN_COSINE) words else emptyList(), sharedNbrs, sameFolder)
        }
        out.sortWith(compareByDescending<RelatedNote> { it.score }.thenBy { it.id })
        return out.take(MAX_CACHED)
    }

    companion object {
        const val MIN_COSINE = 0.12
        const val MIN_SCORE = 0.1
        private const val MAX_CACHED = 30
    }
}
