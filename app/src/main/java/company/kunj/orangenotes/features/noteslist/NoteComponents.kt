package company.kunj.orangenotes.features.noteslist

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.NoteSummary
import company.kunj.orangenotes.core.data.SystemFolders
import company.kunj.orangenotes.core.ui.OrangeColors
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.features.attachments.AttachmentThumbnail
import company.kunj.orangenotes.features.export.NoteExport
import company.kunj.orangenotes.features.noteslist.logic.NoteDateFormat
import company.kunj.orangenotes.features.noteslist.logic.SearchHighlight
import company.kunj.orangenotes.features.noteslist.ui.AlertButton
import company.kunj.orangenotes.features.noteslist.ui.AlertSpec
import company.kunj.orangenotes.features.noteslist.ui.AlertStyle
import company.kunj.orangenotes.features.noteslist.ui.Dialogs
import company.kunj.orangenotes.features.noteslist.ui.findFragmentActivity
import company.kunj.orangenotes.features.security.NoteLock
import company.kunj.orangenotes.nav.Navigator
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.TextBlock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

const val EMPTY_TITLE = "New Note"
const val EMPTY_SNIPPET = "No additional text"
const val LOCKED_SNIPPET = "Locked"

fun NoteSummary.displayTitle(): String = title.ifBlank { EMPTY_TITLE }
fun NoteSummary.displaySnippet(): String = when { locked -> LOCKED_SNIPPET; snippet.isBlank() -> EMPTY_SNIPPET; else -> snippet }

/** Text with the search matches tinted in the accent colour. */
fun highlighted(text: String, query: String, colors: OrangeColors): AnnotatedString {
    if (query.isBlank()) return AnnotatedString(text)
    val ranges = SearchHighlight.ranges(text, query)
    return buildAnnotatedString {
        append(text)
        ranges.forEach { addStyle(SpanStyle(color = colors.accent, fontWeight = FontWeight.SemiBold), it.first, it.last + 1) }
    }
}

/** Everything a note row / tile / menu can do, shared by the list, the gallery and search. */
@Stable
class NoteActions(private val scope: CoroutineScope, private val context: Context, private val nav: Navigator, private val dialogs: Dialogs) {
    private val repo get() = AppGraph.repo

    private fun withAuth(reason: String, block: () -> Unit) {
        val activity = context.findFragmentActivity()
        if (activity == null) { dialogs.info("Can't Unlock", "Authentication isn't available right now."); return }
        NoteLock.authenticate(activity, reason) { ok -> if (ok) block() }
    }

    fun open(n: NoteSummary) {
        when {
            n.deletedAt != null -> dialogs.alert = AlertSpec(
                "Recently Deleted Note",
                "You can't edit this note while it's in Recently Deleted. To edit it, you'll need to recover it.",
                listOf(AlertButton("Cancel", AlertStyle.CANCEL), AlertButton("Recover", AlertStyle.PRIMARY) { recover(listOf(n.id)) }),
            )
            n.locked && !NoteLock.sessionUnlocked.value -> withAuth("View locked note") { nav.openNote(n.id, false) }
            else -> nav.openNote(n.id, false)
        }
    }

    fun create(folderId: String, prefillTags: String = "") {
        scope.launch {
            val initial = if (prefillTags.isBlank()) null else {
                val style = AppGraph.settings.flow.first().newNotesStartWith
                NoteDocument(listOf(TextBlock(style = style), TextBlock(text = prefillTags)))
            }
            val n = repo.createNote(folderId, initial)
            nav.openNote(n.id, true)
        }
    }

    fun setPinned(ids: List<String>, pinned: Boolean) { scope.launch { ids.forEach { repo.setPinned(it, pinned) } } }

    fun toggleLock(n: NoteSummary) {
        when {
            n.locked -> withAuth("Remove lock") { scope.launch { repo.setLocked(n.id, false) } }
            n.folderId == SystemFolders.QUICK_NOTES -> dialogs.info("Can't Lock Note", "Notes in Quick Notes can't be locked. Move this note to another folder first.")
            n.tagList.isNotEmpty() -> dialogs.info("Can't Lock Note", "Notes with tags can't be locked. Remove the tags from this note first.")
            else -> withAuth("Lock note") { scope.launch { repo.setLocked(n.id, true) } }
        }
    }

    fun share(n: NoteSummary) {
        val go = { scope.launch { runCatching { NoteExport.shareNote(context, n.id) } }; Unit }
        if (n.locked && !NoteLock.sessionUnlocked.value) withAuth("Share locked note", go) else go()
    }

    fun duplicate(n: NoteSummary) { scope.launch { repo.duplicateNote(n.id) } }

    fun delete(ids: List<String>) { scope.launch { ids.forEach { repo.deleteNote(it) } } }

    fun recover(ids: List<String>, folderId: String? = null) { scope.launch { ids.forEach { repo.restoreNote(it, folderId) } } }

    fun move(ids: List<String>, folderId: String, deleted: Boolean) {
        scope.launch { ids.forEach { if (deleted) repo.restoreNote(it, folderId) else repo.moveNote(it, folderId) } }
    }

