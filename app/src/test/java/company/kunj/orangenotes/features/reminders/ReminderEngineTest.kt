package company.kunj.orangenotes.features.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.data.ReminderRepeat
import company.kunj.orangenotes.core.data.ReminderState
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.TextBlock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import java.time.LocalDateTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ReminderEngineTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = LocalDateTime.of(2026, 12, 16, 10, 0).atZone(zone).toInstant().toEpochMilli()
    private fun ms(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()
    private val repo get() = AppGraph.repo
    private val dao get() = AppGraph.db.reminders()
    private val alarms get() = shadowOf(ctx.getSystemService(AlarmManager::class.java))

    @Before fun setUp() = runBlocking {
        AppGraph.init(ctx, inMemory = true)
        AppGraph.settings.update { AppSettings() }
        repo.ensureSeeded()
        ReminderStore.clock = { now }
        ReminderStore.zone = { zone }
        ReminderStore.debounceMs = 0
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        Reminders.install(ctx)
    }

    @After fun tearDown() {
        ReminderStore.clock = { System.currentTimeMillis() }
        ReminderStore.zone = { ZoneId.systemDefault() }
        ReminderStore.debounceMs = 1500
    }

    private suspend fun note(vararg blocks: TextBlock): String {
        val n = repo.createNote()
        repo.saveDocument(n.id, NoteDocument(listOf(TextBlock(id = "title", text = "Plans", style = ParagraphStyle.TITLE)) + blocks))
        ReminderStore.awaitIdle()
        return n.id
    }

    private suspend fun save(id: String, vararg blocks: TextBlock) {
        repo.saveDocument(id, NoteDocument(listOf(TextBlock(id = "title", text = "Plans", style = ParagraphStyle.TITLE)) + blocks))
        ReminderStore.awaitIdle()
    }

    private suspend fun suggestions(id: String) = dao.forNote(id).filter { it.state == ReminderState.SUGGESTED }

    @Test fun installIsIdempotentAndCreatesChannel() {
        Reminders.install(ctx)
        assertEquals(1, repo.listeners.count { it === ReminderStore.listener })
        assertNotNull(ctx.getSystemService(NotificationManager::class.java).getNotificationChannel(ReminderAlarms.CHANNEL_ID))
    }

    @Test fun savingANoteSuggestsReminders() = runBlocking {
        val id = note(
            TextBlock(id = "a", text = "Buy milk tomorrow", list = ListKind.CHECK),
            TextBlock(id = "b", text = "Call dentist on Friday at 4pm"),
            TextBlock(id = "c", text = "Nothing to see here"),
        )
        val s = suggestions(id).sortedBy { it.blockId }
        assertEquals(listOf("Buy milk", "Call dentist"), s.map { it.title })
        assertEquals(ms("2026-12-17T00:00"), s[0].dueAt); assertTrue(s[0].allDay)
        assertEquals(ms("2026-12-18T16:00"), s[1].dueAt)
        assertEquals("on Friday at 4pm", s[1].sourceText)
        // Saving again does not duplicate.
        save(id, TextBlock(id = "a", text = "Buy milk tomorrow", list = ListKind.CHECK), TextBlock(id = "b", text = "Call dentist on Friday at 4pm"))
        assertEquals(2, suggestions(id).size)
        // Nothing is scheduled for a mere suggestion.
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }

    @Test fun changedLineUpdatesAndRemovedLineDeletesSuggestion() = runBlocking {
        val id = note(TextBlock(id = "a", text = "Pay rent tomorrow"), TextBlock(id = "b", text = "Submit form on Friday"))
        assertEquals(2, suggestions(id).size)
        save(id, TextBlock(id = "a", text = "Pay rent and maintenance on 20 Dec"))
        val s = suggestions(id)
        assertEquals(1, s.size)
        assertEquals("Pay rent and maintenance", s[0].title)
        assertEquals(ms("2026-12-20T00:00"), s[0].dueAt)
        assertEquals("a", s[0].blockId)
    }

    @Test fun dismissedAndAcceptedAreNotSuggestedAgain() = runBlocking {
        val id = note(TextBlock(id = "a", text = "Pay rent tomorrow"), TextBlock(id = "b", text = "Call Ravi at 6pm"))
        val (a, b) = suggestions(id).sortedBy { it.blockId }
        ReminderStore.dismiss(a.id)
        ReminderStore.accept(b.id)
        save(id, TextBlock(id = "a", text = "Pay rent tomorrow"), TextBlock(id = "b", text = "Call Ravi at 6pm"), TextBlock(id = "c", text = "notes"))
        assertTrue(suggestions(id).isEmpty())
        // A small edit to the dismissed line keeps the same date phrase: still suppressed.
        save(id, TextBlock(id = "a", text = "Pay the rent tomorrow!"), TextBlock(id = "b", text = "Call Ravi at 6pm"))
        assertTrue(suggestions(id).isEmpty())
        assertEquals(ReminderState.ACTIVE, dao.get(b.id)!!.state)
        assertEquals(ReminderState.DISMISSED, dao.get(a.id)!!.state)
    }

    @Test fun acceptingSchedulesAnExactAlarm() = runBlocking {
        val id = note(TextBlock(id = "a", text = "Call Ravi tomorrow at 6pm"))
        val s = suggestions(id).single()
        ReminderStore.accept(s.id)
        val alarm = alarms.nextScheduledAlarm
        assertNotNull(alarm)
        assertEquals(ms("2026-12-17T18:00"), alarm!!.triggerAtTime)
        assertEquals(AlarmManager.RTC_WAKEUP, alarm.type)
    }

    @Test fun allDayReminderFiresAtNine() = runBlocking {
        ReminderStore.create("Renew passport", dueAt = ms("2026-12-20T00:00"), allDay = true)
        assertEquals(ms("2026-12-20T09:00"), alarms.nextScheduledAlarm!!.triggerAtTime)
    }

    @Test fun pastAndUndatedRemindersAreNotScheduled() = runBlocking {
        ReminderStore.create("No date")
        ReminderStore.create("Past", dueAt = ms("2026-12-16T09:00"))
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }

    @Test fun checkingTheChecklistItemCompletesTheReminderAndBack() = runBlocking {
        val id = note(TextBlock(id = "a", text = "Buy milk tomorrow", list = ListKind.CHECK))
        val s = suggestions(id).single()
        ReminderStore.accept(s.id)
        // Tick in the note -> reminder done, alarm gone.
        save(id, TextBlock(id = "a", text = "Buy milk tomorrow", list = ListKind.CHECK, checked = true))
        assertEquals(ReminderState.DONE, dao.get(s.id)!!.state)
        assertTrue(alarms.scheduledAlarms.isEmpty())
        // Untick -> active again.
        save(id, TextBlock(id = "a", text = "Buy milk tomorrow", list = ListKind.CHECK, checked = false))
        assertEquals(ReminderState.ACTIVE, dao.get(s.id)!!.state)
        // Complete from the Reminders side -> the item is ticked in the note.
        ReminderStore.complete(s.id)
        val block = repo.getDocument(id).blocks.first { it.id == "a" } as TextBlock
        assertTrue(block.checked)
        assertEquals(ReminderState.DONE, dao.get(s.id)!!.state)
        // Reopen -> unticked.
        ReminderStore.reopen(s.id)
        assertFalse((repo.getDocument(id).blocks.first { it.id == "a" } as TextBlock).checked)
    }

    @Test fun checkingASuggestedItemDropsTheSuggestion() = runBlocking {
        val id = note(TextBlock(id = "a", text = "Buy milk tomorrow", list = ListKind.CHECK))
        assertEquals(1, suggestions(id).size)
        save(id, TextBlock(id = "a", text = "Buy milk tomorrow", list = ListKind.CHECK, checked = true))
        assertTrue(suggestions(id).isEmpty())
    }

    @Test fun repeatingReminderMovesToNextOccurrence() = runBlocking {
        val r = ReminderStore.create("Water plants", dueAt = ms("2026-12-16T08:00"), repeat = ReminderRepeat.DAILY)
        ReminderStore.complete(r.id)
        val moved = dao.get(r.id)!!
        assertEquals(ReminderState.ACTIVE, moved.state)
        assertEquals(ms("2026-12-17T08:00"), moved.dueAt)
        assertEquals(ms("2026-12-17T08:00"), alarms.nextScheduledAlarm!!.triggerAtTime)
        val done = dao.all().filter { it.state == ReminderState.DONE }
        assertEquals(1, done.size); assertEquals(ReminderRepeat.NONE, done[0].repeat)
    }

    @Test fun snoozeReschedules() = runBlocking {
        val r = ReminderStore.create("Call", dueAt = ms("2026-12-16T10:30"))
        ReminderStore.snooze(r.id, ReminderActionReceiver.snoozeTarget(60))
        assertEquals(ms("2026-12-16T11:00"), alarms.nextScheduledAlarm!!.triggerAtTime)
        ReminderStore.snooze(r.id, ReminderActionReceiver.snoozeTarget(ReminderAlarms.SNOOZE_TOMORROW))
        assertEquals(ms("2026-12-17T09:00"), alarms.nextScheduledAlarm!!.triggerAtTime)
    }

    @Test fun inexactFallbackWhenExactAlarmsAreNotAllowed() = runBlocking {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        ReminderStore.create("Call", dueAt = ms("2026-12-16T18:00"))
        assertEquals(ms("2026-12-16T18:00"), alarms.nextScheduledAlarm!!.triggerAtTime)
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    @Test fun lockedAndDeletedNotesAreSkipped() = runBlocking {
        val locked = note(TextBlock(id = "x", text = "Notes"))
        repo.setLocked(locked, true)
        save(locked, TextBlock(id = "a", text = "Pay rent tomorrow"))
        assertTrue(dao.forNote(locked).isEmpty())
        val gone = note(TextBlock(id = "x", text = "Notes"))
        repo.deleteNote(gone)
        save(gone, TextBlock(id = "a", text = "Pay rent tomorrow"))
        assertTrue(dao.forNote(gone).isEmpty())
    }

    @Test fun detectionCanBeTurnedOff() = runBlocking {
        val id = note(TextBlock(id = "a", text = "Pay rent tomorrow"))
        assertEquals(1, suggestions(id).size)
        AppGraph.settings.update { it.copy(detectRemindersInNotes = false) }
        save(id, TextBlock(id = "a", text = "Pay rent tomorrow"), TextBlock(id = "b", text = "Call Ravi at 6pm"))
        assertTrue(suggestions(id).isEmpty())
    }

    @Test fun permanentDeleteUnlinksActiveRemindersAndDropsSuggestions() = runBlocking {
        val id = note(TextBlock(id = "a", text = "Pay rent tomorrow"), TextBlock(id = "b", text = "Call Ravi at 6pm"))
        val (a, b) = suggestions(id).sortedBy { it.blockId }
        ReminderStore.accept(a.id)
        repo.deletePermanently(id)
        assertNull(dao.get(b.id))
        val kept = dao.get(a.id)!!
        assertNull(kept.noteId); assertEquals(ReminderState.ACTIVE, kept.state)
    }

    @Test fun dueCountCountsTodayAndOverdue() = runBlocking {
        ReminderStore.create("Overdue", dueAt = ms("2026-12-15T09:00"))
        ReminderStore.create("Today", dueAt = ms("2026-12-16T18:00"))
        ReminderStore.create("Later", dueAt = ms("2026-12-18T18:00"))
        ReminderStore.create("No date")
        val done = ReminderStore.create("Done", dueAt = ms("2026-12-16T11:00")); ReminderStore.complete(done.id)
        assertEquals(2, observeDueCount().first())
    }

    @Test fun notificationTextHidesLockedNotes() = runBlocking {
        val id = note(TextBlock(id = "a", text = "Bank PIN is 1234"))
        val r = ReminderStore.create("Renew card", noteId = id, dueAt = ms("2026-12-16T18:00"))
        assertEquals("Plans · 6:00 PM", ReminderAlarms.notificationText(r, false).body)
        repo.setLocked(id, true)
        val t = ReminderAlarms.notificationText(r, false)
        assertEquals("Renew card", t.title)
        assertEquals("Locked Note · 6:00 PM", t.body)
        assertFalse(t.body.contains("Plans") || t.body.contains("PIN"))
    }

    @Test fun alarmReceiverPostsNotificationWithActions() = runBlocking {
        shadowOf(ctx as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val r = ReminderStore.create("Call Ravi", dueAt = ms("2026-12-16T18:00"))
        ReminderAlarms.show(ctx, r)
        val nm = shadowOf(ctx.getSystemService(NotificationManager::class.java))
        val n = nm.allNotifications.single()
        assertEquals("Call Ravi", n.extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString())
        assertEquals(listOf("Complete", "In 10 min", "Snooze…"), n.actions.map { it.title.toString() })
        assertEquals(ReminderAlarms.CHANNEL_ID, n.channelId)
    }

    @Test fun completeActionFromNotification() = runBlocking {
        val r = ReminderStore.create("Call Ravi", dueAt = ms("2026-12-16T18:00"))
        val i = Intent(ctx, ReminderActionReceiver::class.java).setAction(ReminderAlarms.ACTION_COMPLETE).putExtra(ReminderAlarms.EXTRA_ID, r.id)
        ReminderActionReceiver().onReceive(ctx, i)
        var tries = 0
        while (dao.get(r.id)!!.state != ReminderState.DONE && tries++ < 100) Thread.sleep(20)
        assertEquals(ReminderState.DONE, dao.get(r.id)!!.state)
    }

    @Test fun bootReschedulesActiveReminders() = runBlocking {
        val r = ReminderStore.create("Call", dueAt = ms("2026-12-16T18:00"))
        ctx.getSystemService(AlarmManager::class.java).cancelAll()
        assertTrue(alarms.scheduledAlarms.isEmpty())
        ReminderAlarms.rescheduleAll()
        assertEquals(ms("2026-12-16T18:00"), alarms.nextScheduledAlarm!!.triggerAtTime)
        ReminderStore.delete(r.id)
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }
}
