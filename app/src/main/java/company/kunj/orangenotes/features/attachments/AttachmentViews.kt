package company.kunj.orangenotes.features.attachments

import android.media.MediaPlayer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Subject
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewStream
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.ui.GlassSurface
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.nav.Navigator
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.DateFormat
import java.util.Date

internal fun kindIcon(a: AttachmentEntity): ImageVector = when (a.kind) {
    AttachmentKind.IMAGE -> Icons.Rounded.Image
    AttachmentKind.VIDEO -> Icons.Rounded.Videocam
    AttachmentKind.AUDIO -> Icons.Rounded.GraphicEq
    AttachmentKind.SCAN -> Icons.Rounded.DocumentScanner
    AttachmentKind.DRAWING -> Icons.Rounded.Draw
    AttachmentKind.FILE -> if (AttachmentFormat.isPdf(a)) Icons.Rounded.PictureAsPdf else Icons.AutoMirrored.Rounded.InsertDriveFile
}

/** MediaPlayer wrapper with observable state. Only one recording plays at a time across the app. */
internal class AudioPlayback(private val file: File) {
    private var player: MediaPlayer? = null
    var playing by mutableStateOf(false)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set

    private fun ensure(): MediaPlayer? {
        player?.let { return it }
        return runCatching {
            MediaPlayer().apply {
                setDataSource(file.path); prepare()
                setOnCompletionListener { this@AudioPlayback.playing = false; this@AudioPlayback.positionMs = 0; runCatching { seekTo(0) } }
            }
        }.getOrNull()?.also { player = it; durationMs = it.duration.toLong().coerceAtLeast(0) }
    }

    fun toggle() { if (playing) pause() else play() }

    fun play() {
        val p = ensure() ?: return
        if (current !== this) { current?.pause(); current = this }
        runCatching { p.start() }.onSuccess { playing = true }
    }

    fun pause() { runCatching { player?.takeIf { it.isPlaying }?.pause() }; playing = false }

    fun seekTo(ms: Long) {
        val p = ensure() ?: return
        val target = ms.coerceIn(0, durationMs.coerceAtLeast(0))
        runCatching { p.seekTo(target.toInt()) }
        positionMs = target
    }

    fun seekFraction(f: Float) { ensure(); seekTo((durationMs * f.coerceIn(0f, 1f)).toLong()) }
    fun skip(deltaMs: Long) = seekTo(positionMs + deltaMs)
    fun poll() { player?.let { p -> if (playing) positionMs = runCatching { p.currentPosition.toLong() }.getOrDefault(positionMs) } }

    fun release() {
        if (current === this) current = null
        runCatching { player?.release() }; player = null; playing = false
    }

    companion object { private var current: AudioPlayback? = null }
}

@Composable
internal fun rememberAudioPlayback(a: AttachmentEntity): AudioPlayback {
    val playback = remember(a.id, a.fileName) { AudioPlayback(AttachmentFiles.file(a)) }
    DisposableEffect(playback) { onDispose { playback.release() } }
    LaunchedEffect(playback, playback.playing) { while (playback.playing) { playback.poll(); delay(60) } }
    return playback
}

/** Waveform (or a plain track when there is none) that doubles as the scrubber: tap or drag to seek. */
@Composable
internal fun AudioScrubber(waveform: List<Int>?, fraction: Float, modifier: Modifier = Modifier, onSeek: (Float) -> Unit) {
    val c = OrangeTheme.colors
    val played = c.accent
    val rest = c.gray3
    Canvas(
        modifier
            .pointerInput(Unit) { detectTapGestures { onSeek(it.x / size.width) } }
            .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> onSeek(change.position.x / size.width) } }
    ) {
        val f = fraction.coerceIn(0f, 1f)
        if (waveform.isNullOrEmpty()) {
            val h = 4.dp.toPx(); val y = size.height / 2 - h / 2
            drawRoundRect(rest, Offset(0f, y), Size(size.width, h), CornerRadius(h / 2))
            drawRoundRect(played, Offset(0f, y), Size(size.width * f, h), CornerRadius(h / 2))
            drawCircle(played, 7.dp.toPx(), Offset(size.width * f, size.height / 2))
        } else {
            val n = waveform.size
            val step = size.width / n
            val w = (step * 0.6f).coerceAtLeast(1f)
            for (i in 0 until n) {
                val h = (size.height * (waveform[i] / 100f)).coerceAtLeast(2.dp.toPx())
                drawRoundRect(if ((i + 0.5f) / n <= f) played else rest, Offset(i * step + (step - w) / 2, (size.height - h) / 2), Size(w, h), CornerRadius(w / 2))
            }
        }
    }
}

