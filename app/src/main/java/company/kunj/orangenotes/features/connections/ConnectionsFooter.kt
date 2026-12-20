package company.kunj.orangenotes.features.connections

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.rounded.KeyboardArrowDown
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.LinkKind
import company.kunj.orangenotes.core.data.NoteLinkEntity
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.core.ui.RowSeparator
import company.kunj.orangenotes.nav.Navigator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale

// =========================================================================================
// Data
// =========================================================================================

internal data class LinkedItem(val id: String, val title: String, val snippet: Snippet?, val updatedAt: Long)
internal data class RelatedItem(val id: String, val title: String, val updatedAt: Long, val reason: String)
internal data class FooterData(val linked: List<LinkedItem>, val mentions: List<LinkedItem>, val related: List<RelatedItem>) {
    val isEmpty get() = linked.isEmpty() && mentions.isEmpty() && related.isEmpty()
    companion object { val Hidden = FooterData(emptyList(), emptyList(), emptyList()) }
}

private fun displayTitle(t: String) = t.ifBlank { "New Note" }

/** Everything the footer shows for [noteId], given the incoming edges whose sources are not deleted. */
internal suspend fun buildFooter(noteId: String, incoming: List<NoteLinkEntity>): FooterData {
    val repo = AppGraph.repo
    val self = repo.getNote(noteId) ?: return FooterData.Hidden
    if (self.locked || self.title.isBlank()) return FooterData.Hidden
    val linked = ArrayList<LinkedItem>()
    val mentions = ArrayList<LinkedItem>()
    val key = ConnectionsEngine.titles.keyOf(noteId)
    for ((src, edges) in incoming.groupBy { it.sourceId }) {
        if (src == noteId) continue
        val n = repo.getNote(src) ?: continue
        if (n.deletedAt != null || n.locked) continue
        val doc = NoteDocument.decode(n.contentJson)
        if (edges.any { it.kind == LinkKind.LINK }) linked += LinkedItem(src, displayTitle(n.title), Snippets.forLink(doc, noteId), n.updatedAt)
        else {
            val snip = key?.let { Snippets.forMention(doc, it) } ?: continue // stale edge: the title no longer appears
            mentions += LinkedItem(src, displayTitle(n.title), snip, n.updatedAt)
        }
    }
    val shown = incoming.map { it.sourceId }.toSet()
    val related = ArrayList<RelatedItem>()
    if (ConnectionsEngine.related.contains(noteId)) {
        val adj = ConnectionsEngine.adjacency()
        for (r in ConnectionsEngine.related.related(noteId, limit = 12, neighbours = adj, exclude = shown + noteId)) {
            val s = repo.getSummary(r.id) ?: continue
            if (s.deletedAt != null || s.locked) continue
            related += RelatedItem(r.id, displayTitle(s.title), s.updatedAt, r.reason)
            if (related.size == 5) break
        }
    }
    return FooterData(linked.sortedByDescending { it.updatedAt }, mentions.sortedByDescending { it.updatedAt }, related)
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
internal fun footerFlow(noteId: String): Flow<FooterData> {
    val self = AppGraph.repo.observeNote(noteId).map { n -> n?.let { Triple(it.title, it.locked, it.deletedAt) } }.distinctUntilChanged()
    return combine(AppGraph.db.links().observeIncomingActive(noteId), self, ConnectionsEngine.version) { inc, _, _ -> inc }
        .debounce(250)
        .mapLatest { runCatching { buildFooter(noteId, it) }.getOrDefault(FooterData.Hidden) }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
}

// =========================================================================================
// UI
// =========================================================================================

@Composable
internal fun ConnectionsFooterImpl(noteId: String, nav: Navigator, modifier: Modifier = Modifier) {
    if (!AppGraph.isInitialised) return
    val data by remember(noteId) { footerFlow(noteId) }.collectAsState(initial = null)
    val d = data
    AnimatedVisibility(d != null && !d.isEmpty, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        val shown = d ?: return@AnimatedVisibility
        ConnectionsSections(shown, modifier, onOpen = { nav.openNote(it, false) }, onLink = { src ->
            AppGraph.appScope.launch { NoteConnections.linkMention(src, noteId) }
        })
    }
}

@Composable
internal fun ConnectionsSections(d: FooterData, modifier: Modifier = Modifier, onOpen: (String) -> Unit, onLink: (String) -> Unit) {
    Column(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (d.linked.isNotEmpty()) Section("Linked From", d.linked.size, "linked") {
            d.linked.forEachIndexed { i, it ->
                if (i > 0) RowSeparator(44.dp)
                LinkRow(Icons.Outlined.Link, it.title, it.snippet?.let { s -> snippetText(s) }, onClick = { onOpen(it.id) })
            }
        }
        if (d.mentions.isNotEmpty()) Section("Mentioned In", d.mentions.size, "mentions") {
            d.mentions.forEachIndexed { i, it ->
                if (i > 0) RowSeparator(44.dp)
                LinkRow(Icons.Outlined.FormatQuote, it.title, it.snippet?.let { s -> snippetText(s) }, onClick = { onOpen(it.id) }, action = "Link" to { onLink(it.id) })
            }
        }
        if (d.related.isNotEmpty()) Section("Related Notes", d.related.size, "related") {
            d.related.forEachIndexed { i, it ->
                if (i > 0) RowSeparator(44.dp)
                LinkRow(Icons.Outlined.AutoAwesome, it.title, AnnotatedString(shortDate(it.updatedAt) + "  ·  " + it.reason), onClick = { onOpen(it.id) }, oneLine = true)
            }
        }
    }
}

@Composable
private fun snippetText(s: Snippet): AnnotatedString {
    val c = OrangeTheme.colors
    return buildAnnotatedString {
        val a = s.hlStart.coerceIn(0, s.text.length)
        val b = s.hlEnd.coerceIn(a, s.text.length)
        append(s.text.substring(0, a))
        pushStyle(SpanStyle(color = c.label, fontWeight = FontWeight.SemiBold)); append(s.text.substring(a, b)); pop()
        append(s.text.substring(b))
    }
}

@Composable
private fun Section(title: String, count: Int, key: String, content: @Composable () -> Unit) {
    val c = OrangeTheme.colors
    var open by rememberSaveable(key) { mutableStateOf(true) }
    val rot by animateFloatAsState(if (open) 0f else -90f, label = "chevron")
    Column {
        Row(
            Modifier.fillMaxWidth()
                .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { open = !open }
                .padding(start = 4.dp, end = 4.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = OrangeType.subheadline.copy(fontWeight = FontWeight.SemiBold), color = c.secondaryLabel)
            Spacer(Modifier.width(6.dp))
            Box(Modifier.clip(RoundedCornerShape(50)).background(c.fill.copy(alpha = if (c.isDark) 1f else 0.9f)).padding(horizontal = 7.dp, vertical = 1.dp)) {
                Text(count.toString(), style = OrangeType.caption.copy(fontWeight = FontWeight.SemiBold), color = c.secondaryLabel)
            }
            Spacer(Modifier.weight(1f))
            Icon(Icons.Rounded.KeyboardArrowDown, if (open) "Collapse $title" else "Expand $title", tint = c.tertiaryLabel, modifier = Modifier.size(20.dp).rotate(rot))
        }
        AnimatedVisibility(open, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (c.isDark) c.card else c.groupedBackground)) { content() }
        }
    }
}

