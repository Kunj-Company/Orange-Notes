package company.kunj.orangenotes.features.export

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.DividerBlock
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.Span
import company.kunj.orangenotes.core.model.SpanType
import company.kunj.orangenotes.core.model.TableBlock
import company.kunj.orangenotes.core.model.TableCell
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.features.attachments.AttachmentImport
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExportActionsTest {
    private val app: Application get() = ApplicationProvider.getApplicationContext()

    @Before fun setUp() = runBlocking {
        AppGraph.init(app, inMemory = true); AppGraph.repo.ensureSeeded()
        // FileProvider caches resolved roots statically; Robolectric gives every test a fresh data dir, so drop that cache.
        runCatching {
            val f = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }
            (f.get(null) as MutableMap<*, *>).clear()
        }
        Unit
    }

    /**
     * The export functions hop to Dispatchers.Main to start activities. Under Robolectric the main looper is the (blocked)
     * test thread, so run the body on a worker and pump the looper here until it finishes (bounded, so it can never hang).
     */
    private fun onWorker(block: suspend () -> Unit) {
        val job = CoroutineScope(Dispatchers.Default).async { block() }
        val deadline = System.currentTimeMillis() + 90_000
        while (!job.isCompleted) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
            if (System.currentTimeMillis() > deadline) { job.cancel(); throw AssertionError("export did not finish in time") }
        }
        runBlocking { job.await() }
    }

    private suspend fun noteWithEverything(paragraphs: Int): String {
        val repo = AppGraph.repo
        val note = repo.createNote()
        val png = File(app.cacheDir, "pic.png")
        png.outputStream().use { Bitmap.createBitmap(320, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF3366CC.toInt()) }.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val image = AttachmentImport.import(app, note.id, Uri.fromFile(png), AttachmentKind.IMAGE, name = "Beach.png", mime = "image/png")!!
        val audioFile = repo.newAttachmentFile("m4a").apply { writeBytes(ByteArray(2048)) }
        val audio = AttachmentEntity("aud", note.id, AttachmentKind.AUDIO, audioFile.name, "New Recording", "audio/mp4", 2048, durationMs = 42_000, createdAt = 1)
        repo.saveAttachment(audio)
        val blocks = ArrayList<company.kunj.orangenotes.core.model.Block>()
        blocks += TextBlock(text = "Export me", style = ParagraphStyle.TITLE)
        blocks += TextBlock(text = "Section", style = ParagraphStyle.HEADING)
        blocks += TextBlock(text = "bold and linked", spans = listOf(Span(0, 4, SpanType.BOLD), Span(9, 15, SpanType.LINK, "https://kunj.company")))
        blocks += TextBlock(text = "todo", list = ListKind.CHECK, checked = true)
        blocks += TextBlock(text = "one", list = ListKind.NUMBER); blocks += TextBlock(text = "two", list = ListKind.NUMBER, indent = 1)
        blocks += TextBlock(text = "quoted", quote = true)
        blocks += TextBlock(text = "val x = 1", style = ParagraphStyle.MONOSPACED)
        blocks += TableBlock(rows = listOf(listOf(TableCell("a"), TableCell("b")), listOf(TableCell("1"), TableCell("2"))))
        blocks += DividerBlock()
        blocks += AttachmentBlock(attachmentId = image.id)
        blocks += AttachmentBlock(attachmentId = audio.id, large = false)
        repeat(paragraphs) { blocks += TextBlock(text = "Paragraph $it. " + "Lorem ipsum dolor sit amet, consectetur adipiscing elit. ".repeat(4)) }
        repo.saveDocument(note.id, NoteDocument(blocks))
        assertEquals(320, image.width); assertEquals(200, image.height)
        return note.id
    }

    private fun pdfDocumentWorks(): Boolean = runCatching {
        val d = android.graphics.pdf.PdfDocument()
        try { d.finishPage(d.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(10, 10, 1).create())) } finally { d.close() }
    }.isSuccess

    private fun sharedIntent(): Intent {
        val chooser = shadowOf(app).nextStartedActivity
        assertNotNull("share sheet started", chooser)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION")
        return chooser.getParcelableExtra(Intent.EXTRA_INTENT)!!
    }

    @Suppress("DEPRECATION")
    private fun stream(i: Intent): Uri = i.getParcelableExtra(Intent.EXTRA_STREAM)!!

    @Test fun pdfIsPaginatedAndShared() = onWorker {
        val id = noteWithEverything(paragraphs = 60)
        val source = PdfSource.load(id)
        assertEquals("Export me", source.title)
        assertEquals(1, source.bitmaps.size)                       // large image loaded, small audio card has none
        val renderer = NotePdfRenderer(source)
        assertTrue("several pages, got ${renderer.pageCount}", renderer.pageCount >= 3)
        // a narrower page needs more pages (print re-layout)
        assertTrue(NotePdfRenderer(source, 300, 420).pageCount > renderer.pageCount)

        // every page draws on a plain canvas (same code path as PdfDocument / print pages) and leaves ink on it
        for (page in 0 until renderer.pageCount) {
            val bmp = Bitmap.createBitmap(PdfLayout.A4_WIDTH, PdfLayout.A4_HEIGHT, Bitmap.Config.ARGB_8888)
            renderer.drawPage(android.graphics.Canvas(bmp), page)
            val pixels = IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
            assertTrue("page $page has content", pixels.any { it != 0xFFFFFFFF.toInt() })
            assertEquals("margin stays white", 0xFFFFFFFF.toInt(), bmp.getPixel(5, 5))
        }

        assumeTrue("android.graphics.pdf.PdfDocument has no native backing in this JVM", pdfDocumentWorks())
        val file = ExportActions.renderPdf(app, id)
        assertEquals("Export me.pdf", file.name)
        assertEquals("%PDF", file.inputStream().use { s -> ByteArray(4).also { s.read(it) }.toString(Charsets.US_ASCII) })

        NoteExport.exportPdf(app, id)
        val send = sharedIntent()
        assertEquals(Intent.ACTION_SEND, send.action); assertEquals("application/pdf", send.type)
        assertEquals("company.kunj.orangenotes.attachments", stream(send).authority)
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        app.contentResolver.openInputStream(stream(send))!!.use { assertTrue(it.read() >= 0) }
    }

    @Test fun markdownExportZipsAttachments() = onWorker {
        val id = noteWithEverything(paragraphs = 1)
        NoteExport.exportMarkdownFile(app, id)
        val send = sharedIntent()
        assertEquals("application/zip", send.type)
        val entries = HashMap<String, String>()
        ZipInputStream(app.contentResolver.openInputStream(stream(send))!!).use { z ->
            while (true) { val e = z.nextEntry ?: break; entries[e.name] = if (e.name.endsWith(".md")) z.readBytes().toString(Charsets.UTF_8) else "" }
        }
        assertEquals(setOf("Export me.md", "Attachments/Beach.png", "Attachments/New Recording.m4a"), entries.keys)
        val md = entries["Export me.md"]!!
        assertTrue(md, md.startsWith("# Export me\n\n## Section\n\n**bold** and [linked](https://kunj.company)\n\n- [x] todo\n1. one\n    1. two\n\n> quoted\n\n```\nval x = 1\n```"))
        assertTrue(md, md.contains("![Beach.png](Attachments/Beach.png)\n\n[New Recording](Attachments/New%20Recording.m4a)"))
    }

    @Test fun markdownWithoutAttachmentsIsAPlainFile() = onWorker {
        val note = AppGraph.repo.createNote()
        AppGraph.repo.saveDocument(note.id, NoteDocument(listOf(TextBlock(text = "Just text", style = ParagraphStyle.TITLE), TextBlock(text = "body"))))
        NoteExport.exportMarkdownFile(app, note.id)
        val send = sharedIntent()
        assertEquals("text/markdown", send.type)
        assertEquals("# Just text\n\nbody", app.contentResolver.openInputStream(stream(send))!!.use { it.readBytes().toString(Charsets.UTF_8) })
    }

    @Test fun shareNoteSendsTextAndAttachments() = onWorker {
        val id = noteWithEverything(paragraphs = 0)
        NoteExport.shareNote(app, id)
        val send = sharedIntent()
        assertEquals(Intent.ACTION_SEND_MULTIPLE, send.action); assertEquals("*/*", send.type)
        @Suppress("DEPRECATION")
        assertEquals(2, send.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)!!.size)
        val text = send.getStringExtra(Intent.EXTRA_TEXT)!!
        assertTrue(text, text.startsWith("Export me\nSection\nbold and linked\n☑ todo\n1. one\n\t1. two\nquoted\nval x = 1\na\tb\n1\t2\n———\n[Beach.png]\n[New Recording.m4a]"))
        assertEquals("Export me", send.getStringExtra(Intent.EXTRA_SUBJECT))
    }

    @Test fun printWithoutAnActivityFallsBackToPdfShare() = onWorker {
        assumeTrue(pdfDocumentWorks())
        val id = noteWithEverything(paragraphs = 0)
        NoteExport.print(app, id)
        assertEquals("application/pdf", sharedIntent().type)
    }
}
