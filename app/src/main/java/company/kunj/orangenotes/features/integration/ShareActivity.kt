package company.kunj.orangenotes.features.integration

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Notes
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.data.NoteFilter
import company.kunj.orangenotes.core.data.NoteSummary
import company.kunj.orangenotes.core.data.NotesRepository
import company.kunj.orangenotes.core.data.SystemFolders
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.ui.GlassSurface
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.core.ui.RowSeparator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where shared content goes. */
sealed interface ShareDestination {
    data object NewNote : ShareDestination
    data object QuickNote : ShareDestination
    data class Existing(val noteId: String) : ShareDestination
}

/** Writes shared content into a note through the repository. */
object ShareSaver {
    /** Returns the id of the note written, or null if nothing could be saved. Locked notes are never appended to. */
    suspend fun save(
        content: SharedContent, comment: String, destination: ShareDestination,
        repo: NotesRepository = AppGraph.repo, settings: AppSettings? = null,
    ): String? {
        if (content.isEmpty && comment.isBlank()) return null
        val s = settings ?: AppGraph.settings.flow.first()
        val existing = (destination as? ShareDestination.Existing)?.let { repo.getNote(it.noteId) }?.takeIf { !it.locked && it.deletedAt == null }
        val newNote = existing == null
        val noteId = existing?.id ?: repo.createNote(
            if (destination == ShareDestination.QuickNote) SystemFolders.QUICK_NOTES else SystemFolders.NOTES, NoteDocument(emptyList()),
        ).id
        val attachmentIds = content.items.mapNotNull { item ->
            repo.importAttachment(noteId, ShareMapper.kindFor(item.mimeType, item.displayName), Uri.parse(item.uri), item.displayName, item.mimeType)?.id
        }
        val blocks = ShareMapper.buildBlocks(content, comment, attachmentIds, newNote, s.newNotesStartWith)
        val doc = if (newNote) NoteDocument(blocks) else ShareMapper.append(repo.getDocument(noteId), blocks)
        repo.saveDocument(noteId, doc)
        return noteId
    }
}

/** Reads the shareable parts out of an incoming intent. */
internal fun readSharedContent(intent: Intent, resolver: ContentResolver): SharedContent {
    val uris: List<Uri> = when (intent.action) {
        Intent.ACTION_SEND -> listOfNotNull(intent.streamExtra())
        Intent.ACTION_SEND_MULTIPLE -> intent.streamListExtra()
        else -> emptyList()
    }
    val items = uris.map { uri ->
        val mime = runCatching { resolver.getType(uri) }.getOrNull() ?: intent.type?.takeIf { !it.contains('*') }.orEmpty()
        SharedItem(uri.toString(), mime, displayName(resolver, uri))
    }
    return ShareMapper.fromParts(
        text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT),
        subject = intent.getStringExtra(Intent.EXTRA_SUBJECT) ?: intent.getStringExtra(Intent.EXTRA_TITLE),
        processText = if (intent.action == Intent.ACTION_PROCESS_TEXT) intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT) else null,
        items = items,
    )
}

@Suppress("DEPRECATION")
private fun Intent.streamExtra(): Uri? =
    if (Build.VERSION.SDK_INT >= 33) getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else getParcelableExtra(Intent.EXTRA_STREAM) as? Uri

@Suppress("DEPRECATION")
private fun Intent.streamListExtra(): List<Uri> =
    (if (Build.VERSION.SDK_INT >= 33) getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM))
        ?.filterNotNull().orEmpty()

private fun displayName(resolver: ContentResolver, uri: Uri): String = runCatching {
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
    }
}.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty()

/**
 * Share target and "Add to Orange Notes" text-selection action. Mirrors the iOS "save to Notes" compose sheet:
 * a compact card with the shared item, an optional text field and a destination (New Note or a recent note), then Save.
 */
class ShareActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val content = runCatching { readSharedContent(intent, contentResolver) }.getOrDefault(SharedContent())
        val readOnly = intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
        if (content.isEmpty) {
            Toast.makeText(this, "Nothing to save", Toast.LENGTH_SHORT).show()
            finish(); return
        }
        setContent {
            val settings by AppGraph.settings.flow.collectAsState(AppSettings())
            OrangeTheme(settings.themeMode, settings.colorTheme) {
                ShareSheet(content, onCancel = { finish() }, onSaved = { saved ->
                    Toast.makeText(this, if (saved) "Saved to Orange Notes" else "Could not save", Toast.LENGTH_SHORT).show()
                    if (intent.action == Intent.ACTION_PROCESS_TEXT && !readOnly) setResult(RESULT_CANCELED)
                    finish()
                })
            }
        }
    }
}

