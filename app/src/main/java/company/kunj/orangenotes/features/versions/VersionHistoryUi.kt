package company.kunj.orangenotes.features.versions

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.NoteEntity
import company.kunj.orangenotes.core.data.NoteVersionEntity
import company.kunj.orangenotes.core.data.VersionReason
import company.kunj.orangenotes.core.model.DocumentText
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.ui.GroupedCard
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.core.ui.RowSeparator
import company.kunj.orangenotes.features.noteslist.rememberUse24Hour
import company.kunj.orangenotes.features.noteslist.ui.BackButton
import company.kunj.orangenotes.features.noteslist.ui.DialogsHost
import company.kunj.orangenotes.features.noteslist.ui.GroupCaption
import company.kunj.orangenotes.features.noteslist.ui.LargeTitleScaffold
import company.kunj.orangenotes.features.noteslist.ui.SearchUiState
import company.kunj.orangenotes.features.noteslist.ui.findFragmentActivity
import company.kunj.orangenotes.features.noteslist.ui.rememberDialogs
import company.kunj.orangenotes.features.security.NoteLock
import company.kunj.orangenotes.nav.Navigator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.ZoneId

/** One entry of the list, with its decoded document and the word change against the next newer version. */
internal data class VersionRow(val version: NoteVersionEntity, val doc: NoteDocument?, val delta: TextDiff.WordDelta?, val title: String)

internal data class HistoryState(
    val loading: Boolean = true,
    val note: NoteEntity? = null,
    /** False while the note is locked and the session is not unlocked: nothing may be shown. */
    val canShow: Boolean = false,
    val current: NoteDocument? = null,
    val rows: List<VersionRow> = emptyList(),
)

internal class VersionHistoryViewModel(val noteId: String) : ViewModel() {
    private val repo = AppGraph.repo
    private val docCache = HashMap<String, NoteDocument?>()

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<HistoryState> = combine(repo.observeNote(noteId), NoteVersions.observeVersions(noteId), NoteLock.sessionUnlocked) { n, vs, u -> Triple(n, vs, u) }
        .mapLatest { (n, vs, unlocked) ->
            if (n == null) return@mapLatest HistoryState(loading = false)
            if (n.locked && !unlocked) { docCache.clear(); return@mapLatest HistoryState(loading = false, note = n, canShow = false) }
            val current = repo.getDocument(noteId)
            val currentText = TextDiff.plainText(current)
            var newerText = currentText
            val rows = vs.map { v ->
                val doc = docCache.getOrPut(v.id) { NoteVersions.decode(v) }
                val text = doc?.let(TextDiff::plainText)
                val delta = text?.let { TextDiff.wordDelta(it, newerText) }
                if (text != null) newerText = text
                VersionRow(v, doc, delta, doc?.let { DocumentText.derive(it).title }.orEmpty())
            }
            HistoryState(loading = false, note = n, canShow = true, current = current, rows = rows)
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryState())

    fun snapshotNow(onDone: (Boolean) -> Unit) = viewModelScope.launch { onDone(NoteVersions.snapshotNow(noteId, VersionReason.MANUAL) != null) }
    fun restore(id: String, onDone: (Boolean) -> Unit) = viewModelScope.launch { onDone(NoteVersions.restore(id)) }
    fun delete(id: String) = viewModelScope.launch { NoteVersions.deleteVersion(id) }
}

internal fun reasonLabel(r: VersionReason): String? = when (r) {
    VersionReason.AUTO -> null
    VersionReason.MANUAL -> "Saved Manually"
    VersionReason.BEFORE_RESTORE -> "Before Restore"
    VersionReason.BEFORE_IMPORT -> "Before Import"
}

