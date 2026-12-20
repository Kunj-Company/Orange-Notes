package company.kunj.orangenotes.features.attachments

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.features.attachments.drawing.DrawingScreenImpl
import company.kunj.orangenotes.nav.Navigator

/**
 * CONTRACT between the editor and the attachments feature. The editor only calls what is declared here.
 * Signatures must not change; the implementations live in the other files of this package.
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
): AttachmentInserter = rememberInserterState(noteId, onInserted, onTextScanned)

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
) = AttachmentBlockViewImpl(attachmentId, large, nav, modifier, onToggleSize, onDelete)

/** Small square thumbnail used by note rows / gallery tiles / widgets. */
@Composable
fun AttachmentThumbnail(attachmentId: String, modifier: Modifier = Modifier) = AttachmentThumbnailImpl(attachmentId, modifier)

/** Attachments browser ("View Attachments"): segments for Photos & Videos, Scans, Recordings, Documents, Drawings; tap opens the viewer with Show in Note. */
@Composable fun AttachmentsBrowserScreen(nav: Navigator) = AttachmentsBrowserImpl(nav)

/** Full-screen drawing canvas; saves a DRAWING attachment (PNG render + strokes in extraJson). New drawings are appended to the note document. */
@Composable fun DrawingScreen(noteId: String, attachmentId: String, nav: Navigator) = DrawingScreenImpl(noteId, attachmentId, nav)