    /** Permanent delete from Recently Deleted, after the iOS confirmation. */
    fun deleteForever(ids: List<String>, onDone: () -> Unit = {}) {
        if (ids.isEmpty()) return
        val one = ids.size == 1
        dialogs.confirm(
            if (one) "Delete Note" else "Delete ${ids.size} Notes",
            if (one) "This note will be deleted. This action cannot be undone." else "These notes will be deleted. This action cannot be undone.",
            if (one) "Delete Note" else "Delete Notes",
        ) { scope.launch { ids.forEach { repo.deletePermanently(it) } }; onDone() }
    }
}

@Composable
fun rememberNoteActions(nav: Navigator, dialogs: Dialogs): NoteActions {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    return remember(nav, dialogs) { NoteActions(scope, context, nav, dialogs) }
}

@Composable
fun rememberUse24Hour(): Boolean { val ctx = LocalContext.current; return remember { runCatching { DateFormat.is24HourFormat(ctx) }.getOrDefault(true) } }

/** Date (or days remaining) shown at the start of a row's second line. */
fun rowDateText(n: NoteSummary, sortTime: Long, now: Long, use24Hour: Boolean): String =
    n.deletedAt?.let { NoteDateFormat.daysRemainingLabel(it, now) } ?: NoteDateFormat.rowDate(sortTime, now, use24Hour = use24Hour)

/**
 * One note row (list view): semibold title; date + snippet in secondary grey; optional folder line; thumbnail or
 * padlock on the right. [selected] non-null shows the multi-select checkbox.
 */
@Composable
fun NoteRowContent(
    note: NoteSummary,
    title: AnnotatedString,
    dateText: String,
    snippet: AnnotatedString,
    modifier: Modifier = Modifier,
    folderName: String? = null,
    selected: Boolean? = null,
    unlocked: Boolean = false,
) {
    val c = OrangeTheme.colors
    Row(modifier.fillMaxWidth().heightIn(min = 66.dp).padding(start = 16.dp, end = 14.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        AnimatedVisibility(selected != null, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
            Icon(
                if (selected == true) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, if (selected == true) "Selected" else "Not selected",
                tint = if (selected == true) c.accent else c.gray3, modifier = Modifier.padding(end = 12.dp).size(24.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = OrangeType.headline, color = c.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = c.label.copy(alpha = if (c.isDark) 0.78f else 0.72f))) { append(dateText) }
                    append("  ")
                    append(snippet)
                },
                style = OrangeType.subheadline, color = c.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (folderName != null) {
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Folder, null, tint = c.secondaryLabel, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(folderName, style = OrangeType.footnote, color = c.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        when {
            note.locked -> Icon(
                if (unlocked) Icons.Outlined.LockOpen else Icons.Rounded.Lock, if (unlocked) "Unlocked" else "Locked",
                tint = c.gray, modifier = Modifier.padding(start = 10.dp).size(20.dp),
            )
            note.thumbnailAttachmentId != null -> AttachmentThumbnail(
                note.thumbnailAttachmentId, Modifier.padding(start = 10.dp).size(46.dp).clip(RoundedCornerShape(8.dp)).background(c.fill),
            )
        }
    }
}

/** Gallery tile: miniature of the note (thumbnail, text preview or padlock) with title and date centred beneath. */
@Composable
fun NoteTile(note: NoteSummary, dateText: String, modifier: Modifier = Modifier, selected: Boolean? = null, unlocked: Boolean = false) {
    val c = OrangeTheme.colors
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        val shape = RoundedCornerShape(14.dp)
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.8f)
                .shadow(if (c.isDark) 0.dp else 5.dp, shape, clip = false, ambientColor = Color(0x1A000000), spotColor = Color(0x1A000000))
                .clip(shape).background(c.card).border(0.5.dp, c.separator.copy(alpha = 0.5f), shape),
        ) {
            when {
                note.locked -> Icon(if (unlocked) Icons.Outlined.LockOpen else Icons.Rounded.Lock, "Locked", tint = c.gray, modifier = Modifier.align(Alignment.Center).size(34.dp))
                note.thumbnailAttachmentId != null -> AttachmentThumbnail(note.thumbnailAttachmentId, Modifier.fillMaxSize())
                else -> Column(Modifier.fillMaxSize().padding(10.dp)) {
                    Text(note.displayTitle(), fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, color = c.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (note.snippet.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(note.snippet, fontSize = 9.sp, lineHeight = 12.sp, color = c.secondaryLabel, overflow = TextOverflow.Clip)
                    }
                }
            }
            if (selected != null) {
                Icon(
                    if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, if (selected) "Selected" else "Not selected",
                    tint = if (selected) c.accent else c.gray3,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(24.dp).clip(CircleShape).background(c.card),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(note.displayTitle(), style = OrangeType.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.label, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Text(dateText, style = OrangeType.caption, color = c.secondaryLabel, maxLines = 1, textAlign = TextAlign.Center)
    }
}

/** The lifted preview card shown above a note's context menu. */
@Composable
fun NotePreviewCard(note: NoteSummary, dateText: String, folderName: String?) {
    val c = OrangeTheme.colors
    Box(Modifier.width(320.dp).shadow(24.dp, RoundedCornerShape(22.dp), clip = false).clip(RoundedCornerShape(22.dp)).background(c.card)) {
        NoteRowContent(note, AnnotatedString(note.displayTitle()), dateText, AnnotatedString(note.displaySnippet()), folderName = folderName)
    }
}
