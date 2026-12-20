package company.kunj.orangenotes.features.versions

import androidx.compose.runtime.Composable
import company.kunj.orangenotes.nav.Navigator

/** CONTRACT for note version history. Signatures are frozen; bodies are stubs until the feature lands. */
object NoteVersions {
    /** Called from OrangeNotesApp.onCreate after AppGraph.init: registers the snapshot NoteChangeListener. */
    fun install() {}
}

/** Version history of one note: list by date, preview with changes highlighted, restore / copy. STUB. */
@Composable fun VersionHistoryScreen(noteId: String, nav: Navigator) {}
