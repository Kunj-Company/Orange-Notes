package company.kunj.orangenotes.features.attachments

import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.data.AttachmentKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachmentFormatTest {
    private fun att(kind: AttachmentKind, file: String, name: String = "", mime: String = "", size: Long = 0, duration: Long = 0, extra: String = "") =
        AttachmentEntity("id", "note", kind, file, name, mime, size, durationMs = duration, extraJson = extra, createdAt = 0)

    @Test fun sizes() {
        assertEquals("Zero KB", AttachmentFormat.size(0))
        assertEquals("512 bytes", AttachmentFormat.size(512))
        assertEquals("1 KB", AttachmentFormat.size(1000))
        assertEquals("340 KB", AttachmentFormat.size(340_400))
        assertEquals("1.2 MB", AttachmentFormat.size(1_230_000))
        assertEquals("5 MB", AttachmentFormat.size(5_000_000))
        assertEquals("3.45 GB", AttachmentFormat.size(3_450_000_000))
    }

    @Test fun durations() {
        assertEquals("0:00", AttachmentFormat.duration(0))
        assertEquals("0:07", AttachmentFormat.duration(7_200))
        assertEquals("12:34", AttachmentFormat.duration(754_000))
        assertEquals("1:02:03", AttachmentFormat.duration(3_723_000))
        assertEquals("0:01", AttachmentFormat.duration(600))
        assertEquals("00:07.42", AttachmentFormat.timer(7_420))
        assertEquals("12:00.00", AttachmentFormat.timer(720_000))
    }

    @Test fun kindFromMimeOrExtension() {
        assertEquals(AttachmentKind.IMAGE, AttachmentFormat.kindFor("image/heic"))
        assertEquals(AttachmentKind.VIDEO, AttachmentFormat.kindFor("video/mp4"))
        assertEquals(AttachmentKind.AUDIO, AttachmentFormat.kindFor("audio/mpeg"))
        assertEquals(AttachmentKind.FILE, AttachmentFormat.kindFor("application/pdf", "a.pdf"))
        assertEquals(AttachmentKind.IMAGE, AttachmentFormat.kindFor("", "holiday.JPG"))
        assertEquals(AttachmentKind.AUDIO, AttachmentFormat.kindFor("", "memo.m4a"))
        assertEquals(AttachmentKind.FILE, AttachmentFormat.kindFor("", "archive"))
        assertEquals(AttachmentKind.FILE, AttachmentFormat.kindFor("application/octet-stream", "x.jpg"))
    }

    @Test fun namesAndLabels() {
        assertEquals("New Recording", AttachmentFormat.title(att(AttachmentKind.AUDIO, "u.m4a")))
        assertEquals("New Recording.m4a", AttachmentFormat.exportName(att(AttachmentKind.AUDIO, "u.m4a")))
        assertEquals("report.pdf", AttachmentFormat.exportName(att(AttachmentKind.FILE, "u.pdf", "report.pdf")))
        assertEquals("a-b-c.png", AttachmentFormat.exportName(att(AttachmentKind.IMAGE, "u.png", "a/b:c")))
        assertEquals("Untitled", AttachmentFormat.sanitize(" .. "))
        assertEquals(listOf("a.jpg", "a 2.jpg", "A 3.jpg", "b", "b 2"), AttachmentFormat.unique(listOf("a.jpg", "a.jpg", "A.jpg", "b", "b")))
        assertEquals("PDF Document • 1.2 MB", AttachmentFormat.subtitle(att(AttachmentKind.FILE, "u.pdf", "r.pdf", size = 1_200_000)))
        assertEquals("Audio Recording • 0:42", AttachmentFormat.subtitle(att(AttachmentKind.AUDIO, "u.m4a", duration = 42_000)))
        assertEquals("Scanned Document • 3 pages", AttachmentFormat.subtitle(att(AttachmentKind.SCAN, "u.pdf", extra = AttachmentExtra(pageCount = 3).encode())))
        assertEquals("JPEG Image • 340 KB", AttachmentFormat.subtitle(att(AttachmentKind.IMAGE, "u.jpg", size = 340_000)))
        assertEquals("DOCX Document", AttachmentFormat.typeLabel(att(AttachmentKind.FILE, "u.docx").copy(fileName = "u.docx")).replace("Word Document", "DOCX Document"))
        assertEquals("1 page", AttachmentFormat.pages(1))
        assertTrue(AttachmentFormat.isPdf(att(AttachmentKind.FILE, "u.bin", mime = "application/pdf")))
        assertFalse(AttachmentFormat.isPdf(att(AttachmentKind.FILE, "u.txt")))
    }

    @Test fun categories() {
        assertEquals(BrowserCategory.MEDIA, BrowserCategory.of(AttachmentKind.VIDEO))
        assertEquals(BrowserCategory.RECORDINGS, BrowserCategory.of(AttachmentKind.AUDIO))
        assertTrue(BrowserCategory.DRAWINGS.matches(AttachmentKind.DRAWING))
        assertFalse(BrowserCategory.SCANS.matches(AttachmentKind.FILE))
        assertEquals(listOf("Photos & Videos", "Scans", "Recordings", "Documents", "Drawings"), BrowserCategory.entries.map { it.title })
    }

    @Test fun waveformBuckets() {
        assertEquals(emptyList<Int>(), AttachmentFormat.waveform(emptyList()))
        assertEquals(listOf(50, 100), AttachmentFormat.waveform(listOf(10, 500, 1000, 20), buckets = 2))
        assertEquals(3, AttachmentFormat.waveform(listOf(1, 2, 3), buckets = 80).size)
        assertEquals(listOf(0, 0), AttachmentFormat.waveform(listOf(0, 0, 0, 0), buckets = 2))
    }

    @Test fun extraJsonRoundTripAndTolerance() {
        val e = AttachmentExtra(
            transcript = "hello \"world\"", pageCount = 4, waveform = listOf(1, 50, 100),
            drawing = DrawingData(strokes = listOf(StrokeRecord("pen", 0xFF112233.toInt(), 4.5f, "H4sIAAAA=="), StrokeRecord("marker", 0x66FFCC00, 24f, "AAEC"))),
        )
        assertEquals(e, AttachmentExtra.decode(e.encode()))
        assertEquals(AttachmentExtra(), AttachmentExtra.decode(""))
        assertEquals(AttachmentExtra(), AttachmentExtra.decode("not json"))
        assertEquals(AttachmentExtra(transcript = "x"), AttachmentExtra.decode("{\"transcript\":\"x\",\"futureField\":[1,2]}"))
        assertEquals("{}", AttachmentExtra().encode())
        assertNull(AttachmentExtra.decode("{}").drawing)
        // updating one part keeps the others (transcript arriving after a rename, strokes saved on a drawing)
        val merged = AttachmentExtra.decode(e.encode()).copy(transcript = "new")
        assertEquals(4, merged.pageCount); assertEquals(2, merged.drawing!!.strokes.size)
    }
}
