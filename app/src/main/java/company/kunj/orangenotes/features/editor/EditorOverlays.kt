package company.kunj.orangenotes.features.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.FolderNode
import company.kunj.orangenotes.core.data.NoteFilter
import company.kunj.orangenotes.core.data.NoteSummary
import company.kunj.orangenotes.core.data.PaperStyle
import company.kunj.orangenotes.core.ui.GlassSurface
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType

// =========================================================================================
// Menus (iOS 26 style: large rounded glass card growing out of its button)
// =========================================================================================

internal enum class MenuAnchor { TopEnd, TopStart, BottomStart, BottomEnd, Center }

internal class MenuItem(
    val label: String,
    val icon: ImageVector? = null,
    val destructive: Boolean = false,
    val checked: Boolean = false,
    val enabled: Boolean = true,
    /** Thin section break above this item. */
    val sectionStart: Boolean = false,
    val submenu: (() -> MenuSpec)? = null,
    val onClick: () -> Unit = {},
)

internal class MenuSpec(
    val anchor: MenuAnchor,
    val items: List<MenuItem>,
    val title: String? = null,
    /** Horizontal row of big icon buttons at the top (Note Actions: Scan / Pin / Lock). */
    val iconRow: List<MenuItem> = emptyList(),
    val parent: MenuSpec? = null,
)

/**
 * Draws [spec] over the screen without taking window focus, so the keyboard and the caret stay as they are.
 * [topInset] / [bottomInset] = space taken by the floating bars the menu grows out of.
 */
@Composable
internal fun BoxScope.EditorMenuHost(spec: MenuSpec?, topInset: Dp, bottomInset: Dp, onDismiss: () -> Unit, onNavigate: (MenuSpec) -> Unit) {
    // Keeps the last menu around while it animates out.
    val holder = remember { arrayOfNulls<MenuSpec>(1) }
    if (spec != null) holder[0] = spec
    val visible = remember { MutableTransitionState(false) }
    visible.targetState = spec != null
    if (!visible.currentState && !visible.targetState) { holder[0] = null; return }
    val s = holder[0] ?: return
    if (spec != null) Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { onDismiss() } })
    val align = when (s.anchor) {
        MenuAnchor.TopEnd -> Alignment.TopEnd; MenuAnchor.TopStart -> Alignment.TopStart
        MenuAnchor.BottomStart -> Alignment.BottomStart; MenuAnchor.BottomEnd -> Alignment.BottomEnd; MenuAnchor.Center -> Alignment.Center
    }
    val origin = when (s.anchor) {
        MenuAnchor.TopEnd -> TransformOrigin(1f, 0f); MenuAnchor.TopStart -> TransformOrigin(0f, 0f)
        MenuAnchor.BottomStart -> TransformOrigin(0f, 1f); MenuAnchor.BottomEnd -> TransformOrigin(1f, 1f); MenuAnchor.Center -> TransformOrigin.Center
    }
    AnimatedVisibility(
        visibleState = visible,
        modifier = Modifier.align(align).imePadding().navigationBarsPadding().padding(start = 12.dp, end = 12.dp, top = topInset, bottom = bottomInset),
        enter = scaleIn(spring(dampingRatio = 0.8f, stiffness = 500f), initialScale = 0.3f, transformOrigin = origin) + fadeIn(tween(120)),
        exit = scaleOut(tween(140), targetScale = 0.3f, transformOrigin = origin) + fadeOut(tween(140)),
    ) {
        MenuCard(s, onDismiss, onNavigate)
    }
}

