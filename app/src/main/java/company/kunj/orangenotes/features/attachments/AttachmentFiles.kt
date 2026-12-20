package company.kunj.orangenotes.features.attachments

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.LruCache
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.data.AttachmentKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** Own FileProvider subclass so the manifest entry can never clash with another feature's provider. */
class OrangeFileProvider : FileProvider()

/** Files leaving the app: content:// URIs, the shared cache folder, share / view / copy / save helpers. */
object AttachmentFiles {
    fun authority(context: Context): String = context.packageName + ".attachments"

    /** cache/shared: temp files handed to other apps (camera captures, exports). Old files are swept on each use. */
    fun sharedDir(context: Context): File {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val cutoff = System.currentTimeMillis() - 24 * 3600_000L
        dir.listFiles()?.forEach { f -> if (f.lastModified() < cutoff) f.deleteRecursively() }
        return dir
    }

    fun newSharedFile(context: Context, name: String): File {
        val dir = File(sharedDir(context), System.currentTimeMillis().toString(36)).apply { mkdirs() }
        return File(dir, AttachmentFormat.sanitize(name))
    }

    fun uriFor(context: Context, file: File, displayName: String? = null): Uri =
        if (displayName.isNullOrBlank()) FileProvider.getUriForFile(context, authority(context), file)
        else FileProvider.getUriForFile(context, authority(context), file, displayName)

    fun file(a: AttachmentEntity): File = AppGraph.repo.attachmentFile(a)
    fun uriFor(context: Context, a: AttachmentEntity): Uri = uriFor(context, file(a), AttachmentFormat.exportName(a))

    fun mime(a: AttachmentEntity): String = a.mimeType.ifBlank {
        android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(AttachmentFormat.extension(a.fileName)) ?: "application/octet-stream"
    }

    fun activity(context: Context): Activity? {
        var c: Context? = context
        while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
        return null
    }

    fun start(context: Context, intent: Intent): Boolean = try {
        if (activity(context) == null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        (activity(context) ?: context).startActivity(intent); true
    } catch (e: ActivityNotFoundException) { false } catch (e: SecurityException) { false }

    fun toast(context: Context, message: String) = Toast.makeText(context.applicationContext, message, Toast.LENGTH_SHORT).show()

    /** System share sheet for one or more files (+ optional text). */
    fun share(context: Context, uris: List<Uri>, mime: String, text: String? = null, subject: String? = null) {
        val send = when {
            uris.isEmpty() -> Intent(Intent.ACTION_SEND).setType("text/plain")
            uris.size == 1 -> Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uris[0])
            else -> Intent(Intent.ACTION_SEND_MULTIPLE).setType(mime).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        if (!text.isNullOrEmpty()) send.putExtra(Intent.EXTRA_TEXT, text)
        if (!subject.isNullOrEmpty()) { send.putExtra(Intent.EXTRA_SUBJECT, subject); send.putExtra(Intent.EXTRA_TITLE, subject) }
        if (uris.isNotEmpty()) {
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = ClipData.newRawUri(subject ?: "", uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        }
        if (!start(context, Intent.createChooser(send, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))) toast(context, "Nothing to share with")
    }

    fun share(context: Context, a: AttachmentEntity) = share(context, listOf(uriFor(context, a)), mime(a), subject = AttachmentFormat.title(a))

    /** Opens a file in whatever app handles its type; falls back to the share sheet. */
    fun openExternally(context: Context, a: AttachmentEntity) {
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uriFor(context, a), mime(a)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (!start(context, view)) { toast(context, "No app can open this file"); share(context, a) }
    }

    fun copyToClipboard(context: Context, a: AttachmentEntity) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        runCatching { cm.setPrimaryClip(ClipData.newUri(context.contentResolver, AttachmentFormat.title(a), uriFor(context, a))) }
    }

    fun copyText(context: Context, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        runCatching { cm.setPrimaryClip(ClipData.newPlainText("", text)) }
    }

    /** Copies a photo / video into the device gallery (Pictures|Movies/Orange Notes). Returns false when it could not. */
    suspend fun saveToGallery(context: Context, source: File, displayName: String, mime: String, video: Boolean): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
            }
            val collection: Uri
            if (Build.VERSION.SDK_INT >= 29) {
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, (if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) + "/Orange Notes")
                values.put(MediaStore.MediaColumns.IS_PENDING, 1)
                collection = if (video) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                collection = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            val uri = resolver.insert(collection, values) ?: return@runCatching false
            val ok = runCatching { resolver.openOutputStream(uri)!!.use { o -> source.inputStream().use { it.copyTo(o) } } }.isSuccess
            if (!ok) { resolver.delete(uri, null, null); return@runCatching false }
            if (Build.VERSION.SDK_INT >= 29) resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            true
        }.getOrDefault(false)
    }

    suspend fun saveToGallery(context: Context, a: AttachmentEntity): Boolean =
        saveToGallery(context, file(a), AttachmentFormat.exportName(a), mime(a), a.kind == AttachmentKind.VIDEO)

    /** Writes the attachment's bytes to a document the user just created with the system "Save to Files" picker. */
    suspend fun copyTo(context: Context, a: AttachmentEntity, target: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching { context.contentResolver.openOutputStream(target)!!.use { o -> file(a).inputStream().use { it.copyTo(o) } } }.isSuccess
    }

    fun queryName(context: Context, uri: Uri): String {
        if (uri.scheme == "file") return uri.lastPathSegment.orEmpty()
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
            }
        }.getOrNull().orEmpty()
    }
}

