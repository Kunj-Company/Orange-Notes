package company.kunj.orangenotes.features.reminders

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.NoteFilter
import company.kunj.orangenotes.core.data.NoteSummary
import company.kunj.orangenotes.core.data.ReminderEntity
import company.kunj.orangenotes.core.data.ReminderRepeat
import company.kunj.orangenotes.core.data.ReminderState
import company.kunj.orangenotes.core.ui.GlassIconButton
import company.kunj.orangenotes.core.ui.GlassMenu
import company.kunj.orangenotes.core.ui.GlassMenuDivider
import company.kunj.orangenotes.core.ui.GlassMenuItem
import company.kunj.orangenotes.core.ui.GlassSurface
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.core.ui.RowSeparator
import company.kunj.orangenotes.features.noteslist.ui.BackButton
import company.kunj.orangenotes.features.noteslist.ui.DialogsHost
import company.kunj.orangenotes.features.noteslist.ui.LargeTitleScaffold
import company.kunj.orangenotes.features.noteslist.ui.OverlayHost
import company.kunj.orangenotes.features.noteslist.ui.SearchUiState
import company.kunj.orangenotes.features.noteslist.ui.SwipeAction
import company.kunj.orangenotes.features.noteslist.ui.SwipeRow
import company.kunj.orangenotes.features.noteslist.ui.cardShape
import company.kunj.orangenotes.features.noteslist.ui.rememberDialogs
import company.kunj.orangenotes.features.noteslist.ui.rememberSwipeCoordinator
import company.kunj.orangenotes.nav.Navigator
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.ZoneId

/** Smart lists of the Reminders screen (iOS Reminders tiles). */
enum class SmartList(val title: String) { TODAY("Today"), SCHEDULED("Scheduled"), ALL("All"), FLAGGED("Flagged"), COMPLETED("Completed") }

