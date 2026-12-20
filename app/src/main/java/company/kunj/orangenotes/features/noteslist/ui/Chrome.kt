package company.kunj.orangenotes.features.noteslist.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import company.kunj.orangenotes.core.ui.GlassIconButton
import company.kunj.orangenotes.core.ui.GlassSurface
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.core.ui.glassSource
import company.kunj.orangenotes.features.noteslist.logic.SuggestedFilter

/** SF "square.and.pencil" look-alike for the New Note button (Material has no equivalent glyph). */
val ComposeIcon: ImageVector by lazy {
    ImageVector.Builder("Compose", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathFillType = PathFillType.NonZero) {
            moveTo(11f, 4.2f); horizontalLineTo(6.6f)
            arcToRelative(2.6f, 2.6f, 0f, false, false, -2.6f, 2.6f)
            verticalLineTo(17.4f)
            arcToRelative(2.6f, 2.6f, 0f, false, false, 2.6f, 2.6f)
            horizontalLineTo(17.2f)
            arcToRelative(2.6f, 2.6f, 0f, false, false, 2.6f, -2.6f)
            verticalLineTo(13f)
        }
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(18.2f, 3.5f)
            arcToRelative(1.85f, 1.85f, 0f, false, true, 2.6f, 2.6f)
            lineTo(12.6f, 14.3f); lineTo(9.3f, 15f); lineTo(10f, 11.7f); close()
        }
    }.build()
}

fun Context.findFragmentActivity(): FragmentActivity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is FragmentActivity) return c; c = c.baseContext }
    return null
}

/** Glass capsule with a text label ("Edit", "Move All", "Delete"...). */
@Composable
fun GlassTextButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color? = null, enabled: Boolean = true, height: Dp = 44.dp, bold: Boolean = false) {
    val c = OrangeTheme.colors
    GlassSurface(modifier.height(height), RoundedCornerShape(50)) {
        Box(
            Modifier.height(height).clickable(remember { MutableInteractionSource() }, indication = null, enabled = enabled, onClick = onClick).padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(text, style = if (bold) OrangeType.headline else OrangeType.body, color = (color ?: c.label).copy(alpha = if (enabled) 1f else 0.35f), maxLines = 1)
        }
    }
}

@Composable
fun BackButton(onClick: () -> Unit) = GlassIconButton(Icons.Rounded.ArrowBackIosNew, "Back", onClick)

/** Search capsule state shared by the Folders screen and notes lists. */
@Stable
class SearchUiState {
    var active by mutableStateOf(false)
    var query by mutableStateOf("")
    var token by mutableStateOf<SuggestedFilter?>(null)
    /** In a folder: search everything instead of only the current folder. */
    var scopeAll by mutableStateOf(false)

    fun close() { active = false; query = ""; token = null; scopeAll = false }
}

/**
 * The Liquid Glass list screen frame: content scrolls edge to edge beneath floating glass buttons, the large title
 * collapses into the top bar, and the bottom holds the search capsule plus the round New Note button.
 * While search is active the list is replaced by [searchContent] and the capsule becomes the text field.
 */
