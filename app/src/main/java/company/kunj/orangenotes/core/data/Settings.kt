package company.kunj.orangenotes.core.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import company.kunj.orangenotes.core.model.ParagraphStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class SortBy { DATE_EDITED, DATE_CREATED, TITLE }
enum class SortDirection { DEFAULT, REVERSED }
enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class CheckedItemsSort { MANUAL, AUTOMATIC }

/** App-wide settings (mirrors iOS Settings > Notes). Add new fields WITH defaults; stored as one JSON blob. */
@Serializable
data class AppSettings(
    val sortBy: SortBy = SortBy.DATE_EDITED,
    val sortDirection: SortDirection = SortDirection.DEFAULT,
    val groupByDate: Boolean = true,
    val galleryView: Boolean = false,
    val newNotesStartWith: ParagraphStyle = ParagraphStyle.TITLE,
    val checkedItemsSort: CheckedItemsSort = CheckedItemsSort.MANUAL,
    val defaultPaperStyle: PaperStyle = PaperStyle.NONE,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Name of a core.ui.ColorTheme (unknown names fall back to Orange). */
    val colorTheme: String = "ORANGE",
    /** iOS "Note Backgrounds: Dark/Light" while in dark mode. true = notes stay light on dark UI. */
    val lightNoteBackgroundInDark: Boolean = false,
    val autoConvertTags: Boolean = true,
    val mathResults: Boolean = true,
    val savePhotosToGallery: Boolean = false,
    val lockWithBiometrics: Boolean = true,
    val resumeLastQuickNote: Boolean = true,
    val foldersCollapsed: List<String> = emptyList(),
    val seeded: Boolean = false,
    /** Per-list view options from the Folder Actions menu, keyed by list (see NoteListLogic.prefsKey). Absent/null = follow the global setting. */
    val folderViewPrefs: Map<String, FolderViewPrefs> = emptyMap(),
    /** Suggest reminders for dates and tasks found in notes (on-device parsing only). */
    val detectRemindersInNotes: Boolean = true,
)

/** Folder Actions overrides for one notes list: "Sort By" and "Group By Date". null = "Default". */
@Serializable
data class FolderViewPrefs(
    val sortBy: SortBy? = null,
    val sortDirection: SortDirection? = null,
    val groupByDate: Boolean? = null,
)

private val Context.dataStore by preferencesDataStore("settings")

class SettingsStore(private val context: Context) {
    private val key = stringPreferencesKey("app_settings")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val flow: Flow<AppSettings> = context.dataStore.data.map { p ->
        p[key]?.let { runCatching { json.decodeFromString<AppSettings>(it) }.getOrNull() } ?: AppSettings()
    }.distinctUntilChanged()

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { p ->
            val cur = p[key]?.let { runCatching { json.decodeFromString<AppSettings>(it) }.getOrNull() } ?: AppSettings()
            p[key] = json.encodeToString(AppSettings.serializer(), transform(cur))
        }
    }
}
