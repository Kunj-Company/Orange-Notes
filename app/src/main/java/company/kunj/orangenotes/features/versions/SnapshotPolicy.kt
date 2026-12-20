package company.kunj.orangenotes.features.versions

import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.TextBlock
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** When to take an automatic snapshot and which old snapshots to drop. Pure Kotlin. */
object SnapshotPolicy {
    const val MINUTE = 60_000L
    const val HOUR = 60 * MINUTE
    const val DAY = 24 * HOUR
    /** One restore point per editing session: no automatic snapshot within this long of the previous one. */
    const val SESSION_GAP = 10 * MINUTE
    const val MAX_PER_NOTE = 200

    fun isEmpty(doc: NoteDocument): Boolean = doc.blocks.all { it is TextBlock && it.text.isBlank() }

    /**
     * Called before a save. [stored] is the content about to be replaced, [latestSnapshotAt] the newest snapshot's
     * createdAt (null = none). True = snapshot [stored] first.
     */
    fun shouldSnapshot(stored: NoteDocument, incoming: NoteDocument, latestSnapshotAt: Long?, now: Long): Boolean {
        if (isEmpty(stored)) return false
        if (stored.blocks == incoming.blocks) return false
        return latestSnapshotAt == null || now - latestSnapshotAt >= SESSION_GAP
    }

    /** A snapshot as the pruner sees it. */
    data class Stamp(val id: String, val createdAt: Long)

    /**
     * Ids to delete so that what remains is: everything from the last 24 h, then at most one per hour up to 7 days,
     * one per day up to 90 days, one per week after that, and never more than [cap] in total (newest kept).
     * Within a bucket the newest snapshot survives.
     */
    fun prune(stamps: List<Stamp>, now: Long, zone: ZoneId = ZoneId.systemDefault(), cap: Int = MAX_PER_NOTE): Set<String> {
        val sorted = stamps.sortedByDescending { it.createdAt }
        val keep = ArrayList<Stamp>()
        val seen = HashSet<String>()
        for (s in sorted) {
            val age = now - s.createdAt
            val bucket: String? = when {
                age < DAY -> null
                age < 7 * DAY -> "h" + Math.floorDiv(s.createdAt, HOUR)
                age < 90 * DAY -> "d" + localDate(s.createdAt, zone).toEpochDay()
                else -> "w" + localDate(s.createdAt, zone).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toEpochDay()
            }
            if (bucket == null || seen.add(bucket)) keep += s
        }
        val kept = keep.take(cap).mapTo(HashSet()) { it.id }
        return stamps.filter { it.id !in kept }.mapTo(LinkedHashSet()) { it.id }
    }

    private fun localDate(t: Long, zone: ZoneId) = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
}
