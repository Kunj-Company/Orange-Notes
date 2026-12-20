package company.kunj.orangenotes.features.attachments

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.model.newId
import company.kunj.orangenotes.core.ui.OrangeTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

private const val PURPOSE_PHOTO = "PHOTO"
private const val PURPOSE_VIDEO = "VIDEO"
private const val PURPOSE_TEXT = "TEXT"

/** State + logic behind the editor's paperclip menu; the composable below wires it to Activity Result launchers. */
internal class InserterState(
    private val noteId: String,
    private val context: Context,
    private val scope: CoroutineScope,
    private val pendingPath: MutableState<String?>,
    private val pendingPurpose: MutableState<String>,
) : AttachmentInserter {
    var onInserted: (List<AttachmentEntity>) -> Unit = {}
    var onTextScanned: (String) -> Unit = {}
    var showCameraChooser by mutableStateOf(false)
    var showRecorder by mutableStateOf(false)

    var launchPickMedia: () -> Unit = {}
    var launchOpenDocuments: () -> Unit = {}
    var launchTakePicture: (Uri) -> Unit = {}
    var launchCaptureVideo: (Uri) -> Unit = {}
    var launchScanner: (IntentSenderRequest) -> Unit = {}
    var requestCameraPermission: () -> Unit = {}
    var requestMicPermission: () -> Unit = {}

    private fun guarded(what: String, block: () -> Unit) {
        try { block() } catch (e: ActivityNotFoundException) { AttachmentFiles.toast(context, "$what isn't available on this device") } catch (e: SecurityException) { AttachmentFiles.toast(context, "$what isn't allowed") }
    }

    override fun choosePhotoOrVideo() = guarded("The photo picker") { launchPickMedia() }
    override fun takePhotoOrVideo() { showCameraChooser = true }
    override fun attachFile() = guarded("The file picker") { launchOpenDocuments() }
    override fun scanText() = startCapture(PURPOSE_TEXT)

    override fun recordAudio() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) showRecorder = true
        else requestMicPermission()
    }

    fun onMicPermission(granted: Boolean) {
        if (granted) showRecorder = true else AttachmentFiles.toast(context, "Allow microphone access in Settings to record audio")
    }

    /** Camera intents need the CAMERA permission only when the app's manifest declares it; handle both cases. */
    private fun cameraPermissionMissing(): Boolean {
        val declared = runCatching {
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions?.contains(Manifest.permission.CAMERA) == true
        }.getOrDefault(false)
        return declared && ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED
    }

    fun startCapture(purpose: String) {
        pendingPurpose.value = purpose
        if (cameraPermissionMissing()) requestCameraPermission() else capture()
    }

    fun onCameraPermission(granted: Boolean) {
        if (granted) capture() else AttachmentFiles.toast(context, "Allow camera access in Settings to use the camera")
    }

    private fun capture() {
        val video = pendingPurpose.value == PURPOSE_VIDEO
        val file = AttachmentFiles.newSharedFile(context, if (video) "capture.mp4" else "capture.jpg")
        pendingPath.value = file.path
        val uri = AttachmentFiles.uriFor(context, file)
        guarded("The camera") { if (video) launchCaptureVideo(uri) else launchTakePicture(uri) }
    }

    fun onCaptureResult(success: Boolean) {
        val file = pendingPath.value?.let { File(it) } ?: return
        pendingPath.value = null
        val purpose = pendingPurpose.value
        if (!success || !file.exists() || file.length() == 0L) { file.delete(); return }
        scope.launch {
            try {
                when (purpose) {
                    PURPOSE_TEXT -> {
                        val text = recogniseText(file)
                        if (text.isNullOrBlank()) AttachmentFiles.toast(context, "No text found") else onTextScanned(text.trim())
                    }
                    else -> {
                        val video = purpose == PURPOSE_VIDEO
                        val mime = if (video) "video/mp4" else "image/jpeg"
                        val a = AttachmentImport.import(context, noteId, Uri.fromFile(file), if (video) AttachmentKind.VIDEO else AttachmentKind.IMAGE, name = "", mime = mime)
                        if (a == null) AttachmentFiles.toast(context, "Couldn't add the capture") else {
                            onInserted(listOf(a))
                            if (AppGraph.settings.flow.first().savePhotosToGallery) {
                                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                                val ok = AttachmentFiles.saveToGallery(context, file, (if (video) "VID_" else "IMG_") + stamp + (if (video) ".mp4" else ".jpg"), mime, video)
                                if (!ok) AttachmentFiles.toast(context, "Couldn't save a copy to the gallery")
                            }
                        }
                    }
                }
            } finally { withContext(Dispatchers.IO) { file.delete() } }
        }
    }

    private suspend fun recogniseText(file: File): String? = runCatching {
        val image = InputImage.fromFilePath(context, Uri.fromFile(file))
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            suspendCancellableCoroutine<String?> { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { if (cont.isActive) cont.resume(it.text) }
                    .addOnFailureListener { if (cont.isActive) cont.resume(null) }
            }
        } finally { runCatching { recognizer.close() } }
    }.getOrNull()

    fun importPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            val added = uris.mapNotNull { AttachmentImport.import(context, noteId, it) }
            if (added.isNotEmpty()) onInserted(added)
            if (added.size < uris.size) AttachmentFiles.toast(context, if (uris.size == 1) "Couldn't add that item" else "Some items couldn't be added")
        }
    }

    override fun scanDocuments() {
        val activity = AttachmentFiles.activity(context)
        if (activity == null) { scanFallback(); return }
        try {
            val options = GmsDocumentScannerOptions.Builder()
                .setGalleryImportAllowed(true)
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_PDF, GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                .build()
            GmsDocumentScanning.getClient(options).getStartScanIntent(activity)
                .addOnSuccessListener { sender -> runCatching { launchScanner(IntentSenderRequest.Builder(sender).build()) }.onFailure { scanFallback() } }
                .addOnFailureListener { scanFallback() }
        } catch (t: Throwable) { scanFallback() }
    }

    /** No Google Play services / scanner module: take a plain photo instead and say so. */
    private fun scanFallback() {
        AttachmentFiles.toast(context, "Document scanning isn't available on this device. Taking a photo instead.")
        startCapture(PURPOSE_PHOTO)
    }

    fun onScanResult(resultCode: Int, data: Intent?) {
        if (resultCode != Activity.RESULT_OK) return
        val result = runCatching { GmsDocumentScanningResult.fromActivityResultIntent(data) }.getOrNull() ?: return
        scope.launch {
            val pdf = result.pdf
            val pages = result.pages.orEmpty()
            var a: AttachmentEntity? = null
            if (pdf != null) {
                a = AttachmentImport.import(context, noteId, pdf.uri, AttachmentKind.SCAN, name = "Scanned Documents.pdf", mime = "application/pdf")
                    ?.let { it.copy(displayName = "Scanned Documents", extraJson = it.extra.copy(pageCount = pdf.pageCount.takeIf { n -> n > 0 } ?: it.extra.pageCount).encode()) }
            } else if (pages.isNotEmpty()) {
                a = ScanPdf.fromImages(context, noteId, pages.map { it.imageUri })
            }
            if (a == null) { AttachmentFiles.toast(context, "Couldn't save the scan"); return@launch }
            AppGraph.repo.saveAttachment(a)
            onInserted(listOf(a))
        }
    }
}

