package company.kunj.orangenotes.features.tablet

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import company.kunj.orangenotes.core.data.NoteFilter
import company.kunj.orangenotes.core.data.SystemFolders

/** Which shell the window gets, by its width (Material window size classes). */
enum class PaneLayout {
    /** < 600 dp: the iPhone navigation stack, unchanged. */
    PHONE,
    /** 600–839 dp: notes list + editor; the folders sidebar slides over the list. */
    TWO_PANE,
    /** ≥ 840 dp: folders sidebar | notes list | editor. */
    THREE_PANE;

    val isTablet: Boolean get() = this != PHONE

    companion object {
        fun forWidth(width: Dp): PaneLayout = when {
            width < 600.dp -> PHONE
            width < 840.dp -> TWO_PANE
            else -> THREE_PANE
        }
    }
}

/** Column widths, sized like iPadOS split views (sidebar ≈ 22 %, list ≈ 28 %, the note gets the rest). */
object PaneMetrics {
    fun sidebarWidth(total: Dp): Dp = (total * 0.23f).coerceIn(264.dp, 320.dp)
    fun listWidth(total: Dp, layout: PaneLayout): Dp =
        if (layout == PaneLayout.THREE_PANE) (total * 0.28f).coerceIn(300.dp, 360.dp)
        else (total * 0.42f).coerceIn(300.dp, 360.dp)
}

/** Pure selection rules of the split view (unit tested). */
object PaneLogic {
    /** The note to show after [removed] left the list: the one below it, else the one above, else nothing. */
    fun neighbor(previous: List<String>, now: List<String>, removed: String): String? {
        val i = previous.indexOf(removed)
        if (i < 0) return now.firstOrNull { it != removed }
        val alive = now.toHashSet().apply { remove(removed) }
        for (j in i + 1 until previous.size) if (previous[j] in alive) return previous[j]
        for (j in i - 1 downTo 0) if (previous[j] in alive) return previous[j]
        return now.firstOrNull { it != removed }
    }

    /** Ctrl+] / Alt+↓ (delta = 1) and Ctrl+[ / Alt+↑ (delta = -1). Null = stay. */
    fun step(ids: List<String>, selected: String?, delta: Int): String? {
        if (ids.isEmpty()) return null
        val i = ids.indexOf(selected)
        if (i < 0) return if (delta > 0) ids.first() else ids.last()
        return ids.getOrNull(i + delta)
    }

    /** Folder a new note goes to from this list (Ctrl+N). */
    fun composeFolder(filter: NoteFilter): String = (filter as? NoteFilter.Folder)?.folderId ?: SystemFolders.NOTES

    /** Stable key of a list filter (one list screen per key). */
    fun key(filter: NoteFilter): String = when (filter) {
        NoteFilter.All -> "ALL"
        is NoteFilter.Folder -> "FOLDER:${filter.folderId}"
        is NoteFilter.Tags -> "TAGS:${filter.names.joinToString(",")}"
        is NoteFilter.Smart -> "SMART:${filter.folderId}"
        NoteFilter.RecentlyDeleted -> "DELETED"
    }
}

/** Hardware keyboard shortcuts of the tablet shell. */
enum class Shortcut { NEW_NOTE, NEW_FOLDER, SEARCH, ESCAPE, PREVIOUS_NOTE, NEXT_NOTE }

object TabletShortcuts {
    /** [ctrl] also covers Meta (Cmd on Mac-style keyboards such as Samsung's Book Cover Keyboard). */
    fun match(key: Key, ctrl: Boolean, shift: Boolean, alt: Boolean): Shortcut? = when {
        ctrl && shift && key == Key.N -> Shortcut.NEW_FOLDER
        ctrl && !shift && key == Key.N -> Shortcut.NEW_NOTE
        ctrl && key == Key.F -> Shortcut.SEARCH
        key == Key.Escape -> Shortcut.ESCAPE
        ctrl && key == Key.LeftBracket -> Shortcut.PREVIOUS_NOTE
        ctrl && key == Key.RightBracket -> Shortcut.NEXT_NOTE
        alt && key == Key.DirectionUp -> Shortcut.PREVIOUS_NOTE
        alt && key == Key.DirectionDown -> Shortcut.NEXT_NOTE
        else -> null
    }
}
