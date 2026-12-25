package app.akaread.ui.reader.bookmark

import coil3.decode.DataSource
import okio.FileSystem
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class ChapterThumbnailScrubberTest {
    @Test
    fun thumbnailModelUsesStableChapterPageIdentityAndCacheKey() {
        val payloadA = byteArrayOf(1, 2, 3, 4)
        val payloadB = byteArrayOf(5, 6, 7, 8)
        val first = ReaderPageThumbnail(chapterId = 42L, pageIndex = 7, streamProvider = { ByteArrayInputStream(payloadA) })
        val recomposed = ReaderPageThumbnail(chapterId = 42L, pageIndex = 7, streamProvider = { ByteArrayInputStream(payloadB) })
        val otherPage = ReaderPageThumbnail(chapterId = 42L, pageIndex = 8, streamProvider = { ByteArrayInputStream(payloadA) })
        val otherChapter = ReaderPageThumbnail(chapterId = 43L, pageIndex = 7, streamProvider = { ByteArrayInputStream(payloadA) })

        assertEquals(first, recomposed)
        assertEquals(first.hashCode(), recomposed.hashCode())
        assertNotEquals(first, otherPage)
        assertNotEquals(first, otherChapter)

        assertEquals("thumb_42_7", ReaderPageThumbnailKeyer.keyFor(first))
        assertEquals(ReaderPageThumbnailKeyer.keyFor(first), ReaderPageThumbnailKeyer.keyFor(recomposed))
        assertNotEquals(ReaderPageThumbnailKeyer.keyFor(first), ReaderPageThumbnailKeyer.keyFor(otherPage))
        assertNotEquals(ReaderPageThumbnailKeyer.keyFor(first), ReaderPageThumbnailKeyer.keyFor(otherChapter))
    }

    @Test
    fun requestSpecEnforcesDownsampledDimensionsAndStreamsDirectlyFromProvider() {
        val expectedBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        var openedCount = 0
        val streamPage =
            ThumbnailScrubberPage(
                index = 3,
                chapterId = 99L,
                streamProvider = {
                    openedCount++
                    ByteArrayInputStream(expectedBytes)
                },
            )

        val streamSpec = resolveThumbnailRequestSpec(streamPage)
        assertNotNull(streamSpec)
        assertEquals("thumb_99_3", streamSpec!!.memoryCacheKey)
        assertEquals(ReaderPageThumbnail.THUMBNAIL_WIDTH_PX, streamSpec.widthPx)
        assertEquals(ReaderPageThumbnail.THUMBNAIL_HEIGHT_PX, streamSpec.heightPx)
        assertEquals(256, streamSpec.widthPx)
        assertEquals(360, streamSpec.heightPx)
        assertTrue(streamSpec.usesStreamFetcher)
        assertEquals(0, openedCount)

        val model = streamSpec.data as ReaderPageThumbnail
        val fetchResult = ReaderPageThumbnailFetcher.fetchSource(model, FileSystem.SYSTEM)
        assertEquals(DataSource.DISK, fetchResult.dataSource)
        assertEquals(1, openedCount)
        fetchResult.source.use { imageSource ->
            assertArrayEquals(expectedBytes, imageSource.source().readByteArray())
        }

        val urlPage =
            ThumbnailScrubberPage(
                index = 5,
                chapterId = 99L,
                imageModel = "https://cdn.example.com/ch99/005.webp",
            )
        val urlSpec = resolveThumbnailRequestSpec(urlPage)
        assertNotNull(urlSpec)
        assertEquals("thumb_99_5", urlSpec!!.memoryCacheKey)
        assertEquals(256, urlSpec.widthPx)
        assertEquals(360, urlSpec.heightPx)
        assertFalse(urlSpec.usesStreamFetcher)
        assertEquals("https://cdn.example.com/ch99/005.webp", urlSpec.data)

        assertNull(resolveThumbnailRequestSpec(ThumbnailScrubberPage(index = 0, chapterId = 99L)))
    }
}