@Composable
private fun MenuCard(s: MenuSpec, onDismiss: () -> Unit, onNavigate: (MenuSpec) -> Unit) {
    val c = OrangeTheme.colors
    val shape = RoundedCornerShape(26.dp)
    GlassSurface(Modifier.width(264.dp), shape, tint = if (c.isDark) Color(0xE61C1C1E) else Color(0xEBFFFFFF)) {
        Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
            if (s.parent != null || s.title != null) {
                Row(
                    Modifier.fillMaxWidth().height(40.dp).then(if (s.parent != null) Modifier.clickable { onNavigate(s.parent) } else Modifier).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (s.parent != null) Icon(Icons.Rounded.ChevronLeft, "Back", tint = c.secondaryLabel, modifier = Modifier.size(20.dp))
                    Text(s.title ?: "", style = OrangeType.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.secondaryLabel, modifier = Modifier.padding(start = 4.dp))
                }
            }
            if (s.iconRow.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (it in s.iconRow) {
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(c.fill.copy(alpha = 0.6f))
                                .clickable(enabled = it.enabled) { onDismiss(); it.onClick() }.padding(vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            val tint = (if (it.destructive) c.red else c.label).copy(alpha = if (it.enabled) 1f else 0.35f)
                            if (it.icon != null) Icon(it.icon, null, tint = tint, modifier = Modifier.size(24.dp))
                            Text(it.label, style = OrangeType.caption, color = tint, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            for (it in s.items) {
                if (it.sectionStart) Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(0.5.dp).background(c.separator))
                val tint = (if (it.destructive) c.red else c.label).copy(alpha = if (it.enabled) 1f else 0.35f)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 46.dp).clickable(enabled = it.enabled) {
                        val sub = it.submenu
                        if (sub != null) onNavigate(sub()) else { onDismiss(); it.onClick() }
                    }.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(34.dp)) {
                        if (it.checked) Icon(Icons.Rounded.Check, "Selected", tint = tint, modifier = Modifier.size(20.dp))
                        else if (it.icon != null) Icon(it.icon, null, tint = tint, modifier = Modifier.size(22.dp))
                    }
                    Text(it.label, style = OrangeType.body, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (it.submenu != null) Icon(Icons.Rounded.ChevronRight, null, tint = c.tertiaryLabel, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

// =========================================================================================
// Sheets (inset from the screen edges, large radius) and alerts
// =========================================================================================

@Composable
internal fun BoxScope.EditorSheet(title: String, bottomInset: Dp, onDismiss: () -> Unit, onDone: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val c = OrangeTheme.colors
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.22f)).pointerInput(Unit) { detectTapGestures { onDismiss() } })
    AnimatedVisibility(
        visibleState = visible,
        modifier = Modifier.align(Alignment.BottomCenter).imePadding().navigationBarsPadding().padding(start = 8.dp, end = 8.dp, bottom = bottomInset + 8.dp, top = 80.dp),
        enter = slideInVertically(spring(dampingRatio = 0.9f, stiffness = 400f)) { it } + fadeIn(tween(100)),
        exit = slideOutVertically { it },
    ) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().clip(RoundedCornerShape(34.dp)).background(if (c.isDark) c.card else c.groupedBackground)
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp)) {
                RoundGlyphButton(Icons.Rounded.Close, "Close", Modifier.align(Alignment.CenterStart), onClick = onDismiss)
                Text(title, style = OrangeType.headline, color = c.label, modifier = Modifier.align(Alignment.Center))
                if (onDone != null) RoundGlyphButton(Icons.Rounded.Check, "Done", Modifier.align(Alignment.CenterEnd), filled = true, onClick = onDone)
            }
            content()
        }
    }
}

@Composable
internal fun RoundGlyphButton(icon: ImageVector, description: String, modifier: Modifier = Modifier, filled: Boolean = false, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    Box(
        modifier.size(36.dp).clip(CircleShape).background(if (filled) c.accent else c.fill).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, description, tint = if (filled) c.onAccent else c.secondaryLabel, modifier = Modifier.size(20.dp)) }
}

