package company.kunj.orangenotes.features.attachments

import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.data.AttachmentKind
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale

/** One saved ink stroke: brush parameters plus the ink-storage (gzip proto) encoding of its inputs, base64. */
@Serializable
data class StrokeRecord(val tool: String, val color: Int, val size: Float, val inputs: String)

@Serializable
data class DrawingData(val v: Int = 1, val strokes: List<StrokeRecord> = emptyList())

/** What the attachments feature keeps in AttachmentEntity.extraJson. */
@Serializable
data class AttachmentExtra(
    /** Audio: on-device transcript ("" = tried, nothing recognised; null = not transcribed). */
    val transcript: String? = null,
    /** Scans / PDFs. */
    val pageCount: Int? = null,
    /** Audio: ~80 amplitude samples, 0..100, for the waveform. */
    val waveform: List<Int>? = null,
    /** Drawings: editable strokes. */
    val drawing: DrawingData? = null,
    /** Images / scans: on-device OCR text (features/capture OcrIndexer). "" = processed, no text found; null = not yet. */
    val ocrText: String? = null,
) {
    fun encode(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false; explicitNulls = false }
        fun decode(s: String?): AttachmentExtra =
            if (s.isNullOrBlank()) AttachmentExtra() else runCatching { json.decodeFromString(serializer(), s) }.getOrElse { AttachmentExtra() }
    }
}

val AttachmentEntity.extra: AttachmentExtra get() = AttachmentExtra.decode(extraJson)

enum class BrowserCategory(val title: String) {
    MEDIA("Photos & Videos"), SCANS("Scans"), RECORDINGS("Recordings"), DOCUMENTS("Documents"), DRAWINGS("Drawings");

    fun matches(kind: AttachmentKind): Boolean = of(kind) == this

    companion object {
        fun of(kind: AttachmentKind): BrowserCategory = when (kind) {
            AttachmentKind.IMAGE, AttachmentKind.VIDEO -> MEDIA
            AttachmentKind.SCAN -> SCANS
            AttachmentKind.AUDIO -> RECORDINGS
            AttachmentKind.FILE -> DOCUMENTS
            AttachmentKind.DRAWING -> DRAWINGS
        }
    }
}

/** Pure formatting / naming helpers (unit-tested). */
object AttachmentFormat {
    /** iOS-style byte counts: "Zero KB", "512 bytes", "340 KB", "1.2 MB", "3.45 GB" (decimal units, as Files does). */
    fun size(bytes: Long): String = when {
        bytes <= 0 -> "Zero KB"
        bytes < 1000 -> "$bytes bytes"
        bytes < 1_000_000 -> "${Math.round(bytes / 1000.0).coerceAtLeast(1)} KB"
        bytes < 1_000_000_000 -> trimZero(String.format(Locale.US, "%.1f", bytes / 1_000_000.0)) + " MB"
        else -> trimZero(String.format(Locale.US, "%.2f", bytes / 1_000_000_000.0)) + " GB"
    }

    private fun trimZero(s: String) = if (s.contains('.')) s.trimEnd('0').trimEnd('.') else s

    /** "0:07", "12:34", "1:02:03". */
    fun duration(ms: Long): String {
        val total = (ms.coerceAtLeast(0) + 500) / 1000
        val h = total / 3600; val m = (total % 3600) / 60; val s = total % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%d:%02d", m, s)
    }

    /** Recording timer with hundredths, as on the iOS recording sheet: "00:07.42". */
    fun timer(ms: Long): String {
        val t = ms.coerceAtLeast(0)
        return String.format(Locale.US, "%02d:%02d.%02d", t / 60000, (t / 1000) % 60, (t / 10) % 100)
    }

    fun extension(name: String): String = name.substringAfterLast('.', "").lowercase(Locale.US).takeIf { it.length in 1..8 && it.all { c -> c.isLetterOrDigit() } } ?: ""

