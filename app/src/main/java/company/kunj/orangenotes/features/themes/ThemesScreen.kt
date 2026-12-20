package company.kunj.orangenotes.features.themes

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.data.ThemeMode
import company.kunj.orangenotes.core.ui.ColorTheme
import company.kunj.orangenotes.core.ui.ColorThemes
import company.kunj.orangenotes.core.ui.OrangeColors
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.features.noteslist.ui.BackButton
import company.kunj.orangenotes.features.noteslist.ui.GroupCaption
import company.kunj.orangenotes.features.noteslist.ui.LargeTitleScaffold
import company.kunj.orangenotes.features.noteslist.ui.SearchUiState
import company.kunj.orangenotes.features.widget.WidgetUpdater
import company.kunj.orangenotes.nav.Navigator
import kotlinx.coroutines.launch

/** Settings › Themes: light / dark / automatic, and a grid of colour themes, each previewed as a tiny note. */
@Composable
fun ThemesScreen(nav: Navigator) {
    val c = OrangeTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by AppGraph.settings.flow.collectAsState(AppSettings())
    val selected = ColorTheme.of(s.colorTheme)
    val themes = remember { ColorTheme.entries.filter { it.available } }

    fun choose(t: ColorTheme) = scope.launch {
        AppGraph.settings.update { it.copy(colorTheme = t.name) }
        WidgetUpdater.notifyChanged(context) // widgets follow the accent
    }

    LargeTitleScaffold(
        title = "Themes",
        listState = rememberLazyListState(),
        search = remember { SearchUiState() },
        onCompose = {},
        searchContent = { _: PaddingValues -> },
        topLeft = { BackButton(nav.back) },
        showBottomBar = false,
    ) {
        item(key = "mode") {
            GroupCaption("Appearance", header = true)
            ModePicker(s.themeMode) { m -> scope.launch { AppGraph.settings.update { it.copy(themeMode = m) } } }
        }
        item(key = "themes-header") { GroupCaption("Colour", header = true) }
        themes.chunked(2).forEachIndexed { i, row ->
            item(key = "row$i") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { t ->
                        ThemeCard(t, ColorThemes.palette(t, c.isDark, context), t == selected, Modifier.weight(1f)) { choose(t) }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        item(key = "caption") {
            GroupCaption("Themes change the accent, and for Paper, Kunj and Midnight the page and background tones too. Widgets follow your theme. Highlight colours stay the same in every theme.")
        }
    }
}

@Composable
private fun ModePicker(mode: ThemeMode, onPick: (ThemeMode) -> Unit) {
    val c = OrangeTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(12.dp)).background(c.fill).padding(3.dp),
    ) {
        listOf(ThemeMode.SYSTEM to "Automatic", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark").forEach { (m, label) ->
            val on = m == mode
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (on) c.card else Color.Transparent)
                    .clickable(role = Role.Tab) { onPick(m) }.padding(vertical = 8.dp)
                    .semantics { selected = on },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = OrangeType.subheadline.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal), color = c.label)
            }
        }
    }
}

@Composable
private fun ThemeCard(theme: ColorTheme, p: OrangeColors, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    val pop by animateFloatAsState(if (selected) 1f else 0.97f, label = "themeCard")
    Column(
        modifier.scale(pop).clip(RoundedCornerShape(20.dp)).background(c.card)
            .border(if (selected) 2.dp else 0.5.dp, if (selected) p.accent else c.separator, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick).padding(10.dp)
            .semantics { contentDescription = "${theme.title} theme"; this.selected = selected },
    ) {
        MiniNote(p)
        Row(Modifier.padding(top = 10.dp, start = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(theme.title, style = OrangeType.headline, color = c.label, maxLines = 1)
                Text(theme.subtitle, style = OrangeType.caption, color = c.secondaryLabel, maxLines = 1)
            }
            Box(
                Modifier.size(22.dp).clip(CircleShape).background(if (selected) p.accent else Color.Transparent)
                    .border(1.5.dp, if (selected) p.accent else c.gray3, CircleShape),
                contentAlignment = Alignment.Center,
            ) { if (selected) Icon(Icons.Rounded.Check, null, tint = p.onAccent, modifier = Modifier.size(15.dp)) }
        }
    }
}

/** A tiny note drawn in the theme's own colours: page, title, checklist and a compose button. */
@Composable
private fun MiniNote(p: OrangeColors) {
    Box(Modifier.fillMaxWidth().aspectRatio(1.25f).clip(RoundedCornerShape(14.dp)).background(p.groupedBackground).padding(8.dp)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(p.paper).padding(10.dp)) {
            Text("Groceries", color = p.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Spacer(Modifier.height(6.dp))
            listOf(true, false, false).forEachIndexed { i, done ->
                Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(10.dp).clip(CircleShape).background(if (done) p.accent else Color.Transparent)
                            .border(1.dp, if (done) p.accent else p.gray3, CircleShape),
                    )
                    Spacer(Modifier.width(5.dp))
                    Box(Modifier.height(4.dp).fillMaxWidth(listOf(0.7f, 0.5f, 0.62f)[i]).clip(RoundedCornerShape(2.dp)).background(p.label.copy(alpha = if (done) 0.25f else 0.5f)))
                }
            }
        }
        Box(Modifier.align(Alignment.BottomEnd).size(22.dp).clip(CircleShape).background(p.accent))
    }
}