/** Which active reminders a smart list shows (pure; used by the screen and tests). */
fun filterFor(list: SmartList, all: List<ReminderEntity>, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<ReminderEntity> = when (list) {
    SmartList.COMPLETED -> all.filter { it.state == ReminderState.DONE && !it.deleted }.sortedByDescending { it.completedAt ?: it.updatedAt }
    else -> all.filter { it.state == ReminderState.ACTIVE && !it.deleted }.filter { r ->
        when (list) {
            SmartList.TODAY -> ReminderRules.isDueToday(r, now, zone)
            SmartList.SCHEDULED -> r.dueAt != null
            SmartList.FLAGGED -> r.flagged
            else -> true
        }
    }.sortedWith(compareBy<ReminderEntity> { it.dueAt == null }.thenBy { it.dueAt ?: 0 }.thenBy { it.createdAt })
}

@Composable
internal fun RemindersScreenContent(nav: Navigator) = OverlayHost {
    val c = OrangeTheme.colors
    val context = LocalContext.current
    val is24h = remember { android.text.format.DateFormat.is24HourFormat(context) }
    val scope = rememberCoroutineScope()
    val all by remember { ReminderStore.observeAll() }.collectAsState(emptyList())
    val notes by remember { AppGraph.repo.observeNotes(NoteFilter.All) }.collectAsState(emptyList<NoteSummary>())
    val noteMap = remember(notes) { notes.associateBy { it.id } }
    var list by rememberSaveable { mutableStateOf(SmartList.ALL) }
    var now by remember { mutableLongStateOf(ReminderStore.clock()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = ReminderStore.clock() } }
    val listState = rememberLazyListState()
    val search = remember { SearchUiState() }
    val swipe = rememberSwipeCoordinator()
    val dialogs = rememberDialogs()
    val gate = rememberNotificationGate()
    val detail = remember { ReminderDetailState() }
    val completing = remember { mutableStateListOf<String>() }
    var menu by remember { mutableStateOf(false) }

    androidx.activity.compose.BackHandler(enabled = list != SmartList.ALL) { list = SmartList.ALL }
    val shown = filterFor(list, all, now)
    val suggestions = all.filter { it.state == ReminderState.SUGGESTED && !it.deleted && it.noteId != null && it.noteId in noteMap }
    val counts = SmartList.entries.associateWith { filterFor(it, all, now).size }

    fun noteLabel(r: ReminderEntity): String? = r.noteId?.let { noteMap[it] }?.let { if (it.locked) "Locked Note" else it.title.ifBlank { "New Note" } }

    fun toggle(r: ReminderEntity) {
        if (r.state == ReminderState.DONE) { scope.launch { ReminderStore.reopen(r.id) }; return }
        if (r.id in completing) { completing.remove(r.id); return }
        completing += r.id
        scope.launch {
            delay(650) // iOS lets the filled circle show for a moment before the row leaves.
            if (r.id in completing) { ReminderStore.complete(r.id); completing.remove(r.id) }
        }
    }

    LargeTitleScaffold(
        title = if (list == SmartList.ALL) "Reminders" else list.title,
        listState = listState, search = search, onCompose = {}, searchContent = {},
        topLeft = { BackButton { if (list != SmartList.ALL) list = SmartList.ALL else nav.back() } },
        topRight = {
            Box {
                GlassIconButton(Icons.Rounded.MoreHoriz, "More", { menu = true })
                GlassMenu(menu, { menu = false }, listOf(
                    GlassMenuItem(if (list == SmartList.COMPLETED) "Hide Completed" else "Show Completed", Icons.Rounded.Check) {
                        menu = false; list = if (list == SmartList.COMPLETED) SmartList.ALL else SmartList.COMPLETED
                    },
                    GlassMenuDivider,
                    GlassMenuItem("Clear Completed…", Icons.Rounded.Delete, destructive = true, enabled = (counts[SmartList.COMPLETED] ?: 0) > 0) {
                        menu = false
                        dialogs.confirm("Clear Completed Reminders?", "${counts[SmartList.COMPLETED]} completed reminders will be deleted.", "Clear") { scope.launch { ReminderStore.clearCompleted() } }
                    },
                ))
            }
        },
        bottomBar = if (list == SmartList.COMPLETED) null else ({
            NewReminderBar { title, parsed ->
                scope.launch {
                    val today = list == SmartList.TODAY && parsed == null
                    ReminderStore.create(
                        title = title,
                        dueAt = parsed?.dueAt ?: if (today) ReminderRules.startOfDay(java.time.LocalDate.now()) else null,
                        allDay = parsed?.allDay ?: today, repeat = parsed?.repeat ?: ReminderRepeat.NONE,
                        flagged = list == SmartList.FLAGGED,
                    )
                }
                if (parsed != null || list == SmartList.TODAY) gate.ensure()
            }
        }),
        showCompose = false,
        showBottomBar = list != SmartList.COMPLETED,
    ) {
        item(key = "tiles", contentType = "tiles") { SmartTiles(list, counts) { list = if (list == it) SmartList.ALL else it } }

        if (suggestions.isNotEmpty() && (list == SmartList.ALL || list == SmartList.TODAY)) {
            item(key = "sugg-h", contentType = "header") { ListHeader("Found in Your Notes", c.accent, icon = Icons.Rounded.AutoAwesome) }
            suggestions.forEachIndexed { i, s ->
                item(key = "s-" + s.id, contentType = "suggestion") {
                    Column(Modifier.animateItem().padding(horizontal = 16.dp).clip(cardShape(i, suggestions.size)).background(c.card)) {
                        SuggestionRow(
                            s, noteLabel(s) ?: "", now, is24h,
                            onAdd = { scope.launch { ReminderStore.accept(s.id) }; if (s.dueAt != null) gate.ensure() },
                            onDismiss = { scope.launch { ReminderStore.dismiss(s.id) } },
                            onOpen = { s.noteId?.let { nav.openNote(it, false) } },
                        )
                        if (i < suggestions.lastIndex) RowSeparator(16.dp)
                    }
                }
            }
            item(key = "sugg-f", contentType = "caption") {
                Text(
                    "Dates and tasks found on this phone in your notes. Nothing is sent anywhere.",
                    style = OrangeType.footnote, color = c.secondaryLabel, modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 7.dp),
                )
            }
        }

        if (list == SmartList.COMPLETED) {
            rows(shown, "done", "Completed", c.label, now, is24h, completing, swipe, ::noteLabel, ::toggle, detail::open, nav, scope)
        } else {
            val sections = shown.groupBy { ReminderRules.section(it, now) }
            for (sec in ReminderRules.Section.entries) {
                val rs = sections[sec] ?: continue
                rows(rs, sec.name, sec.title, if (sec == ReminderRules.Section.OVERDUE) c.red else c.label, now, is24h, completing, swipe, ::noteLabel, ::toggle, detail::open, nav, scope)
            }
        }
        if (shown.isEmpty()) item(key = "empty", contentType = "empty") {
            Column(Modifier.fillMaxWidth().padding(top = 48.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (list == SmartList.COMPLETED) "No Completed Reminders" else "No Reminders", style = OrangeType.title3, color = c.secondaryLabel)
                if (list != SmartList.COMPLETED) {
                    Spacer(Modifier.height(6.dp))
                    Text("Type below — “Pay rent on the 5th”, “Call mom tomorrow 6pm”.", style = OrangeType.footnote, color = c.tertiaryLabel)
                }
            }
        }
    }
    ReminderDetailHost(detail, gate) { nav.openNote(it, false) }
    DialogsHost(dialogs)
}

