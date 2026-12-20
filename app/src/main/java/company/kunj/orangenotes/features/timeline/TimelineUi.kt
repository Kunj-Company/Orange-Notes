package company.kunj.orangenotes.features.timeline

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.ui.OrangeColors
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.features.attachments.AttachmentThumbnail
import company.kunj.orangenotes.features.noteslist.rememberUse24Hour
import company.kunj.orangenotes.features.noteslist.ui.BackButton
import company.kunj.orangenotes.features.noteslist.ui.GlassTextButton
import company.kunj.orangenotes.features.noteslist.ui.TagChip
import company.kunj.orangenotes.features.noteslist.ui.cardShape
import company.kunj.orangenotes.features.versions.DayLabels
import company.kunj.orangenotes.nav.Navigator
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Index of the first list item after the title, calendar and chips. */
private const val HEADER_ITEMS = 3

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TimelineImpl(nav: Navigator) {
    val vm: TimelineViewModel = viewModel { TimelineViewModel() }
    val result by vm.result.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val c = OrangeTheme.colors
    val use24 = rememberUse24Hour()
    val listState = rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val today = remember { LocalDate.now(vm.zone) }
    var month by rememberSaveable { mutableStateOf(YearMonth.from(today).toString()) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingJump by remember { mutableStateOf<LocalDate?>(null) }
    val density = LocalDensity.current
    val collapsed by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > with(density) { 34.dp.toPx() } } }
    val inlineAlpha by animateFloatAsState(if (collapsed) 1f else 0f, tween(180), label = "inlineTitle")
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val days = result?.days.orEmpty()
    // List index of each day's sticky header.
    val dayIndex = remember(days) {
        var i = HEADER_ITEMS
        days.associate { d -> (d.date to i).also { i += 1 + d.events.size } }
    }

    fun jumpTo(d: LocalDate) {
        selected = d.toString()
        val target = result?.activeDays?.filter { !it.isAfter(d) }?.maxOrNull() ?: return
        vm.include(target)
        pendingJump = target
    }
    LaunchedEffect(pendingJump, dayIndex) {
        val t = pendingJump ?: return@LaunchedEffect
        val idx = dayIndex[t] ?: return@LaunchedEffect
        pendingJump = null
        listState.animateScrollToItem(idx)
    }

    Column(Modifier.fillMaxSize().background(c.groupedBackground)) {
        // Top bar.
        Box(Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 16.dp)) {
            Box(Modifier.align(Alignment.CenterStart)) { BackButton(nav.back) }
            Text("Timeline", style = OrangeType.headline, color = c.label, modifier = Modifier.align(Alignment.Center).graphicsLayer { alpha = inlineAlpha })
            Box(Modifier.align(Alignment.CenterEnd)) {
                GlassTextButton("Today", {
                    month = YearMonth.from(today).toString(); selected = null
                    scope.launch { listState.animateScrollToItem(0) }
                }, color = c.accent)
            }
        }
        Box(Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = bottomInset + 32.dp)) {
                item(key = "__title", contentType = "title") {
                    Text(
                        "Timeline", style = OrangeType.largeTitle, color = c.label,
                        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 6.dp).graphicsLayer { alpha = 1f - inlineAlpha },
                    )
                }
                item(key = "__calendar", contentType = "calendar") {
                    MonthCalendar(
                        month = YearMonth.parse(month), today = today, active = result?.activeDays.orEmpty(),
                        selected = selected?.let(LocalDate::parse),
                        onMonth = { month = it.toString() }, onDay = ::jumpTo,
                    )
                }
                item(key = "__chips", contentType = "chips") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(TimelineFilter.entries) { f ->
                            TagChip(
                                f.label, selected = f == filter,
                                modifier = Modifier.clip(RoundedCornerShape(50)).clickable { vm.filter.value = f; selected = null },
                            )
                        }
                    }
                }
                if (result != null && days.isEmpty() && result?.hasEarlier != true) {
                    item(key = "__empty") { EmptyTimeline(filter) }
                }
                for (d in days) {
                    stickyHeader(key = "h-${d.date}", contentType = "header") { DayHeader(d.date, today, d.date.toString() == selected) }
                    d.events.forEachIndexed { i, e ->
                        item(key = "e-${d.date}-${e.key}-$i", contentType = "event") {
                            EventRow(
                                e, use24, vm, Modifier.padding(horizontal = 16.dp).clip(cardShape(i, d.events.size)).background(c.card),
                                showSeparator = i > 0,
                            ) {
                                when {
                                    e.reminderId != null -> nav.openReminders()
                                    e.noteId != null -> nav.openNote(e.noteId, false)
                                }
                            }
                        }
                    }
                }
                if (result?.hasEarlier == true) item(key = "__earlier") {
                    Box(Modifier.fillMaxWidth().padding(top = 20.dp), contentAlignment = Alignment.Center) {
                        GlassTextButton("Show Earlier", vm::showEarlier, color = c.accent)
                    }
                }
            }
            // Soft edge under the top bar.
            Box(Modifier.fillMaxWidth().height(10.dp).background(Brush.verticalGradient(0f to c.groupedBackground, 1f to c.groupedBackground.copy(alpha = 0f))))
        }
    }
}

