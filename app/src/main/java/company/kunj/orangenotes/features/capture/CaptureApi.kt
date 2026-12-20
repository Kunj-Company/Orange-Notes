package company.kunj.orangenotes.features.capture

/** CONTRACT for capture features. Signatures frozen; bodies live in the other files of this package. */
object DailyNotes {
    /** Id of today's daily note, creating it (in the Daily Notes folder) if needed. */
    suspend fun todayNoteId(): String = DailyNoteStore.noteIdFor(java.time.LocalDate.now())

    /** Id of yesterday's daily note, creating it if needed. */
    suspend fun yesterdayNoteId(): String = DailyNoteStore.noteIdFor(java.time.LocalDate.now().minusDays(1))

    /** Id of the daily note for [date], creating it if needed. */
    suspend fun noteIdFor(date: java.time.LocalDate): String = DailyNoteStore.noteIdFor(date)

    /** Id of the daily note for [date] if one exists (never creates). */
    suspend fun findNoteId(date: java.time.LocalDate): String? = DailyNoteStore.find(date)
}

object Capture {
    /** Called from OrangeNotesApp.onCreate: OCR indexing of image/scan attachments, reminders widget refresh. */
    fun install(context: android.content.Context) = CaptureInstaller.install(context)
}
