package company.kunj.orangenotes.features.capture

import android.content.Context
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.features.widget.WidgetUpdater
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal object CaptureInstaller {
    private var remindersObserver: Job? = null

    fun install(context: Context) {
        if (!AppGraph.isInitialised) return
        val app = context.applicationContext
        OcrIndexer.start()
        // The Reminders widget follows the reminders table (WidgetUpdater itself only watches notes and folders).
        remindersObserver?.cancel()
        remindersObserver = AppGraph.appScope.launch {
            AppGraph.db.reminders().observeAll()
                .map { list -> list.map { listOf(it.id, it.title, it.dueAt, it.state, it.noteId, it.allDay) } }
                .distinctUntilChanged().drop(1)
                .collectLatest { delay(800); WidgetUpdater.notifyChanged(app) }
        }
    }
}