@Composable
private fun LinkRow(icon: ImageVector, title: String, sub: AnnotatedString?, onClick: () -> Unit, action: Pair<String, () -> Unit>? = null, oneLine: Boolean = false) {
    val c = OrangeTheme.colors
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 14.dp, end = 10.dp, top = 11.dp, bottom = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = c.accent, modifier = Modifier.size(18.dp).align(Alignment.Top).padding(top = 1.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = OrangeType.subheadline.copy(fontWeight = FontWeight.SemiBold), color = c.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null && sub.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(sub, style = OrangeType.footnote, color = c.secondaryLabel, maxLines = if (oneLine) 1 else 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(8.dp))
        if (action != null) {
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(c.accent.copy(alpha = 0.14f)).clickable(role = Role.Button, onClick = action.second)
                    .padding(horizontal = 13.dp, vertical = 5.dp),
            ) { Text(action.first, style = OrangeType.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.accent) }
        } else {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.tertiaryLabel, modifier = Modifier.size(20.dp))
        }
    }
}

/** "Today", "Yesterday", "18 Dec", "18 Dec 2025" in the device locale. */
internal fun shortDate(millis: Long, now: Long = System.currentTimeMillis(), locale: Locale = Locale.getDefault()): String {
    val cal = Calendar.getInstance().apply { timeInMillis = now }
    val today = cal.apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    val thisYear = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.YEAR)
    val then = Calendar.getInstance().apply { timeInMillis = millis }
    return when {
        millis >= today -> "Today"
        millis >= today - 86_400_000L -> "Yesterday"
        then.get(Calendar.YEAR) == thisYear -> java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, "dMMM"), locale).format(millis)
        else -> java.text.SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, "dMMMyyyy"), locale).format(millis)
    }
}

