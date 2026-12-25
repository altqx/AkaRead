package app.akaread.util.manga

import app.akaread.data.database.models.MangaImpl
import app.akaread.data.image.coil.MangaCoverFetcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class MangaCoverMetadataTest {
    @Before
    fun setUp() {
        MangaCoverMetadata.clearForTest()
        MangaCoverFetcher.clearTouchCache()
    }

    @After
    fun tearDown() {
        MangaCoverMetadata.clearForTest()
        MangaCoverFetcher.clearTouchCache()
    }

    @Test
    fun parsesLegacy3FieldAndNew4FieldColorPrefsWithRoundtrip() {
        val rawRatios =
            setOf(
                "1|0.7",
                "2|0.6667",
                "bad|entry",
                "3|not_a_float",
            )
        val rawColors =
            setOf(
                "1|-16777216|-1",
                "2|-123456|-1|-654321",
                "4|100",
                "invalid|1|2|3",
            )

        MangaCoverMetadata.loadFrom(rawRatios, rawColors)

        val legacyManga = manga(id = 1L, favorite = true)
        val modernManga = manga(id = 2L, favorite = true)
        val partialManga = manga(id = 4L, favorite = true)

        assertEquals(0.7f, MangaCoverMetadata.getRatio(legacyManga)!!, 0.0001f)
        assertEquals(-16777216 to -1, legacyManga.dominantCoverColors)
        assertNull(legacyManga.vibrantCoverColor)
        assertFalse(MangaCoverMetadata.hasCompleteMetadata(legacyManga))

        assertEquals(0.6667f, MangaCoverMetadata.getRatio(modernManga)!!, 0.0001f)
        assertEquals(-123456 to -1, modernManga.dominantCoverColors)
        assertEquals(-654321, modernManga.vibrantCoverColor)
        assertTrue(MangaCoverMetadata.hasCompleteMetadata(modernManga))

        assertEquals(100 to 0, partialManga.dominantCoverColors)
        assertNull(partialManga.vibrantCoverColor)

        val (savedRatios, savedColors) = MangaCoverMetadata.snapshotPrefs()
        assertTrue("1|0.7" in savedRatios)
        assertTrue("2|0.6667" in savedRatios)
        assertTrue("1|-16777216|-1" in savedColors)
        assertTrue("2|-123456|-1|-654321" in savedColors)
        assertTrue("4|100|0" in savedColors)

        val parts = savedColors.first { it.startsWith("2|") }.split("|")
        assertEquals(4, parts.size)
        assertEquals(2L, parts[0].toLong())
        assertEquals(-123456, parts[1].toInt())
        assertEquals(-1, parts[2].toInt())
        assertEquals(-654321, parts[3].toInt())
    }

    @Test
    fun coldStartRestoresVibrantColorAndSkipsRedundantExtractionForFavoritesAndCatalog() {
        val favorites =
            (1L..500L).map { id ->
                manga(id = id, favorite = true).also { m ->
                    MangaCoverMetadata.addCoverRatio(m, 0.7f)
                    m.dominantCoverColors = (0xFF000000.toInt() + id.toInt()) to -1
                    m.vibrantCoverColor = (0xFF100000.toInt() + id.toInt())
                }
            }

        val (savedRatios, savedColors) = MangaCoverMetadata.snapshotPrefs()
        MangaCoverMetadata.clearForTest()
        assertFalse(MangaCoverMetadata.hasCompleteMetadata(favorites.first()))

        MangaCoverMetadata.loadFrom(savedRatios, savedColors)

        for (m in favorites) {
            assertTrue(MangaCoverMetadata.hasCompleteMetadata(m))
            assertFalse(MangaCoverFetcher.shouldExtractCoverMetadata(m, force = false))
            assertTrue(MangaCoverFetcher.shouldExtractCoverMetadata(m, force = true))
        }

        val unsavedCatalog = manga(id = null, favorite = false)
        unsavedCatalog.vibrantCoverColor = -12345
        assertNull(unsavedCatalog.vibrantCoverColor)
        assertFalse(MangaCoverFetcher.shouldExtractCoverMetadata(unsavedCatalog, force = false))
        assertFalse(MangaCoverFetcher.shouldExtractCoverMetadata(unsavedCatalog, force = true))

        val savedNonFavorite = manga(id = 999L, favorite = false)
        assertFalse(MangaCoverFetcher.shouldExtractCoverMetadata(savedNonFavorite, force = false))

        MangaCoverMetadata.remove(favorites.first())
        assertNull(MangaCoverMetadata.getRatio(favorites.first()))
        assertNull(favorites.first().dominantCoverColors)
        assertNull(favorites.first().vibrantCoverColor)
        assertTrue(MangaCoverFetcher.shouldExtractCoverMetadata(favorites.first(), force = false))
    }

    @Test
    fun coverTouchCacheBoundsEntriesAcrossLongCatalogSessions() {
        val now = 10_000_000L
        assertTrue(MangaCoverFetcher.tryAcquireCoverTouch("/covers/a", now))
        assertFalse(MangaCoverFetcher.tryAcquireCoverTouch("/covers/a", now + 1_000L))
        assertTrue(MangaCoverFetcher.tryAcquireCoverTouch("/covers/a", now + TimeUnit.HOURS.toMillis(2)))

        for (i in 0 until MangaCoverFetcher.MAX_TOUCH_CACHE_ENTRIES + 500) {
            MangaCoverFetcher.recordCoverTouch("/covers/item_$i", now + TimeUnit.HOURS.toMillis(2))
        }
        assertTrue(MangaCoverFetcher.touchCacheSize() <= MangaCoverFetcher.MAX_TOUCH_CACHE_ENTRIES)
    }

    @Test
    fun metadataMapsHandleConcurrentReadersAndWritersSafely() {
        val threadCount = 8
        val perThreadItems = 250
        val startGate = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(threadCount)
        try {
            val tasks =
                (0 until threadCount).map { worker ->
                    Callable {
                        startGate.await(5, TimeUnit.SECONDS)
                        for (i in 0 until perThreadItems) {
                            val id = (worker * perThreadItems + i + 1).toLong()
                            val m = manga(id = id, favorite = true)
                            MangaCoverMetadata.addCoverRatio(m, 0.7f)
                            m.dominantCoverColors = id.toInt() to -1
                            m.vibrantCoverColor = (id * 3L).toInt()
                            assertEquals((id * 3L).toInt(), m.vibrantCoverColor)
                            assertTrue(MangaCoverMetadata.hasCompleteMetadata(m))
                            if (i % 20 == 0) {
                                MangaCoverMetadata.snapshotPrefs()
                            }
                        }
                    }
                }
            val futures = tasks.map { pool.submit(it) }
            startGate.countDown()
            futures.forEach { it.get(15, TimeUnit.SECONDS) }
        } finally {
            pool.shutdownNow()
        }

        val (ratios, colors) = MangaCoverMetadata.snapshotPrefs()
        assertEquals(threadCount * perThreadItems, ratios.size)
        assertEquals(threadCount * perThreadItems, colors.size)
    }

    @Test
    fun savePrefsSkipsWritesWhenCleanAndPersistsOncePerMutation() {
        MangaCoverMetadata.loadFrom(
            ratios = setOf("1|0.7"),
            colors = setOf("1|-100|-1|-200"),
        )
        assertFalse(MangaCoverMetadata.isDirtyForTest())

        var writeCount = 0
        var lastRatios: Set<String> = emptySet()
        var lastColors: Set<String> = emptySet()
        val persist: (Set<String>, Set<String>) -> Unit = { ratios, colors ->
            writeCount++
            lastRatios = ratios
            lastColors = colors
        }

        MangaCoverMetadata.savePrefs()
        assertFalse(MangaCoverMetadata.savePrefsIfDirty(persist))
        assertEquals(0, writeCount)

        val existing = manga(id = 1L, favorite = true)
        val absent = manga(id = 999L, favorite = true)
        MangaCoverMetadata.addCoverRatio(existing, 0.7f)
        existing.dominantCoverColors = -100 to -1
        existing.vibrantCoverColor = -200
        MangaCoverMetadata.remove(absent)
        assertFalse(MangaCoverMetadata.isDirtyForTest())
        assertFalse(MangaCoverMetadata.savePrefsIfDirty(persist))
        assertEquals(0, writeCount)

        existing.vibrantCoverColor = -300
        assertTrue(MangaCoverMetadata.isDirtyForTest())
        assertTrue(MangaCoverMetadata.savePrefsIfDirty(persist))
        assertEquals(1, writeCount)
        assertFalse(MangaCoverMetadata.isDirtyForTest())
        assertTrue("1|-100|-1|-300" in lastColors)
        assertTrue("1|0.7" in lastRatios)

        assertFalse(MangaCoverMetadata.savePrefsIfDirty(persist))
        MangaCoverMetadata.savePrefs()
        assertEquals(1, writeCount)

        MangaCoverMetadata.remove(existing)
        assertTrue(MangaCoverMetadata.isDirtyForTest())
        var threw = false
        try {
            MangaCoverMetadata.savePrefsIfDirty { _, _ -> throw IllegalStateException("disk error") }
        } catch (_: IllegalStateException) {
            threw = true
        }
        assertTrue(threw)
        assertTrue(MangaCoverMetadata.isDirtyForTest())

        assertTrue(MangaCoverMetadata.savePrefsIfDirty(persist))
        assertEquals(2, writeCount)
        assertFalse(MangaCoverMetadata.isDirtyForTest())
        assertTrue(lastRatios.isEmpty())
        assertTrue(lastColors.isEmpty())
    }

    private fun manga(
        id: Long?,
        favorite: Boolean,
    ): MangaImpl =
        MangaImpl().apply {
            this.id = id
            this.favorite = favorite
        }
}
