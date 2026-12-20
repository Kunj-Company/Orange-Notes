package company.kunj.orangenotes.features.folders

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.FolderNode
import company.kunj.orangenotes.core.data.SystemFolders
import company.kunj.orangenotes.core.data.TagMatch
import company.kunj.orangenotes.core.data.TriState
import company.kunj.orangenotes.core.ui.GroupedCard
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.core.ui.RowSeparator
import company.kunj.orangenotes.features.noteslist.ui.DialogsHost
import company.kunj.orangenotes.features.noteslist.ui.GroupCaption
import company.kunj.orangenotes.features.noteslist.ui.IosSheet
import company.kunj.orangenotes.features.noteslist.ui.MenuAction
import company.kunj.orangenotes.features.noteslist.ui.MenuSeparator
import company.kunj.orangenotes.features.noteslist.ui.MenuSpec
import company.kunj.orangenotes.features.noteslist.ui.PromptSpec
import company.kunj.orangenotes.features.noteslist.ui.SegmentedControl
import company.kunj.orangenotes.features.noteslist.ui.TagChip
import company.kunj.orangenotes.features.noteslist.ui.menuAnchor
import company.kunj.orangenotes.features.noteslist.ui.rememberAnchor
import company.kunj.orangenotes.features.noteslist.ui.rememberDialogs
import company.kunj.orangenotes.features.noteslist.ui.rememberLast

/** Glyph for a folder row: gear for Smart Folders, note for Quick Notes, folder otherwise. */
fun folderIcon(node: FolderNode): ImageVector = when {
    node.isSmart -> Icons.Outlined.Settings
    node.folder.id == SystemFolders.QUICK_NOTES -> Icons.Outlined.StickyNote2
    else -> Icons.Outlined.Folder
}

/** What a folder picker is choosing for; shown as the sheet title and subtitle. */
class FolderPickRequest(
    val title: String,
    val subtitle: String? = null,
    val targets: List<FolderNode>,
    /** Folder currently holding the item (ticked, not selectable). */
    val currentId: String? = null,
    /** Offer "On My Phone" (top level) — for moving folders. */
    val allowTopLevel: Boolean = false,
    val currentIsTopLevel: Boolean = false,
    val onPick: (folderId: String?) -> Unit,
)

/** The "Select a folder" sheet used by Move (notes) and Move This Folder. */
@Composable
fun FolderPickerSheet(request: FolderPickRequest?, onDismiss: () -> Unit) {
    val shown = rememberLast(request)
    val dialogs = rememberDialogs()
    IosSheet(visible = request != null, onDismiss = onDismiss, title = shown?.title ?: "Select a folder") {
        val r = shown ?: return@IosSheet
        val c = OrangeTheme.colors
        r.subtitle?.let {
            Text(it, style = OrangeType.subheadline, color = c.secondaryLabel, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 32.dp).padding(bottom = 12.dp))
        }
        GroupedCard(Modifier.padding(horizontal = 16.dp)) {
            PickerRow(Icons.Outlined.CreateNewFolder, "New Folder", depth = 0, tint = c.accent, textColor = c.accent) {
                dialogs.prompt = PromptSpec("New Folder", "Enter a name for this folder.", placeholder = "Name", onConfirm = { name ->
                    AppGraph.appScope.launchIo { val f = AppGraph.repo.createFolder(name); onMain { onDismiss(); r.onPick(f.id) } }
                })
            }
        }
        Spacer(Modifier.height(18.dp))
        GroupedCard(Modifier.padding(horizontal = 16.dp)) {
            if (r.allowTopLevel) {
                PickerRow(Icons.Outlined.Folder, "On My Phone", 0, c.accent, enabled = !r.currentIsTopLevel, checked = r.currentIsTopLevel) { onDismiss(); r.onPick(null) }
                if (r.targets.isNotEmpty()) RowSeparator(56.dp)
            }
            r.targets.forEachIndexed { i, n ->
                val current = n.folder.id == r.currentId
                PickerRow(folderIcon(n), n.folder.name, n.depth + if (r.allowTopLevel) 1 else 0, c.accent, enabled = !current, checked = current) { onDismiss(); r.onPick(n.folder.id) }
                if (i < r.targets.lastIndex) RowSeparator(56.dp)
            }
        }
        DialogsHost(dialogs)
    }
}

