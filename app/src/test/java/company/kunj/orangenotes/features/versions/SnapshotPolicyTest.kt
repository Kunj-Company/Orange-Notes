package company.kunj.orangenotes.features.versions

import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.features.versions.SnapshotPolicy.DAY
import company.kunj.orangenotes.features.versions.SnapshotPolicy.HOUR
import company.kunj.orangenotes.features.versions.SnapshotPolicy.MINUTE
import company.kunj.orangenotes.features.versions.SnapshotPolicy.Stamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class SnapshotPolicyTest {
    private val a = NoteDocument(listOf(TextBlock("1", "Hello")))
    private val b = NoteDocument(listOf(TextBlock("1", "Hello world")))
    private val now = 1_800_000_000_000L
    private val utc = ZoneOffset.UTC

    @Test fun snapshotsOncePerSession() {
        assertTrue(SnapshotPolicy.shouldSnapshot(a, b, null, now))
        assertTrue(SnapshotPolicy.shouldSnapshot(a, b, now - 10 * MINUTE, now))
        assertFalse(SnapshotPolicy.shouldSnapshot(a, b, now - 9 * MINUTE, now))
    }

    @Test fun skipsUnchangedAndEmpty() {
        assertFalse(SnapshotPolicy.shouldSnapshot(a, a.copy(), null, now))
        assertFalse(SnapshotPolicy.shouldSnapshot(NoteDocument(listOf(TextBlock(text = "  "))), b, null, now))
        assertFalse(SnapshotPolicy.shouldSnapshot(NoteDocument(), b, null, now))
    }

    @Test fun keepsEverythingFromLastDay() {
        val stamps = (0 until 50).map { Stamp("s$it", now - it * 20 * MINUTE) } // spans ~16h
        assertTrue(SnapshotPolicy.prune(stamps, now, utc).isEmpty())
    }

    @Test fun thinsToHourlyDailyWeekly() {
        val hourly = listOf(Stamp("h1", now - 2 * DAY - 10 * MINUTE), Stamp("h2", now - 2 * DAY - 20 * MINUTE))
        // Both in the same clock hour? Make sure: pick an hour-aligned base.
        val base = (now / HOUR) * HOUR
        val sameHour = listOf(Stamp("x1", base - 2 * DAY + 50 * MINUTE), Stamp("x2", base - 2 * DAY + 5 * MINUTE))
        val pruned1 = SnapshotPolicy.prune(sameHour, base + 1, utc)
        assertEquals(setOf("x2"), pruned1) // newest in the hour survives
        assertEquals(2, hourly.size)

        val dayBase = (now / DAY) * DAY
        val sameDay = listOf(Stamp("d1", dayBase - 30 * DAY + 20 * HOUR), Stamp("d2", dayBase - 30 * DAY + 2 * HOUR))
        assertEquals(setOf("d2"), SnapshotPolicy.prune(sameDay, dayBase + HOUR, utc))
        // Different days inside 90 days: both kept.
        val twoDays = listOf(Stamp("e1", dayBase - 30 * DAY), Stamp("e2", dayBase - 31 * DAY))
        assertTrue(SnapshotPolicy.prune(twoDays, dayBase + HOUR, utc).isEmpty())

        // Older than 90 days: one per (Monday-based) week.
        val old = (0 until 14).map { Stamp("w$it", dayBase - 200 * DAY - it * DAY) }
        val left = old.map { it.id }.toSet() - SnapshotPolicy.prune(old, dayBase + HOUR, utc)
        assertTrue(left.size in 2..3)
    }

    @Test fun hardCapKeepsNewest() {
        val stamps = (0 until 260).map { Stamp("s$it", now - it * MINUTE) }
        val pruned = SnapshotPolicy.prune(stamps, now, utc, cap = 200)
        assertEquals(60, pruned.size)
        assertTrue("s0" !in pruned && "s259" in pruned)
    }
}