private fun LazyListScope.rows(
    rs: List<ReminderEntity>, key: String, title: String, titleColor: Color, now: Long, is24h: Boolean,
    completing: List<String>, swipe: company.kunj.orangenotes.features.noteslist.ui.SwipeCoordinator,
    noteLabel: (ReminderEntity) -> String?, toggle: (ReminderEntity) -> Unit, open: (ReminderEntity) -> Unit,
    nav: Navigator, scope: kotlinx.coroutines.CoroutineScope,
) {
    item(key = "h-$key", contentType = "header") { ListHeader(title, titleColor, trailing = if (key == "done") "${rs.size}" else null) }
    rs.forEachIndexed { i, r ->
        item(key = r.id, contentType = "row") {
            val c = OrangeTheme.colors
            Column(Modifier.animateItem().padding(horizontal = 16.dp).clip(cardShape(i, rs.size))) {
                SwipeRow(
                    r.id, swipe, c.card,
                    trailing = listOf(
                        SwipeAction(Icons.Rounded.Flag, if (r.flagged) "Unflag" else "Flag", c.accent) { scope.launch { ReminderStore.setFlagged(r.id, !r.flagged) } },
                        SwipeAction(Icons.Rounded.Delete, "Delete", c.red) { scope.launch { ReminderStore.delete(r.id) } },
                    ),
                ) {
                    ReminderRow(r, noteLabel(r), now, is24h, r.id in completing, onToggle = { toggle(r) }, onClick = { open(r) }, onOpenNote = { r.noteId?.let { nav.openNote(it, false) } })
                }
                if (i < rs.lastIndex) Box(Modifier.background(c.card)) { RowSeparator(54.dp) }
            }
        }
    }
}

@Composable
private fun ListHeader(text: String, color: Color, trailing: String? = null, icon: ImageVector? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, tint = color, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, style = OrangeType.title3.copy(fontWeight = FontWeight.Bold), color = color, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, style = OrangeType.body, color = OrangeTheme.colors.secondaryLabel)
    }
}

// ---------------------------------------------------------------------------------------------- tiles