@Composable
private fun PickerRow(icon: ImageVector, name: String, depth: Int, tint: Color, textColor: Color? = null, enabled: Boolean = true, checked: Boolean = false, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).heightIn(min = 52.dp).padding(start = 16.dp + 20.dp * depth, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint.copy(alpha = if (enabled) 1f else 0.45f), modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(14.dp))
        Text(name, style = OrangeType.body, color = (textColor ?: c.label).copy(alpha = if (enabled) 1f else 0.45f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (checked) Icon(Icons.Rounded.Check, "Current folder", tint = c.secondaryLabel, modifier = Modifier.size(20.dp))
    }
}

/** Single-line text field inside a grouped card. */
@Composable
fun CardTextField(value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit, placeholder: String, modifier: Modifier = Modifier, autoFocus: Boolean = false, onDone: () -> Unit = {}) {
    val c = OrangeTheme.colors
    val focus = remember { FocusRequester() }
    if (autoFocus) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Box(modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
        if (value.text.isEmpty()) Text(placeholder, style = OrangeType.body, color = c.tertiaryLabel)
        BasicTextField(
            value, onValueChange, singleLine = true, textStyle = OrangeType.body.copy(color = c.label), cursorBrush = SolidColor(c.accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
        )
    }
}

/** "New Folder" sheet state: where the folder goes. */
class NewFolderRequest(val parentId: String? = null, val parentName: String? = null)

/** New Folder sheet: name field + "Make Into Smart Folder". */
@Composable
fun NewFolderSheet(request: NewFolderRequest?, onDismiss: () -> Unit, onCreate: (name: String, parentId: String?) -> Unit, onMakeSmart: (name: String, parentId: String?) -> Unit) {
    val shown = rememberLast(request)
    var name by remember(shown) { mutableStateOf(TextFieldValue("New Folder", TextRange(0, "New Folder".length))) }
    val valid = name.text.isNotBlank()
    fun submit() { if (valid) { onDismiss(); onCreate(name.text.trim(), shown?.parentId) } }
    IosSheet(visible = request != null, onDismiss = onDismiss, title = "New Folder", onDone = ::submit, doneEnabled = valid) {
        val c = OrangeTheme.colors
        GroupedCard(Modifier.padding(horizontal = 16.dp)) {
            CardTextField(name, { name = it }, "Name", autoFocus = true, onDone = ::submit)
        }
        shown?.parentName?.let { GroupCaption("This folder will be created inside “$it”.") }
        Spacer(Modifier.height(22.dp))
        GroupedCard(Modifier.padding(horizontal = 16.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable { onDismiss(); onMakeSmart(name.text.trim(), shown?.parentId) }.heightIn(min = 52.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Settings, null, tint = c.accent, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(14.dp))
                Text("Make Into Smart Folder", style = OrangeType.body, color = c.accent, modifier = Modifier.weight(1f))
                Icon(Icons.Rounded.ChevronRight, null, tint = c.gray3, modifier = Modifier.size(22.dp))
            }
        }
        GroupCaption("Organise using tags and other filters.")
    }
}

/** Smart Folder sheet request. [folderId] null = create, otherwise edit that folder's filters. */
class SmartFolderRequest(val initial: SmartFilterEditorState, val folderId: String? = null, val parentId: String? = null)

/** "New Smart Folder" / "Edit Smart Folder": name, all/any, Enabled Filters and Select Filters. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmartFolderSheet(request: SmartFolderRequest?, onDismiss: () -> Unit, onSave: (SmartFolderRequest, SmartFilterEditorState) -> Unit) {
    val shown = rememberLast(request)
    var st by remember(shown) { mutableStateOf(shown?.initial ?: SmartFilterEditorState()) }
    var name by remember(shown) { mutableStateOf(TextFieldValue(shown?.initial?.name.orEmpty())) }
    val dialogs = rememberDialogs()
    val repo = AppGraph.repo
    val tags by remember { repo.observeTags() }.collectAsStateWithLifecycle(emptyList())
    val tree by remember { repo.observeFolderTree() }.collectAsStateWithLifecycle(emptyList())
    val valid = st.copy(name = name.text).isValid
    IosSheet(
        visible = request != null, onDismiss = onDismiss,
        title = if (shown?.folderId == null) "New Smart Folder" else "Edit Smart Folder",
        onDone = { shown?.let { onDismiss(); onSave(it, st.copy(name = name.text.trim())) } }, doneEnabled = valid,
    ) {
        val c = OrangeTheme.colors
        val folderNames = remember(tree) { tree.associate { it.folder.id to it.folder.name } }
        GroupedCard(Modifier.padding(horizontal = 16.dp)) { CardTextField(name, { name = it }, "Name", autoFocus = name.text.isEmpty()) }

        GroupCaption("Include notes matching", header = true)
        SegmentedControl(listOf(true to "All Filters", false to "Any Filter"), st.filter.matchAll, { st = st.withMatchAll(it) }, Modifier.padding(horizontal = 16.dp).fillMaxWidth())

        val enabled = st.enabledFields
        if (enabled.isNotEmpty()) {
            GroupCaption("Enabled Filters", header = true)
            GroupedCard(Modifier.padding(horizontal = 16.dp)) {
                enabled.forEachIndexed { i, field ->
                    val anchor = rememberAnchor()
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 14.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircleGlyph(Icons.Rounded.Remove, c.red, "Remove ${field.label} filter") { st = st.disable(field) }
                        Spacer(Modifier.width(12.dp))
                        Text(field.label, style = OrangeType.body, color = c.label, modifier = Modifier.weight(1f), maxLines = 1)
                        Row(
                            Modifier.menuAnchor(anchor).clip(CircleShape).clickable { dialogs.menu = MenuSpec(optionMenu(field, st) { st = it }, anchor.value) }.padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(st.valueLabel(field, folderNames), style = OrangeType.body, color = c.accent, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 4.dp).widthIn(max = 170.dp))
                            Icon(Icons.Rounded.UnfoldMore, null, tint = c.accent, modifier = Modifier.size(18.dp))
                        }
                    }
                    when (field) {
                        SmartField.TAGS -> ChipPicker(
                            if (tags.isEmpty() && st.filter.tags.isEmpty()) "No tags yet. Type #tag in a note to create one." else null,
                            (tags.map { it.name } + st.filter.tags).distinctBy { it.lowercase() }.map { it to "#$it" },
                            isOn = { t -> st.filter.tags.any { it.equals(t, true) } }, onToggle = { st = st.toggleTag(it) },
                        )
                        SmartField.FOLDERS -> ChipPicker(
                            null, tree.filter { !it.isSmart && it.folder.id != shown?.folderId }.map { it.folder.id to it.folder.name },
                            isOn = { it in st.filter.folderIds }, onToggle = { st = st.toggleFolder(it) },
                        )
                        SmartField.ATTACHMENTS -> ChipPicker(
                            null, AttachmentOption.entries.map { it.name to it.label },
                            isOn = { st.hasAttachmentOption(AttachmentOption.valueOf(it)) }, onToggle = { st = st.toggleAttachment(AttachmentOption.valueOf(it)) },
                        )
                        else -> {}
                    }
                    if (i < enabled.lastIndex) RowSeparator(54.dp)
                }
            }
        }

        val available = st.availableFields
        if (available.isNotEmpty()) {
            GroupCaption("Select Filters", header = true)
            GroupedCard(Modifier.padding(horizontal = 16.dp)) {
                available.forEachIndexed { i, field ->
                    Row(
                        Modifier.fillMaxWidth().clickable { st = st.enable(field) }.heightIn(min = 52.dp).padding(start = 14.dp, end = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircleGlyph(Icons.Rounded.Add, c.green, "Add ${field.label} filter") { st = st.enable(field) }
                        Spacer(Modifier.width(12.dp))
                        Text(field.label, style = OrangeType.body, color = c.label, modifier = Modifier.weight(1f))
                        Text("Off", style = OrangeType.body, color = c.secondaryLabel)
                    }
                    if (i < available.lastIndex) RowSeparator(54.dp)
                }
            }
        }
        GroupCaption("Smart Folders collect notes from every folder that match these filters. Notes can't be moved into a Smart Folder.")
        DialogsHost(dialogs)
    }
}

@Composable
private fun CircleGlyph(icon: ImageVector, color: Color, description: String, onClick: () -> Unit) {
    Box(Modifier.size(24.dp).clip(CircleShape).background(color).clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, description, tint = Color.White, modifier = Modifier.size(18.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipPicker(emptyText: String?, options: List<Pair<String, String>>, isOn: (String) -> Boolean, onToggle: (String) -> Unit) {
    val c = OrangeTheme.colors
    if (emptyText != null) {
        Text(emptyText, style = OrangeType.footnote, color = c.secondaryLabel, modifier = Modifier.padding(start = 54.dp, end = 16.dp, bottom = 12.dp))
        return
    }
    FlowRow(
        Modifier.fillMaxWidth().padding(start = 54.dp, end = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (id, label) ->
            TagChip(label, selected = isOn(id), onCard = true, modifier = Modifier.clip(CircleShape).clickable { onToggle(id) })
        }
    }
}

/** The value menu of one enabled filter row. */
private fun optionMenu(field: SmartField, st: SmartFilterEditorState, update: (SmartFilterEditorState) -> Unit): List<MenuAction> = when (field) {
    SmartField.TAGS -> listOf(
        MenuAction("Any Selected Tag", checked = st.filter.tagMatch == TagMatch.ANY) { update(st.withTagMatch(TagMatch.ANY)) },
        MenuAction("All Selected Tags", checked = st.filter.tagMatch == TagMatch.ALL) { update(st.withTagMatch(TagMatch.ALL)) },
    )
    SmartField.DATE_CREATED -> SmartFilterEditorState.dateModes.map { m ->
        MenuAction(SmartFilterEditorState.dateLabel(m), checked = st.filter.created == m) { update(st.withCreated(m)) }
    }
    SmartField.DATE_EDITED -> SmartFilterEditorState.dateModes.map { m ->
        MenuAction(SmartFilterEditorState.dateLabel(m), checked = st.filter.edited == m) { update(st.withEdited(m)) }
    }
    SmartField.CHECKLISTS -> SmartFilterEditorState.checklistModes.map { m ->
        MenuAction(SmartFilterEditorState.checklistLabel(m), checked = st.filter.checklists == m) { update(st.withChecklists(m)) }
    }
    SmartField.ATTACHMENTS -> AttachmentOption.entries.map { o ->
        MenuAction(o.label, checked = st.hasAttachmentOption(o)) { update(st.toggleAttachment(o)) }
    }
    SmartField.FOLDERS -> listOf(MenuAction("Include Selected", checked = true))
    SmartField.QUICK_NOTES, SmartField.PINNED, SmartField.LOCKED -> listOf(TriState.INCLUDE, TriState.EXCLUDE).map { t ->
        MenuAction(SmartFilterEditorState.triLabel(t), checked = st.tri(field) == t) { update(st.withTri(field, t)) }
    }
}
