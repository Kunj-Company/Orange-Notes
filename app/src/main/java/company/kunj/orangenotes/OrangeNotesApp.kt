package company.kunj.orangenotes

import android.app.Application
import company.kunj.orangenotes.core.AppGraph

class OrangeNotesApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppGraph.init(this)
    }
}