@Composable
fun LargeTitleScaffold(
    title: String,
    listState: LazyListState,
    search: SearchUiState,
    onCompose: () -> Unit,
    searchContent: @Composable (PaddingValues) -> Unit,
    topLeft: @Composable () -> Unit = {},
    topRight: @Composable () -> Unit = {},
    /** Replaces the search capsule and compose button (multi-select toolbar). */
    bottomBar: (@Composable () -> Unit)? = null,
    showCompose: Boolean = true,
    /** false = plain page without the search capsule (Settings). */
    showBottomBar: Boolean = true,
    content: LazyListScope.() -> Unit,
) {
    val c = OrangeTheme.colors
    val density = LocalDensity.current
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val collapsed by remember(listState) {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > with(density) { 34.dp.toPx() } }
    }
    val inlineAlpha by animateFloatAsState(if (collapsed && !search.active) 1f else 0f, tween(180), label = "inlineTitle")
    BackHandler(enabled = search.active) { search.close() }

    Box(Modifier.fillMaxSize().background(c.groupedBackground)) {
        Crossfade(search.active, Modifier.fillMaxSize().glassSource(), animationSpec = tween(200), label = "search") { searching ->
            if (searching) {
                searchContent(PaddingValues(top = topInset + 8.dp, bottom = bottomInset + 84.dp))
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(), state = listState,
                    contentPadding = PaddingValues(top = topInset + 56.dp, bottom = bottomInset + if (showBottomBar) 96.dp else 32.dp),
                ) {
                    item(key = "__large_title", contentType = "title") {
                        Text(
                            title, style = OrangeType.largeTitle, color = c.label, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 6.dp)
                                .graphicsLayer { alpha = 1f - inlineAlpha },
                        )
                    }
                    content()
                }
            }
        }

        // Scroll edge effect: content dissolves under the floating controls instead of meeting a bar.
        Box(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().height(if (search.active) topInset + 4.dp else topInset + 62.dp)
                .background(Brush.verticalGradient(0f to c.groupedBackground, 0.45f to c.groupedBackground.copy(alpha = 0.86f), 1f to c.groupedBackground.copy(alpha = 0f)))
        )
        if (showBottomBar) Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bottomInset + 92.dp)
                .background(Brush.verticalGradient(0f to c.groupedBackground.copy(alpha = 0f), 0.6f to c.groupedBackground.copy(alpha = 0.86f), 1f to c.groupedBackground))
        )

        if (!search.active) {
            Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 16.dp)) {
                Text(
                    title, style = OrangeType.headline, color = c.label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 104.dp).graphicsLayer { alpha = inlineAlpha },
                )
                Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { topLeft() }
                Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { topRight() }
            }
        }

        if (showBottomBar) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 10.dp, top = 8.dp)) {
            if (bottomBar != null && !search.active) bottomBar() else SearchBar(search, onCompose, showCompose)
        }
    }
}

@Composable
private fun SearchBar(search: SearchUiState, onCompose: () -> Unit, showCompose: Boolean) {
    val c = OrangeTheme.colors
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { search.query = it; search.active = true }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        GlassSurface(Modifier.weight(1f).height(48.dp), RoundedCornerShape(50)) {
            Row(
                Modifier.fillMaxWidth().height(48.dp)
                    .clickable(remember { MutableInteractionSource() }, indication = null, enabled = !search.active) { search.active = true }
                    .padding(start = 14.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = c.secondaryLabel, modifier = Modifier.size(21.dp))
                Spacer(Modifier.width(8.dp))
                search.token?.let { t ->
                    Box(Modifier.clip(RoundedCornerShape(50)).background(c.accent).clickable { search.token = null }.padding(horizontal = 10.dp, vertical = 4.dp)) {
                        Text(t.label.removePrefix("Notes with "), style = OrangeType.subheadline, color = c.onAccent, maxLines = 1)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (search.query.isEmpty()) Text("Search", style = OrangeType.body, color = c.secondaryLabel, maxLines = 1)
                    if (search.active) {
                        BasicTextField(
                            search.query, { search.query = it }, singleLine = true,
                            textStyle = OrangeType.body.copy(color = c.label), cursorBrush = SolidColor(c.accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        )
                        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                    }
                }
                if (search.active && search.query.isNotEmpty()) {
                    Box(Modifier.size(40.dp).clip(CircleShape).clickable { search.query = "" }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Cancel, "Clear text", tint = c.gray, modifier = Modifier.size(19.dp))
                    }
                } else {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).clickable {
                            runCatching {
                                voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM))
                            }
                        },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Outlined.Mic, "Dictate", tint = c.secondaryLabel, modifier = Modifier.size(21.dp)) }
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        if (search.active) {
            GlassIconButton(Icons.Rounded.Close, "Cancel", { focusManager.clearFocus(); search.close() }, size = 48.dp)
        } else if (showCompose) {
            GlassIconButton(ComposeIcon, "New Note", onCompose, size = 48.dp, iconTint = c.accent)
        }
    }
}

