package app.akaread.data.track

import app.akaread.data.track.model.TrackSearch
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class SelfHostedTrackServiceSearchTest {
    private class FakeCatalogueSource(
        override val id: Long,
        private val results: List<SManga> = emptyList(),
        private val error: Throwable? = null,
    ) : CatalogueSource {
        override val name: String = "Fake-$id"
        override val lang: String = "en"
        override val supportsLatest: Boolean = false
        var lastQuery: String? = null

        override suspend fun getPopularManga(page: Int): MangasPage = MangasPage(emptyList(), false)

        override suspend fun getSearchManga(
            page: Int,
            query: String,
            filters: FilterList,
        ): MangasPage {
            lastQuery = query
            error?.let { throw it }
            return MangasPage(results, false)
        }

        override suspend fun getLatestUpdates(page: Int): MangasPage = MangasPage(emptyList(), false)

        override fun getFilterList(): FilterList = FilterList()

        override suspend fun getMangaDetails(manga: SManga): SManga = manga

        override suspend fun getChapterList(manga: SManga): List<SChapter> = emptyList()

        override suspend fun getPageList(chapter: SChapter): List<Page> = emptyList()
    }

    private fun manga(
        url: String,
        title: String,
    ): SManga =
        SManga.create().apply {
            this.url = url
            this.title = title
        }

    private fun track(
        trackingUrl: String,
        title: String,
    ): TrackSearch =
        TrackSearch.create(TrackManager.KOMGA).apply {
            this.tracking_url = trackingUrl
            this.title = title
        }

    @Test
    fun blankQueryReturnsEmptyWithoutCallingSourcesOrFetch() =
        runBlocking {
            val source = FakeCatalogueSource(1L, listOf(manga("/s/1", "One")))
            var fetchCalls = 0
            val results =
                searchAcceptedSources("   ", listOf(source)) {
                    fetchCalls++
                    track(it, "One")
                }
            assertTrue(results.isEmpty())
            assertEquals(null, source.lastQuery)
            assertEquals(0, fetchCalls)
        }

    @Test
    fun directUrlResolvesViaFetchAndFallsBackOnNonCancellationFailure() =
        runBlocking {
            val source = FakeCatalogueSource(1L, listOf(manga("/s/1", "Fallback")))
            val direct =
                searchAcceptedSources("  https://example.com/series/42  ", listOf(source)) { url ->
                    track(url, "Direct")
                }
            assertEquals(listOf("https://example.com/series/42"), direct.map { it.tracking_url })
            assertEquals(null, source.lastQuery)

            val fallback =
                searchAcceptedSources("http://example.com/series/missing", listOf(source)) { url ->
                    if (url.startsWith("http")) throw IOException("not found")
                    track("http://example.com$url", "Fallback")
                }
            assertEquals(listOf("http://example.com/s/1"), fallback.map { it.tracking_url })
            assertEquals("http://example.com/series/missing", source.lastQuery)
        }

    @Test
    fun catalogueSearchResolvesSkipsFailuresDeduplicatesAndCapsAtTwenty() =
        runBlocking {
            val failingSource = FakeCatalogueSource(1L, error = IOException("offline"))
            val sourceA =
                FakeCatalogueSource(
                    2L,
                    listOf(
                        manga("/s/1", "One"),
                        manga("/s/fail", "Broken"),
                        manga("/s/dup-candidate", "DupCandidate"),
                        manga("/s/1", "ExactDup"),
                    ),
                )
            val sourceB =
                FakeCatalogueSource(
                    3L,
                    listOf(manga("/s/2", "Two")),
                )

            val results =
                searchAcceptedSources("  query  ", listOf(failingSource, sourceA, sourceB)) { url ->
                    when (url) {
                        "/s/fail" -> throw IOException("bad series")
                        "/s/dup-candidate" -> track("https://host/canonical/1", "One Canonical")
                        "/s/1" -> track("https://host/canonical/1", "One")
                        else -> track("https://host$url", "Other")
                    }
                }
            assertEquals("query", sourceA.lastQuery)
            assertEquals("query", sourceB.lastQuery)
            assertEquals(listOf("https://host/canonical/1", "https://host/s/2"), results.map { it.tracking_url })

            val manySource = FakeCatalogueSource(4L, (1..25).map { manga("/s/$it", "Item $it") })
            val attempted = mutableListOf<String>()
            val capped =
                searchAcceptedSources("many", listOf(manySource)) { url ->
                    attempted.add(url)
                    track(url, url)
                }
            assertEquals(20, attempted.size)
            assertEquals(20, capped.size)
        }

    @Test
    fun propagatesCancellationFromDirectLookupSourceSearchAndItemFetch() =
        runBlocking {
            try {
                searchAcceptedSources("https://example.com/s/1", emptyList()) {
                    throw CancellationException("direct cancel")
                }
                fail("Expected CancellationException from direct URL lookup")
            } catch (_: CancellationException) {
            }

            try {
                val cancellingSource = FakeCatalogueSource(1L, error = CancellationException("search cancel"))
                searchAcceptedSources("q", listOf(cancellingSource)) { track(it, it) }
                fail("Expected CancellationException from source search")
            } catch (_: CancellationException) {
            }

            try {
                val source = FakeCatalogueSource(1L, listOf(manga("/s/1", "One")))
                searchAcceptedSources("q", listOf(source)) {
                    throw CancellationException("fetch cancel")
                }
                fail("Expected CancellationException from item fetch")
            } catch (_: CancellationException) {
            }
        }

    @Test
    fun fetchesCandidatesConcurrentlyWithBoundedSemaphoreWhilePreservingOrder() =
        runBlocking {
            val source = FakeCatalogueSource(1L, (1..16).map { manga("/s/$it", "Item $it") })
            val inFlight = AtomicInteger(0)
            val maxInFlight = AtomicInteger(0)
            val barrier = CountDownLatch(8)

            val results =
                withContext(Dispatchers.IO) {
                    searchAcceptedSources("parallel", listOf(source)) { url ->
                        val active = inFlight.incrementAndGet()
                        maxInFlight.accumulateAndGet(active, ::maxOf)
                        barrier.countDown()
                        try {
                            assertTrue(barrier.await(3, TimeUnit.SECONDS))
                            delay(10)
                            track("https://host$url", url)
                        } finally {
                            inFlight.decrementAndGet()
                        }
                    }
                }

            assertEquals((1..16).map { "https://host/s/$it" }, results.map { it.tracking_url })
            assertEquals(8, maxInFlight.get())
        }
}