@Composable
internal fun VersionHistoryImpl(noteId: String, nav: Navigator) {
    val vm: VersionHistoryViewModel = viewModel(key = "versions-$noteId") { VersionHistoryViewModel(noteId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val c = OrangeTheme.colors
    val dialogs = rememberDialogs()
    val context = LocalContext.current
    val use24 = rememberUse24Hour()
    val zone = remember { ZoneId.systemDefault() }
    val now = remember(state) { System.currentTimeMillis() }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }

    fun authenticate() {
        val act = context.findFragmentActivity() ?: return
        NoteLock.authenticate(act, "View version history") { }
    }
    val lockedOut = state.note?.locked == true && !state.canShow && !state.loading
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(lockedOut) { if (lockedOut && !asked) { asked = true; authenticate() } }
    if (!state.canShow && openId != null) openId = null

    Box(Modifier.fillMaxSize()) {
        LargeTitleScaffold(
            title = "Version History",
            listState = rememberLazyListState(),
            search = remember { SearchUiState() },
            onCompose = {},
            searchContent = { _: PaddingValues -> },
            topLeft = { BackButton(nav.back) },
            showBottomBar = false,
        ) {
            item(key = "subtitle") {
                val title = state.note?.title?.ifBlank { "New Note" } ?: ""
                Text(
                    title, style = OrangeType.subheadline, color = c.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 4.dp),
                )
            }
            if (lockedOut) {
                item(key = "locked") { LockedCard { authenticate() } }
                return@LargeTitleScaffold
            }
            if (state.loading || state.note == null) return@LargeTitleScaffold
            item(key = "current") {
                Spacer(Modifier.height(12.dp))
                GroupedCard(Modifier.padding(horizontal = 16.dp)) {
                    HistoryRow(
                        title = "Current Version",
                        subtitle = "Edited " + DayLabels.dayAndTime(state.note!!.updatedAt, now, use24, zone),
                        leadingDot = true,
                    ) { openId = CURRENT }
                    RowSeparator(16.dp)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable {
                            vm.snapshotNow { ok -> toast = if (ok) "Version Saved" else "No Changes to Save" }
                        }.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Save, null, tint = c.accent, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Save Version Now", style = OrangeType.body, color = c.accent)
                    }
                }
            }
            if (state.rows.isEmpty()) {
                item(key = "empty") {
                    Column(Modifier.fillMaxWidth().padding(top = 48.dp, start = 40.dp, end = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.History, null, tint = c.tertiaryLabel, modifier = Modifier.size(44.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("No Earlier Versions", style = OrangeType.headline, color = c.label)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "A version is saved each time you come back to edit this note.", style = OrangeType.subheadline,
                            color = c.secondaryLabel, textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                val today = DayLabels.date(now, zone)
                val groups = state.rows.groupBy { DayLabels.date(it.version.createdAt, zone) }
                for ((day, rows) in groups) {
                    item(key = "day-$day") {
                        GroupCaption(DayLabels.day(day, today), header = true)
                        GroupedCard(Modifier.padding(horizontal = 16.dp)) {
                            rows.forEachIndexed { i, r ->
                                if (i > 0) RowSeparator(16.dp)
                                VersionListRow(r, use24, zone) { openId = r.version.id }
                            }
                        }
                    }
                }
            }
            item(key = "footer") {
                GroupCaption(
                    "Orange Notes keeps a version when you start editing after a pause. Older versions are thinned out over time. Versions are stored only on this device" +
                        if (state.note?.locked == true) " and are encrypted like the note." else ".",
                )
            }
        }

        AnimatedVisibility(
            visible = openId != null && state.canShow,
            enter = slideInHorizontally(spring(dampingRatio = 0.9f, stiffness = 420f)) { it } + fadeIn(tween(120)),
            exit = slideOutHorizontally(tween(260)) { it } + fadeOut(tween(220)),
        ) {
            val id = rememberLastNonNull(openId)
            BackHandler { openId = null }
            if (id == CURRENT) {
                VersionPreviewPage(
                    title = "Current Version", subtitle = state.note?.let { "Edited " + DayLabels.dayAndTime(it.updatedAt, now, use24, zone) }.orEmpty(),
                    doc = state.current ?: NoteDocument(), current = null, reason = null,
                    onBack = { openId = null }, onCopy = { toast = "Copied" }, onDelete = null, onRestore = null,
                )
            } else {
                val row = state.rows.firstOrNull { it.version.id == id }
                if (row != null) VersionPreviewPage(
                    title = DayLabels.dayAndTime(row.version.createdAt, now, use24, zone),
                    subtitle = if (row.version.charCount > 0) "${row.version.charCount} characters" else "",
                    doc = row.doc ?: NoteDocument(), current = state.current, reason = reasonLabel(row.version.reason),
                    onBack = { openId = null },
                    onCopy = { toast = "Copied" },
                    onDelete = {
                        dialogs.confirm("Delete This Version?", "This version will be removed from the note's history.", "Delete") {
                            vm.delete(row.version.id); openId = null
                        }
                    },
                    onRestore = {
                        dialogs.confirm(
                            "Restore This Version?",
                            "The note will be replaced with this version. Its current text is saved as a version first, so you can go back.",
                            "Restore", destructive = false,
                        ) {
                            vm.restore(row.version.id) { ok -> if (ok) { openId = null; nav.back() } else toast = "Could Not Restore" }
                        }
                    },
                )
            }
        }

        Toast(toast) { toast = null }
        DialogsHost(dialogs)
    }
}

private const val CURRENT = "__current__"

@Composable
private fun <T : Any> rememberLastNonNull(value: T?): T? {
    val holder = remember { arrayOfNulls<Any>(1) }
    if (value != null) holder[0] = value
    @Suppress("UNCHECKED_CAST")
    return holder[0] as T?
}

private fun words(n: Int) = if (n == 1) "word" else "words"

@Composable
private fun HistoryRow(title: String, subtitle: String, leadingDot: Boolean, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 10.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingDot) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(c.accent))
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = OrangeType.headline, color = c.label)
            Text(subtitle, style = OrangeType.subheadline, color = c.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = c.gray3, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun VersionListRow(r: VersionRow, use24: Boolean, zone: ZoneId, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(DayLabels.time(r.version.createdAt, use24, zone), style = OrangeType.body, color = c.label)
                reasonLabel(r.version.reason)?.let { label ->
                    Spacer(Modifier.width(8.dp))
                    Badge(label, if (r.version.reason == VersionReason.MANUAL) c.accent else c.blue)
                }
            }
            if (r.title.isNotBlank()) Text(r.title, style = OrangeType.subheadline, color = c.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            DeltaLine(r.delta)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = c.gray3, modifier = Modifier.size(22.dp))
    }
}

