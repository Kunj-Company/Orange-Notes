package company.kunj.orangenotes.features.noteslist

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.data.NoteFilter
import company.kunj.orangenotes.core.data.NoteSummary
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.core.ui.RowSeparator
import company.kunj.orangenotes.features.noteslist.logic.SearchHighlight
import company.kunj.orangenotes.features.noteslist.logic.SearchLogic
import company.kunj.orangenotes.features.noteslist.logic.SearchResults
import company.kunj.orangenotes.features.noteslist.logic.SuggestedFilter
import company.kunj.orangenotes.features.noteslist.ui.CollapsibleHeader
import company.kunj.orangenotes.features.noteslist.ui.SearchUiState
import company.kunj.orangenotes.features.noteslist.ui.SegmentedControl
import company.kunj.orangenotes.features.noteslist.ui.cardShape
import kotlinx.coroutines.delay

private class SearchData(val results: SearchResults, val excerpts: Map<String, String>, val attachments: List<AttachmentEntity>)

private fun SuggestedFilter.icon(): ImageVector = when (this) {
    SuggestedFilter.LOCKED -> Icons.Outlined.Lock
    SuggestedFilter.CHECKLISTS -> Icons.Outlined.Checklist
    SuggestedFilter.TAGS -> Icons.Outlined.Tag
    SuggestedFilter.DRAWINGS -> Icons.Outlined.Draw
    SuggestedFilter.SCANS -> Icons.Outlined.DocumentScanner
    SuggestedFilter.ATTACHMENTS -> Icons.Outlined.AttachFile
}

private fun AttachmentEntity.icon(): ImageVector = when (kind) {
    AttachmentKind.IMAGE, AttachmentKind.VIDEO -> Icons.Outlined.Image
    AttachmentKind.AUDIO -> Icons.Outlined.Audiotrack
    AttachmentKind.SCAN -> Icons.Outlined.DocumentScanner
    AttachmentKind.DRAWING -> Icons.Outlined.Draw
    AttachmentKind.FILE -> Icons.Outlined.Description
}

/**
 * Body of the search mode: "Suggested" filters before typing, then Top Hits / Notes / Attachments.
 * [scopeIds] non-null = the screen is a folder; a segmented control switches between that folder and everything.
 */
