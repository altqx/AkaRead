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

    @Test
    fun `compiled scanlator priority and reader skipDupe handle fast-path, collabs, whitelist fallback, and blank sentinels`() {
        val chapters =
            listOf(
                chapter("c1-a", "Alpha").apply { id = 1L; chapter_number = 1f },
                chapter("c1-b", "Beta").apply { id = 2L; chapter_number = 1f },
                chapter("c1-collab", "Banned & Gamma").apply { id = 3L; chapter_number = 1f },
                chapter("c1-legacy", "Banned, Alpha").apply { id = 4L; chapter_number = 1f },
                chapter("c2-banned", "Banned").apply { id = 5L; chapter_number = 2f },
                chapter("c2-sep-only", " & ").apply { id = 6L; chapter_number = 2f },
                chapter("c2-blank", "   ").apply { id = 7L; chapter_number = 2f },
                chapter("c3-unranked", "Omega").apply { id = 8L; chapter_number = 3f },
                chapter("c3-alpha", "Alpha").apply { id = 9L; chapter_number = 3f },
                chapter("sp-1", "Alpha").apply { id = 10L; chapter_number = -1f },
                chapter("sp-2", "Beta").apply { id = 11L; chapter_number = -1f },
            )

        val whitelistFallback =
            ScanlatorPriorityConfig(
                priorities = mapOf("alpha" to 0, "gamma" to 1, "banned" to -1),
                filterMode = ScanlatorFilterMode.WHITELIST,
                whitelist = emptySet(),
                excludeBlankScanlators = false,
            )
        assertEquals(
            listOf("c1-a", "c1-collab", "c1-legacy", "c3-alpha", "sp-1"),
            ScanlatorPriorityEngine.filterByScanlatorPriority(chapters, whitelistFallback).map { it.url },
        )

        val whitelistWithBlank =
            ScanlatorPriorityConfig(
                priorities = mapOf("alpha" to 0, "banned" to -1),
                filterMode = ScanlatorFilterMode.WHITELIST,
                whitelist = setOf("Alpha", ""),
                excludeBlankScanlators = false,
            )
        assertEquals(
            listOf("c1-a", "c1-legacy", "c2-sep-only", "c2-blank", "c3-alpha", "sp-1"),
            ScanlatorPriorityEngine.filterByScanlatorPriority(chapters, whitelistWithBlank).map { it.url },
        )

        val blacklist =
            ScanlatorPriorityConfig(
                priorities = mapOf("gamma" to 0, "alpha" to 1, "beta" to 2, "banned" to -1),
                filterMode = ScanlatorFilterMode.BLACKLIST,
                excludeBlankScanlators = true,
            )
        assertEquals(
            listOf("c1-collab", "c3-alpha", "sp-1", "sp-2"),
            ScanlatorPriorityEngine.selectPreferredByScanlatorPriority(chapters, blacklist).map { it.url },
        )

        // Selected chapter has scanlator "Beta": prefers exact scanlator match for ch 1, falls back to priority for ch 3
        val selected = chapters[1]
        val readerList =
            filterChaptersForReaderInternal(
                chapters = chapters,
                manga = manga(null),
                selectedChapter = selected,
                skipDupe = true,
                scanlatorPriorityConfig = blacklist,
            )
        assertEquals(
            listOf("c1-b", "c3-alpha", "sp-1", "sp-2"),
            readerList.map { it.url },
        )

        // Selected chapter with collab scanlator matches overlapping scanlator before priority fallback
        val collabSelected = chapter("sel", "Other & Beta").apply { id = 99L; chapter_number = 99f }
        val overlapList =
            filterChaptersForReaderInternal(
                chapters = chapters,
                manga = manga(null),
                selectedChapter = collabSelected,
                skipDupe = true,
                scanlatorPriorityConfig = blacklist,
            )
        assertEquals(
            listOf("c1-b", "c3-alpha", "sp-1", "sp-2", "sel"),
            overlapList.map { it.url },
        )
    }
}
