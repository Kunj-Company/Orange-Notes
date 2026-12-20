package company.kunj.orangenotes.features.capture

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.data.NoteChangeListener
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.features.attachments.AttachmentBitmaps
import company.kunj.orangenotes.features.attachments.AttachmentFormat
import company.kunj.orangenotes.features.attachments.extra
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume

/** Pure decisions of the OCR queue (unit-tested). */
object OcrPolicy {
    const val MAX_PDF_PAGES = 30
    const val MAX_TEXT = 20_000

    fun wants(a: AttachmentEntity): Boolean =
        !a.deleted && (a.kind == AttachmentKind.IMAGE || a.kind == AttachmentKind.SCAN) && a.extra.ocrText == null

    /** Joins per-page text, tidies whitespace, caps the size kept in extraJson. */
    fun clean(pages: List<String>): String =
        pages.map { p -> p.lines().joinToString("\n") { it.trim() }.replace(Regex("\n{3,}"), "\n\n").trim() }
            .filter { it.isNotEmpty() }.joinToString("\n\n").take(MAX_TEXT)
}

/**
 * Background, on-device OCR (ML Kit text recognition, bundled Latin model) of image and scan attachments. Recognised text
 * is stored as AttachmentExtra.ocrText and the note is re-saved so NotesRepository folds it into the searchable text.
 * Locked notes are skipped. Nothing leaves the device.
 */
internal object OcrIndexer {
    private const val TAG = "OcrIndexer"
    private val queue = Channel<String>(Channel.UNLIMITED) // note ids
    @Volatile private var started = false

    val listener = object : NoteChangeListener {
        override suspend fun afterSave(noteId: String, doc: NoteDocument, locked: Boolean) {
            if (!locked) queue.trySend(noteId)
        }
    }

    fun start() {
        if (started) return
        started = true
        AppGraph.repo.listeners += listener
        AppGraph.appScope.launch {
            for (noteId in queue) runCatching { processNote(noteId) }.onFailure { Log.w(TAG, "OCR failed for a note", it) }
        }
        // Backfill attachments that were added before OCR existed (or while the app was killed mid-way).
        AppGraph.appScope.launch {
            delay(8_000)
            val pending = runCatching { AppGraph.db.attachments().all() }.getOrDefault(emptyList()).filter(OcrPolicy::wants)
            pending.map { it.noteId }.distinct().forEach { queue.trySend(it) }
        }
    }

    fun enqueue(noteId: String) { queue.trySend(noteId) }

    private suspend fun processNote(noteId: String) {
        val repo = AppGraph.repo
        val note = repo.getNote(noteId) ?: return
        if (note.locked || note.deletedAt != null) return
        val todo = AppGraph.db.attachments().forNote(noteId).filter(OcrPolicy::wants)
        if (todo.isEmpty()) return
        var foundText = false
        for (a in todo) {
            val text = recognise(a) ?: continue // engine unavailable: try again next time
            val current = repo.getAttachment(a.id) ?: continue
            repo.saveAttachment(current.copy(extraJson = current.extra.copy(ocrText = text).encode()))
            if (text.isNotEmpty()) foundText = true
        }
        if (!foundText) return
        // Re-save (without touching the edit date) so the text becomes searchable; skip if the note got locked meanwhile.
        val fresh = repo.getNote(noteId) ?: return
        if (fresh.locked || fresh.deletedAt != null) return
        repo.saveDocument(noteId, repo.getDocument(noteId), touch = false)
    }

    /** Recognised text ("" = none), or null when recognition could not run. */
    suspend fun recognise(a: AttachmentEntity): String? {
        val file = repo().attachmentFile(a)
        if (!file.exists()) return ""
        val pages: List<Bitmap> = withContext(Dispatchers.IO) {
            runCatching {
                if (AttachmentFormat.isPdf(a)) renderPdf(file) else listOfNotNull(AttachmentBitmaps.decodeImage(file, 2048))
            }.getOrDefault(emptyList())
        }
        if (pages.isEmpty()) return ""
        val texts = ArrayList<String>()
        for (p in pages) {
            val t = recogniseBitmap(p) ?: return null
            texts += t
        }
        return OcrPolicy.clean(texts)
    }

    private fun repo() = AppGraph.repo

    private fun renderPdf(file: File): List<Bitmap> =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { r ->
                (0 until minOf(r.pageCount, OcrPolicy.MAX_PDF_PAGES)).map { i ->
                    r.openPage(i).use { page ->
                        val scale = 2000f / maxOf(page.width, page.height)
                        val bmp = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1), (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    }
                }
            }
        }

    private suspend fun recogniseBitmap(bmp: Bitmap): String? = withContext(Dispatchers.Main) {
        val client = runCatching { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }.getOrNull() ?: return@withContext null
        try {
            withTimeoutOrNull(60_000) {
                suspendCancellableCoroutine<String?> { cont ->
                    runCatching {
                        client.process(InputImage.fromBitmap(bmp, 0))
                            .addOnSuccessListener { if (cont.isActive) cont.resume(it.text) }
                            .addOnFailureListener { if (cont.isActive) cont.resume(null) }
                    }.onFailure { if (cont.isActive) cont.resume(null) }
                }
            }
        } finally { runCatching { client.close() } }
    }
}
