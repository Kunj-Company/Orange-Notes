package company.kunj.orangenotes.features.reminders

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.abs

/** iOS graphical date picker: month header with chevrons, weekday initials, a grid of days; the selection is an orange disc. */
@Composable
fun IosCalendar(selected: LocalDate, onSelect: (LocalDate) -> Unit, modifier: Modifier = Modifier, today: LocalDate = LocalDate.now()) {
    val c = OrangeTheme.colors
    var month by remember { mutableStateOf(YearMonth.from(selected)) }
    val locale = Locale.getDefault()
    val firstDow = WeekFields.of(locale).firstDayOfWeek
    Column(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp)) {
            Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale)), style = OrangeType.headline, color = c.label, modifier = Modifier.weight(1f))
            Icon(Icons.Rounded.ChevronLeft, "Previous Month", tint = c.accent, modifier = Modifier.size(36.dp).clip(CircleShape).clickable { month = month.minusMonths(1) }.padding(6.dp))
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Rounded.ChevronRight, "Next Month", tint = c.accent, modifier = Modifier.size(36.dp).clip(CircleShape).clickable { month = month.plusMonths(1) }.padding(6.dp))
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            for (i in 0 until 7) {
                val d = firstDow.plus(i.toLong())
                Text(
                    d.getDisplayName(TextStyle.SHORT, locale).uppercase(locale), style = OrangeType.caption.copy(fontWeight = FontWeight.SemiBold),
                    color = c.tertiaryLabel, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        val first = month.atDay(1)
        val lead = ((first.dayOfWeek.value - firstDow.value) + 7) % 7
        val cells = lead + month.lengthOfMonth()
        val rows = (cells + 6) / 7
        for (row in 0 until rows) {
            Row(Modifier.fillMaxWidth()) {
                for (col in 0 until 7) {
                    val dayNum = row * 7 + col - lead + 1
                    Box(Modifier.weight(1f).aspectRatio(1.15f), contentAlignment = Alignment.Center) {
                        if (dayNum in 1..month.lengthOfMonth()) {
                            val date = month.atDay(dayNum)
                            val isSel = date == selected
                            val isToday = date == today
                            Box(
                                Modifier.size(40.dp).clip(CircleShape)
                                    .background(if (isSel) c.accent else androidx.compose.ui.graphics.Color.Transparent)
                                    .clickable { onSelect(date) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "$dayNum",
                                    style = OrangeType.title3.copy(fontWeight = if (isSel || isToday) FontWeight.SemiBold else FontWeight.Normal),
                                    color = when { isSel -> c.onAccent; isToday -> c.accent; else -> c.label },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private val ROW_H = 36.dp

/** One spinning column of an iOS wheel picker. */
@Composable
private fun Wheel(items: List<String>, selected: Int, onSelected: (Int) -> Unit, width: Dp, label: String) {
    val c = OrangeTheme.colors
    val state = rememberLazyListState(initialFirstVisibleItemIndex = selected.coerceIn(0, items.lastIndex))
    val fling = rememberSnapFlingBehavior(state)
    val rowPx = with(LocalDensity.current) { ROW_H.toPx() }
    val center by remember { derivedStateOf { (state.firstVisibleItemIndex + if (state.firstVisibleItemScrollOffset > rowPx / 2) 1 else 0).coerceIn(0, items.lastIndex) } }
    val cb by rememberUpdatedState(onSelected)
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress }.distinctUntilChanged().filter { !it }.collect { cb(center) }
    }
    LaunchedEffect(selected) { if (!state.isScrollInProgress && center != selected) state.scrollToItem(selected.coerceIn(0, items.lastIndex)) }
    LazyColumn(
        Modifier.width(width).height(ROW_H * 5), state = state, flingBehavior = fling,
        contentPadding = PaddingValues(vertical = ROW_H * 2),
    ) {
        itemsIndexed(items) { i, s ->
            val dist = abs(i - center)
            Box(
                Modifier.fillMaxWidth().height(ROW_H).graphicsLayer { alpha = when (dist) { 0 -> 1f; 1 -> 0.55f; else -> 0.25f }; val sc = if (dist == 0) 1f else 0.92f; scaleX = sc; scaleY = sc }
                    .clickable(remember { MutableInteractionSource() }, indication = null) { cb(i) },
                contentAlignment = Alignment.Center,
            ) { Text(s, style = OrangeType.title3.copy(fontWeight = FontWeight.Normal), color = c.label) }
        }
    }
}

/** iOS wheel time picker (hour, minute and — in 12-hour mode — AM/PM) over a grey selection band. */
@Composable
fun IosTimeWheel(time: LocalTime, is24h: Boolean, onChange: (LocalTime) -> Unit, modifier: Modifier = Modifier) {
    val c = OrangeTheme.colors
    val t by rememberUpdatedState(time)
    Box(modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(ROW_H).clip(RoundedCornerShape(10.dp)).background(c.fill.copy(alpha = if (c.isDark) 0.7f else 0.6f)))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (is24h) {
                Wheel((0..23).map { "%02d".format(it) }, time.hour, { h -> onChange(t.withHour(h)) }, 64.dp, "Hour")
            } else {
                val h12 = if (time.hour % 12 == 0) 12 else time.hour % 12
                Wheel((1..12).map { "$it" }, h12 - 1, { i -> val h = (i + 1) % 12; onChange(t.withHour(if (t.hour >= 12) h + 12 else h)) }, 64.dp, "Hour")
            }
            Wheel((0..59).map { "%02d".format(it) }, time.minute, { m -> onChange(t.withMinute(m)) }, 64.dp, "Minute")
            if (!is24h) Wheel(listOf("AM", "PM"), if (time.hour >= 12) 1 else 0, { i -> onChange(t.withHour(t.hour % 12 + if (i == 1) 12 else 0)) }, 64.dp, "AM/PM")
        }
    }
}
