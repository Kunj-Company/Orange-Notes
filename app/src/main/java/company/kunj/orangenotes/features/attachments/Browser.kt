package company.kunj.orangenotes.features.attachments

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.ui.GlassIconButton
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.nav.Navigator

/** "View Attachments": large title, category segments, grid of thumbnails; tap opens the viewer with Show in Note. */
@Composable
internal fun AttachmentsBrowserImpl(nav: Navigator) {
    val c = OrangeTheme.colors
    val haptics = LocalHapticFeedback.current
    val all by remember { AppGraph.repo.observeAllAttachments() }.collectAsStateWithLifecycle(initialValue = emptyList())
    var categoryName by rememberSaveable { mutableStateOf(BrowserCategory.MEDIA.name) }
    val category = BrowserCategory.valueOf(categoryName)
    val items = remember(all, category) { all.filter { category.matches(it.kind) } }
    var viewing by remember { mutableStateOf<String?>(null) }
    var menuFor by remember { mutableStateOf<AttachmentEntity?>(null) }
    val actions = rememberAttachmentActions(menuFor)
    val grid = category == BrowserCategory.MEDIA || category == BrowserCategory.SCANS || category == BrowserCategory.DRAWINGS
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(Modifier.fillMaxSize().background(c.groupedBackground)) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(if (grid) 3 else 1),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = top + 60.dp, bottom = bottom + 24.dp),
            horizontalArrangement = Arrangement.spacedBy(if (grid) 4.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(if (grid) 4.dp else 10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "title") {
                Text("Attachments", style = OrangeType.largeTitle, color = c.label, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
            }
            item(span = { GridItemSpan(maxLineSpan) }, key = "segments") {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BrowserCategory.entries.forEach { cat ->
                        val on = cat == category
                        Text(
                            cat.title, style = OrangeType.subheadline.copy(fontWeight = if (on) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Normal),
                            color = if (on) c.onAccent else c.label,
                            modifier = Modifier.clip(CircleShape).background(if (on) c.accent else c.fill).clickable { categoryName = cat.name }.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
            if (items.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                    Column(Modifier.fillMaxWidth().padding(top = 90.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("No ${category.title}", style = OrangeType.title2, color = c.label)
                        Text(
                            "Attachments you add to your notes appear here.", style = OrangeType.subheadline, color = c.secondaryLabel,
                            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp, start = 30.dp, end = 30.dp),
                        )
                    }
                }
            }
            items(items, key = { it.id }) { a ->
                val gestures = Modifier.pointerInput(a.id) {
                    detectTapGestures(onTap = { viewing = a.id }, onLongPress = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menuFor = a })
                }
                Box {
                    if (grid) {
                        Box(gestures.fillMaxWidth().aspectRatio(1f)) {
                            ThumbnailContent(a, Modifier.fillMaxSize(), maxPx = 360, corner = 10.dp)
                            if (a.kind == AttachmentKind.VIDEO && a.durationMs > 0) {
                                Text(
                                    AttachmentFormat.duration(a.durationMs), style = OrangeType.caption, color = Color.White,
                                    modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp).clip(CircleShape).background(Color(0x99000000)).padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                            a.extra.pageCount?.takeIf { a.kind == AttachmentKind.SCAN }?.let { n ->
                                Text(
                                    AttachmentFormat.pages(n), style = OrangeType.caption, color = Color.White,
                                    modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp).clip(CircleShape).background(Color(0x99000000)).padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    } else {
                        Box(gestures) { SmallCardOn(a, c.card) }
                    }
                    val showMenu = menuFor?.id == a.id
                    IosMenu(
                        expanded = showMenu, onDismiss = { menuFor = null },
                        items = listOf(
                            IosMenuItem("Show in Note", Icons.AutoMirrored.Rounded.Notes) { nav.openNote(a.noteId, false) },
                            IosMenuItem("Copy", Icons.Rounded.ContentCopy) { actions.copy(a) },
                            IosMenuItem("Share", Icons.Rounded.IosShare) { actions.share(a) },
                            IosMenuItem(actions.saveLabel(a), Icons.Rounded.SaveAlt) { actions.save(a) },
                        ),
                    )
                }
            }
        }
        GlassIconButton(Icons.Rounded.ArrowBackIosNew, "Back", onClick = { nav.back() }, modifier = Modifier.statusBarsPadding().padding(start = 14.dp, top = 8.dp))
    }

    viewing?.let { id ->
        AttachmentViewer(items, id, onDismiss = { viewing = null }, onShowInNote = { a -> viewing = null; nav.openNote(a.noteId, false) })
    }
}

/** Small card on a card-coloured surface (the browser sits on the grouped background). */
@Composable
private fun SmallCardOn(a: AttachmentEntity, surface: Color) {
    Box(Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp)).background(surface)) { SmallCard(a, Modifier.background(surface)) }
}
