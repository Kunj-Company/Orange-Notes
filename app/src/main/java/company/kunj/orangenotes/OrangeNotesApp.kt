package company.kunj.orangenotes

import android.app.Application
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.features.security.NoteLock
import company.kunj.orangenotes.features.widget.WidgetUpdater

class OrangeNotesApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppGraph.init(this)
        NoteLock.install()
        WidgetUpdater.start(this)
        company.kunj.orangenotes.features.versions.NoteVersions.install()
        company.kunj.orangenotes.features.reminders.Reminders.install(this)
        company.kunj.orangenotes.features.connections.NoteConnections.install()
        company.kunj.orangenotes.features.capture.Capture.install(this)
    }
}
