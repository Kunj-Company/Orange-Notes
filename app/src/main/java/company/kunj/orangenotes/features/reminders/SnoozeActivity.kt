package company.kunj.orangenotes.features.reminders

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.ui.GlassSheet
import company.kunj.orangenotes.core.ui.GroupedCard
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.core.ui.RowSeparator
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** "Snooze…" from a reminder notification: a small glass sheet with 10 minutes / 1 hour / Tomorrow 9 AM. */
class SnoozeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra(ReminderAlarms.EXTRA_ID) ?: run { finish(); return }
        ReminderAlarms.cancelNotification(id)
        setContent {
            val settings by AppGraph.settings.flow.collectAsState(AppSettings())
            OrangeTheme(settings.themeMode, settings.colorTheme) {
                val c = OrangeTheme.colors
                var visible by remember { mutableStateOf(false) }
                var title by remember { mutableStateOf("") }
                LaunchedEffect(Unit) { title = ReminderStore.get(id)?.title.orEmpty(); visible = true }
                fun close() { visible = false; lifecycleScope.launch { delay(250); finish() } }
                fun pick(minutes: Long) {
                    lifecycleScope.launch { ReminderStore.snooze(id, ReminderActionReceiver.snoozeTarget(minutes)) }
                    close()
                }
                GlassSheet(visible = visible, onDismiss = ::close) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Snooze", style = OrangeType.headline, color = c.label)
                        if (title.isNotEmpty()) Text(title, style = OrangeType.footnote, color = c.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 2.dp))
                        Column(Modifier.padding(top = 14.dp)) {
                            GroupedCard {
                                listOf("In 10 Minutes" to 10L, "In 1 Hour" to 60L, "Tomorrow at 9:00 AM" to ReminderAlarms.SNOOZE_TOMORROW).forEachIndexed { i, (label, m) ->
                                    if (i > 0) RowSeparator()
                                    Text(label, style = OrangeType.body, color = c.accent, modifier = Modifier.fillMaxWidth().clickable { pick(m) }.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 15.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