@Composable
internal fun DeltaLine(d: TextDiff.WordDelta?) {
    val c = OrangeTheme.colors
    if (d == null) { Text("Can't be read", style = OrangeType.footnote, color = c.tertiaryLabel); return }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (d.isEmpty) Text("No text changes", style = OrangeType.footnote, color = c.tertiaryLabel)
        if (d.added > 0) Text("+${d.added} ${words(d.added)}", style = OrangeType.footnote, color = c.green)
        if (d.removed > 0) Text("−${d.removed} ${words(d.removed)}", style = OrangeType.footnote, color = c.red)
    }
}

@Composable
internal fun Badge(text: String, color: androidx.compose.ui.graphics.Color) {
    Box(Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.15f)).padding(horizontal = 8.dp, vertical = 2.dp)) {
        Text(text, style = OrangeType.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = color, maxLines = 1)
    }
}

@Composable
private fun LockedCard(onUnlock: () -> Unit) {
    val c = OrangeTheme.colors
    Column(Modifier.fillMaxWidth().padding(top = 72.dp, start = 40.dp, end = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Outlined.Lock, null, tint = c.secondaryLabel, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(12.dp))
        Text("This note is locked.", style = OrangeType.title3, color = c.label)
        Spacer(Modifier.height(6.dp))
        Text("Unlock it to see its earlier versions.", style = OrangeType.subheadline, color = c.secondaryLabel, textAlign = TextAlign.Center)
        Spacer(Modifier.height(18.dp))
        Box(
            Modifier.clip(RoundedCornerShape(50)).background(c.accent).clickable(onClick = onUnlock).padding(horizontal = 22.dp, vertical = 12.dp),
        ) { Text("View Version History", style = OrangeType.headline, color = c.onAccent) }
    }
}

/** Short-lived capsule message ("Copied", "Version Saved"). */
@Composable
internal fun Toast(text: String?, onGone: () -> Unit) {
    val c = OrangeTheme.colors
    val shown = rememberLastNonNull(text)
    LaunchedEffect(text) { if (text != null) { kotlinx.coroutines.delay(1600); onGone() } }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(text != null, enter = fadeIn(tween(150)), exit = fadeOut(tween(250))) {
            Box(
                Modifier.padding(bottom = 120.dp).clip(RoundedCornerShape(50)).background(if (c.isDark) c.fill else androidx.compose.ui.graphics.Color(0xE6202022))
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            ) { Text(shown.orEmpty(), style = OrangeType.subheadline, color = androidx.compose.ui.graphics.Color.White) }
        }
    }
}
