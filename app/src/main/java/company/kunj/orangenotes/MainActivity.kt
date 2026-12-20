package company.kunj.orangenotes

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.ui.OrangeTheme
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
            OrangeTheme(settings.themeMode) { AppNav(startNoteId, startAutoFocus) }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); readIntent(intent) }

    private fun readIntent(i: Intent?) {
        startNoteId = i?.getStringExtra(EXTRA_NOTE_ID)
        startAutoFocus = i?.getBooleanExtra(EXTRA_AUTO_FOCUS, false) ?: false
    }

    companion object {
        /** Open this note on launch (widgets, shortcuts, share target, quick note tile). */
        const val EXTRA_NOTE_ID = "company.kunj.orangenotes.NOTE_ID"
        const val EXTRA_AUTO_FOCUS = "company.kunj.orangenotes.AUTO_FOCUS"
    }
}
