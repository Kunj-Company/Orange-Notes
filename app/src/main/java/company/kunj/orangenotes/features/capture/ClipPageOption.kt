package company.kunj.orangenotes.features.capture

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import kotlinx.coroutines.launch

/**
 * "Clip Page" card for the share sheet: shown when the shared text is a single web link. Fetches that page (the only
 * network request the app makes, and only on this tap), extracts the article on-device and saves it as a new note.
 * Renders nothing when [sharedText] holds no single link.
 */
@Composable
fun ClipPageOption(sharedText: String, comment: String, onClipped: () -> Unit) {
    val url = remember(sharedText) { WebClipper.clippableUrl(sharedText) } ?: return
    val c = OrangeTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.card)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(enabled = !busy, role = Role.Button) {
                busy = true; error = null
                scope.launch {
                    when (val r = runCatching { WebClipper.clip(url, comment) }.getOrElse { WebClipper.Result.Failed("Couldn't clip this page.") }) {
                        is WebClipper.Result.Saved -> {
                            Toast.makeText(context.applicationContext, "Page clipped to Orange Notes", Toast.LENGTH_SHORT).show()
                            onClipped()
                        }
                        is WebClipper.Result.Failed -> { error = r.message; busy = false }
                    }
                }
            }.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = c.accent, strokeWidth = 2.5.dp)
                else Icon(Icons.Outlined.Article, null, tint = c.accent, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (busy) "Clipping Page…" else "Clip Page", style = OrangeType.body, color = c.accent)
                Text(
                    error ?: "Save the article's text and picture as a new note. Orange Notes downloads only this page.",
                    style = OrangeType.footnote, color = if (error != null) c.red else c.secondaryLabel,
                )
            }
        }
    }
}
