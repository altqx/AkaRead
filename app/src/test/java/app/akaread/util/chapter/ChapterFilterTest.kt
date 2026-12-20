package app.akaread.util.chapter

import app.akaread.data.database.models.ChapterImpl
import app.akaread.data.database.models.MangaImpl
import app.akaread.util.chapter.ChapterFilter.Companion.filterChaptersByLanguage
import app.akaread.util.chapter.ChapterFilter.Companion.filterChaptersByLanguages
import app.akaread.util.chapter.ChapterFilter.Companion.filterChaptersByScanlators
import org.junit.Assert.assertEquals
import org.junit.Test

class ChapterFilterTest {
    private fun chapter(
        url: String,
        scanlator: String?,
    ) = ChapterImpl().apply {
        this.url = url
        this.name = url
        this.scanlator = scanlator
    }

    private fun manga(filteredScanlators: String?) =
        MangaImpl().apply {
            this.url = "/manga/1"
            this.title = "Test"
            this.filtered_scanlators = filteredScanlators
        }

    @Test
    fun `joint credit chapters are excluded only when all credited scanlators are excluded`() {
        val chapters =
            listOf(
                chapter("a", "Group A"),
                chapter("b", "Group B"),
                chapter("ab", "Group A & Group B"),
                chapter("trailing", "Group A & "),
                chapter("unknown", null),
            )

        assertEquals(
            listOf("a", "b", "ab", "trailing", "unknown"),
            chapters.filterChaptersByScanlators(manga(null)).map { it.url },
        )
        assertEquals(
            listOf("b", "ab", "unknown"),
            chapters.filterChaptersByScanlators(manga("Group A")).map { it.url },
        )
        assertEquals(
            listOf("unknown"),
            chapters.filterChaptersByScanlators(manga("Group A & Group B")).map { it.url },
        )
        assertEquals(
            listOf("unknown"),
            chapters.filterChaptersByScanlators(manga("Group A & Group B & Stale Group")).map { it.url },
        )
    }

    @Test
    fun `unknown and blank scanlators match empty sentinel roundtrip`() {
        val chapters =
            listOf(
                chapter("null", null),
                chapter("empty", ""),
                chapter("blank", "   "),
                chapter("named", "Group A"),
                chapter("joint", "Group A & Group B"),
                chapter("trailing", "Group A & "),
            )

        val unknownOnly = ChapterUtil.getScanlatorString(setOf(""))
        assertEquals("", unknownOnly)
        assertEquals(setOf(""), ChapterUtil.getExcludedScanlators(unknownOnly))
        assertEquals(
            listOf("named", "joint", "trailing"),
            chapters.filterChaptersByScanlators(manga(unknownOnly)).map { it.url },
        )

        val unknownAndGroupA = ChapterUtil.getScanlatorString(setOf("Group A", ""))
        assertEquals(setOf("", "Group A"), ChapterUtil.getExcludedScanlators(unknownAndGroupA))
        assertEquals(
            listOf("joint"),
            chapters.filterChaptersByScanlators(manga(unknownAndGroupA)).map { it.url },
        )

        assertEquals(emptySet<String>(), ChapterUtil.getExcludedScanlators(null))
        assertEquals(setOf(""), ChapterUtil.getExcludedScanlators("   "))
        assertEquals(listOf(""), ChapterUtil.scanlatorsOrUnknown(null))
        assertEquals(listOf(""), ChapterUtil.scanlatorsOrUnknown("  "))
        assertEquals(listOf("Group A", "Group B"), ChapterUtil.scanlatorsOrUnknown("Group A & Group B"))
        assertEquals(listOf("Group A"), ChapterUtil.scanlatorsOrUnknown("Group A & "))
    }

    @Test
    fun `legacy comma separated scanlators and language filters work seamlessly`() {
        val chapters =
            listOf(
                chapter("comma", "Group A, Group B").apply { language = "en" },
                chapter("ptbr", "Group A").apply { language = "pt_BR" },
                chapter("ja", "Group B").apply { language = "ja" },
                chapter("nolang", "Group A").apply { language = null },
            )

        assertEquals(
            listOf("comma", "ja"),
            chapters.filterChaptersByScanlators(manga("Group A")).map { it.url },
        )
        assertEquals(
            emptyList<String>(),
            chapters.filterChaptersByScanlators(manga("Group A & Group B")).map { it.url },
        )

        assertEquals(
            listOf("en", "ja", "pt_BR"),
            ChapterFilter.availableLanguages(chapters),
        )
        assertEquals(
            listOf("ptbr", "nolang"),
            chapters.filterChaptersByLanguage("pt").map { it.url },
        )
        assertEquals(
            listOf("ptbr"),
            chapters.filterChaptersByLanguage("pt-BR", includeUnspecified = false).map { it.url },
        )
        assertEquals(
            listOf("comma", "ja"),
            chapters.filterChaptersByLanguages(setOf("EN", "ja"), includeUnspecified = false).map { it.url },
        )
    }
}
