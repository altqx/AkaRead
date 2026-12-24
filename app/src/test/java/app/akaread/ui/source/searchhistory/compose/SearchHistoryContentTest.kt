package app.akaread.ui.source.searchhistory.compose

import androidx.compose.ui.text.font.FontStyle
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchHistoryContentTest {
    @Test
    fun `filter summary keeps its text and leaves only sort arrows upright`() {
        val summary = "(Action, ↓Latest)"

        val styled = summary.italicizeExceptArrows()

        assertEquals(summary, styled.text)
        val uprightText =
            styled.spanStyles
                .filter { it.item.fontStyle == FontStyle.Normal }
                .map { styled.text.substring(it.start, it.end) }
        assertEquals(listOf("↓"), uprightText)
    }
}
