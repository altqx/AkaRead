package app.akaread.data.bookmark

import app.akaread.core.model.PageBookmark
import app.akaread.data.backup.models.BackupExtensionItem
import app.akaread.ui.reader.bookmark.ThumbnailScrubberEngine
import app.akaread.ui.reader.bookmark.ThumbnailScrubberState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class PageBookmarksAndNotesTest {
    @Test
    fun panelCropRectClampsValidBoundsAndRejectsDegenerateOrInvalidRects() {
        val clamped = PanelCropRect.normalizedOrNull(-0.2f, 0.85f, 0.6f, 0.5f)
        assertNotNull(clamped)
        assertEquals(0f, clamped!!.x, 0.0001f)
        assertEquals(0.85f, clamped.y, 0.0001f)
        assertEquals(0.4f, clamped.width, 0.0001f)
        assertEquals(0.15f, clamped.height, 0.0001f)

        val reversedCorners = PanelCropRect.fromCornersOrNull(0.75f, 0.60f, 0.25f, 0.10f)
        assertNotNull(reversedCorners)
        assertEquals(0.25f, reversedCorners!!.x, 0.0001f)
        assertEquals(0.10f, reversedCorners.y, 0.0001f)
        assertEquals(0.50f, reversedCorners.width, 0.0001f)
        assertEquals(0.50f, reversedCorners.height, 0.0001f)

        assertNull(PanelCropRect.normalizedOrNull(0.1f, 0.1f, 0f, 0.5f))
        assertNull(PanelCropRect.normalizedOrNull(0.1f, 0.1f, -0.2f, 0.5f))
        assertNull(PanelCropRect.normalizedOrNull(0.1f, 0.1f, 0.005f, 0.5f))
        assertNull(PanelCropRect.normalizedOrNull(Float.NaN, 0.1f, 0.3f, 0.3f))
        assertNull(PanelCropRect.normalizedOrNull(0.1f, Float.POSITIVE_INFINITY, 0.3f, 0.3f))
        assertNull(PanelCropRect.normalizedOrNull(0.99f, 0.1f, 0.4f, 0.4f))
        assertNull(PanelCropRect.normalizedOrNull(null, 0.1f, 0.4f, 0.4f))
    }

    @Test
    fun galleryFilterQueriesByTagSeriesNotesPanelsAndChapterNotes() {
        val b1 =
            PageBookmark(
                id = 1L,
                seriesId = 10L,
                chapterId = 100L,
                pageIndex = 5,
                cropX = 0.1f,
                cropY = 0.2f,
                cropW = 0.4f,
                cropH = 0.3f,
                tag = BookmarkTag.THEORY.wireValue,
                noteMarkdown = "**Foreshadowing** of the eclipse",
                createdAt = 1000L,
            )
        val b2 =
            PageBookmark(
                id = 2L,
                seriesId = 10L,
                chapterId = 100L,
                pageIndex = ChapterNoteHelper.CHAPTER_NOTE_PAGE_INDEX,
                tag = BookmarkTag.IMPORTANT.wireValue,
                noteMarkdown = "Arc finale recap",
                createdAt = 2000L,
            )
        val b3 =
            PageBookmark(
                id = 3L,
                seriesId = 20L,
                chapterId = 200L,
                pageIndex = 12,
                tag = BookmarkTag.QUOTE.wireValue,
                noteMarkdown = "Eclipse quote from volume 3",
                createdAt = 3000L,
            )

        val gallery =
            listOf(
                PageBookmarkGalleryItem(b1, seriesTitle = "Berserk", chapterName = "Ch. 80"),
                PageBookmarkGalleryItem(b2, seriesTitle = "Berserk", chapterName = "Ch. 80"),
                PageBookmarkGalleryItem(b3, seriesTitle = "Vagabond", chapterName = "Ch. 12"),
            )

        assertEquals(listOf(1L), BookmarkGalleryFilter.filterByTag(gallery, BookmarkTag.THEORY).map { it.bookmark.id })
        assertEquals(listOf(1L, 2L), BookmarkGalleryFilter.filterBySeries(gallery, 10L).map { it.bookmark.id })
        assertEquals(listOf(1L, 3L), BookmarkGalleryFilter.searchNotes(gallery, "eclipse").map { it.bookmark.id })
        assertEquals(
            listOf(1L),
            BookmarkGalleryFilter.query(gallery, tag = BookmarkTag.THEORY, seriesId = 10L, query = "foreshadowing", panelsOnly = true)
                .map { it.bookmark.id },
        )
        assertEquals(
            listOf(3L, 2L, 1L),
            BookmarkGalleryFilter.query(gallery).map { it.bookmark.id },
        )

        val foundNote = ChapterNoteHelper.findChapterNote(listOf(b1, b2, b3), chapterId = 100L)
        assertEquals(2L, foundNote?.id)
        assertEquals(
            "Arc finale recap\n\np.6: **Foreshadowing** of the eclipse",
            ChapterNoteHelper.combineChapterMarkdownNotes(listOf(b1, b2, b3), chapterId = 100L),
        )
        assertEquals(BookmarkTag.CUSTOM, BookmarkTag.fromWireValue("lore-deep-dive"))
        assertEquals(BookmarkTag.FAVORITE, BookmarkTag.fromWireValue(""))
    }

    @Test
    fun backupCodecRoundTripsPageBookmarksAndDecodesLegacySyncPayload() {
        val codec = PageBookmarkBackupCodec()
        val original =
            PageBookmarkBackupRecord(
                sourceId = 42L,
                seriesUrl = "/series/akira",
                chapterUrl = "/chapter/1",
                pageIndex = 17,
                scrollOffsetRatio = 0.65f,
                cropX = 0.15f,
                cropY = 0.25f,
                cropW = 0.50f,
                cropH = 0.40f,
                tag = BookmarkTag.QUOTE.wireValue,
                noteMarkdown = "> Iconic bike slide",
                color = 0xFFE53935.toInt(),
                createdAt = 1735000000000L,
            )

        val encoded = codec.encode(original)
        assertEquals(BackupExtensionItem.NAMESPACE_PAGE_BOOKMARK, encoded.namespace)
        assertEquals(1735000000000L, encoded.updatedAtMs)

        val unrelated =
            BackupExtensionItem(
                namespace = BackupExtensionItem.NAMESPACE_NOTE,
                key = "42:/series/akira",
                updatedAtMs = 1L,
                payload = "{}".toByteArray(StandardCharsets.UTF_8),
            )
        val legacy =
            BackupExtensionItem(
                namespace = BackupExtensionItem.NAMESPACE_PAGE_BOOKMARK,
                key = "99:/m/legacy:/c/1:3",
                updatedAtMs = 1735000005000L,
                payload =
                    """{"sourceId":99,"mangaUrl":"/m/legacy","chapterUrl":"/c/1","pageIndex":3,"label":"Legacy bookmark","updatedAtMs":1735000005000}"""
                        .toByteArray(StandardCharsets.UTF_8),
            )

        val decoded = codec.decodeAll(listOf(unrelated, encoded, legacy))
        assertEquals(2, decoded.size)
        assertEquals(original, decoded[0])
        assertEquals(99L, decoded[1].sourceId)
        assertEquals("/m/legacy", decoded[1].seriesUrl)
        assertEquals(3, decoded[1].pageIndex)
        assertEquals("Legacy bookmark", decoded[1].noteMarkdown)
    }

    @Test
    fun thumbnailScrubberSupportsOfflineLivePreviewAndOnlineSeekOnRelease() {
        val offlineInitial = ThumbnailScrubberState(totalPages = 20, activePageIndex = 2, isOffline = true)
        val offlineStep1 = ThumbnailScrubberEngine.onScrubChange(offlineInitial, 7)
        assertEquals(7, offlineStep1.state.activePageIndex)
        assertEquals(7, offlineStep1.state.previewPageIndex)
        assertEquals(7, offlineStep1.seekTargetPageIndex)
        assertTrue(offlineStep1.state.isScrubbing)

        val offlineRelease = ThumbnailScrubberEngine.onScrubRelease(offlineStep1.state)
        assertEquals(7, offlineRelease.state.activePageIndex)
        assertNull(offlineRelease.seekTargetPageIndex)
        assertFalse(offlineRelease.state.isScrubbing)

        val onlineInitial = ThumbnailScrubberState(totalPages = 20, activePageIndex = 2, isOffline = false)
        val onlineDrag = ThumbnailScrubberEngine.onScrubChange(onlineInitial, 14)
        assertEquals(2, onlineDrag.state.activePageIndex)
        assertEquals(14, onlineDrag.state.previewPageIndex)
        assertEquals(14, onlineDrag.state.displayedPageIndex)
        assertNull(onlineDrag.seekTargetPageIndex)

        val onlineRelease = ThumbnailScrubberEngine.onScrubRelease(onlineDrag.state)
        assertEquals(14, onlineRelease.state.activePageIndex)
        assertEquals(14, onlineRelease.seekTargetPageIndex)
        assertFalse(onlineRelease.state.isScrubbing)

        val onlineCancel = ThumbnailScrubberEngine.onScrubCancel(onlineDrag.state)
        assertEquals(2, onlineCancel.state.activePageIndex)
        assertEquals(2, onlineCancel.state.previewPageIndex)
        assertNull(onlineCancel.seekTargetPageIndex)
    }

    @Test
    fun numericGoToPageClampsOutOfRangeAndRejectsInvalidInput() {
        assertEquals(0, ThumbnailScrubberEngine.clampGoToPageInput("1", totalPages = 15))
        assertEquals(14, ThumbnailScrubberEngine.clampGoToPageInput("15", totalPages = 15))
        assertEquals(0, ThumbnailScrubberEngine.clampGoToPageInput("0", totalPages = 15))
        assertEquals(0, ThumbnailScrubberEngine.clampGoToPageInput("-5", totalPages = 15))
        assertEquals(14, ThumbnailScrubberEngine.clampGoToPageInput("999", totalPages = 15))
        assertEquals(4, ThumbnailScrubberEngine.clampGoToPageInput(" 5 ", totalPages = 15))
        assertNull(ThumbnailScrubberEngine.clampGoToPageInput("", totalPages = 15))
        assertNull(ThumbnailScrubberEngine.clampGoToPageInput("abc", totalPages = 15))
        assertNull(ThumbnailScrubberEngine.clampGoToPageInput("1", totalPages = 0))
    }
}
