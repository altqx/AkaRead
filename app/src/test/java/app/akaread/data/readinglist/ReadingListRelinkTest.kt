package app.akaread.data.readinglist

import app.akaread.data.preference.InMemoryPreferenceStore
import app.akaread.data.preference.Preference
import app.akaread.data.preference.PreferenceStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class ReadingListRelinkTest {
    private val legacyRegex = Regex("[^a-z0-9\\p{L}\\p{Nd}]")

    @Test
    fun normalizeTitleMatchesLegacyRegexAcrossAsciiUnicodeAndCombiningMarks() {
        val samples =
            listOf(
                "",
                "   ---!!!   ",
                "A Certain Magical Index: Vol. 12 (Special)",
                "One-Piece_1000!",
                "とある魔術の禁書目録 第12巻",
                "전지적 독자 시점 123",
                "Café & Crème — Édition 2026",
                "İstanbul İĞÜŞÖÇ",
                "Привет, мир! 42",
                "العربية ١٢٣",
                "Math 𝐀𝐁𝐂 𠀀 Test!",
            )
        for (sample in samples) {
            val expected = sample.lowercase(Locale.ROOT).replace(legacyRegex, "")
            assertEquals("Mismatch for input: $sample", expected, ReadingListManager.normalizeTitle(sample))
        }
    }

    @Test
    fun relinkPreservesTrackerAndTitlePrecedenceEpsilonBoundsNameFallbackAndSingleBatchWrite() {
        val backing = InMemoryPreferenceStore()
        var setCalls = 0
        val countingStore =
            object : PreferenceStore by backing {
                override fun <T> getObject(
                    key: String,
                    defaultValue: T,
                    serializer: (T) -> String,
                    deserializer: (String) -> T,
                ): Preference<T> {
                    val delegate = backing.getObject(key, defaultValue, serializer, deserializer)
                    return object : Preference<T> by delegate {
                        override fun set(value: T) {
                            setCalls++
                            delegate.set(value)
                        }
                    }
                }
            }

        val manager = ReadingListManager(countingStore)
        val list1 =
            CblReadingList(
                id = "l1",
                name = "Arc 1",
                entries =
                    listOf(
                        CblEntry(
                            series = "Unrelated",
                            number = "10.0008",
                            databaseIds = mapOf("mangadex" to "md-2", "anilist:series" to "al-1"),
                        ),
                        CblEntry(
                            series = "Series Alpha",
                            number = "10.0015",
                        ),
                        CblEntry(series = "Series Beta", number = "EX-1"),
                        CblEntry(series = "Series Beta", number = "Part 2"),
                    ),
            )
        val list2 =
            CblReadingList(
                id = "l2",
                name = "Arc 2",
                entries =
                    listOf(
                        CblEntry(series = "Shared Alias!", number = "5"),
                        CblEntry(series = "Series Alpha", number = "10", linkedMangaId = 99L, linkedChapterId = 999L),
                    ),
            )
        val list3NoGhosts =
            CblReadingList(
                id = "l3",
                name = "Done",
                entries = listOf(CblEntry(series = "Done", number = "1", linkedMangaId = 1L, linkedChapterId = 101L)),
            )

        manager.saveList(list1)
        manager.saveList(list2)
        manager.saveList(list3NoGhosts)
        setCalls = 0

        val catalog =
            listOf(
                LibrarySeriesRef(mangaId = 1L, title = "Series Alpha", trackerIds = mapOf("AniList" to "al-1")),
                LibrarySeriesRef(
                    mangaId = 2L,
                    title = "Series Beta",
                    altTitles = listOf("Shared Alias"),
                    trackerIds = mapOf("MangaDex" to "md-2"),
                ),
                LibrarySeriesRef(mangaId = 3L, title = "Shared Alias"),
            )
        val chapters =
            listOf(
                LibraryChapterRef(chapterId = 101L, mangaId = 1L, chapterNumber = 10f, name = "Ch 10"),
                LibraryChapterRef(chapterId = 102L, mangaId = 1L, chapterNumber = 10f, name = "Ch 10 duplicate"),
                LibraryChapterRef(chapterId = 201L, mangaId = 2L, chapterNumber = -1f, name = "Bonus EX-1"),
                LibraryChapterRef(chapterId = 202L, mangaId = 2L, chapterNumber = -1f, name = "Side Story Part 2"),
                LibraryChapterRef(chapterId = 203L, mangaId = 2L, chapterNumber = 5f, name = "Ch 5"),
                LibraryChapterRef(chapterId = 301L, mangaId = 3L, chapterNumber = 5f, name = "Ch 5"),
            )

        val results = manager.relinkAllGhosts(catalog, chapters)
        assertEquals(3, results.size)
        assertEquals(1, setCalls)

        val r1 = results.first { it.listId == "l1" }
        assertEquals(3, r1.newlyLinkedCount)
        assertEquals(1, r1.remainingGhostCount)
        assertEquals(1L, r1.updatedList.entries[0].linkedMangaId)
        assertEquals(101L, r1.updatedList.entries[0].linkedChapterId)
        assertNull(r1.updatedList.entries[1].linkedChapterId)
        assertEquals(201L, r1.updatedList.entries[2].linkedChapterId)
        assertEquals(202L, r1.updatedList.entries[3].linkedChapterId)

        val r2 = results.first { it.listId == "l2" }
        assertEquals(1, r2.newlyLinkedCount)
        assertEquals(0, r2.remainingGhostCount)
        assertEquals(2L, r2.updatedList.entries[0].linkedMangaId)
        assertEquals(203L, r2.updatedList.entries[0].linkedChapterId)
        assertEquals(99L, r2.updatedList.entries[1].linkedMangaId)
        assertEquals(999L, r2.updatedList.entries[1].linkedChapterId)

        val r3 = results.first { it.listId == "l3" }
        assertEquals(0, r3.newlyLinkedCount)
        assertEquals(0, r3.remainingGhostCount)

        setCalls = 0
        val secondPass = manager.relinkAllGhosts(catalog, chapters)
        assertEquals(0, secondPass.sumOf { it.newlyLinkedCount })
        assertEquals(0, setCalls)
    }
}