@Composable
private fun SmartTiles(selected: SmartList, counts: Map<SmartList, Int>, onSelect: (SmartList) -> Unit) {
    val c = OrangeTheme.colors
    val specs = listOf(
        Triple(SmartList.TODAY, Icons.Rounded.Today, c.blue),
        Triple(SmartList.SCHEDULED, Icons.Rounded.CalendarMonth, c.red),
        Triple(SmartList.ALL, Icons.Rounded.Inbox, if (c.isDark) Color(0xFF636366) else Color(0xFF3A3A3C)),
        Triple(SmartList.FLAGGED, Icons.Rounded.Flag, c.accent),
    )
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (row in specs.chunked(2)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for ((l, icon, tint) in row) Tile(l.title, icon, tint, counts[l] ?: 0, selected == l && l != SmartList.ALL, Modifier.weight(1f)) { onSelect(l) }
            }
        }
        val done = counts[SmartList.COMPLETED] ?: 0
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.card)
                .then(if (selected == SmartList.COMPLETED) Modifier.border(2.dp, c.accent, RoundedCornerShape(18.dp)) else Modifier)
                .clickable { onSelect(SmartList.COMPLETED) }.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(30.dp).clip(CircleShape).background(c.gray), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
            Spacer(Modifier.width(10.dp))
            Text("Completed", style = OrangeType.body.copy(fontWeight = FontWeight.SemiBold), color = c.secondaryLabel, modifier = Modifier.weight(1f))
            Text("$done", style = OrangeType.body, color = c.secondaryLabel)
        }
    }
}

@Composable
private fun Tile(title: String, icon: ImageVector, tint: Color, count: Int, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    val scale by animateFloatAsState(if (selected) 0.97f else 1f, spring(dampingRatio = 0.7f), label = "tile")
    val bg by animateColorAsState(if (selected) tint.copy(alpha = if (c.isDark) 0.28f else 0.14f) else c.card, label = "tileBg")
    Column(
        modifier.graphicsLayer { scaleX = scale; scaleY = scale }.clip(RoundedCornerShape(18.dp)).background(c.card).background(bg)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
            Spacer(Modifier.weight(1f))
            Text("$count", style = OrangeType.title2.copy(fontSize = 26.sp), color = c.label)
        }
        Spacer(Modifier.height(8.dp))
        Text(title, style = OrangeType.subheadline.copy(fontWeight = FontWeight.SemiBold), color = c.secondaryLabel, maxLines = 1)
    }
}

// ---------------------------------------------------------------------------------------------- rows

/** Round iOS check circle; filled orange with a check when done. */
@Composable
fun CheckCircle(done: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 24.dp) {
    val c = OrangeTheme.colors
    val fill by animateFloatAsState(if (done) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 600f), label = "check")
    Box(
        modifier.size(size + 20.dp).clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(size).clip(CircleShape).border(1.6.dp, if (done) c.accent else c.gray3, CircleShape))
        Box(
            Modifier.size(size).graphicsLayer { scaleX = fill; scaleY = fill; alpha = fill.coerceIn(0f, 1f) }.clip(CircleShape).background(c.accent),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Check, if (done) "Completed" else "Complete", tint = c.onAccent, modifier = Modifier.size(size * 0.7f)) }
    }
}

@Composable
private fun ReminderRow(
    r: ReminderEntity, noteTitle: String?, now: Long, is24h: Boolean, completing: Boolean,
    onToggle: () -> Unit, onClick: () -> Unit, onOpenNote: () -> Unit,
) {
    val c = OrangeTheme.colors
    val done = r.state == ReminderState.DONE || completing
    val overdue = r.state == ReminderState.ACTIVE && ReminderRules.isOverdue(r, now)
    Row(
        Modifier.fillMaxWidth().background(c.card).clickable(onClick = onClick).heightIn(min = 52.dp).padding(start = 4.dp, end = 14.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CheckCircle(done, onToggle)
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(r.title, style = OrangeType.body, color = if (r.state == ReminderState.DONE) c.secondaryLabel else c.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (r.notes.isNotBlank()) Text(r.notes, style = OrangeType.footnote, color = c.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val due = r.dueAt
            if (due != null || noteTitle != null) {
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (due != null) {
                        Text(ReminderRules.dueLabel(due, r.allDay, now, is24h = is24h), style = OrangeType.footnote, color = if (overdue) c.red else c.secondaryLabel, maxLines = 1)
                        if (r.repeat != ReminderRepeat.NONE) {
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Rounded.Repeat, ReminderRules.repeatLabel(r.repeat), tint = if (overdue) c.red else c.secondaryLabel, modifier = Modifier.size(14.dp))
                        }
                    }
                    if (noteTitle != null) {
                        if (due != null) Spacer(Modifier.width(8.dp))
                        NoteChip(noteTitle, onOpenNote)
                    }
                }
            }
        }
        if (r.flagged) Icon(Icons.Rounded.Flag, "Flagged", tint = c.accent, modifier = Modifier.padding(start = 8.dp).size(18.dp))
    }
}

