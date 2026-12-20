package company.kunj.orangenotes.features.connections

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import company.kunj.orangenotes.nav.Navigator

/** CONTRACT for backlinks and related notes. Signatures frozen. Extra entry points live in Connections.kt. */
object NoteConnections {
    /** Called from OrangeNotesApp.onCreate: registers the link-index NoteChangeListener and backfills the index. */
    fun install() = ConnectionsEngine.install()
}

/** Shown at the end of a note in the editor: "Linked From", "Mentioned In" and "Related Notes". */
@Composable fun NoteConnectionsFooter(noteId: String, nav: Navigator, modifier: Modifier = Modifier) =
    ConnectionsFooterImpl(noteId, nav, modifier)
