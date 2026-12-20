package company.kunj.orangenotes.features.widget

import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.NoteFilter
import company.kunj.orangenotes.core.data.SystemFolders
import kotlinx.coroutines.flow.first

/**
 * Content for the widget picker's generated previews (Android 15+). Uses your real, unlocked notes when there are enough
 * of them, so the picker shows what the widget will actually look like; otherwise a tidy sample. Locked notes never appear.
 */
internal object WidgetPreviews {
    private fun now() = System.currentTimeMillis()

    val sampleRows = listOf(
        WidgetNoteRow("s1", "Trip to Munnar", "9:41 AM", "Leaving Friday, back Sunday", false),
        WidgetNoteRow("s2", "Groceries", "Yesterday", "Milk, eggs, coffee beans", false),
        WidgetNoteRow("s3", "Book ideas", "Thursday", "A quiet novel about a lighthouse keeper", false),
        WidgetNoteRow("s4", "Sprint plan", "Monday", "Ship the widgets, then backups", false),
        WidgetNoteRow("s5", "Cycling routes", "12/14/26", "Hill loop, 42 km, start at 6", false),
    )

    val sampleNote = WidgetNoteContent(
        "sample", "Packing list", "", "Today", locked = false,
        lines = listOf(
            WidgetLine(WidgetLineKind.CHECK, "Rain jacket", checked = true),
            WidgetLine(WidgetLineKind.CHECK, "Camera and charger"),
            WidgetLine(WidgetLineKind.CHECK, "Cycling shoes"),
            WidgetLine(WidgetLineKind.HEADING, "Plan"),
            WidgetLine(WidgetLineKind.NUMBER, "Tea estate walk", marker = "1."),
            WidgetLine(WidgetLineKind.NUMBER, "Top Station at sunrise", marker = "2."),
        ),
    )

    private suspend fun unlocked(filter: NoteFilter) =
        if (!AppGraph.isInitialised) emptyList()
        else runCatching { AppGraph.repo.observeNotes(filter).first() }.getOrDefault(emptyList()).filter { !it.locked }

    suspend fun folderState(): FolderState {
        val notes = unlocked(NoteFilter.All)
        if (notes.size < 2) return FolderState("Notes", 12, sampleRows, emptyMap())
        val rows = WidgetMapper.rows(notes, 8, now())
        return FolderState("All Notes", notes.size, rows, loadThumbs(rows))
    }

    suspend fun noteState(): NoteState {
        val candidates = unlocked(NoteFilter.All).take(20).mapNotNull { s ->
            WidgetMapper.noteContent(AppGraph.repo.getNote(s.id), now())?.takeIf { it.lines.size >= 2 }
        }
        val pick = candidates.firstOrNull { c -> c.lines.any { it.kind == WidgetLineKind.CHECK } } ?: candidates.firstOrNull()
            ?: return NoteState(sampleNote, null)
        return NoteState(pick, WidgetImages.banner(pick.thumbnailAttachmentId))
    }

    suspend fun quickRows(): List<WidgetNoteRow> {
        val quick = unlocked(NoteFilter.Folder(SystemFolders.QUICK_NOTES))
        return if (quick.isEmpty()) sampleRows.take(3) else WidgetMapper.rows(quick, 6, now())
    }
}