/** iOS alert: centred rounded card with a title, message and a row of text buttons. */
@Composable
internal fun BoxScope.EditorAlert(title: String, message: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, destructive: Boolean = false) {
    val c = OrangeTheme.colors
    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.3f)).pointerInput(Unit) { detectTapGestures { onDismiss() } })
    Column(
        Modifier.align(Alignment.Center).width(290.dp).clip(RoundedCornerShape(30.dp)).background(c.card).pointerInput(Unit) { detectTapGestures { } },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = OrangeType.headline, color = c.label, textAlign = TextAlign.Center, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp))
        Text(message, style = OrangeType.footnote, color = c.label, textAlign = TextAlign.Center, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 18.dp))
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(50)).background(c.fill).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
                Text("Cancel", style = OrangeType.headline, color = c.label)
            }
            Box(Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(50)).background(if (destructive) c.red else c.accent).clickable(onClick = onConfirm), contentAlignment = Alignment.Center) {
                Text(confirm, style = OrangeType.headline, color = c.onAccent)
            }
        }
    }
}

@Composable
internal fun SheetTextField(
    value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null, keyboardType: KeyboardType = KeyboardType.Text, imeAction: ImeAction = ImeAction.Done, onImeAction: () -> Unit = {},
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None, textStyle: TextStyle = OrangeType.body,
) {
    val c = OrangeTheme.colors
    BasicTextField(
        value = value, onValueChange = onValueChange, singleLine = true,
        modifier = modifier.then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
        textStyle = textStyle.copy(color = c.label), cursorBrush = SolidColor(c.accent),
        keyboardOptions = KeyboardOptions(capitalization = capitalization, keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = KeyboardActions(onAny = { onImeAction() }),
        decorationBox = { inner ->
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(placeholder, style = textStyle, color = c.tertiaryLabel, maxLines = 1)
                inner()
            }
        },
    )
}

// ---------- Move Note ----------

@Composable
internal fun BoxScope.MoveNoteSheet(currentFolderId: String?, bottomInset: Dp, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val c = OrangeTheme.colors
    val tree by remember { AppGraph.repo.observeFolderTree() }.collectAsState(emptyList<FolderNode>())
    EditorSheet("Move Note", bottomInset, onDismiss) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp).padding(start = 16.dp, end = 16.dp, bottom = 16.dp).clip(RoundedCornerShape(24.dp)).background(if (c.isDark) c.fill else c.card)) {
            val folders = tree.filter { !it.isSmart }
            items(folders, key = { it.folder.id }) { node ->
                val current = node.folder.id == currentFolderId
                Row(
                    Modifier.fillMaxWidth().height(50.dp).clickable(enabled = !current) { onPick(node.folder.id) }.padding(start = 16.dp + 18.dp * node.depth, end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Folder, null, tint = c.accent, modifier = Modifier.size(24.dp))
                    Text(node.folder.name, style = OrangeType.body, color = if (current) c.tertiaryLabel else c.label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 12.dp))
                    if (current) Icon(Icons.Rounded.Check, "Current folder", tint = c.accent, modifier = Modifier.size(20.dp))
                    else Text(node.noteCount.toString(), style = OrangeType.body, color = c.secondaryLabel)
                }
            }
        }
    }
}

// ---------- Lines & Grids ----------

