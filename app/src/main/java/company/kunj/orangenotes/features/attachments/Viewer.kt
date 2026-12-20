package company.kunj.orangenotes.features.attachments

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Subject
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.ui.GlassCapsule
import company.kunj.orangenotes.core.ui.GlassCapsuleItem
import company.kunj.orangenotes.core.ui.GlassIconButton
import company.kunj.orangenotes.core.ui.GlassSurface
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import kotlinx.coroutines.flow.first
import java.text.DateFormat
import java.util.Date

private fun isMedia(a: AttachmentEntity) = a.kind == AttachmentKind.IMAGE || a.kind == AttachmentKind.VIDEO

/** Viewer opened from inside a note: photos and videos page across all of the note's media. */
@Composable
internal fun NoteAttachmentViewer(start: AttachmentEntity, onDismiss: () -> Unit) {
    val items by produceState<List<AttachmentEntity>?>(initialValue = if (isMedia(start)) null else listOf(start), start.id) {
        if (isMedia(start)) {
            val media = runCatching { AppGraph.repo.observeAttachmentsForNote(start.noteId).first() }.getOrDefault(emptyList()).filter(::isMedia).sortedBy { it.createdAt }
            value = if (media.any { it.id == start.id }) media else listOf(start)
        }
    }
    items?.let { AttachmentViewer(it, start.id, onDismiss) }
}

