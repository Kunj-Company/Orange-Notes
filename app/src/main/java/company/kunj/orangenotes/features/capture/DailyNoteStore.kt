package company.kunj.orangenotes.features.capture

import android.content.Context
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.NoteEntity
import company.kunj.orangenotes.core.data.SystemFolders
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.TextBlock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Pure helpers for daily notes (unit-tested). */
object DailyNoteFormat {
    /** "Monday, 21 December 2026". */
    fun title(date: LocalDate, locale: Locale = Locale.getDefault()): String =
        DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", locale).format(date)

    /** Titles a daily note for [date] may carry (current locale, then English, in case the language changed). */
    fun candidateTitles(date: LocalDate, locale: Locale = Locale.getDefault()): Set<String> =
        linkedSetOf(title(date, locale), title(date, Locale.ENGLISH), title(date, Locale.UK))

    /** A new daily note: the date as the title, then an empty line to start writing on. */
    fun document(date: LocalDate, locale: Locale = Locale.getDefault()): NoteDocument =
        NoteDocument(listOf(TextBlock(text = title(date, locale), style = ParagraphStyle.TITLE), TextBlock(style = ParagraphStyle.BODY)))

    fun key(date: LocalDate) = "day:$date"
}

/**
 * Finds or creates the note for a day in the Daily Notes folder. Each day's note id is remembered (date -> id) so it is
 * found again even after its title is edited; if that mapping is lost (restore, new device) the note is found again by
 * its date title inside the Daily Notes folder.
 */
internal object DailyNoteStore {
    private val mutex = Mutex()
    private fun prefs() = AppGraph.appContext.getSharedPreferences("daily_notes", Context.MODE_PRIVATE)

    private fun usable(n: NoteEntity?): Boolean = n != null && n.deletedAt == null

    suspend fun find(date: LocalDate): String? {
        val repo = AppGraph.repo
        prefs().getString(DailyNoteFormat.key(date), null)?.let { id -> if (usable(repo.getNote(id))) return id }
        val titles = DailyNoteFormat.candidateTitles(date)
        val match = AppGraph.db.notes().all()
            .filter { it.folderId == SystemFolders.DAILY && it.deletedAt == null && it.title.trim() in titles }
            .minByOrNull { it.createdAt } ?: return null
        prefs().edit().putString(DailyNoteFormat.key(date), match.id).apply()
        return match.id
    }

    suspend fun noteIdFor(date: LocalDate): String = mutex.withLock {
        find(date)?.let { return@withLock it }
        val repo = AppGraph.repo
        if (repo.getFolder(SystemFolders.DAILY) == null) repo.ensureSeeded()
        val note = repo.createNote(SystemFolders.DAILY, DailyNoteFormat.document(date))
        if (date != LocalDate.now()) {
            // A note for another day sits on that day in the timeline and in date-sorted lists.
            val t = date.atTime(LocalTime.NOON).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            repo.getNote(note.id)?.let { AppGraph.db.notes().update(it.copy(createdAt = t, updatedAt = t)) }
        }
        prefs().edit().putString(DailyNoteFormat.key(date), note.id).apply()
        note.id
    }
}
