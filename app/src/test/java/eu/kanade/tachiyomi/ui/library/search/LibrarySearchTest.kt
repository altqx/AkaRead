package eu.kanade.tachiyomi.ui.library.search

import eu.kanade.tachiyomi.data.database.models.MangaImpl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test
    fun matchesNotesInScopedAndUnscopedQueries() {
        assertEquals(FieldQueryNode(MangaField.NOTES, "hiatus", false), QueryNode.from("notes:hiatus"))
        assertEquals(FieldQueryNode(MangaField.NOTES, "check next", false), QueryNode.from("""note:"check next""""))
        assertEquals(FieldQueryNode(MangaField.NOTES, "", false), QueryNode.from("notes:''"))
        assertFalse(MangaField.NOTES.fieldOnly)

        val mangaWithNotes =
            MangaImpl().apply {
                favorite = false
                title = "Silver Spoon"
                notes = "On hiatus — author’s note: check next spring"
            }
        val mangaWithoutNotes =
            MangaImpl().apply {
                favorite = false
                title = "Plain Title"
                notes = ""
            }

        assertTrue((QueryNode.from("notes:hiatus") as FieldQueryNode).matchesText(mangaWithNotes.notes))
        assertTrue((QueryNode.from("note:author's") as FieldQueryNode).matchesText(mangaWithNotes.notes))
        assertFalse((QueryNode.from("notes:completed") as FieldQueryNode).matchesText(mangaWithNotes.notes))
        assertTrue((QueryNode.from("notes:''") as FieldQueryNode).matchesText(mangaWithoutNotes.notes))
        assertFalse((QueryNode.from("notes:''") as FieldQueryNode).matchesText(mangaWithNotes.notes))
        assertTrue((QueryNode.from("hiatus") as GeneralQueryNode).matchesGeneralField(MangaField.NOTES, mangaWithNotes))
        assertFalse((QueryNode.from("hiatus") as GeneralQueryNode).matchesGeneralField(MangaField.NOTES, mangaWithoutNotes))
    }
}
