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
    }
}
