package app.akaread.ui.source.browse

import app.akaread.data.database.models.MangaImpl
import app.akaread.ui.source.browse.compose.BrowseMangaUi
import app.akaread.ui.source.browse.compose.buildUniqueBrowseItemKeys
import org.junit.Assert.assertEquals
import org.junit.Test

class BrowseSourceKeyDeduplicationTest {
    private fun manga(
        id: Long?,
        url: String,
        title: String = url,
    ) = MangaImpl().apply {
        this.id = id
        this.url = url
        this.title = title
        this.source = 1L
    }

    @Test
    fun `buildUniqueBrowseItemKeys keeps first id stable and disambiguates duplicates and placeholders`() {
        val items =
            listOf(
                BrowseMangaUi(id = 4798L, title = "First 4798", url = "/a"),
                BrowseMangaUi(id = -1L, title = "Placeholder A", url = "/p1"),
                BrowseMangaUi(id = 4798L, title = "Second 4798", url = "/a"),
                BrowseMangaUi(id = 4799L, title = "Unique 4799", url = "/b"),
                BrowseMangaUi(id = 4798L, title = "Third 4798", url = "/a"),
                BrowseMangaUi(id = -1L, title = "Placeholder B", url = "/p2"),
            )

        val keys = buildUniqueBrowseItemKeys(items)

        assertEquals(items.size, keys.toSet().size)
        assertEquals(listOf<Any>(4798L, "idx-1", "4798#2", 4799L, "4798#3", "idx-5"), keys)
        assertEquals(emptyList<Any>(), buildUniqueBrowseItemKeys(emptyList()))
    }

    @Test
    fun `deduplicateBrowseItems drops in-page and cross-page duplicates while preserving order`() {
        val page1 =
            listOf(
                manga(id = 4798L, url = "/m/4798", title = "A"),
                manga(id = 4799L, url = "/m/4799", title = "B"),
                manga(id = 4798L, url = "/m/4798-dup", title = "A dup"),
                manga(id = null, url = "/m/unsaved-1", title = "Unsaved 1"),
                manga(id = null, url = "/m/unsaved-1", title = "Unsaved 1 dup"),
            )
        val page2 =
            listOf(
                manga(id = 4799L, url = "/m/4799", title = "B overlap"),
                manga(id = 4800L, url = "/m/4800", title = "C"),
                manga(id = null, url = "/m/unsaved-1", title = "Unsaved 1 overlap"),
                manga(id = null, url = "/m/unsaved-2", title = "Unsaved 2"),
                manga(id = 4800L, url = "/m/4800", title = "C in-page dup"),
            )

        val seenKeys = HashSet<Any>()
        val dedupedPage1 = deduplicateBrowseItems(seenKeys, page1, ::browseMangaDedupKey)
        val dedupedPage2 = deduplicateBrowseItems(seenKeys, page2, ::browseMangaDedupKey)

        assertEquals(listOf("A", "B", "Unsaved 1"), dedupedPage1.map { it.title })
        assertEquals(listOf("C", "Unsaved 2"), dedupedPage2.map { it.title })

        val dedupedAgainstExisting = deduplicateBrowseItems(dedupedPage1, page2, ::browseMangaDedupKey)
        assertEquals(listOf("C", "Unsaved 2"), dedupedAgainstExisting.map { it.title })
    }
}