/** Decoded previews for every attachment kind (image, video frame, PDF page, drawing render), with a small memory cache. */
object AttachmentBitmaps {
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 1024 / 8).toInt().coerceAtLeast(4096)) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
    private val pdfLock = Mutex()

    fun hasPreview(a: AttachmentEntity): Boolean = when (a.kind) {
        AttachmentKind.IMAGE, AttachmentKind.VIDEO, AttachmentKind.SCAN, AttachmentKind.DRAWING -> true
        AttachmentKind.FILE -> AttachmentFormat.isPdf(a)
        AttachmentKind.AUDIO -> false
    }

    private fun key(file: File, maxPx: Int, page: Int) = "${file.name}:${file.length()}:${file.lastModified()}:$maxPx:$page"

    fun cached(a: AttachmentEntity, maxPx: Int, page: Int = 0): Bitmap? = cache.get(key(AttachmentFiles.file(a), maxPx, page))

    /** Longest side at most ~[maxPx]. For PDFs / scans [page] picks the page. Null when there is nothing to show. */
    suspend fun load(a: AttachmentEntity, maxPx: Int, page: Int = 0): Bitmap? {
        if (!hasPreview(a)) return null
        val file = AttachmentFiles.file(a)
        val k = key(file, maxPx, page)
        cache.get(k)?.let { return it }
        val bmp = withContext(Dispatchers.IO) {
            runCatching {
                when {
                    !file.exists() -> null
                    a.kind == AttachmentKind.VIDEO -> videoFrame(file, maxPx)
                    a.kind == AttachmentKind.SCAN || a.kind == AttachmentKind.FILE -> if (AttachmentFormat.isPdf(a)) pdfPage(file, page, maxPx) else decodeImage(file, maxPx)
                    else -> decodeImage(file, maxPx)
                }
            }.getOrNull()
        }
        if (bmp != null) cache.put(k, bmp)
        return bmp
    }

    fun imageSize(file: File): Pair<Int, Int> {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, o)
        val rot = exifRotation(file)
        return if (rot == 90 || rot == 270) o.outHeight to o.outWidth else o.outWidth to o.outHeight
    }

    private fun exifRotation(file: File): Int = runCatching { ExifInterface(file.path).rotationDegrees }.getOrDefault(0)

    fun decodeImage(file: File, maxPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx) sample *= 2
        val bmp = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val rot = exifRotation(file)
        if (rot == 0) return bmp
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rot.toFloat()) }, true)
    }

    private fun videoFrame(file: File, maxPx: Int): Bitmap? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(file.path)
            val frame = (if (Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, maxPx, maxPx) else null) ?: r.getFrameAtTime(0)
            frame?.let { f ->
                val longest = maxOf(f.width, f.height)
                if (longest <= maxPx * 1.5f) f else Bitmap.createScaledBitmap(f, f.width * maxPx / longest, f.height * maxPx / longest, true)
            }
        } finally { runCatching { r.release() } }
    }

    suspend fun pdfPageCount(file: File): Int = pdfLock.withLock {
        withContext(Dispatchers.IO) {
            runCatching {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd -> PdfRenderer(pfd).use { it.pageCount } }
            }.getOrDefault(0)
        }
    }

    private suspend fun pdfPage(file: File, page: Int, maxPx: Int): Bitmap? = pdfLock.withLock {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                if (page !in 0 until renderer.pageCount) return@use null
                renderer.openPage(page).use { p ->
                    val scale = maxPx.toFloat() / maxOf(p.width, p.height)
                    val w = (p.width * scale).toInt().coerceAtLeast(1); val h = (p.height * scale).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    Canvas(bmp).drawColor(Color.WHITE)
                    p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }
        }
    }
}

