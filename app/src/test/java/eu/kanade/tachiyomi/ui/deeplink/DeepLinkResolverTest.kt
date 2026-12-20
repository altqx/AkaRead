package eu.kanade.tachiyomi.ui.deeplink

import eu.kanade.tachiyomi.source.ResolvableSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepLinkResolverTest {
    @Test
    fun `extractUrlFromIntentText handles plain urls shared text wrapper schemes and invalid input`() {
        assertEquals(
            "https://example.com/manga/123",
            extractUrlFromIntentText("https://example.com/manga/123"),
        )
        assertEquals(
            "http://example.com/read/9",
            extractUrlFromIntentText("  http://example.com/read/9  "),
        )
        assertEquals(
            "https://example.com/manga/123",
            extractUrlFromIntentText("Check out this series: https://example.com/manga/123."),
        )
        assertEquals(
            "https://example.com/manga/abc",
            extractUrlFromIntentText("Read this (https://example.com/manga/abc)!"),
        )
        assertEquals(
            "https://en.wikipedia.org/wiki/One_Piece_(manga)",
            extractUrlFromIntentText("See https://en.wikipedia.org/wiki/One_Piece_(manga)."),
        )
        assertEquals(
            "https://example.com/manga/42",
            extractUrlFromIntentText("akaread://open?url=https%3A%2F%2Fexample.com%2Fmanga%2F42"),
        )
        assertEquals(
            "https://example.com/manga/42",
            extractUrlFromIntentText("tachiyomi://open?url=https%3A%2F%2Fexample.com%2Fmanga%2F42&ref=share"),
        )
        assertEquals(
            "https://example.com/manga/42",
            extractUrlFromIntentText("MIHON://OPEN?url=https%3A%2F%2Fexample.com%2Fmanga%2F42"),
        )
        assertEquals(
            "akaread://manga/77",
            extractUrlFromIntentText("akaread://manga/77"),
        )
        assertNull(extractUrlFromIntentText("akaread://open?url="))
        assertNull(extractUrlFromIntentText("tachiyomi://open?url"))
        assertNull(extractUrlFromIntentText("akaread://open?url=not-a-url"))
        assertNull(extractUrlFromIntentText(null))
        assertNull(extractUrlFromIntentText(""))
        assertNull(extractUrlFromIntentText("   \n  "))
        assertNull(extractUrlFromIntentText("One Piece chapter 1"))
        assertNull(extractUrlFromIntentText("javascript:alert(1)"))
    }

    @Test
    fun `resolve returns manga only when source yields manga without chapter`() =
        runBlocking {
            val sManga = manga("/manga/1", "Alpha")
            var chapterLookups = 0
            var syncCalls = 0
            val source =
                fakeResolvableSource(
                    id = 10L,
                    matches = { it == "https://example.com/manga/1" },
                    onResolve = { ResolvableSource.Resource.Manga(sManga) },
                )

            val resolver =
                DeepLinkResolver(
                    sourcesProvider = { listOf(source) },
                    networkToLocalManga = { manga, sourceId ->
                        assertEquals(10L, sourceId)
                        assertEquals("/manga/1", manga.url)
                        101L
                    },
                    findChapterIdByUrl = { _, _ ->
                        chapterLookups++
                        null
                    },
                    syncChaptersForManga = { _, _, _ -> syncCalls++ },
                )

            assertEquals(
                DeepLinkResult.Manga(mangaId = 101L, chapterId = null),
                resolver.resolve("https://example.com/manga/1"),
            )
            assertEquals(0, chapterLookups)
            assertEquals(0, syncCalls)
        }

    @Test
    fun `resolve returns existing chapter without syncing`() =
        runBlocking {
            val sManga = manga("/manga/2", "Beta")
            val sChapter = chapter("/ch/5", "Ch 5")
            var syncCalls = 0
            val source =
                fakeResolvableSource(
                    id = 20L,
                    matches = { it.startsWith("https://example.com/") },
                    onResolve = { ResolvableSource.Resource.Manga(sManga, sChapter) },
                )

            val resolver =
                DeepLinkResolver(
                    sourcesProvider = { listOf(source) },
                    networkToLocalManga = { _, _ -> 202L },
                    findChapterIdByUrl = { url, mangaId ->
                        if (url == "/ch/5" && mangaId == 202L) 555L else null
                    },
                    syncChaptersForManga = { _, _, _ -> syncCalls++ },
                )

            assertEquals(
                DeepLinkResult.Manga(mangaId = 202L, chapterId = 555L),
                resolver.resolve("Read https://example.com/read/5!"),
            )
            assertEquals(0, syncCalls)
        }

    @Test
    fun `resolve syncs chapters when missing and falls back to manga if sync fails`() =
        runBlocking {
            val sManga = manga("/manga/3", "Gamma")
            val sChapter = chapter("/ch/9", "Ch 9")
            val syncedChapters = mutableMapOf<String, Long>()
            var syncCalls = 0
            val source =
                fakeResolvableSource(
                    id = 30L,
                    matches = { true },
                    onResolve = { ResolvableSource.Resource.Manga(sManga, sChapter) },
                )

            val syncingResolver =
                DeepLinkResolver(
                    sourcesProvider = { listOf(source) },
                    networkToLocalManga = { _, _ -> 303L },
                    findChapterIdByUrl = { url, _ -> syncedChapters[url] },
                    syncChaptersForManga = { mangaId, _, src ->
                        assertEquals(303L, mangaId)
                        assertEquals(30L, src.id)
                        syncCalls++
                        syncedChapters["/ch/9"] = 999L
                    },
                )
            assertEquals(
                DeepLinkResult.Manga(mangaId = 303L, chapterId = 999L),
                syncingResolver.resolve("https://example.com/read/9"),
            )
            assertEquals(1, syncCalls)

            val failingSyncResolver =
                DeepLinkResolver(
                    sourcesProvider = { listOf(source) },
                    networkToLocalManga = { _, _ -> 303L },
                    findChapterIdByUrl = { _, _ -> null },
                    syncChaptersForManga = { _, _, _ -> throw IllegalStateException("offline") },
                )
            assertEquals(
                DeepLinkResult.Manga(mangaId = 303L, chapterId = null),
                failingSyncResolver.resolve("https://example.com/read/9"),
            )
        }

    @Test
    fun `resolve handles throwing sources no match and invalid input gracefully`() =
        runBlocking {
            var providerCalls = 0
            val invalidResolver =
                DeepLinkResolver(
                    sourcesProvider = {
                        providerCalls++
                        emptyList()
                    },
                    networkToLocalManga = { _, _ -> null },
                    findChapterIdByUrl = { _, _ -> null },
                    syncChaptersForManga = { _, _, _ -> },
                )
            assertEquals(DeepLinkResult.Invalid, invalidResolver.resolve("not a link"))
            assertEquals(0, providerCalls)

            val nonMatchingSource =
                fakeResolvableSource(
                    id = 1L,
                    matches = { false },
                    onResolve = { throw AssertionError("should not resolve") },
                )
            val throwingSource =
                fakeResolvableSource(
                    id = 2L,
                    matches = { true },
                    onResolve = { throw IllegalStateException("network error") },
                )
            val fallbackSource =
                fakeResolvableSource(
                    id = 3L,
                    matches = { true },
                    onResolve = { ResolvableSource.Resource.Manga(manga("/fallback", "Fallback")) },
                )

            val noMatchResolver =
                DeepLinkResolver(
                    sourcesProvider = { listOf(nonMatchingSource, throwingSource) },
                    networkToLocalManga = { _, _ -> 1L },
                    findChapterIdByUrl = { _, _ -> null },
                    syncChaptersForManga = { _, _, _ -> },
                )
            assertEquals(
                DeepLinkResult.NoResults("https://example.com/unknown"),
                noMatchResolver.resolve("https://example.com/unknown"),
            )

            val fallbackResolver =
                DeepLinkResolver(
                    sourcesProvider = { listOf(throwingSource, fallbackSource) },
                    networkToLocalManga = { _, sourceId -> if (sourceId == 3L) 77L else null },
                    findChapterIdByUrl = { _, _ -> null },
                    syncChaptersForManga = { _, _, _ -> },
                )
            assertEquals(
                DeepLinkResult.Manga(mangaId = 77L, chapterId = null),
                fallbackResolver.resolve("https://example.com/item"),
            )
        }

    @Test
    fun `resolve propagates cancellation immediately`() {
        var cancelled = false
        val source =
            fakeResolvableSource(
                id = 40L,
                matches = { true },
                onResolve = { throw CancellationException("cancelled") },
            )
        val resolver =
            DeepLinkResolver(
                sourcesProvider = { listOf(source) },
                networkToLocalManga = { _, _ -> 1L },
                findChapterIdByUrl = { _, _ -> null },
                syncChaptersForManga = { _, _, _ -> },
            )

        try {
            runBlocking {
                resolver.resolve("https://example.com/manga/1")
            }
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
    }

    private fun manga(
        url: String,
        title: String,
    ): SManga =
        SManga.create().apply {
            this.url = url
            this.title = title
        }

    private fun chapter(
        url: String,
        name: String,
    ): SChapter =
        SChapter.create().apply {
            this.url = url
            this.name = name
        }

    private fun fakeResolvableSource(
        id: Long,
        matches: (String) -> Boolean,
        onResolve: suspend (String) -> ResolvableSource.Resource,
    ): Source =
        object : Source, ResolvableSource {
            override val id: Long = id
            override val name: String = "Fake $id"

            override fun isResolvable(url: String): Boolean = matches(url)

            override suspend fun resolve(url: String): ResolvableSource.Resource = onResolve(url)
        }
}