@Composable
fun SearchContent(
    search: SearchUiState,
    padding: PaddingValues,
    actions: NoteActions,
    unlocked: Boolean,
    scopeName: String? = null,
    scopeIds: Set<String>? = null,
) {
    val c = OrangeTheme.colors
    val repo = AppGraph.repo
    val allNotes by remember { repo.observeNotes(NoteFilter.All) }.collectAsStateWithLifecycle(emptyList())
    val folders by remember { repo.observeFolders() }.collectAsStateWithLifecycle(emptyList())
    val attachments by remember { repo.observeAllAttachments() }.collectAsStateWithLifecycle(emptyList())
    val folderNames = remember(folders) { folders.associate { it.id to it.name } }
    val use24 = rememberUse24Hour()
    val now = remember { System.currentTimeMillis() }
    val query = search.query
    val token = search.token
    val limitTo = if (scopeIds != null && !search.scopeAll) scopeIds else null

    val data by produceState<SearchData?>(null, query, token, limitTo, allNotes, attachments) {
        if (query.isBlank() && token == null) { value = null; return@produceState }
        if (query.isNotBlank()) delay(140)
        val base = if (query.isBlank()) allNotes.sortedByDescending { it.updatedAt } else repo.search(query)
        val refined = SearchLogic.refine(base, token, limitTo)
        val excerpts = HashMap<String, String>()
        if (query.isNotBlank()) for (n in refined.take(60)) {
            if (n.locked || SearchHighlight.hasMatch(n.snippet, query)) continue
            repo.getNote(n.id)?.plainText?.substringAfter('\n', "")?.let { body -> SearchHighlight.excerpt(body, query)?.let { excerpts[n.id] = it } }
        }
        val noteIds = allNotes.mapTo(HashSet()) { it.id }
        val atts = if (query.isBlank() || token != null) emptyList() else attachments.filter { a ->
            a.displayName.contains(query.trim(), ignoreCase = true) && a.noteId in noteIds && (limitTo == null || a.noteId in limitTo)
        }.take(30)
        value = SearchData(SearchLogic.partition(refined, query), excerpts, atts)
    }

    LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = padding) {
        item(key = "s:title") {
            Text("Search", style = OrangeType.largeTitle, color = c.label, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 6.dp))
        }
        if (scopeIds != null && scopeName != null) item(key = "s:scope") {
            SegmentedControl(
                listOf(false to "“$scopeName”", true to "All Notes"), search.scopeAll, { search.scopeAll = it },
                Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth(),
            )
        }
        val d = data
        if (d == null) {
            item(key = "s:suggested") { CollapsibleHeader("Suggested") }
            val filters = SuggestedFilter.entries
            itemsIndexed(filters, key = { _, f -> "s:f:${f.name}" }) { i, f ->
                Column(Modifier.animateItem().padding(horizontal = 16.dp).clip(cardShape(i, filters.size)).background(c.card)) {
                    Row(Modifier.fillMaxWidth().clickable { search.token = f }.heightIn(min = 52.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(f.icon(), null, tint = c.accent, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(14.dp))
                        Text(f.label, style = OrangeType.body, color = c.label)
                    }
                    if (i < filters.lastIndex) RowSeparator(54.dp)
                }
            }
        } else if (d.results.isEmpty && d.attachments.isEmpty()) {
            item(key = "s:none") {
                Column(Modifier.fillMaxWidth().padding(top = 96.dp, start = 32.dp, end = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No Results", style = OrangeType.title2, color = c.label)
                    Spacer(Modifier.heightIn(min = 6.dp))
                    Text(
                        if (query.isBlank()) "No ${token?.label?.replaceFirstChar { it.lowercase() } ?: "notes"} found." else "No results for “${query.trim()}”.",
                        style = OrangeType.subheadline, color = c.secondaryLabel, textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            fun LazyListScope.section(header: String, notes: List<NoteSummary>) {
                if (notes.isEmpty()) return
                item(key = "s:h:$header") { CollapsibleHeader(header) }
                itemsIndexed(notes, key = { _, n -> "s:$header:${n.id}" }) { i, n ->
                    Column(Modifier.animateItem().padding(horizontal = 16.dp).clip(cardShape(i, notes.size)).background(c.card).clickable { actions.open(n) }) {
                        val snippet = when {
                            n.locked -> AnnotatedString(LOCKED_SNIPPET)
                            else -> highlighted(d.excerpts[n.id] ?: n.displaySnippet(), query, c)
                        }
                        NoteRowContent(
                            n, highlighted(n.displayTitle(), query, c), rowDateText(n, n.updatedAt, now, use24), snippet,
                            folderName = folderNames[n.folderId], unlocked = unlocked,
                        )
                        if (i < notes.lastIndex) RowSeparator(16.dp)
                    }
                }
            }
            if (d.results.topHits.isNotEmpty()) {
                section("Top Hits", d.results.topHits)
                section("Notes", d.results.notes)
            } else {
                section(if (query.isBlank()) token?.label ?: "Notes" else "Notes", d.results.notes)
            }
            if (d.attachments.isNotEmpty()) {
                item(key = "s:h:att") { CollapsibleHeader("Attachments") }
                itemsIndexed(d.attachments, key = { _, a -> "s:a:${a.id}" }) { i, a ->
                    val owner = allNotes.firstOrNull { it.id == a.noteId }
                    Column(Modifier.animateItem().padding(horizontal = 16.dp).clip(cardShape(i, d.attachments.size)).background(c.card).clickable(enabled = owner != null) { owner?.let(actions::open) }) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(a.icon(), null, tint = c.accent, modifier = Modifier.size(26.dp))
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(highlighted(a.displayName, query, c), style = OrangeType.body, color = c.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(owner?.displayTitle().orEmpty(), style = OrangeType.footnote, color = c.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (i < d.attachments.lastIndex) RowSeparator(56.dp)
                    }
                }
            }
        }
        item(key = "s:end") { Box(Modifier.heightIn(min = 24.dp)) }
    }
}