@Composable
internal fun PlayButton(playing: Boolean, size: androidx.compose.ui.unit.Dp = 44.dp, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    Box(Modifier.size(size).clip(CircleShape).background(c.accent).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play", tint = c.onAccent, modifier = Modifier.size(size * 0.6f))
    }
}

/** Square-cropped preview for any attachment; a type glyph on a grey tile when the kind has no picture. */
@Composable
internal fun ThumbnailContent(a: AttachmentEntity?, modifier: Modifier = Modifier, maxPx: Int = 256, corner: androidx.compose.ui.unit.Dp = 8.dp) {
    val c = OrangeTheme.colors
    val bmp by rememberAttachmentBitmap(a, maxPx)
    Box(modifier.clip(RoundedCornerShape(corner)).background(if (a?.kind == AttachmentKind.DRAWING && bmp != null) Color.White else c.fill), contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) {
            Image(b.asImageBitmap(), a?.let { AttachmentFormat.title(it) }, contentScale = if (a?.kind == AttachmentKind.DRAWING) ContentScale.Fit else ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (a?.kind == AttachmentKind.VIDEO) Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.fillMaxSize(0.45f))
        } else if (a != null && !AttachmentBitmaps.hasPreview(a)) {
            Icon(kindIcon(a), null, tint = c.accent, modifier = Modifier.fillMaxSize(0.5f))
        } else if (a == null) {
            Icon(Icons.Rounded.AttachFile, null, tint = c.gray, modifier = Modifier.fillMaxSize(0.45f))
        }
    }
}

@Composable
internal fun AttachmentThumbnailImpl(attachmentId: String, modifier: Modifier) {
    val a by remember(attachmentId) { AppGraph.repo.observeAttachment(attachmentId) }.collectAsStateWithLifecycle(initialValue = null)
    ThumbnailContent(a, modifier.aspectRatio(1f))
}

