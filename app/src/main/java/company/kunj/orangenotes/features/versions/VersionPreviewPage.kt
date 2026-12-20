package company.kunj.orangenotes.features.versions

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.ui.GlassCapsule
import company.kunj.orangenotes.core.ui.GlassCapsuleItem
import company.kunj.orangenotes.core.ui.GlassSurface
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.features.export.NoteExport
import company.kunj.orangenotes.features.noteslist.ui.BackButton
import company.kunj.orangenotes.features.noteslist.ui.GlassTextButton
import company.kunj.orangenotes.features.noteslist.ui.IosSwitch

/**
 * Read-only page for one version. [current] non-null enables "Show Changes" (diff of this version -> the current note)
 * and Restore. [onDelete] / [onRestore] null hide those actions (the Current Version page).
 */
@Composable
internal fun VersionPreviewPage(
    title: String,
    subtitle: String,
    doc: NoteDocument,
    current: NoteDocument?,
    reason: String?,
    onBack: () -> Unit,
    onCopy: () -> Unit,
    onDelete: (() -> Unit)?,
    onRestore: (() -> Unit)?,
    initialShowChanges: Boolean = false,
) {
    val c = OrangeTheme.colors
    val clipboard = LocalClipboardManager.current
    var showChanges by rememberSaveable { mutableStateOf(initialShowChanges) }
    val diffing = showChanges && current != null
    val rows = remember(doc, current, diffing) { if (diffing) PreviewRows.diff(doc, current!!) else PreviewRows.plain(doc) }
    val identical = remember(doc, current) { current != null && current.blocks == doc.blocks }
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(Modifier.fillMaxSize().background(c.paper).clickable(remember { MutableInteractionSource() }, indication = null) {}) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = topInset + 60.dp, bottom = bottomInset + if (onRestore != null) 110.dp else 40.dp)) {
            item(key = "header") {
                Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(title, style = OrangeType.headline, color = c.label, modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (reason != null) { Spacer(Modifier.width(8.dp)); Badge(reason, c.blue) }
                    }
                    if (subtitle.isNotEmpty()) Text(subtitle, style = OrangeType.footnote, color = c.secondaryLabel)
                    if (diffing) {
                        Spacer(Modifier.height(10.dp))
                        if (identical) Text("Same as the current note.", style = OrangeType.footnote, color = c.secondaryLabel)
                        else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Legend("Added since", insertedBg(c), c.label, false)
                            Legend("Removed since", removedBg(c), c.red, true)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.separator))
                }
            }
            itemsIndexed(rows, key = { i, r -> "$i-${r.block.id}-${r.mark}" }) { _, r -> PreviewBlock(r) }
        }

        // Top bar: content dissolves under the floating controls.
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().height(topInset + 62.dp)
                .background(Brush.verticalGradient(0f to c.paper, 0.5f to c.paper.copy(alpha = 0.9f), 1f to c.paper.copy(alpha = 0f)))
        )
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 16.dp)) {
            Box(Modifier.align(Alignment.CenterStart)) { BackButton(onBack) }
            Text(
                if (onRestore == null) "Current Version" else "Version", style = OrangeType.headline, color = c.label, maxLines = 1,
                modifier = Modifier.align(Alignment.Center),
            )
            GlassCapsule(Modifier.align(Alignment.CenterEnd)) {
                GlassCapsuleItem(Icons.Outlined.ContentCopy, "Copy Text", {
                    clipboard.setText(AnnotatedString(NoteExport.toPlainText(doc)))
                    onCopy()
                })
                if (onDelete != null) GlassCapsuleItem(Icons.Outlined.Delete, "Delete Version", onDelete, tint = c.red)
            }
        }

        if (onRestore != null) {
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bottomInset + 96.dp)
                    .background(Brush.verticalGradient(0f to c.paper.copy(alpha = 0f), 0.6f to c.paper.copy(alpha = 0.9f), 1f to c.paper))
            )
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (current != null) GlassSurface(Modifier.height(48.dp), RoundedCornerShape(50)) {
                    Row(
                        Modifier.height(48.dp).clickable(remember { MutableInteractionSource() }, indication = null) { showChanges = !showChanges }
                            .padding(start = 16.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Show Changes", style = OrangeType.body, color = c.label)
                        Spacer(Modifier.width(10.dp))
                        IosSwitch(showChanges, { showChanges = it })
                    }
                }
                Spacer(Modifier.weight(1f))
                GlassTextButton("Restore", onRestore, color = c.accent, height = 48.dp, bold = true)
            }
        }
    }
}

@Composable
private fun Legend(text: String, bg: androidx.compose.ui.graphics.Color, fg: androidx.compose.ui.graphics.Color, strike: Boolean) {
    Box(Modifier.clip(RoundedCornerShape(6.dp)).background(bg).padding(horizontal = 6.dp, vertical = 2.dp)) {
        Text(text, style = OrangeType.footnote, color = fg, textDecoration = if (strike) TextDecoration.LineThrough else null)
    }
}
