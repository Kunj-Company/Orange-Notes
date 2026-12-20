package company.kunj.orangenotes.features.tablet

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.dp
import company.kunj.orangenotes.core.data.NoteFilter
import company.kunj.orangenotes.core.data.SystemFolders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PaneLogicTest {
    @Test fun breakpoints() {
        assertEquals(PaneLayout.PHONE, PaneLayout.forWidth(393.dp))
        assertEquals(PaneLayout.PHONE, PaneLayout.forWidth(599.dp))
        assertEquals(PaneLayout.TWO_PANE, PaneLayout.forWidth(600.dp))
        assertEquals(PaneLayout.TWO_PANE, PaneLayout.forWidth(800.dp))
        assertEquals(PaneLayout.THREE_PANE, PaneLayout.forWidth(840.dp))
        assertEquals(PaneLayout.THREE_PANE, PaneLayout.forWidth(1280.dp))
        assertFalse(PaneLayout.PHONE.isTablet)
        assertEquals(320.dp, PaneMetrics.sidebarWidth(1600.dp))
        assertEquals(336.dp, PaneMetrics.listWidth(800.dp, PaneLayout.TWO_PANE))
    }

    @Test fun neighbourAfterRemovalPrefersTheNoteBelow() {
        val prev = listOf("a", "b", "c", "d")
        assertEquals("c", PaneLogic.neighbor(prev, listOf("a", "c", "d"), "b"))
        assertEquals("c", PaneLogic.neighbor(prev, listOf("a", "c"), "d"))
        assertEquals("a", PaneLogic.neighbor(prev, listOf("a"), "c"))
        assertNull(PaneLogic.neighbor(listOf("a"), emptyList(), "a"))
        // closing in place: the list still holds it
        assertEquals("c", PaneLogic.neighbor(prev, prev, "b"))
    }

    @Test fun stepping() {
        val ids = listOf("a", "b", "c")
        assertEquals("b", PaneLogic.step(ids, "a", 1))
        assertNull(PaneLogic.step(ids, "c", 1))
        assertEquals("a", PaneLogic.step(ids, null, 1))
        assertEquals("c", PaneLogic.step(ids, "x", -1))
        assertNull(PaneLogic.step(emptyList(), "a", 1))
    }

    @Test fun composeFolder() {
        assertEquals("f1", PaneLogic.composeFolder(NoteFilter.Folder("f1")))
        assertEquals(SystemFolders.NOTES, PaneLogic.composeFolder(NoteFilter.Smart("s")))
        assertEquals(SystemFolders.NOTES, PaneLogic.composeFolder(NoteFilter.RecentlyDeleted))
    }

    @Test fun shortcuts() {
        assertEquals(Shortcut.NEW_NOTE, TabletShortcuts.match(Key.N, ctrl = true, shift = false, alt = false))
        assertEquals(Shortcut.NEW_FOLDER, TabletShortcuts.match(Key.N, ctrl = true, shift = true, alt = false))
        assertEquals(Shortcut.SEARCH, TabletShortcuts.match(Key.F, ctrl = true, shift = false, alt = false))
        assertEquals(Shortcut.ESCAPE, TabletShortcuts.match(Key.Escape, ctrl = false, shift = false, alt = false))
        assertEquals(Shortcut.PREVIOUS_NOTE, TabletShortcuts.match(Key.LeftBracket, ctrl = true, shift = false, alt = false))
        assertEquals(Shortcut.NEXT_NOTE, TabletShortcuts.match(Key.DirectionDown, ctrl = false, shift = false, alt = true))
        assertNull(TabletShortcuts.match(Key.N, ctrl = false, shift = false, alt = false))
        assertNull(TabletShortcuts.match(Key.DirectionDown, ctrl = false, shift = false, alt = false))
    }

    @Test fun paneStateFollowsTheList() {
        val s = TabletPaneState.initial()
        val k = s.filterKey
        // First report of a list auto-selects its first note.
        s.onListShown(k, listOf("a", "b", "c"))
        assertEquals("a", s.selectedNoteId)
        s.openNote("b", false)
        // "b" deleted from the list → the one below it.
        s.onListShown(k, listOf("a", "c"))
        assertEquals("c", s.selectedNoteId)
        // A note from elsewhere (Timeline) stays open even though this list doesn't contain it.
        s.openNote("zzz", false)
        s.onListShown(k, listOf("a", "c", "d"))
        assertEquals("zzz", s.selectedNoteId)
        // Switching folders: the open note isn't there → the folder's first note.
        s.showList(NoteFilter.Folder("work"), "Work")
        s.onListShown(PaneLogic.key(NoteFilter.Folder("work")), listOf("w1", "w2"))
        assertEquals("w1", s.selectedNoteId)
        // Reports for a list that is no longer shown are ignored.
        s.onListShown(k, emptyList())
        assertEquals("w1", s.selectedNoteId)
        s.closeNote("w1")
        assertEquals("w2", s.selectedNoteId)
        s.onListShown(PaneLogic.key(NoteFilter.Folder("work")), listOf("w2"))
        s.fullScreen = true
        s.closeNote("w2")
        assertNull(s.selectedNoteId)
        assertFalse(s.fullScreen)
    }

    @Test fun requestsAreOneShot() {
        val s = TabletPaneState.initial()
        s.searchRequested = true
        assertTrue(s.consumeSearch())
        assertFalse(s.consumeSearch())
    }
}
