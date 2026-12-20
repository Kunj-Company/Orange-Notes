package company.kunj.orangenotes.features.capture

import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.data.SystemFolders
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.newId
import company.kunj.orangenotes.features.attachments.AttachmentImport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Web clipper. The ONLY network use in Orange Notes: fetching a page the user explicitly shared and asked to clip.
 * No cookies, no account, nothing about the user or their notes is sent — a plain GET of the shared URL (and its lead image).
 * Extraction happens on-device ([ArticleExtractor]).
 */
object WebClipper {
    const val TIMEOUT_MS = 10_000
    const val MAX_HTML_BYTES = 3_000_000
    const val MAX_IMAGE_BYTES = 5_000_000
    private const val MAX_REDIRECTS = 5
    private const val USER_AGENT = "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36 (KHTML, like Gecko) Mobile Safari/537.36 OrangeNotes-Clipper"

    private val urlRegex = Regex("https?://[^\\s<>\"']+", RegexOption.IGNORE_CASE)

    /** The URL to offer "Clip Page" for: shared text that is (or contains exactly one) web link. */
    fun clippableUrl(text: String): String? {
        val found = urlRegex.findAll(text).map { it.value.trimEnd('.', ',', ')', ']', '!', '?', ';', ':') }.distinct().toList()
        return found.singleOrNull()
    }

    sealed interface Result {
        data class Saved(val noteId: String, val title: String) : Result
        data class Failed(val message: String) : Result
    }

    /** Fetches [url], extracts the article and saves it as a new note in [folderId]. */
    suspend fun clip(url: String, comment: String = "", folderId: String = SystemFolders.NOTES): Result = withContext(Dispatchers.IO + NonCancellable) {
        val page = runCatching { fetch(url, MAX_HTML_BYTES, accept = "text/html,application/xhtml+xml;q=0.9,*/*;q=0.5") }.getOrNull()
            ?: return@withContext Result.Failed("Couldn't load the page. Check your connection and try again.")
        if (!page.contentType.contains("html", true) && page.contentType.isNotEmpty())
            return@withContext Result.Failed("That link isn't a web page.")
        val doc = Jsoup.parse(ByteArrayInputStream(page.bytes), page.charset, page.finalUrl)
        val article = ArticleExtractor.extract(doc, page.finalUrl)
        val repo = AppGraph.repo
        val note = repo.createNote(folderId, NoteDocument(emptyList()))
        val image = article.leadImage?.let { runCatching { downloadImage(note.id, it) }.getOrNull() }
        repo.saveDocument(note.id, ArticleExtractor.toDocument(article, image?.id, comment))
        Result.Saved(note.id, article.title)
    }

    private suspend fun downloadImage(noteId: String, url: String): AttachmentEntity? {
        val res = fetch(url, MAX_IMAGE_BYTES, accept = "image/*") ?: return null
        if (!res.contentType.startsWith("image/", true) || res.truncated) return null
        val ext = when {
            res.contentType.contains("png", true) -> "png"
            res.contentType.contains("webp", true) -> "webp"
            res.contentType.contains("gif", true) -> "gif"
            else -> "jpg"
        }
        val file = AppGraph.repo.newAttachmentFile(ext)
        file.writeBytes(res.bytes)
        val a = AttachmentEntity(
            newId(), noteId, AttachmentKind.IMAGE, file.name, "", res.contentType.substringBefore(';').trim(), file.length(),
            createdAt = System.currentTimeMillis(),
        )
        AppGraph.repo.saveAttachment(a)
        return AttachmentImport.fillMetadata(a)
    }

    private class Fetched(val bytes: ByteArray, val contentType: String, val charset: String?, val finalUrl: String, val truncated: Boolean)

    /** GET with manual redirects (http and https only), timeouts and a byte cap. */
    private fun fetch(start: String, maxBytes: Int, accept: String): Fetched? {
        var url = URL(start)
        repeat(MAX_REDIRECTS + 1) {
            if (url.protocol != "http" && url.protocol != "https") return null
            val c = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS; readTimeout = TIMEOUT_MS
                instanceFollowRedirects = false
                useCaches = false
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", accept)
                setRequestProperty("Accept-Language", java.util.Locale.getDefault().toLanguageTag() + ",en;q=0.8")
            }
            try {
                val code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location") ?: return null
                    url = URL(url, loc)
                    return@repeat
                }
                if (code !in 200..299) return null
                val len = c.contentLengthLong
                if (len > maxBytes * 2L) return null
                val type = c.contentType.orEmpty()
                val charset = Regex("charset=([\\w-]+)", RegexOption.IGNORE_CASE).find(type)?.groupValues?.get(1)
                val (bytes, truncated) = c.inputStream.use { readCapped(it, maxBytes) }
                return Fetched(bytes, type.substringBefore(';').trim(), charset, url.toString(), truncated)
            } finally {
                c.disconnect()
            }
        }
        return null
    }

    private fun readCapped(input: InputStream, max: Int): Pair<ByteArray, Boolean> {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            if (out.size() + n > max) { out.write(buf, 0, max - out.size()); return out.toByteArray() to true }
            out.write(buf, 0, n)
        }
        return out.toByteArray() to false
    }
}
