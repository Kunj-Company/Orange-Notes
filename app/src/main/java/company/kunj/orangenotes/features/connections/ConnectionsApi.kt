package company.kunj.orangenotes.features.connections

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import company.kunj.orangenotes.nav.Navigator

/** CONTRACT for backlinks and related notes. Signatures frozen; bodies are stubs until the feature lands. */
object NoteConnections {
    /** Called from OrangeNotesApp.onCreate: registers the link-index NoteChangeListener and backfills the index. */
    fun install() {}
}

/** Shown at the end of a note in the editor: "Linked from" (backlinks + mentions) and "Related Notes". STUB. */
@Composable fun NoteConnectionsFooter(noteId: String, nav: Navigator, modifier: Modifier = Modifier) {}