@Composable
private fun DayHeader(date: LocalDate, today: LocalDate, highlighted: Boolean) {
    val c = OrangeTheme.colors
    val label = DayLabels.day(date, today)
    val sub = if (label.firstOrNull()?.isDigit() == false && (today.toEpochDay() - date.toEpochDay()) in 1..6) date.format(DateTimeFormatter.ofPattern("MMMM d")) else null
    Row(
        Modifier.fillMaxWidth().background(c.groupedBackground).padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(label, style = OrangeType.title3, color = if (highlighted) c.accent else c.label)
        if (sub != null) {
            Spacer(Modifier.width(8.dp))
            Text(sub, style = OrangeType.subheadline, color = c.secondaryLabel, modifier = Modifier.padding(bottom = 1.dp))
        }
    }
}

internal fun eventIcon(e: TimelineEvent, c: OrangeColors): Pair<ImageVector, Color> = when (e.kind) {
    EventKind.CREATED -> Icons.Rounded.EditNote to c.accent
    EventKind.DAILY_NOTE -> Icons.Rounded.Today to c.accent
    EventKind.EDITED -> Icons.Rounded.Edit to c.blue
    EventKind.RESTORED -> Icons.Rounded.History to c.purple
    EventKind.REMINDER_DUE -> Icons.Rounded.Alarm to c.red
    EventKind.REMINDER_DONE -> Icons.Rounded.CheckCircle to c.green
    EventKind.ATTACHMENTS -> when (e.attachmentKinds.distinct().singleOrNull()) {
        AttachmentKind.IMAGE, AttachmentKind.SCAN, AttachmentKind.DRAWING -> Icons.Rounded.Image
        AttachmentKind.VIDEO -> Icons.Rounded.Movie
        AttachmentKind.AUDIO -> Icons.Rounded.Mic
        else -> Icons.Rounded.AttachFile
    } to c.mint
}