@Composable
private fun ShareSheet(content: SharedContent, onCancel: () -> Unit, onSaved: (Boolean) -> Unit) {
    val c = OrangeTheme.colors
    val scope = rememberCoroutineScope()
    var comment by rememberSaveable { mutableStateOf("") }
    var destinationId by rememberSaveable { mutableStateOf("") } // "" = New Note, "quick" = Quick Note, else a note id
    var picking by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val recent by remember {
        AppGraph.repo.observeNotes(NoteFilter.All).map { list -> list.filter { !it.locked }.sortedByDescending { it.updatedAt }.take(12) }
    }.collectAsState(emptyList())
    val destinationLabel = when (destinationId) {
        "" -> "New Note"
        QUICK -> "New Quick Note"
        else -> recent.firstOrNull { it.id == destinationId }?.title?.ifBlank { "New Note" } ?: "New Note"
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (c.isDark) 0.55f else 0.32f))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onCancel)
            .windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.ime)),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            Modifier.padding(horizontal = 16.dp, vertical = 24.dp).widthIn(max = 420.dp).fillMaxWidth()
                .clickable(remember { MutableInteractionSource() }, indication = null) {},
            RoundedCornerShape(30.dp), tint = c.groupedBackground,
        ) {
            Column(Modifier.fillMaxWidth()) {
                // Header: Cancel · title · Save
                Box(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp)) {
                    HeaderButton("Cancel", c.accent, bold = false, enabled = !saving, modifier = Modifier.align(Alignment.CenterStart), onClick = onCancel)
                    Text("Orange Notes", style = OrangeType.headline, color = c.label, modifier = Modifier.align(Alignment.Center))
                    HeaderButton(if (saving) "Saving…" else "Save", c.accent, bold = true, enabled = !saving, modifier = Modifier.align(Alignment.CenterEnd)) {
                        saving = true
                        val destination = when (destinationId) { "" -> ShareDestination.NewNote; QUICK -> ShareDestination.QuickNote; else -> ShareDestination.Existing(destinationId) }
                        scope.launch {
                            val id = withContext(Dispatchers.IO) { runCatching { ShareSaver.save(content, comment, destination) }.getOrNull() }
                            onSaved(id != null)
                        }
                    }
                }
                Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Shared item + text field in one card, like the iOS sheet.
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.card)) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.Top) {
                            Box(Modifier.weight(1f).heightIn(min = 72.dp)) {
                                if (comment.isEmpty()) Text("Add text to your note…", style = OrangeType.body, color = c.tertiaryLabel)
                                BasicTextField(
                                    value = comment, onValueChange = { comment = it },
                                    textStyle = OrangeType.body.copy(color = c.label), cursorBrush = SolidColor(c.accent),
                                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            SharedThumbnail(content)
                        }
                        RowSeparator(12.dp)
                        Text(
                            ShareMapper.summary(content), style = OrangeType.footnote, color = c.secondaryLabel,
                            maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                    // Web clipper (features/capture): only for a single shared link.
                    if (content.items.isEmpty()) company.kunj.orangenotes.features.capture.ClipPageOption(content.text, comment, onClipped = onCancel)
                    // Destination
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.card)) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { picking = !picking }.padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Save To", style = OrangeType.body, color = c.label, modifier = Modifier.weight(1f))
                            Text(destinationLabel, style = OrangeType.body, color = c.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 180.dp))
                            Icon(Icons.Rounded.ChevronRight, null, tint = c.gray3, modifier = Modifier.size(22.dp).graphicsLayer { rotationZ = if (picking) 90f else 0f })
                        }
                        AnimatedVisibility(picking) {
                            Column {
                                RowSeparator()
                                DestinationRow("New Note", null, destinationId == "") { destinationId = ""; picking = false }
                                RowSeparator()
                                DestinationRow("New Quick Note", null, destinationId == QUICK) { destinationId = QUICK; picking = false }
                                recent.forEach { n ->
                                    RowSeparator()
                                    DestinationRow(n.title.ifBlank { "New Note" }, n, destinationId == n.id) { destinationId = n.id; picking = false }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val QUICK = "quick"

@Composable
private fun HeaderButton(label: String, color: Color, bold: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(50)).clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(label, style = if (bold) OrangeType.headline else OrangeType.body, color = color.copy(alpha = if (enabled) 1f else 0.4f))
    }
}

@Composable
private fun DestinationRow(title: String, note: NoteSummary?, selected: Boolean, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = OrangeType.body, color = c.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (note != null && note.snippet.isNotBlank()) Text(note.snippet, style = OrangeType.footnote, color = c.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (selected) Icon(Icons.Rounded.Check, "Selected", tint = c.accent, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun SharedThumbnail(content: SharedContent) {
    val c = OrangeTheme.colors
    val first = content.items.firstOrNull()
    val kind = first?.let { ShareMapper.kindFor(it.mimeType, it.displayName) }
    Box(Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).background(c.fill), contentAlignment = Alignment.Center) {
        when {
            first != null && (kind == AttachmentKind.IMAGE || kind == AttachmentKind.VIDEO) ->
                AsyncImage(model = Uri.parse(first.uri), contentDescription = "Shared image", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            first != null -> Icon(Icons.Outlined.InsertDriveFile, "Shared file", tint = c.secondaryLabel, modifier = Modifier.size(30.dp))
            ShareMapper.linkSpans(content.text).isNotEmpty() -> Icon(Icons.Outlined.Link, "Shared link", tint = c.accent, modifier = Modifier.size(30.dp))
            else -> Icon(Icons.Outlined.Notes, "Shared text", tint = c.secondaryLabel, modifier = Modifier.size(30.dp))
        }
        if (content.items.size > 1) Box(Modifier.align(Alignment.BottomEnd).padding(4.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 6.dp, vertical = 1.dp)) {
            Text("${content.items.size}", style = OrangeType.caption, color = Color.White)
        }
    }
}
