package company.kunj.orangenotes.features.settings

import company.kunj.orangenotes.core.data.CheckedItemsSort
import company.kunj.orangenotes.core.data.PaperStyle
import company.kunj.orangenotes.core.data.SortBy
import company.kunj.orangenotes.core.data.SortDirection
import company.kunj.orangenotes.core.data.ThemeMode
import company.kunj.orangenotes.core.model.ParagraphStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SettingsLabelsTest {
    @Test fun labelsUseIosWording() {
        assertEquals(listOf("Date Edited", "Date Created", "Title"), SettingsLabels.sortOptions.map(SettingsLabels::sortBy))
        assertEquals(listOf("Title", "Heading", "Subheading", "Body"), SettingsLabels.startStyles.map(SettingsLabels::startStyle))
        assertFalse(ParagraphStyle.MONOSPACED in SettingsLabels.startStyles)
        assertEquals("Manually", SettingsLabels.checkedSort(CheckedItemsSort.MANUAL)); assertEquals("Automatically", SettingsLabels.checkedSort(CheckedItemsSort.AUTOMATIC))
        assertEquals("Oldest First", SettingsLabels.direction(SortBy.DATE_CREATED, SortDirection.REVERSED)); assertEquals("Ascending", SettingsLabels.direction(SortBy.TITLE, SortDirection.DEFAULT))
        assertEquals("Light", SettingsLabels.noteBackground(true)); assertEquals("Dark", SettingsLabels.noteBackground(false))
        assertEquals("System", SettingsLabels.theme(ThemeMode.SYSTEM))
    }

    @Test fun everyPaperStyleHasADistinctLabel() {
        val labels = SettingsLabels.paperStyles.map(SettingsLabels::paper)
        assertEquals(PaperStyle.entries.size, labels.toSet().size); assertEquals("None", labels.first())
    }
}
