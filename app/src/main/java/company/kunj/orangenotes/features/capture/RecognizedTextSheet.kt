package company.kunj.orangenotes.features.capture

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.features.attachments.AttachmentFiles
import company.kunj.orangenotes.features.attachments.IosSheet

/** "Show Text": the words found in a photo or scan (on-device OCR), selectable, with Copy. */
@Composable
fun RecognizedTextSheet(text: String, onDismiss: () -> Unit) {
    val c = OrangeTheme.colors
    val context = LocalContext.current
    IosSheet(onDismiss) {
        Text("Text in Attachment", style = OrangeType.headline, color = c.label, modifier = Modifier.padding(top = 14.dp))
        Text("Found on this phone. Search finds these words too.", style = OrangeType.footnote, color = c.secondaryLabel, modifier = Modifier.padding(top = 2.dp))
        Box(
            Modifier.padding(16.dp).fillMaxWidth().heightIn(max = 380.dp).clip(RoundedCornerShape(18.dp)).background(c.fill)
                .verticalScroll(rememberScrollState()).padding(14.dp),
        ) {
            SelectionContainer { Text(text, style = OrangeType.body, color = c.label) }
        }
        Text(
            "Copy Text", style = OrangeType.headline, color = c.accent,
            modifier = Modifier.padding(bottom = 20.dp).clip(CircleShape).clickable {
                AttachmentFiles.copyText(context, text); AttachmentFiles.toast(context, "Text copied"); onDismiss()
            }.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}
