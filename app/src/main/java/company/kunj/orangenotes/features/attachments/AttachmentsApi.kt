package company.kunj.orangenotes.features.attachments

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.nav.Navigator

/**
 * CONTRACT between the editor and the attachments feature. The editor only calls what is declared here.
 * Bodies are stubs until the attachments feature lands; signatures must not change.
 */

/** Launchers for everything in the editor's paperclip menu. Each calls onInserted with the saved attachment(s); the editor then inserts AttachmentBlock(s) at the cursor. */
interface AttachmentInserter {
    fun choosePhotoOrVideo()
    fun takePhotoOrVideo()
    fun scanDocuments()
    fun recordAudio()
    fun attachFile()
    /** Scan text with the camera and return it as plain text via onTextScanned. */
    fun scanText()
}

@Composable
fun rememberAttachmentInserter(
    noteId: String,
    onInserted: (List<AttachmentEntity>) -> Unit,
    onTextScanned: (String) -> Unit = {},
): AttachmentInserter = remember(noteId) {
    object : AttachmentInserter {
        override fun choosePhotoOrVideo() {}
        override fun takePhotoOrVideo() {}
        override fun scanDocuments() {}
        override fun recordAudio() {}
        override fun attachFile() {}
        override fun scanText() {}
    }
}

/**
 * Renders one attachment inside the note body. large = inline preview (image, video poster, scan pages, drawing, audio card
 * with play/transcript); small = compact card with icon, name and size. Tapping opens the full-screen viewer (handled inside);
 * drawings call nav.openDrawing. onDelete / onToggleSize are offered from its long-press menu.
 */
@Composable
fun AttachmentBlockView(
    attachmentId: String,
    large: Boolean,
    nav: Navigator,
    modifier: Modifier = Modifier,
    onToggleSize: () -> Unit = {},
    onDelete: () -> Unit = {},
) { Text("[attachment]", modifier) }

/** Small square thumbnail used by note rows / gallery tiles / widgets. */
@Composable
fun AttachmentThumbnail(attachmentId: String, modifier: Modifier = Modifier) {}

/** Attachments browser ("View Attachments"): tabs for Photos & Videos, Scans, Audio, Documents; tap opens the owning note. */
@Composable fun AttachmentsBrowserScreen(nav: Navigator) { Text("Attachments") }

/** Full-screen drawing canvas; saves a DRAWING attachment (PNG render + strokes in extraJson). New drawings are appended to the note document. */
@Composable fun DrawingScreen(noteId: String, attachmentId: String, nav: Navigator) { Text("Drawing") }
