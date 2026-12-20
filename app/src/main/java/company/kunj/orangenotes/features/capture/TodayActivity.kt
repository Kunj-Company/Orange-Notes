package company.kunj.orangenotes.features.capture

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import company.kunj.orangenotes.features.integration.NoteLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Invisible trampoline for the "Today" launcher shortcut and the Today widget: opens today's daily note, creating it first. */
class TodayActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            val id = runCatching { withContext(Dispatchers.IO) { DailyNotes.todayNoteId() } }.getOrNull()
            if (id != null) startActivity(NoteLauncher.openNoteIntent(this@TodayActivity, id, autoFocus = true))
            finish()
            @Suppress("DEPRECATION") overridePendingTransition(0, 0)
        }
    }

    companion object {
        const val ACTION = "company.kunj.orangenotes.action.TODAY"
        fun intent(context: Context): Intent = Intent(context, TodayActivity::class.java).setAction(ACTION)
            .setData(Uri.parse("orangenotes://action/today"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
