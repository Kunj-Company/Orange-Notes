package company.kunj.orangenotes.features.export

import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.features.export.PdfLayout.Measured
import company.kunj.orangenotes.features.export.PdfLayout.Placement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfLayoutTest {
    @Test fun everythingFitsOnOnePage() {
        val p = PdfLayout.paginate(listOf(Measured(100f), Measured(50f, spaceBefore = 10f)), 700f)
        assertEquals(listOf(Placement(0, 0, 0f, 0f, 100f), Placement(1, 0, 110f, 0f, 50f)), p)
        assertEquals(1, PdfLayout.pageCount(p))
    }

    @Test fun unbreakableItemMovesToNextPage() {
        val p = PdfLayout.paginate(listOf(Measured(600f), Measured(200f)), 700f)
        assertEquals(Placement(1, 1, 0f, 0f, 200f), p[1])
        assertEquals(2, PdfLayout.pageCount(p))
    }

    @Test fun textSplitsAtLineBreaks() {
        val lines = (1..9).map { it * 100f }                       // ten 100pt lines
        val p = PdfLayout.paginate(listOf(Measured(350f), Measured(1000f, lines)), 700f)
        assertEquals(listOf(Placement(0, 0, 0f, 0f, 350f), Placement(1, 0, 350f, 0f, 300f), Placement(1, 1, 0f, 300f, 1000f)), p)
        // every slice is contiguous and inside the page
        assertTrue(p.all { it.y + (it.to - it.from) <= 700.01f })
    }

    @Test fun spaceBeforeIsDroppedAtTopOfPage() {
        val p = PdfLayout.paginate(listOf(Measured(690f), Measured(100f, spaceBefore = 20f)), 700f)
        assertEquals(Placement(1, 1, 0f, 0f, 100f), p[1])
    }

    @Test fun headingIsNotStrandedAtPageBottom() {
        val p = PdfLayout.paginate(listOf(Measured(650f), Measured(30f, keepWithNext = true), Measured(200f, listOf(100f))), 700f)
        assertEquals(1, p[1].page)
        assertEquals(1, p[2].page)
    }

    @Test fun oversizedItemIsHardCut() {
        val p = PdfLayout.paginate(listOf(Measured(1500f)), 700f)
        assertEquals(listOf(Placement(0, 0, 0f, 0f, 700f), Placement(0, 1, 0f, 700f, 1400f), Placement(0, 2, 0f, 1400f, 1500f)), p)
    }

    @Test fun fitKeepsAspectAndNeverUpscales() {
        assertEquals(500f to 250f, PdfLayout.fit(2000f, 1000f, 500f, 600f))
        assertEquals(300f to 600f, PdfLayout.fit(1000f, 2000f, 500f, 600f))
        assertEquals(100f to 50f, PdfLayout.fit(100f, 50f, 500f, 600f))
        assertEquals(4, PdfLayout.columnWidths(4, 400f).size)
    }

    private fun att(id: String, kind: AttachmentKind, file: String, name: String) = AttachmentEntity(id, "n", kind, file, name, createdAt = 0)

    @Test fun exportPlanNamesAndMarkdown() {
        val known = listOf(att("a", AttachmentKind.IMAGE, "u1.jpg", "Beach"), att("b", AttachmentKind.IMAGE, "u2.jpg", "Beach.jpg"), att("c", AttachmentKind.SCAN, "u3.pdf", ""), att("d", AttachmentKind.DRAWING, "u4.png", "Drawing"))
            .associateBy { it.id }
        val doc = NoteDocument(listOf(TextBlock(text = "T"), AttachmentBlock(attachmentId = "a"), AttachmentBlock(attachmentId = "b"), AttachmentBlock(attachmentId = "c"), AttachmentBlock(attachmentId = "d"), AttachmentBlock(attachmentId = "gone")))
        val plan = ExportPlan.attachments(doc) { known[it] }
        assertEquals(listOf("Beach.jpg", "Beach 2.jpg", "Scanned Documents.pdf", "Drawing.png"), plan.map { it.fileName })
        val md = ExportPlan.markdown(doc, plan)
        assertEquals(
            "T\n\n![Beach](Attachments/Beach.jpg)\n\n![Beach.jpg](Attachments/Beach%202.jpg)\n\n[Scanned Documents](Attachments/Scanned%20Documents.pdf)\n\n![Drawing](Attachments/Drawing.png)\n\n[Missing attachment](<>)",
            md,
        )
        assertEquals("New Note", ExportPlan.fileTitle(""))
        assertEquals("a-b- c", ExportPlan.fileTitle("a/b: c\nsecond line"))
    }
}
