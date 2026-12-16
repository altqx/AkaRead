package eu.kanade.tachiyomi.ui.library.search

import org.junit.Assert.assertEquals
import org.junit.Test

class LibrarySearchTest {
    @Test
    fun comparesScoresAndUnreadCountsWithGroupedExclusions() {
        val query = QueryNode.from("""unread>0 score>=8 -(tag:Action || title:"Volume One")""")
        val excluded =
            OrNode(
                listOf(
                    FieldQueryNode(MangaField.GENRE, "Action", false),
                    FieldQueryNode(MangaField.TITLE, "Volume One", false),
                ),
            )
        assertEquals(
            AndNode(
                listOf(
                    ComparisonQueryNode(ComparisonField.UNREAD, "0", Comparator.GT, false),
                    ComparisonQueryNode(ComparisonField.SCORE, "8", Comparator.GTE, false),
                    NotNode(excluded),
                ),
            ),
            query,
        )
    }

    @Test
    fun handlesEmptyValuesAndNormalizesApostrophes() {
        assertEquals(FieldQueryNode(MangaField.AUTHOR, "", false), QueryNode.from("author:''"))
        assertEquals(GeneralQueryNode("King's", false), QueryNode.from("King’s"))
        assertEquals(GeneralQueryNode("abc:def", false), QueryNode.from("abc:def"))
    }
}