/** Corner shape for a row at [index] of [count] inside one inset grouped card (24dp outer radius). */
fun cardShape(index: Int, count: Int): Shape {
    val r = 24.dp
    return when {
        count <= 1 -> RoundedCornerShape(r)
        index == 0 -> RoundedCornerShape(topStart = r, topEnd = r)
        index == count - 1 -> RoundedCornerShape(bottomStart = r, bottomEnd = r)
        else -> RoundedCornerShape(0.dp)
    }
}

/** Bold section header with an optional collapse chevron (rotates 90° like iOS). */
@Composable
fun CollapsibleHeader(text: String, modifier: Modifier = Modifier, collapsed: Boolean? = null, onToggle: () -> Unit = {}) {
    val c = OrangeTheme.colors
    Row(
        modifier.fillMaxWidth()
            .then(if (collapsed != null) Modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClick = onToggle) else Modifier)
            .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = OrangeType.title3, color = c.label, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (collapsed != null) {
            val angle by animateFloatAsState(if (collapsed) 0f else 90f, spring(dampingRatio = 0.8f), label = "chevron")
            Icon(Icons.Rounded.ChevronRight, if (collapsed) "Expand" else "Collapse", tint = c.accent, modifier = Modifier.size(24.dp).rotate(angle))
        }
    }
}

/** Small grey caption above / below a grouped card (iOS Settings header and footer text). */
@Composable
fun GroupCaption(text: String, modifier: Modifier = Modifier, header: Boolean = false) {
    Text(
        if (header) text.uppercase() else text, style = OrangeType.footnote, color = OrangeTheme.colors.secondaryLabel,
        modifier = modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = if (header) 22.dp else 7.dp, bottom = if (header) 7.dp else 0.dp),
    )
}

/** iOS switch: green track when on, white knob with a soft shadow. */
@Composable
fun IosSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = OrangeTheme.colors
    val x by animateDpAsState(if (checked) 22.dp else 2.dp, spring(dampingRatio = 0.75f, stiffness = 500f), label = "knob")
    val on by animateFloatAsState(if (checked) 1f else 0f, tween(180), label = "track")
    Box(
        modifier.size(width = 51.dp, height = 31.dp).graphicsLayer { alpha = if (enabled) 1f else 0.5f }.clip(RoundedCornerShape(50))
            .background(c.fill).background(c.green.copy(alpha = on))
            .clickable(remember { MutableInteractionSource() }, indication = null, enabled = enabled) { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.offset(x = x).size(27.dp).shadow(3.dp, CircleShape).clip(CircleShape).background(Color.White))
    }
}

/** Two-or-more option segmented control. */
@Composable
fun <T> SegmentedControl(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val c = OrangeTheme.colors
    Row(modifier.clip(RoundedCornerShape(50)).background(c.fill).padding(3.dp)) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier.weight(1f).height(32.dp).clip(RoundedCornerShape(50))
                    .background(if (on) (if (c.isDark) Color(0xFF636366) else Color.White) else Color.Transparent)
                    .clickable(remember { MutableInteractionSource() }, indication = null) { onSelect(value) },
                contentAlignment = Alignment.Center,
            ) { Text(label, style = if (on) OrangeType.subheadline.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold) else OrangeType.subheadline, color = c.label, maxLines = 1) }
        }
    }
}

/** Tag capsule. [struck] = excluded tag in the tag browser. */
@Composable
fun TagChip(text: String, selected: Boolean, modifier: Modifier = Modifier, struck: Boolean = false, onCard: Boolean = false) {
    val c = OrangeTheme.colors
    val bg = when { selected -> c.accent; onCard -> c.fill; c.isDark -> Color(0xFF2C2C2E); else -> Color(0xFFE5E5EA) }
    Box(modifier.height(34.dp).clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
        Text(
            text, style = OrangeType.subheadline, maxLines = 1,
            color = when { selected -> c.onAccent; struck -> c.secondaryLabel; else -> c.label },
            textDecoration = if (struck) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
        )
    }
}