@Composable
internal fun BoxScope.LinesGridsSheet(current: String, bottomInset: Dp, onDismiss: () -> Unit, onPick: (PaperStyle) -> Unit) {
    val c = OrangeTheme.colors
    EditorSheet("Lines & Grids", bottomInset, onDismiss) {
        val all = PaperStyle.entries
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (rowStyles in listOf(all.take(1), all.filter { it.name.startsWith("LINES") }, all.filter { it.name.startsWith("GRID") })) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (st in rowStyles) {
                        val selected = st.name == current
                        Box(
                            Modifier.weight(1f).aspectRatio(0.8f).clip(RoundedCornerShape(12.dp)).background(c.paper)
                                .border(if (selected) 2.5.dp else 0.7.dp, if (selected) c.accent else c.separator, RoundedCornerShape(12.dp))
                                .paperPattern(st.name, c.separator) { 0f }
                                .clickable { onPick(st) },
                            contentAlignment = Alignment.Center,
                        ) { if (st == PaperStyle.NONE) Text("None", style = OrangeType.footnote, color = c.secondaryLabel) }
                    }
                    repeat(3 - rowStyles.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

// ---------- Add / edit link ----------

internal class LinkSheetState(val editing: Pair<String, company.kunj.orangenotes.core.model.Span>? = null, val initialUrl: String = "", val initialName: String = "")

@Composable
internal fun BoxScope.LinkSheet(
    state: LinkSheetState, currentNoteId: String, bottomInset: Dp, onDismiss: () -> Unit,
    onSubmit: (url: String, name: String) -> Unit, onPickNote: (NoteSummary, name: String) -> Unit, onRemove: (() -> Unit)?,
) {
    val c = OrangeTheme.colors
    var url by remember { mutableStateOf(state.initialUrl) }
    var name by remember { mutableStateOf(state.initialName) }
    val notes by remember { AppGraph.repo.observeNotes(NoteFilter.All) }.collectAsState(emptyList<NoteSummary>())
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    val looksLikeUrl = url.contains("://") || url.contains('.') && !url.contains(' ')
    val q = url.trim()
    val matches = if (q.isEmpty() || looksLikeUrl) emptyList() else notes.filter { it.id != currentNoteId && !it.locked && it.title.contains(q, ignoreCase = true) }.take(6)
    EditorSheet(if (state.editing != null) "Edit Link" else "Add Link", bottomInset, onDismiss, onDone = { if (url.isNotBlank()) onSubmit(url, name) else onDismiss() }) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(if (c.isDark) c.fill else c.card)) {
                SheetTextField(url, { url = it }, "URL or note title", Modifier.padding(horizontal = 16.dp, vertical = 14.dp), fr, KeyboardType.Uri, ImeAction.Next)
                Box(Modifier.fillMaxWidth().padding(start = 16.dp).height(0.5.dp).background(c.separator))
                SheetTextField(name, { name = it }, "Name (optional)", Modifier.padding(horizontal = 16.dp, vertical = 14.dp), capitalization = KeyboardCapitalization.Sentences,
                    onImeAction = { if (url.isNotBlank()) onSubmit(url, name) })
            }
            if (matches.isNotEmpty()) {
                Text("LINK TO NOTE", style = OrangeType.footnote, color = c.secondaryLabel, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp))
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(if (c.isDark) c.fill else c.card)) {
                    matches.forEachIndexed { i, n ->
                        if (i > 0) Box(Modifier.fillMaxWidth().padding(start = 16.dp).height(0.5.dp).background(c.separator))
                        Row(Modifier.fillMaxWidth().clickable { onPickNote(n, name) }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(n.title.ifBlank { "New Note" }, style = OrangeType.body, color = c.label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Icon(Icons.Rounded.ChevronRight, null, tint = c.tertiaryLabel, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
            if (onRemove != null) {
                Box(Modifier.padding(top = 16.dp).fillMaxWidth().height(50.dp).clip(RoundedCornerShape(24.dp)).background(if (c.isDark) c.fill else c.card).clickable(onClick = onRemove), contentAlignment = Alignment.Center) {
                    Text("Remove Link", style = OrangeType.body, color = c.red)
                }
            }
        }
    }
}

// ---------- Lock placeholder ----------

@Composable
internal fun LockedPlaceholder(modifier: Modifier = Modifier, onView: () -> Unit) {
    val c = OrangeTheme.colors
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Outlined.Lock, null, tint = c.gray, modifier = Modifier.size(56.dp))
        Text("This note is locked", style = OrangeType.title3, color = c.label, modifier = Modifier.padding(top = 14.dp))
        Text("Use your passcode or biometrics to view it.", style = OrangeType.subheadline, color = c.secondaryLabel, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp, start = 40.dp, end = 40.dp))
        Box(
            Modifier.padding(top = 18.dp).height(44.dp).clip(RoundedCornerShape(50)).clickable(remember { MutableInteractionSource() }, indication = null, onClick = onView).padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center,
        ) { Text("View Note", style = OrangeType.body, color = c.accent) }
    }
}