/** Full-screen viewer: zoomable image pager, video player, PDF / scan pages, audio player with transcript, file card. */
@Composable
internal fun AttachmentViewer(items: List<AttachmentEntity>, startId: String, onDismiss: () -> Unit, onShowInNote: ((AttachmentEntity) -> Unit)? = null) {
    if (items.isEmpty()) { LaunchedEffect(Unit) { onDismiss() }; return }
    val c = OrangeTheme.colors
    val pager = rememberPagerState(initialPage = items.indexOfFirst { it.id == startId }.coerceAtLeast(0)) { items.size }
    val snapshot = items[pager.currentPage.coerceIn(items.indices)]
    val live by remember(snapshot.id) { AppGraph.repo.observeAttachment(snapshot.id) }.collectAsStateWithLifecycle(initialValue = snapshot)
    val current = live ?: snapshot
    val immersive = current.kind == AttachmentKind.IMAGE || current.kind == AttachmentKind.VIDEO || current.kind == AttachmentKind.DRAWING
    var zoomed by remember { mutableStateOf(false) }
    var chrome by remember { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var showingText by remember { mutableStateOf(false) } // OCR text (features/capture)
    val ocrContext = LocalContext.current
    val actions = rememberAttachmentActions(current)

    FullScreenDialog(onDismiss) {
        Box(Modifier.fillMaxSize().background(if (immersive) Color.Black else c.groupedBackground)) {
            HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoomed && items.size > 1, key = { items[it].id }) { page ->
                val a = items[page]
                when {
                    a.kind == AttachmentKind.IMAGE || a.kind == AttachmentKind.DRAWING -> {
                        val bmp by rememberAttachmentBitmap(a, 2560)
                        ZoomableBitmap(bmp, if (a.kind == AttachmentKind.DRAWING) Color.White else Color.Transparent, onZoomChanged = { zoomed = it }, onTap = { chrome = !chrome })
                    }
                    a.kind == AttachmentKind.VIDEO -> VideoPage(a, active = pager.currentPage == page)
                    a.kind == AttachmentKind.AUDIO -> AudioDetail(if (a.id == current.id) current else a, actions)
                    AttachmentFormat.isPdf(a) -> PdfPages(a, onZoomChanged = { zoomed = it })
                    else -> FilePage(a)
                }
            }

            if (chrome || !immersive) {
                Row(Modifier.align(Alignment.TopCenter).statusBarsPadding().fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassIconButton(Icons.Rounded.Close, "Close", onClick = onDismiss)
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        val tint = if (immersive) Color.White else c.label
                        Text(AttachmentFormat.title(current), style = OrangeType.headline, color = tint, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                        if (items.size > 1) Text("${pager.currentPage + 1} of ${items.size}", style = OrangeType.caption, color = tint.copy(alpha = 0.7f))
                    }
                    Box {
                        GlassCapsule {
                            GlassCapsuleItem(Icons.Rounded.IosShare, "Share", onClick = { actions.share(current) })
                            GlassCapsuleItem(Icons.Rounded.MoreHoriz, "More", onClick = { menu = true })
                        }
                        val entries = ArrayList<IosMenuItem>()
                        if (onShowInNote != null) entries += IosMenuItem("Show in Note", Icons.AutoMirrored.Rounded.Notes) { onShowInNote(current) }
                        entries += IosMenuItem("Copy", Icons.Rounded.ContentCopy) { actions.copy(current) }
                        entries += IosMenuItem(actions.saveLabel(current), Icons.Rounded.SaveAlt) { actions.save(current) }
                        if (current.kind == AttachmentKind.AUDIO && !current.extra.transcript.isNullOrBlank()) entries += IosMenuItem("Copy Transcript", Icons.Rounded.Subject) { actions.copyTranscript(current) }
                        current.extra.ocrText?.takeIf { it.isNotBlank() }?.let { ocr ->
                            entries += IosMenuItem("Show Text", Icons.Rounded.Subject) { showingText = true }
                            entries += IosMenuItem("Copy Text", Icons.Rounded.ContentCopy) { AttachmentFiles.copyText(ocrContext, ocr); AttachmentFiles.toast(ocrContext, "Text copied") }
                        }
                        if (canRename(current)) entries += IosMenuItem("Rename", Icons.Rounded.Edit) { renaming = true }
                        IosMenu(menu, { menu = false }, entries, alignment = Alignment.TopEnd, offset = androidx.compose.ui.unit.IntOffset(0, 130), origin = TransformOrigin(0.9f, 0f))
                    }
                }
                if (onShowInNote != null) {
                    GlassSurface(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp).height(48.dp), CircleShape) {
                        Row(Modifier.clickable { onShowInNote(current) }.padding(horizontal = 20.dp).height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.AutoMirrored.Rounded.Notes, null, tint = c.accent, modifier = Modifier.size(20.dp))
                            Text("Show in Note", style = OrangeType.headline, color = c.label, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        }
        if (renaming) RenameAlert(current) { renaming = false }
        if (showingText) current.extra.ocrText?.let { company.kunj.orangenotes.features.capture.RecognizedTextSheet(it) { showingText = false } }
    }
}

/** Pinch / double-tap zoom and pan. Single-finger drags pass through to the pager while not zoomed. */
@Composable
internal fun ZoomableBitmap(bmp: Bitmap?, backdrop: Color, onZoomChanged: (Boolean) -> Unit, onTap: () -> Unit = {}) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    fun apply(newScale: Float, pan: Offset, w: Int, h: Int) {
        val s = newScale.coerceIn(1f, 6f)
        val maxX = w * (s - 1) / 2; val maxY = h * (s - 1) / 2
        val o = offset + pan
        scale = s
        offset = if (s <= 1.001f) Offset.Zero else Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
        onZoomChanged(s > 1.01f)
    }
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onTap() }, onDoubleTap = { if (scale > 1.01f) apply(1f, Offset.Zero, size.width, size.height) else apply(2.5f, Offset.Zero, size.width, size.height) })
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.size > 1 || scale > 1.01f) {
                            apply(scale * event.calculateZoom(), event.calculatePan(), size.width, size.height)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) {
            Image(
                bmp.asImageBitmap(), null, contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y }.background(backdrop),
            )
        }
    }
}