/** Preview bitmap for an attachment, loaded off the main thread; null while loading or when the kind has no preview. */
@Composable
fun rememberAttachmentBitmap(a: AttachmentEntity?, maxPx: Int, page: Int = 0): State<Bitmap?> {
    val stamp = a?.let { "${it.id}:${it.fileName}:${it.sizeBytes}:${it.width}x${it.height}" }
    val initial = remember(stamp, maxPx, page) { a?.let { AttachmentBitmaps.cached(it, maxPx, page) } }
    return produceState(initialValue = initial, stamp, maxPx, page) {
        value = a?.let { AttachmentBitmaps.load(it, maxPx, page) }
    }
}

/** Importing external content into the note's attachment store, with metadata filled in. */
object AttachmentImport {
    /** Copies [uri] in. kind = null picks IMAGE / VIDEO / AUDIO / FILE from the MIME type. */
    suspend fun import(context: Context, noteId: String, uri: Uri, kind: AttachmentKind? = null, name: String? = null, mime: String? = null): AttachmentEntity? {
        val displayName = name ?: AttachmentFiles.queryName(context, uri)
        val type = mime ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()
            ?: android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(AttachmentFormat.extension(displayName)) ?: ""
        val k = kind ?: AttachmentFormat.kindFor(type, displayName)
        val saved = AppGraph.repo.importAttachment(noteId, k, uri, displayName, type) ?: return null
        return fillMetadata(saved)
    }

    /** Reads width / height / duration / page count from the stored file and persists them. */
    suspend fun fillMetadata(a: AttachmentEntity): AttachmentEntity {
        val file = AttachmentFiles.file(a)
        val updated = withContext(Dispatchers.IO) {
            runCatching {
                when (a.kind) {
                    AttachmentKind.IMAGE, AttachmentKind.DRAWING -> AttachmentBitmaps.imageSize(file).let { (w, h) -> a.copy(width = w.coerceAtLeast(0), height = h.coerceAtLeast(0)) }
                    AttachmentKind.VIDEO, AttachmentKind.AUDIO -> {
                        val r = MediaMetadataRetriever()
                        try {
                            r.setDataSource(file.path)
                            fun num(key: Int) = r.extractMetadata(key)?.toLongOrNull() ?: 0L
                            var w = num(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt()
                            var h = num(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt()
                            val rot = num(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION).toInt()
                            if (rot == 90 || rot == 270) { val t = w; w = h; h = t }
                            a.copy(width = w, height = h, durationMs = num(MediaMetadataRetriever.METADATA_KEY_DURATION))
                        } finally { runCatching { r.release() } }
                    }
                    else -> a
                }
            }.getOrDefault(a)
        }
        val withPages = if (AttachmentFormat.isPdf(updated) && updated.extra.pageCount == null) {
            val n = AttachmentBitmaps.pdfPageCount(file)
            if (n > 0) updated.copy(extraJson = updated.extra.copy(pageCount = n).encode()) else updated
        } else updated
        val final = withPages.copy(sizeBytes = file.length())
        if (final != a) AppGraph.repo.saveAttachment(final)
        return final
    }
}