@Composable
private fun EventRow(e: TimelineEvent, use24: Boolean, vm: TimelineViewModel, modifier: Modifier, showSeparator: Boolean, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    val (icon, tint) = eventIcon(e, c)
    Column(modifier.fillMaxWidth().clickable(onClick = onClick)) {
        if (showSeparator) Box(Modifier.fillMaxWidth().padding(start = 62.dp).height(0.5.dp).background(c.separator))
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 11.dp, bottom = 11.dp), verticalAlignment = Alignment.Top) {
            Box(Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(tint), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Color.White, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (e.locked) {
                        Icon(Icons.Outlined.Lock, "Locked", tint = c.secondaryLabel, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(e.title, style = OrangeType.headline, color = c.label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                }
                Row {
                    Text(TimelineAggregator.actionLabel(e), style = OrangeType.subheadline, color = c.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Text(" · " + DayLabels.time(e.time, use24, vm.zone), style = OrangeType.subheadline, color = c.secondaryLabel, maxLines = 1)
                }
                if (e.snippet.isNotBlank() && !e.locked) {
                    Text(e.snippet, style = OrangeType.subheadline, color = c.tertiaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (e.kind == EventKind.ATTACHMENTS) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val visual = setOf(AttachmentKind.IMAGE, AttachmentKind.SCAN, AttachmentKind.DRAWING, AttachmentKind.VIDEO)
                        e.attachmentIds.zip(e.attachmentKinds).take(4).forEach { (id, kind) ->
                            Box(Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(c.fill), contentAlignment = Alignment.Center) {
                                if (kind in visual) AttachmentThumbnail(id, Modifier.size(48.dp))
                                else Icon(if (kind == AttachmentKind.AUDIO) Icons.Rounded.Mic else Icons.Rounded.AttachFile, null, tint = c.secondaryLabel, modifier = Modifier.size(20.dp))
                            }
                        }
                        if (e.attachmentIds.size > 4) Box(Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(c.fill), contentAlignment = Alignment.Center) {
                            Text("+${e.attachmentIds.size - 4}", style = OrangeType.subheadline, color = c.secondaryLabel)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyTimeline(filter: TimelineFilter) {
    val c = OrangeTheme.colors
    Column(Modifier.fillMaxWidth().padding(top = 40.dp, start = 40.dp, end = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Rounded.Timeline, null, tint = c.tertiaryLabel, modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(10.dp))
        Text(if (filter == TimelineFilter.ALL) "Nothing Here Yet" else "No ${filter.label}", style = OrangeType.headline, color = c.label)
        Spacer(Modifier.height(4.dp))
        Text("Notes you create and edit, reminders and attachments show up here by day.", style = OrangeType.subheadline, color = c.secondaryLabel, textAlign = TextAlign.Center)
    }
}

/** Month grid with a dot under every day that has activity; today is ringed, the selected day filled. */
@Composable
private fun MonthCalendar(month: YearMonth, today: LocalDate, active: Set<LocalDate>, selected: LocalDate?, onMonth: (YearMonth) -> Unit, onDay: (LocalDate) -> Unit) {
    val c = OrangeTheme.colors
    val locale = Locale.getDefault()
    val firstDow = java.time.temporal.WeekFields.of(locale).firstDayOfWeek
    Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.card).padding(horizontal = 10.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                month.month.getDisplayName(TextStyle.FULL, locale) + " " + month.year,
                style = OrangeType.headline, color = c.label, modifier = Modifier.weight(1f),
            )
            Box(Modifier.size(36.dp).clip(CircleShape).clickable { onMonth(month.minusMonths(1)) }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.ChevronLeft, "Previous Month", tint = c.accent, modifier = Modifier.size(26.dp))
            }
            Box(Modifier.size(36.dp).clip(CircleShape).clickable(enabled = month < YearMonth.from(today)) { onMonth(month.plusMonths(1)) }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.ChevronRight, "Next Month", tint = c.accent.copy(alpha = if (month < YearMonth.from(today)) 1f else 0.3f), modifier = Modifier.size(26.dp))
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth()) {
            for (i in 0 until 7) {
                val dow = firstDow.plus(i.toLong())
                Text(
                    dow.getDisplayName(TextStyle.SHORT, locale).uppercase(locale).take(3), style = OrangeType.caption.copy(fontWeight = FontWeight.SemiBold),
                    color = c.tertiaryLabel, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                )
            }
        }
        val first = month.atDay(1)
        val lead = ((first.dayOfWeek.value - firstDow.value) + 7) % 7
        val cells = lead + month.lengthOfMonth()
        val rows = (cells + 6) / 7
        for (r in 0 until rows) {
            Row(Modifier.fillMaxWidth()) {
                for (col in 0 until 7) {
                    val dayNum = r * 7 + col - lead + 1
                    Box(Modifier.weight(1f).height(40.dp), contentAlignment = Alignment.Center) {
                        if (dayNum in 1..month.lengthOfMonth()) {
                            val d = month.atDay(dayNum)
                            DayCell(d, d == today, d == selected, d in active, d.isAfter(today)) { onDay(d) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(d: LocalDate, isToday: Boolean, isSelected: Boolean, hasActivity: Boolean, future: Boolean, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    Column(
        Modifier.size(38.dp).clip(CircleShape)
            .then(if (isSelected) Modifier.background(c.accent) else if (isToday) Modifier.border(1.5.dp, c.accent, CircleShape) else Modifier)
            .clickable(remember { MutableInteractionSource() }, indication = null, enabled = hasActivity && !future, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Text(
            d.dayOfMonth.toString(), style = OrangeType.callout.copy(fontWeight = if (isToday || isSelected) FontWeight.SemiBold else FontWeight.Normal),
            color = when { isSelected -> c.onAccent; isToday -> c.accent; future -> c.tertiaryLabel; hasActivity -> c.label; else -> c.secondaryLabel },
        )
        Box(Modifier.size(4.dp).clip(CircleShape).background(if (hasActivity) (if (isSelected) c.onAccent else c.accent) else Color.Transparent))
    }
}

