package company.kunj.orangenotes.features.timeline

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.NoteFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.ZoneId

/** Live sources for the Timeline: note rows (no content), version stamps, reminders and visible attachments. */
object TimelineData {
    fun observeInput(): Flow<TimelineInput> = combine(
        AppGraph.repo.observeNotes(NoteFilter.All),
        AppGraph.db.versions().observeStamps(),
        AppGraph.db.reminders().observeAll(),
        AppGraph.repo.observeAllAttachments(),
    ) { notes, versions, reminders, atts -> TimelineInput(notes, versions, reminders, atts) }

    /** Aggregated timeline for [filter], limited to days on or after [windowStart]. Runs off the main thread. */
    fun observe(filter: Flow<TimelineFilter>, windowStart: Flow<LocalDate?>, zone: ZoneId = ZoneId.systemDefault()): Flow<TimelineResult> =
        combine(observeInput(), filter, windowStart) { input, f, w ->
            TimelineAggregator.aggregate(input, f, System.currentTimeMillis(), zone, w)
        }.flowOn(Dispatchers.Default)
}

internal class TimelineViewModel : ViewModel() {
    val zone: ZoneId = ZoneId.systemDefault()
    val filter = MutableStateFlow(TimelineFilter.ALL)
    /** Window of days rendered; grows by [WINDOW_STEP_DAYS] with "Show Earlier" or when the calendar jumps further back. */
    val windowStart = MutableStateFlow<LocalDate?>(LocalDate.now(zone).minusDays(INITIAL_WINDOW_DAYS - 1))

    val result: StateFlow<TimelineResult?> = TimelineData.observe(filter, windowStart, zone)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun showEarlier() { windowStart.value = windowStart.value?.minusDays(WINDOW_STEP_DAYS) }

    fun include(day: LocalDate) {
        val w = windowStart.value ?: return
        if (day.isBefore(w)) windowStart.value = day.minusDays(7)
    }

    companion object {
        const val INITIAL_WINDOW_DAYS = 60L
        const val WINDOW_STEP_DAYS = 90L
    }
}
