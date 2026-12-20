package company.kunj.orangenotes

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.ui.GlassBackdropHost
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.features.integration.NoteLauncher
import company.kunj.orangenotes.nav.AppNav

class MainActivity : FragmentActivity() {
    private var startNoteId by mutableStateOf<String?>(null)
    private var startAutoFocus by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        readIntent(intent)
        setContent {
            val settings by AppGraph.settings.flow.collectAsState(AppSettings())
            OrangeTheme(settings.themeMode) {
                val colors = OrangeTheme.colors
                // Light/dark status + navigation bar icons follow the in-app theme, not just the system one.
                DisposableEffect(colors.isDark) {
                    val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { colors.isDark }
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                    onDispose {}
                }
                // Root backdrop for Liquid Glass: screens mark their scrolling content with Modifier.glassSource().
                GlassBackdropHost {
                    Box(Modifier.fillMaxSize().background(colors.groupedBackground)) { AppNav(startNoteId, startAutoFocus) }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); readIntent(intent) }

    private fun readIntent(i: Intent?) {
        startNoteId = i?.getStringExtra(EXTRA_NOTE_ID)
        startAutoFocus = i?.getBooleanExtra(EXTRA_AUTO_FOCUS, false) ?: false
        NoteLauncher.postPendingAttachmentAction(startNoteId.orEmpty(), i?.getStringExtra(EXTRA_ATTACHMENT_ACTION))
        i?.removeExtra(EXTRA_ATTACHMENT_ACTION) // one-shot: do not replay after a configuration change
    }

    companion object {
        /** Open this note on launch (widgets, shortcuts, share target, quick note tile). */
        const val EXTRA_NOTE_ID = "company.kunj.orangenotes.NOTE_ID"
        const val EXTRA_AUTO_FOCUS = "company.kunj.orangenotes.AUTO_FOCUS"
        /** Optional: "photo" / "scan" — a capture to start in the opened note (see NoteLauncher.pendingAttachmentAction). */
        const val EXTRA_ATTACHMENT_ACTION = "company.kunj.orangenotes.ATTACHMENT_ACTION"
    }
}
