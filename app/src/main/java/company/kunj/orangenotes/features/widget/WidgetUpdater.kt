package company.kunj.orangenotes.features.widget

import android.content.Context
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.NoteFilter
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Keeps home-screen widgets, and their previews in the widget picker, in step with the notes database. */
object WidgetUpdater {
    private var observer: Job? = null
    /** The system rate-limits preview updates, so refresh them at most this often (and on every new app version). */
    private const val PREVIEW_INTERVAL_MS = 2 * 60 * 60 * 1000L

    /** Re-renders every Orange Notes widget. Cheap when none is placed. */
    fun notifyChanged(context: Context) {
        val app = context.applicationContext
        AppGraph.appScope.launch {
            runCatching { FolderWidget().updateAll(app) }
            runCatching { NoteWidget().updateAll(app) }
            runCatching { QuickActionsWidget().updateAll(app) }
            // capture widgets (features/capture)
            runCatching { TodayWidget().updateAll(app) }
            runCatching { RemindersWidget().updateAll(app) }
            runCatching { PinnedNotesWidget().updateAll(app) }
        }
    }

    /**
     * Publishes generated ("live") previews for the widget picker on Android 15+. Earlier versions use the static
     * previewLayout declared in each widget's provider XML.
     */
    fun publishPreviews(context: Context, force: Boolean = false) {
        if (Build.VERSION.SDK_INT < 35) return
        val app = context.applicationContext
        val prefs = app.getSharedPreferences("widget_previews", Context.MODE_PRIVATE)
        val version = runCatching { PackageInfoCompat.getLongVersionCode(app.packageManager.getPackageInfo(app.packageName, 0)) }.getOrDefault(0L)
        val now = System.currentTimeMillis()
        val due = force || prefs.getLong("version", -1L) != version || now - prefs.getLong("last", 0L) >= PREVIEW_INTERVAL_MS
        if (!due) return
        prefs.edit().putLong("version", version).putLong("last", now).apply()
        AppGraph.appScope.launch {
            val manager = GlanceAppWidgetManager(app)
            runCatching { manager.setWidgetPreviews(FolderWidgetReceiver::class) }
            runCatching { manager.setWidgetPreviews(NoteWidgetReceiver::class) }
            runCatching { manager.setWidgetPreviews(QuickActionsWidgetReceiver::class) }
            runCatching { manager.setWidgetPreviews(TodayWidgetReceiver::class) }
            runCatching { manager.setWidgetPreviews(RemindersWidgetReceiver::class) }
            runCatching { manager.setWidgetPreviews(PinnedNotesWidgetReceiver::class) }
            runCatching { manager.setWidgetPreviews(CaptureWidgetReceiver::class) }
        }
    }

    /** Call once from Application.onCreate after AppGraph.init: refreshes widgets (debounced) whenever notes or folders change. */
    fun start(context: Context) {
        if (!AppGraph.isInitialised) return
        val app = context.applicationContext
        observer?.cancel()
        // Widgets follow the app's colour theme.
        AppGraph.appScope.launch {
            AppGraph.settings.flow.map { it.colorTheme }.distinctUntilChanged().collect { name ->
                if (WidgetTheme.apply(name, app)) notifyChanged(app)
            }
        }
        observer = AppGraph.appScope.launch {
            delay(3000) // let the app finish starting before rendering previews
            publishPreviews(app)
            combine(AppGraph.repo.observeNotes(NoteFilter.All), AppGraph.repo.observeFolders()) { notes, folders ->
                // Only what widgets display: ignore revisions that do not change it.
                notes.map { listOf(it.id, it.title, it.snippet, it.updatedAt, it.locked, it.pinned, it.folderId, it.thumbnailAttachmentId) } to folders.map { it.id to it.name }
            }.drop(1).collectLatest {
                delay(1500) // typing saves often; one refresh after things settle
                notifyChanged(app)
                publishPreviews(app)
            }
        }
    }
}
