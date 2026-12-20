package company.kunj.orangenotes.features.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.features.capture.DailyNotes
import company.kunj.orangenotes.features.reminders.observeDueCount
import company.kunj.orangenotes.nav.Navigator
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** iOS Reminders-style smart tiles at the top of the Folders screen: Today (daily note), Reminders, Timeline. */
@Composable
fun QuickTiles(nav: Navigator, modifier: Modifier = Modifier) {
    val c = OrangeTheme.colors
    val scope = rememberCoroutineScope()
    val due by remember { observeDueCount() }.collectAsState(0)
    val day = remember { LocalDate.now() }
    val openToday: () -> Unit = { scope.launch { nav.openNote(DailyNotes.todayNoteId(), true) } }
    val today = day.format(DateTimeFormatter.ofPattern("d MMM"))
    BoxWithConstraints(modifier.fillMaxWidth()) {
        if (maxWidth >= 330.dp) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile(Icons.Rounded.CalendarToday, c.accent, "Today", today, null, Modifier.weight(1f), openToday)
                Tile(Icons.Rounded.Alarm, c.red, "Reminders", null, due.takeIf { it > 0 }, Modifier.weight(1f)) { nav.openReminders() }
                Tile(Icons.Rounded.Timeline, c.blue, "Timeline", null, null, Modifier.weight(1f)) { nav.openTimeline() }
            }
        } else {
            // Narrow (tablet sidebar): compact rows, like the smart lists in an iPad sidebar.
            company.kunj.orangenotes.core.ui.GroupedCard(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                CompactRow(Icons.Rounded.CalendarToday, c.accent, "Today", today, openToday)
                company.kunj.orangenotes.core.ui.RowSeparator(56.dp)
                CompactRow(Icons.Rounded.Alarm, c.red, "Reminders", due.takeIf { it > 0 }?.toString()) { nav.openReminders() }
                company.kunj.orangenotes.core.ui.RowSeparator(56.dp)
                CompactRow(Icons.Rounded.Timeline, c.blue, "Timeline", null) { nav.openTimeline() }
            }
        }
    }
}

@Composable
private fun CompactRow(icon: ImageVector, tint: Color, title: String, trailing: String?, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
        Text(title, style = OrangeType.body, color = c.label, maxLines = 1, modifier = Modifier.padding(start = 12.dp).weight(1f))
        if (trailing != null) Text(trailing, style = OrangeType.body, color = c.secondaryLabel, maxLines = 1)
    }
}

@Composable
private fun Tile(icon: ImageVector, tint: Color, title: String, subtitle: String?, count: Int?, modifier: Modifier, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(c.card).clickable(onClick = onClick).padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.weight(1f))
            if (count != null) Text("$count", style = OrangeType.title2.copy(fontSize = 22.sp), color = c.label)
        }
        Spacer(Modifier.height(10.dp))
        Text(title, style = OrangeType.subheadline.copy(fontWeight = FontWeight.SemiBold), color = c.secondaryLabel, maxLines = 1)
        if (subtitle != null) Text(subtitle, style = OrangeType.caption, color = c.tertiaryLabel, maxLines = 1)
    }
}