@Composable
private fun NoteChip(title: String, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(c.fill).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Description, null, tint = c.accent, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(4.dp))
        Text(title, style = OrangeType.caption, color = c.label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 140.dp))
    }
}


@Composable
private fun SuggestionRow(s: ReminderEntity, noteTitle: String, now: Long, is24h: Boolean, onAdd: () -> Unit, onDismiss: () -> Unit, onOpen: () -> Unit) {
    val c = OrangeTheme.colors
    Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(s.title, style = OrangeType.body.copy(fontWeight = FontWeight.SemiBold), color = c.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (s.sourceText.isNotBlank()) {
                    Text(
                        "“${s.sourceText}”", style = OrangeType.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.accent, maxLines = 1,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(c.accent.copy(alpha = 0.15f)).padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Icon(Icons.Outlined.Description, null, tint = c.secondaryLabel, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(3.dp))
                Text(noteTitle, style = OrangeType.footnote, color = c.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            s.dueAt?.let {
                Spacer(Modifier.height(2.dp))
                Text(ReminderRules.dueLabel(it, s.allDay, now, is24h = is24h) + if (s.repeat != ReminderRepeat.NONE) " · " + ReminderRules.repeatLabel(s.repeat) else "", style = OrangeType.footnote, color = c.secondaryLabel)
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.clip(RoundedCornerShape(50)).background(c.accent).clickable(onClick = onAdd).padding(horizontal = 14.dp, vertical = 7.dp)) {
            Text("Add", style = OrangeType.subheadline.copy(fontWeight = FontWeight.SemiBold), color = c.onAccent)
        }
        Spacer(Modifier.width(6.dp))
        Box(Modifier.size(32.dp).clip(CircleShape).background(c.fill).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Close, "Dismiss", tint = c.secondaryLabel, modifier = Modifier.size(16.dp))
        }
    }
}

// ---------------------------------------------------------------------------------------------- new reminder bar

/** Bottom capsule: type a reminder in plain English; a chip above shows what it will be scheduled for. */
@Composable
private fun NewReminderBar(onAdd: (title: String, parsed: ParsedReminderDate?) -> Unit) {
    val c = OrangeTheme.colors
    val focus = LocalFocusManager.current
    var text by rememberSaveable { mutableStateOf("") }
    val parsed = remember(text) { NaturalDateParser.parse(text, System.currentTimeMillis()) }
    fun submit() {
        val t = text.trim()
        if (t.isEmpty()) { focus.clearFocus(); return }
        val title = if (parsed != null) ReminderDetector.cleanTitle(NaturalDateParser.stripSpans(t, parsed.spans)).ifBlank { t } else ReminderDetector.cleanTitle(t)
        onAdd(title, parsed)
        text = ""
    }
    Column {
        if (parsed != null) {
            ParsePreviewChip(ReminderDraft().withParsed(parsed), Modifier.padding(start = 14.dp, bottom = 8.dp).clip(RoundedCornerShape(50)).background(c.card))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlassSurface(Modifier.weight(1f).height(48.dp), RoundedCornerShape(50)) {
                Row(Modifier.fillMaxWidth().height(48.dp).padding(start = 8.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(28.dp).clip(CircleShape).background(c.accent), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Add, null, tint = c.onAccent, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (text.isEmpty()) Text("New Reminder", style = OrangeType.body, color = c.accent, maxLines = 1)
                        BasicTextField(
                            text, { text = it }, singleLine = true, textStyle = OrangeType.body.copy(color = c.label), cursorBrush = SolidColor(c.accent),
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submit() }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (text.isNotBlank()) {
                        Box(Modifier.size(34.dp).clip(CircleShape).background(c.accent).clickable { submit() }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.ArrowUpward, "Add Reminder", tint = c.onAccent, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}