/** Builds a multi-page PDF from page images when the scanner returned no PDF. */
internal object ScanPdf {
    suspend fun fromImages(context: Context, noteId: String, images: List<Uri>): AttachmentEntity? = withContext(Dispatchers.IO) {
        runCatching {
            val file = AppGraph.repo.newAttachmentFile("pdf")
            val doc = PdfDocument()
            var firstW = 0; var firstH = 0; var count = 0
            try {
                for (uri in images) {
                    val bmp: Bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: continue
                    val scale = 842f / maxOf(bmp.width, bmp.height)
                    val w = (bmp.width * scale).toInt().coerceAtLeast(1); val h = (bmp.height * scale).toInt().coerceAtLeast(1)
                    if (count == 0) { firstW = w; firstH = h }
                    val page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, ++count).create())
                    page.canvas.drawBitmap(bmp, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                    doc.finishPage(page)
                    bmp.recycle()
                }
                if (count == 0) return@runCatching null
                FileOutputStream(file).use { doc.writeTo(it) }
            } finally { doc.close() }
            AttachmentEntity(
                newId(), noteId, AttachmentKind.SCAN, file.name, "Scanned Documents", "application/pdf", file.length(), firstW, firstH,
                extraJson = AttachmentExtra(pageCount = count).encode(), createdAt = System.currentTimeMillis(),
            )
        }.getOrNull()
    }
}

@Composable
internal fun rememberInserterState(noteId: String, onInserted: (List<AttachmentEntity>) -> Unit, onTextScanned: (String) -> Unit): InserterState {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pendingPath = rememberSaveable(noteId) { mutableStateOf<String?>(null) }
    val pendingPurpose = rememberSaveable(noteId) { mutableStateOf(PURPOSE_PHOTO) }
    val state = remember(noteId) { InserterState(noteId, context, scope, pendingPath, pendingPurpose) }
    state.onInserted = onInserted
    state.onTextScanned = onTextScanned

    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { state.importPicked(it) }
    val openDocuments = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { state.importPicked(it) }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { state.onCaptureResult(it) }
    val captureVideo = rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo()) { state.onCaptureResult(it) }
    val scanner = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { state.onScanResult(it.resultCode, it.data) }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { state.onCameraPermission(it) }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { state.onMicPermission(it) }

    state.launchPickMedia = { pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
    state.launchOpenDocuments = { openDocuments.launch(arrayOf("*/*")) }
    state.launchTakePicture = { takePicture.launch(it) }
    state.launchCaptureVideo = { captureVideo.launch(it) }
    state.launchScanner = { scanner.launch(it) }
    state.requestCameraPermission = { cameraPermission.launch(Manifest.permission.CAMERA) }
    state.requestMicPermission = { micPermission.launch(Manifest.permission.RECORD_AUDIO) }

    if (state.showCameraChooser) {
        IosSheet(onDismiss = { state.showCameraChooser = false }) {
            Spacer(Modifier.height(10.dp))
            SheetRow(Icons.Rounded.PhotoCamera, "Take Photo") { state.showCameraChooser = false; state.startCapture(PURPOSE_PHOTO) }
            SheetRow(Icons.Rounded.Videocam, "Record Video") { state.showCameraChooser = false; state.startCapture(PURPOSE_VIDEO) }
            CapsuleButton("Cancel", OrangeTheme.colors.fill, OrangeTheme.colors.label, Modifier.padding(16.dp).fillMaxWidth()) { state.showCameraChooser = false }
        }
    }
    if (state.showRecorder) {
        RecordingSheet(noteId = noteId, onDone = { a -> state.showRecorder = false; if (a != null) state.onInserted(listOf(a)) })
    }
    return state
}