/** Compact card: thumbnail / icon, name, "type • size". */
@Composable
internal fun SmallCard(a: AttachmentEntity, modifier: Modifier = Modifier) {
    val c = OrangeTheme.colors
    Row(modifier.fillMaxWidth().height(68.dp).clip(RoundedCornerShape(14.dp)).background(c.fill).padding(horizontal = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        ThumbnailContent(a, Modifier.size(46.dp))
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(AttachmentFormat.title(a), style = OrangeType.headline.copy(fontSize = OrangeType.callout.fontSize), color = c.label, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Text(AttachmentFormat.subtitle(a), style = OrangeType.footnote, color = c.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Badge(text: String, modifier: Modifier = Modifier) {
    Text(text, style = OrangeType.caption, color = Color.White, modifier = modifier.padding(8.dp).clip(CircleShape).background(Color(0x99000000)).padding(horizontal = 8.dp, vertical = 3.dp))
}

/** Large inline preview for visual kinds. */
@Composable
private fun LargeVisual(a: AttachmentEntity, modifier: Modifier = Modifier) {
    val c = OrangeTheme.colors
    val bmp by rememberAttachmentBitmap(a, 1280)
    val b = bmp
    val ratio = when {
        b != null && b.height > 0 -> b.width.toFloat() / b.height
        a.width > 0 && a.height > 0 -> a.width.toFloat() / a.height
        a.kind == AttachmentKind.SCAN || AttachmentFormat.isPdf(a) -> 0.707f
        else -> 1.5f
    }
    if (a.kind == AttachmentKind.DRAWING) {
        // drawings keep their natural size (never blown up), on paper-white so ink colours read the same in dark mode
        BoxWithConstraints(modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White)) {
            val natural = with(LocalDensity.current) { (b?.width ?: a.width).coerceAtLeast(1).toDp() }
            Box(Modifier.width(min(natural, maxWidth)).aspectRatio(ratio.coerceIn(0.2f, 8f))) {
                if (b != null) Image(b.asImageBitmap(), AttachmentFormat.title(a), contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
        }
        return
    }
    val paged = a.kind == AttachmentKind.SCAN || AttachmentFormat.isPdf(a)
    Box(
        modifier.fillMaxWidth().aspectRatio(ratio.coerceIn(0.56f, 3.2f)).clip(RoundedCornerShape(12.dp)).background(if (paged) Color.White else c.fill)
            .then(if (paged) Modifier.border(0.6.dp, c.separator, RoundedCornerShape(12.dp)) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (b != null) Image(b.asImageBitmap(), AttachmentFormat.title(a), contentScale = if (paged) ContentScale.Fit else ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Icon(kindIcon(a), null, tint = c.gray, modifier = Modifier.size(40.dp))
        if (a.kind == AttachmentKind.VIDEO) {
            GlassSurface(Modifier.size(58.dp), CircleShape) { Icon(Icons.Rounded.PlayArrow, "Play", tint = c.label, modifier = Modifier.size(34.dp)) }
            if (a.durationMs > 0) Badge(AttachmentFormat.duration(a.durationMs), Modifier.align(Alignment.BottomEnd))
        }
        if (paged) a.extra.pageCount?.let { Badge(AttachmentFormat.pages(it), Modifier.align(Alignment.BottomEnd)) }
    }
}

/** Large audio card: play / pause, title, date and length, waveform scrubber, expandable transcript. */
@Composable
internal fun AudioCard(a: AttachmentEntity, modifier: Modifier = Modifier) {
    val c = OrangeTheme.colors
    val playback = rememberAudioPlayback(a)
    var expanded by remember(a.id) { mutableStateOf(false) }
    val total = if (playback.durationMs > 0) playback.durationMs else a.durationMs
    val transcript = a.extra.transcript
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.fill).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PlayButton(playback.playing) { playback.toggle() }
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(AttachmentFormat.title(a), style = OrangeType.headline, color = c.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(a.createdAt)) + " • " +
                        (if (playback.playing || playback.positionMs > 0) AttachmentFormat.duration(playback.positionMs) + " / " else "") + AttachmentFormat.duration(total),
                    style = OrangeType.footnote, color = c.secondaryLabel, maxLines = 1,
                )
            }
        }
        AudioScrubber(a.extra.waveform, if (total > 0) playback.positionMs.toFloat() / total else 0f, Modifier.padding(top = 10.dp).fillMaxWidth().height(34.dp)) { playback.seekFraction(it) }
        if (!transcript.isNullOrBlank()) {
            Row(Modifier.padding(top = 6.dp).clip(RoundedCornerShape(8.dp)).clickable { expanded = !expanded }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Subject, null, tint = c.accent, modifier = Modifier.size(18.dp))
                Text("Transcript", style = OrangeType.subheadline, color = c.accent, modifier = Modifier.padding(start = 6.dp))
                Icon(Icons.Rounded.ExpandMore, null, tint = c.accent, modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = if (expanded) 180f else 0f })
            }
            AnimatedVisibility(expanded) { Text(transcript, style = OrangeType.callout, color = c.label, modifier = Modifier.padding(top = 4.dp)) }
        }
    }
}

/** Shared menu entries for an attachment (block long-press, browser, viewer "…"). */
@Composable
internal fun rememberAttachmentActions(a: AttachmentEntity?): AttachmentActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latest = remember { mutableStateOf(a) }
    latest.value = a
    val saveDocument = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val target = latest.value
        if (uri != null && target != null) scope.launch {
            AttachmentFiles.toast(context, if (AttachmentFiles.copyTo(context, target, uri)) "Saved" else "Couldn't save the file")
        }
    }
    return remember(context) {
        AttachmentActions(
            copy = { x -> AttachmentFiles.copyToClipboard(context, x) },
            share = { x -> AttachmentFiles.share(context, x) },
            save = { x ->
                if (x.kind == AttachmentKind.IMAGE || x.kind == AttachmentKind.VIDEO) scope.launch {
                    AttachmentFiles.toast(context, if (AttachmentFiles.saveToGallery(context, x)) "Saved to Photos" else "Couldn't save to Photos")
                } else runCatching { saveDocument.launch(AttachmentFormat.exportName(x)) }.onFailure { AttachmentFiles.toast(context, "No Files app available") }
            },
            copyTranscript = { x -> x.extra.transcript?.let { AttachmentFiles.copyText(context, it); AttachmentFiles.toast(context, "Transcript copied") } },
        )
    }
}

