package company.kunj.orangenotes.core

import android.content.Context
import androidx.room.Room
import company.kunj.orangenotes.core.data.NotesRepository
import company.kunj.orangenotes.core.data.OrangeDatabase
import company.kunj.orangenotes.core.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Manual DI. Initialised in [company.kunj.orangenotes.OrangeNotesApp]; use AppGraph.repo / AppGraph.settings anywhere. */
object AppGraph {
    lateinit var appContext: Context private set
    lateinit var db: OrangeDatabase private set
    lateinit var settings: SettingsStore private set
    lateinit var repo: NotesRepository private set
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val isInitialised get() = ::repo.isInitialized

    fun init(context: Context, inMemory: Boolean = false) {
        appContext = context.applicationContext
        db = (if (inMemory) Room.inMemoryDatabaseBuilder(appContext, OrangeDatabase::class.java).allowMainThreadQueries()
        else Room.databaseBuilder(appContext, OrangeDatabase::class.java, "orange-notes.db")).build()
        settings = SettingsStore(appContext)
        repo = NotesRepository(appContext, db, settings)
        if (!inMemory) appScope.launch { repo.ensureSeeded() }
    }
}