@Composable
private fun VideoPage(a: AttachmentEntity, active: Boolean) {
    val context = LocalContext.current
    val player = remember(a.id) {
        ExoPlayer.Builder(context).build().apply { setMediaItem(MediaItem.fromUri(Uri.fromFile(AttachmentFiles.file(a)))); prepare() }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(active) { if (active) player.play() else player.pause() }
    AndroidView(
        factory = { PlayerView(it).apply { this.player = player; useController = true; setBackgroundColor(android.graphics.Color.BLACK) } },
        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(top = 56.dp),
    )
}

/** Every page of a PDF / scan, rendered with PdfRenderer, one zoomable page per swipe. */
@Composable
private fun PdfPages(a: AttachmentEntity, onZoomChanged: (Boolean) -> Unit) {
    val c = OrangeTheme.colors
    val count by produceState(initialValue = a.extra.pageCount ?: 0, a.id) { value = AttachmentBitmaps.pdfPageCount(AttachmentFiles.file(a)) }
    var zoomed by remember { mutableStateOf(false) }
    if (count <= 0) { FilePage(a); return }
    val pages = rememberPagerState { count }
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(top = 60.dp)) {
        VerticalPager(pages, Modifier.fillMaxSize(), userScrollEnabled = !zoomed, pageSpacing = 12.dp) { page ->
            val bmp by rememberAttachmentBitmap(a, 2200, page)
            Box(Modifier.fillMaxSize().padding(horizontal = 12.dp)) { ZoomableBitmap(bmp, Color.White, onZoomChanged = { zoomed = it; onZoomChanged(it) }) }
        }
        GlassSurface(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 76.dp), CircleShape) {
            Text("${pages.currentPage + 1} of $count", style = OrangeType.footnote, color = c.label, modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp))
        }
    }
}

@Composable
private fun AudioDetail(a: AttachmentEntity, actions: AttachmentActions) {
    val c = OrangeTheme.colors
    val playback = rememberAudioPlayback(a)
    val total = if (playback.durationMs > 0) playback.durationMs else a.durationMs
    val transcript = a.extra.transcript
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(top = 70.dp, start = 22.dp, end = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(AttachmentFormat.title(a), style = OrangeType.title2, color = c.label, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(a.createdAt)), style = OrangeType.subheadline, color = c.secondaryLabel, modifier = Modifier.padding(top = 4.dp))
        AudioScrubber(a.extra.waveform, if (total > 0) playback.positionMs.toFloat() / total else 0f, Modifier.padding(top = 26.dp).fillMaxWidth().height(72.dp)) { playback.seekFraction(it) }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Text(AttachmentFormat.duration(playback.positionMs), style = OrangeType.footnote, color = c.secondaryLabel, modifier = Modifier.weight(1f))
            Text("-" + AttachmentFormat.duration((total - playback.positionMs).coerceAtLeast(0)), style = OrangeType.footnote, color = c.secondaryLabel)
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(30.dp)) {
            Icon(Icons.Rounded.Replay10, "Back 10 seconds", tint = c.label, modifier = Modifier.size(38.dp).clip(CircleShape).clickable { playback.skip(-10_000) })
            PlayButton(playback.playing, 68.dp) { playback.toggle() }
            Icon(Icons.Rounded.Forward10, "Forward 10 seconds", tint = c.label, modifier = Modifier.size(38.dp).clip(CircleShape).clickable { playback.skip(10_000) })
        }
        Row(Modifier.fillMaxWidth().padding(top = 26.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Transcript", style = OrangeType.title3, color = c.label, modifier = Modifier.weight(1f))
            if (!transcript.isNullOrBlank()) {
                Text("Copy Transcript", style = OrangeType.subheadline, color = c.accent, modifier = Modifier.clip(CircleShape).clickable { actions.copyTranscript(a) }.padding(horizontal = 8.dp, vertical = 6.dp))
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f).padding(bottom = 16.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(22.dp)).background(c.card)) {
            if (transcript.isNullOrBlank()) {
                Text(
                    "No transcript yet. Recordings are transcribed on this device when speech recognition is available.",
                    style = OrangeType.callout, color = c.secondaryLabel, modifier = Modifier.padding(16.dp),
                )
            } else Text(transcript, style = OrangeType.body, color = c.label, modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp))
        }
    }
}

@Composable
private fun FilePage(a: AttachmentEntity) {
    val c = OrangeTheme.colors
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(kindIcon(a), null, tint = c.accent, modifier = Modifier.size(72.dp))
        Text(AttachmentFormat.title(a), style = OrangeType.title3, color = c.label, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 14.dp))
        Text(AttachmentFormat.subtitle(a), style = OrangeType.subheadline, color = c.secondaryLabel, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(22.dp))
        CapsuleButton("Open", c.accent, c.onAccent, Modifier.width(180.dp)) { AttachmentFiles.openExternally(context, a) }
    }
}