    fun kindFor(mime: String, name: String = ""): AttachmentKind {
        val m = mime.lowercase(Locale.US)
        val ext = extension(name)
        return when {
            m.startsWith("image/") || (m.isBlank() && ext in setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "bmp")) -> AttachmentKind.IMAGE
            m.startsWith("video/") || (m.isBlank() && ext in setOf("mp4", "mov", "m4v", "mkv", "webm", "3gp")) -> AttachmentKind.VIDEO
            m.startsWith("audio/") || (m.isBlank() && ext in setOf("m4a", "mp3", "wav", "aac", "ogg", "flac", "opus")) -> AttachmentKind.AUDIO
            else -> AttachmentKind.FILE
        }
    }

    fun isPdf(a: AttachmentEntity): Boolean = a.mimeType.equals("application/pdf", true) || extension(a.fileName) == "pdf"

    /** Name shown on cards and in the viewer. */
    fun title(a: AttachmentEntity): String = a.displayName.ifBlank {
        when (a.kind) {
            AttachmentKind.IMAGE -> "Photo"
            AttachmentKind.VIDEO -> "Video"
            AttachmentKind.AUDIO -> "New Recording"
            AttachmentKind.SCAN -> "Scanned Documents"
            AttachmentKind.DRAWING -> "Drawing"
            AttachmentKind.FILE -> "Document"
        }
    }

    /** File name used when the attachment leaves the app (share, save, export): display name + the stored extension. */
    fun exportName(a: AttachmentEntity): String {
        val ext = extension(a.fileName)
        val base = sanitize(title(a))
        return if (ext.isEmpty() || extension(base) == ext) base else "$base.$ext"
    }

    fun sanitize(name: String): String =
        name.map { if (it in "/\\:*?\"<>|" || it.code < 32) '-' else it }.joinToString("").trim().trim('.').take(120).ifBlank { "Untitled" }

    /** Makes [names] unique, keeping extensions: a.jpg, a.jpg -> a.jpg, a 2.jpg. */
    fun unique(names: List<String>): List<String> {
        val seen = HashSet<String>()
        return names.map { n ->
            var candidate = n; var k = 2
            while (!seen.add(candidate.lowercase(Locale.US))) {
                val dot = n.lastIndexOf('.')
                candidate = if (dot > 0) n.substring(0, dot) + " " + k + n.substring(dot) else "$n $k"
                k++
            }
            candidate
        }
    }

    fun typeLabel(a: AttachmentEntity): String {
        val ext = extension(a.fileName).ifEmpty { extension(a.displayName) }
        return when (a.kind) {
            AttachmentKind.IMAGE -> when (ext) { "jpg", "jpeg" -> "JPEG Image"; "" -> "Image"; else -> ext.uppercase(Locale.US) + " Image" }
            AttachmentKind.VIDEO -> when (ext) { "mov" -> "QuickTime Movie"; "mp4", "m4v" -> "MPEG-4 Movie"; else -> "Video" }
            AttachmentKind.AUDIO -> "Audio Recording"
            AttachmentKind.SCAN -> "Scanned Document"
            AttachmentKind.DRAWING -> "Drawing"
            AttachmentKind.FILE -> when (ext) {
                "pdf" -> "PDF Document"
                "txt" -> "Plain Text"
                "md" -> "Markdown"
                "zip" -> "ZIP Archive"
                "doc", "docx" -> "Word Document"
                "xls", "xlsx" -> "Spreadsheet"
                "ppt", "pptx" -> "Presentation"
                "" -> "Document"
                else -> ext.uppercase(Locale.US) + " Document"
            }
        }
    }

    /** Second line of the small card: "PDF Document • 1.2 MB", "Audio Recording • 0:42", "Scanned Document • 3 pages". */
    fun subtitle(a: AttachmentEntity): String {
        val detail = when {
            a.kind == AttachmentKind.AUDIO || a.kind == AttachmentKind.VIDEO -> if (a.durationMs > 0) duration(a.durationMs) else size(a.sizeBytes)
            a.kind == AttachmentKind.SCAN -> a.extra.pageCount?.let { pages(it) } ?: size(a.sizeBytes)
            else -> size(a.sizeBytes)
        }
        return typeLabel(a) + " • " + detail
    }

    fun pages(n: Int): String = if (n == 1) "1 page" else "$n pages"

    /** Reduces raw amplitudes to [buckets] values in 0..100 (peak per bucket, normalised to the loudest). */
    fun waveform(samples: List<Int>, buckets: Int = 80): List<Int> {
        if (samples.isEmpty() || buckets <= 0) return emptyList()
        val n = minOf(buckets, samples.size)
        val peaks = IntArray(n)
        for (i in samples.indices) { val b = (i.toLong() * n / samples.size).toInt(); if (samples[i] > peaks[b]) peaks[b] = samples[i] }
        val max = peaks.max().coerceAtLeast(1)
        return peaks.map { (it * 100L / max).toInt().coerceIn(0, 100) }
    }
}