internal class AttachmentActions(
    val copy: (AttachmentEntity) -> Unit,
    val share: (AttachmentEntity) -> Unit,
    val save: (AttachmentEntity) -> Unit,
    val copyTranscript: (AttachmentEntity) -> Unit,
) {
    fun saveLabel(a: AttachmentEntity) = when (a.kind) {
        AttachmentKind.IMAGE, AttachmentKind.VIDEO -> "Save to Photos"
        AttachmentKind.AUDIO -> "Save Audio to Files"
        else -> "Save to Files"
    }
}

internal fun canRename(a: AttachmentEntity) = a.kind == AttachmentKind.FILE || a.kind == AttachmentKind.SCAN || a.kind == AttachmentKind.AUDIO

@Composable
internal fun RenameAlert(a: AttachmentEntity, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    IosAlert(
        title = "Rename Attachment", initialText = AttachmentFormat.title(a), placeholder = "Name", confirmLabel = "Save", onDismiss = onDismiss,
        onConfirm = { name ->
            val clean = name.trim()
            if (clean.isNotEmpty()) scope.launch { AppGraph.repo.getAttachment(a.id)?.let { AppGraph.repo.saveAttachment(it.copy(displayName = clean)) } }
            onDismiss()
        },
    )
}

@Composable
internal fun AttachmentBlockViewImpl(attachmentId: String, large: Boolean, nav: Navigator, modifier: Modifier, onToggleSize: () -> Unit, onDelete: () -> Unit) {
    val c = OrangeTheme.colors
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val a by remember(attachmentId) { AppGraph.repo.observeAttachment(attachmentId) }.collectAsStateWithLifecycle(initialValue = null)
    var menuAt by remember { mutableStateOf<IntOffset?>(null) }
    var viewing by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    val actions = rememberAttachmentActions(a)
    val att = a

    if (att == null) {
        Box(modifier.fillMaxWidth().height(68.dp).clip(RoundedCornerShape(14.dp)).background(c.fill), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.AttachFile, "Attachment", tint = c.gray, modifier = Modifier.size(24.dp))
        }
        return
    }

    fun open() {
        when {
            att.kind == AttachmentKind.DRAWING -> nav.openDrawing(att.noteId, att.id)
            att.kind == AttachmentKind.FILE && !AttachmentFormat.isPdf(att) -> AttachmentFiles.openExternally(context, att)
            else -> viewing = true
        }
    }

    Box(
        modifier.pointerInput(att.id, att.kind) {
            detectTapGestures(
                onTap = { open() },
                onLongPress = { p -> haptics.performHapticFeedback(HapticFeedbackType.LongPress); menuAt = IntOffset(p.x.toInt().coerceAtMost(size.width / 2), p.y.toInt()) },
            )
        }
    ) {
        val visual = AttachmentBitmaps.hasPreview(att)
        when {
            large && visual -> LargeVisual(att)
            large && att.kind == AttachmentKind.AUDIO -> AudioCard(att)
            else -> SmallCard(att)
        }
        val items = ArrayList<IosMenuItem>()
        items += IosMenuItem("Copy", Icons.Rounded.ContentCopy) { actions.copy(att) }
        items += IosMenuItem("Share", Icons.Rounded.IosShare) { actions.share(att) }
        items += IosMenuItem(actions.saveLabel(att), Icons.Rounded.SaveAlt) { actions.save(att) }
        if (att.kind == AttachmentKind.AUDIO && !att.extra.transcript.isNullOrBlank()) items += IosMenuItem("Copy Transcript", Icons.Rounded.Subject) { actions.copyTranscript(att) }
        if (visual || att.kind == AttachmentKind.AUDIO) {
            items += if (large) IosMenuItem("View as Small", Icons.Rounded.ViewStream) { onToggleSize() } else IosMenuItem("View as Large", Icons.Rounded.ViewAgenda) { onToggleSize() }
        }
        if (canRename(att)) items += IosMenuItem("Rename", Icons.Rounded.Edit) { renaming = true }
        items += IosMenuItem("Delete", Icons.Rounded.DeleteOutline, destructive = true) { onDelete() }
        IosMenu(expanded = menuAt != null, onDismiss = { menuAt = null }, items = items, offset = menuAt ?: IntOffset.Zero)
    }

    if (viewing) NoteAttachmentViewer(att, onDismiss = { viewing = false })
    if (renaming) RenameAlert(att) { renaming = false }
}
