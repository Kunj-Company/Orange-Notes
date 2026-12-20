package company.kunj.orangenotes.features.export

import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.features.attachments.AttachmentFiles
import company.kunj.orangenotes.features.attachments.AttachmentFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** One attachment as it appears in an export bundle. */
internal data class ExportedAttachment(val entity: AttachmentEntity, val fileName: String)

internal object ExportPlan {
    const val ATTACHMENTS_DIR = "Attachments"

    /** Unique, human-readable file names for the attachments a document references, in document order. */
    fun attachments(doc: NoteDocument, lookup: (String) -> AttachmentEntity?): List<ExportedAttachment> {
        val entities = doc.blocks.filterIsInstance<AttachmentBlock>().map { it.attachmentId }.distinct().mapNotNull(lookup)
        val names = AttachmentFormat.unique(entities.map { AttachmentFormat.exportName(it) })
        return entities.mapIndexed { i, e -> ExportedAttachment(e, names[i]) }
    }

    /** Markdown whose attachment blocks point into the Attachments/ folder: images, scans-as-images and drawings embedded, the rest linked. */
    fun markdown(doc: NoteDocument, attachments: List<ExportedAttachment>): String {
        val byId = attachments.associateBy { it.entity.id }
        return MarkdownWriter.write(doc) { id ->
            byId[id]?.let { x ->
                val image = x.entity.kind == AttachmentKind.IMAGE || x.entity.kind == AttachmentKind.DRAWING
                AttachmentRef(AttachmentFormat.title(x.entity), ATTACHMENTS_DIR + "/" + x.fileName.replace(" ", "%20"), embed = image)
            } ?: AttachmentRef("Missing attachment", "", embed = false)
        }
    }

    fun fileTitle(title: String): String = AttachmentFormat.sanitize(title.lineSequence().firstOrNull().orEmpty().take(60)).let { if (it == "Untitled") "New Note" else it }
}

internal object ExportActions {
    private suspend fun load(noteId: String): Triple<String, NoteDocument, List<ExportedAttachment>> {
        val repo = AppGraph.repo
        val doc = repo.getDocument(noteId)
        val title = repo.getSummary(noteId)?.title.orEmpty()
        val known = HashMap<String, AttachmentEntity>()
        for (b in doc.blocks) if (b is AttachmentBlock) repo.getAttachment(b.attachmentId)?.let { known[it.id] = it }
        return Triple(title, doc, ExportPlan.attachments(doc) { known[it] })
    }

    suspend fun shareNote(context: Context, noteId: String) {
        val (title, doc, atts) = load(noteId)
        val names = atts.associate { it.entity.id to it.fileName }
        val text = PlainTextWriter.write(doc) { names[it] }
        val present = atts.filter { AttachmentFiles.file(it.entity).exists() }
        val uris = present.map { AttachmentFiles.uriFor(context, AttachmentFiles.file(it.entity), it.fileName) }
        val mimes = present.map { AttachmentFiles.mime(it.entity) }.distinct()
        val mime = when {
            uris.isEmpty() -> "text/plain"
            mimes.size == 1 -> mimes[0]
            mimes.map { it.substringBefore('/') }.distinct().size == 1 -> mimes[0].substringBefore('/') + "/*"
            else -> "*/*"
        }
        withContext(Dispatchers.Main) { AttachmentFiles.share(context, uris, mime, text = text, subject = title.ifBlank { null }) }
    }

