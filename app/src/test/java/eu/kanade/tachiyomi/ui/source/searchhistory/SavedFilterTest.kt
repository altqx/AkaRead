package eu.kanade.tachiyomi.ui.source.searchhistory

import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedFilterTest {
    private fun filters() =
        FilterList(
            object : Filter.CheckBox("Completed") {},
            object : Filter.Text("Artist") {},
        )

    @Test
    fun savesOnlyChangedValuesAndRestoresByNameAfterReordering() {
        val current = filters()
        (current[0] as Filter.CheckBox).state = true
        val saved = current.diffFromDefault(filters())
        assertEquals(listOf(SavedFilter.CheckBox("Completed", true)), saved)
        val history = SearchHistoryEntry(1, "Dawn", saved, 9001, "To read")
        val restored = Json.decodeFromString<SearchHistoryEntry>(Json.encodeToString(history))
        val target = FilterList(filters().reversed())
        assertEquals(FilterApplyResult.ALL, restored.filters.applyTo(target, strict = true))
        assertTrue((target[1] as Filter.CheckBox).state)
    }

    @Test
    fun globalSearchCanMatchAnotherSourcesTriState() {
        val target = object : Filter.TriState("Completed") {}
        val saved = listOf(SavedFilter.CheckBox("Completed", true))
        assertEquals(FilterApplyResult.NONE, saved.applyTo(FilterList(target), strict = true))
        assertEquals(FilterApplyResult.ALL, saved.applyTo(FilterList(target)))
        assertTrue(target.isIncluded())
    }
}
