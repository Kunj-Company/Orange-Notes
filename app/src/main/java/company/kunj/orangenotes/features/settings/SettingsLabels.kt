package company.kunj.orangenotes.features.settings

import company.kunj.orangenotes.core.data.CheckedItemsSort
import company.kunj.orangenotes.core.data.PaperStyle
import company.kunj.orangenotes.core.data.SortBy
import company.kunj.orangenotes.core.data.SortDirection
import company.kunj.orangenotes.core.data.ThemeMode
import company.kunj.orangenotes.core.model.ParagraphStyle

/** Labels and option lists of the Settings page (the wording of iOS Settings > Apps > Notes). */
object SettingsLabels {
    val sortOptions = listOf(SortBy.DATE_EDITED, SortBy.DATE_CREATED, SortBy.TITLE)
    /** iOS offers Title, Heading, Subheading and Body for "New Notes Start With" (not Monostyled). */
    val startStyles = listOf(ParagraphStyle.TITLE, ParagraphStyle.HEADING, ParagraphStyle.SUBHEADING, ParagraphStyle.BODY)
    val paperStyles = PaperStyle.entries.toList()

    fun sortBy(v: SortBy) = when (v) { SortBy.DATE_EDITED -> "Date Edited"; SortBy.DATE_CREATED -> "Date Created"; SortBy.TITLE -> "Title" }

    fun direction(sortBy: SortBy, d: SortDirection) = when {
        sortBy == SortBy.TITLE -> if (d == SortDirection.DEFAULT) "Ascending" else "Descending"
        else -> if (d == SortDirection.DEFAULT) "Newest First" else "Oldest First"
    }

    fun startStyle(v: ParagraphStyle) = when (v) {
        ParagraphStyle.TITLE -> "Title"; ParagraphStyle.HEADING -> "Heading"; ParagraphStyle.SUBHEADING -> "Subheading"
        ParagraphStyle.BODY -> "Body"; ParagraphStyle.MONOSPACED -> "Monostyled"
    }

    fun checkedSort(v: CheckedItemsSort) = if (v == CheckedItemsSort.MANUAL) "Manually" else "Automatically"

    fun paper(v: PaperStyle) = when (v) {
        PaperStyle.NONE -> "None"
        PaperStyle.LINES_SMALL -> "Small Lines"; PaperStyle.LINES_MEDIUM -> "Medium Lines"; PaperStyle.LINES_LARGE -> "Large Lines"
        PaperStyle.GRID_SMALL -> "Small Grid"; PaperStyle.GRID_MEDIUM -> "Medium Grid"; PaperStyle.GRID_LARGE -> "Large Grid"
    }

    fun theme(v: ThemeMode) = when (v) { ThemeMode.SYSTEM -> "System"; ThemeMode.LIGHT -> "Light"; ThemeMode.DARK -> "Dark" }

    /** "Note Backgrounds": Dark follows the dark UI, Light keeps notes on white paper. */
    fun noteBackground(lightInDark: Boolean) = if (lightInDark) "Light" else "Dark"

    fun mathResults(on: Boolean) = if (on) "Insert Results" else "Off"
}