    suspend fun exportMarkdown(context: Context, noteId: String) {
        val (title, doc, atts) = load(noteId)
        val name = ExportPlan.fileTitle(title)
        val md = ExportPlan.markdown(doc, atts)
        val present = atts.filter { AttachmentFiles.file(it.entity).exists() }
        val (file, mime) = withContext(Dispatchers.IO) {
            if (present.isEmpty()) {
                AttachmentFiles.newSharedFile(context, "$name.md").also { it.writeText(md) } to "text/markdown"
            } else {
                val zip = AttachmentFiles.newSharedFile(context, "$name.zip")
                ZipOutputStream(FileOutputStream(zip).buffered()).use { z ->
                    z.putNextEntry(ZipEntry("$name.md")); z.write(md.toByteArray()); z.closeEntry()
                    for (a in present) {
                        z.putNextEntry(ZipEntry(ExportPlan.ATTACHMENTS_DIR + "/" + a.fileName))
                        AttachmentFiles.file(a.entity).inputStream().use { it.copyTo(z) }
                        z.closeEntry()
                    }
                }
                zip to "application/zip"
            }
        }
        withContext(Dispatchers.Main) { AttachmentFiles.share(context, listOf(AttachmentFiles.uriFor(context, file)), mime, subject = file.name) }
    }

    /** Writes the PDF into the shared cache and returns it. */
    suspend fun renderPdf(context: Context, noteId: String): File {
        val source = PdfSource.load(noteId)
        return withContext(Dispatchers.Default) {
            val file = AttachmentFiles.newSharedFile(context, ExportPlan.fileTitle(source.title) + ".pdf")
            FileOutputStream(file).use { NotePdfRenderer(source).write(it) }
            file
        }
    }

    suspend fun exportPdf(context: Context, noteId: String) {
        val file = runCatching { renderPdf(context, noteId) }.getOrNull()
        withContext(Dispatchers.Main) {
            if (file == null) AttachmentFiles.toast(context, "Couldn't create the PDF")
            else AttachmentFiles.share(context, listOf(AttachmentFiles.uriFor(context, file)), "application/pdf", subject = file.name)
        }
    }

    suspend fun print(context: Context, noteId: String) {
        val activity = AttachmentFiles.activity(context)
        val manager = activity?.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        if (activity == null || manager == null) { exportPdf(context, noteId); return }
        val source = PdfSource.load(noteId)
        withContext(Dispatchers.Main) {
            runCatching { manager.print(ExportPlan.fileTitle(source.title), NotePrintAdapter(source), PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build()) }
                .onFailure { AttachmentFiles.toast(context, "Printing isn't available") }
        }
    }
}

/** Print adapter that re-lays the note out for the chosen paper size with the same renderer as PDF export. */
internal class NotePrintAdapter(private val source: PdfSource) : PrintDocumentAdapter() {
    private var renderer: NotePdfRenderer? = null

    override fun onLayout(oldAttributes: PrintAttributes?, newAttributes: PrintAttributes, cancellationSignal: CancellationSignal?, callback: LayoutResultCallback, extras: Bundle?) {
        if (cancellationSignal?.isCanceled == true) { callback.onLayoutCancelled(); return }
        try {
            val size = newAttributes.mediaSize ?: PrintAttributes.MediaSize.ISO_A4
            val w = (size.widthMils * 72 / 1000).coerceAtLeast(200)
            val h = (size.heightMils * 72 / 1000).coerceAtLeast(200)
            val r = NotePdfRenderer(source, w, h)
            renderer = r
            val info = PrintDocumentInfo.Builder(ExportPlan.fileTitle(source.title) + ".pdf")
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(r.pageCount).build()
            callback.onLayoutFinished(info, oldAttributes != newAttributes)
        } catch (t: Throwable) { callback.onLayoutFailed(t.message) }
    }

    override fun onWrite(pages: Array<out PageRange>?, destination: ParcelFileDescriptor, cancellationSignal: CancellationSignal?, callback: WriteResultCallback) {
        val r = renderer
        if (r == null) { callback.onWriteFailed("Not laid out"); return }
        if (cancellationSignal?.isCanceled == true) { callback.onWriteCancelled(); return }
        try {
            FileOutputStream(destination.fileDescriptor).use { r.write(it) }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (t: Throwable) { callback.onWriteFailed(t.message) }
    }
}
