package company.kunj.orangenotes.features.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.NoteFilter
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Keeps home-screen widgets in step with the notes database. */
object WidgetUpdater {
    private var observer: Job? = null

    /** Re-renders every Orange Notes widget. Cheap when none is placed. */
    fun notifyChanged(context: Context) {
        val app = context.applicationContext
        AppGraph.appScope.launch {
            runCatching { FolderWidget().updateAll(app) }
            runCatching { NoteWidget().updateAll(app) }
            runCatching { QuickActionsWidget().updateAll(app) }
        }
    }

    /** Call once from Application.onCreate after AppGraph.init: refreshes widgets (debounced) whenever notes or folders change. */
    fun start(context: Context) {
        if (!AppGraph.isInitialised) return
        val app = context.applicationContext
        observer?.cancel()
        observer = AppGraph.appScope.launch {
            combine(AppGraph.repo.observeNotes(NoteFilter.All), AppGraph.repo.observeFolders()) { notes, folders ->
                // Only what widgets display: ignore revisions that do not change it.
                notes.map { listOf(it.id, it.title, it.snippet, it.updatedAt, it.locked, it.pinned, it.folderId) } to folders.map { it.id to it.name }
            }.drop(1).collectLatest {
                delay(1500) // typing saves often; one refresh after things settle
                notifyChanged(app)
            }
        }
    }
}
