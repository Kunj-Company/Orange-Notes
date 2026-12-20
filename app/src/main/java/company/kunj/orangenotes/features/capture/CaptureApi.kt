package company.kunj.orangenotes.features.capture

/** CONTRACT for capture features. Signatures frozen; bodies are stubs until the feature lands. */
object DailyNotes {
    /** Id of today's daily note, creating it (in the Daily Notes folder) if needed. STUB: creates a plain note. */
    suspend fun todayNoteId(): String = company.kunj.orangenotes.core.AppGraph.repo.createNote().id
}

object Capture {
    /** Called from OrangeNotesApp.onCreate: OCR indexing of image/scan attachments, etc. */
    fun install(context: android.content.Context) {}
}
