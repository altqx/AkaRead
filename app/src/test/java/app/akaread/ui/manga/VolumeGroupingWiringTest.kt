package app.akaread.ui.manga

import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.ChapterImpl
import app.akaread.data.database.models.MangaImpl
import app.akaread.ui.manga.chapter.ChapterItem
import app.akaread.util.chapter.VolumeTrackerProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumeGroupingWiringTest {
    private val manga =
        MangaImpl().apply {
            id = 42L
            url = "/series/sample"
            title = "Sample Series"
        }

    private fun chapter(
        id: Long,
        name: String,
        number: Float,
        read: Boolean = false,
        volume: String? = null,
    ): Chapter =
        ChapterImpl().apply {
            this.id = id
            this.manga_id = manga.id
            this.url = "/chapter/$id"
            this.name = name
            this.chapter_number = number
            this.read = read
            this.volume = volume
        }

    private fun chapterItem(
        id: Long,
        name: String,
        number: Float,
        read: Boolean = false,
        volume: String? = null,
    ): ChapterItem = ChapterItem(chapter(id, name, number, read, volume), manga)

    @Test
    fun resolvesExplicitStructuredVolumeBeforeTitleParsingAndSupportsMultilingualPatterns() {
        assertEquals(3, resolveChapterVolumeNumber(chapter(1L, "Chapter 25", 25f, volume = "3")))
        assertEquals(4, resolveChapterVolumeNumber(chapter(2L, "Chapter 30", 30f, volume = "04")))
        assertEquals(2, resolveChapterVolumeNumber(chapter(3L, "Chapter 12", 12f, volume = "2.5")))
        assertEquals(5, resolveChapterVolumeNumber(chapter(4L, "Ch. 40", 40f, volume = "Vol. 5")))
        assertEquals(6, resolveChapterVolumeNumber(chapter(5L, "第45話", 45f, volume = "第6巻")))
        assertEquals(0, resolveChapterVolumeNumber(chapter(6L, "Prologue", 0f, volume = "0")))

        assertEquals(2, resolveChapterVolumeNumber(chapter(7L, "Vol. 2 Ch. 8", 8f, volume = "EX")))
        assertEquals(1, resolveChapterVolumeNumber(chapter(8L, "Vol. 1 Ch. 1", 1f, volume = "-1")))
        assertEquals(3, resolveChapterVolumeNumber(chapter(9L, "Tome 3 - Chapitre 14", 14f)))
        assertEquals(2, resolveChapterVolumeNumber(chapter(10L, "第２巻 第7話", 7f)))
        assertEquals(7, resolveChapterVolumeNumber(chapter(11L, "Series v07 - Ch. 52", 52f)))
        assertNull(resolveChapterVolumeNumber(chapter(12L, "Chapter 99 Extra", 99f, volume = "   ")))
        assertNull(resolveChapterVolumeNumber(chapter(13L, "Oneshot", 1f, volume = "nan")))
    }

    @Test
    fun groupsMultiVolumeChapterItemsInAscendingAndDescendingOrderWithReadCounts() {
        val items =
            listOf(
                chapterItem(4L, "Vol. 2 Ch. 4", 4f, read = true),
                chapterItem(1L, "Vol. 1 Ch. 1", 1f, read = true),
                chapterItem(2L, "Vol. 1 Ch. 2", 2f, read = true),
                chapterItem(5L, "Chapter 5", 5f, read = false, volume = "2"),
                chapterItem(6L, "第3巻 第6話", 6f, read = false),
                chapterItem(7L, "Extra Story", 99f, read = true),
            )

        val ascendingSections = groupChapterItemsByVolume(items, ascending = true)
        assertEquals(listOf(1, 2, 3, null), ascendingSections.map { it.volumeNumber })
        assertEquals(listOf("Volume 1", "Volume 2", "Volume 3", "Ungrouped"), ascendingSections.map { it.label })

        assertEquals(2, ascendingSections[0].totalCount)
        assertEquals(2, ascendingSections[0].readCount)
        assertEquals(0, ascendingSections[0].unreadCount)
        assertTrue(ascendingSections[0].isFullyRead)

        assertEquals(2, ascendingSections[1].totalCount)
        assertEquals(1, ascendingSections[1].readCount)
        assertEquals(1, ascendingSections[1].unreadCount)
        assertFalse(ascendingSections[1].isFullyRead)
        assertEquals(listOf(4L, 5L), ascendingSections[1].chapters.map { it.id })

        assertEquals(1, ascendingSections[2].totalCount)
        assertEquals(0, ascendingSections[2].readCount)
        assertFalse(ascendingSections[2].isFullyRead)

        assertEquals(1, ascendingSections[3].totalCount)
        assertTrue(ascendingSections[3].isFullyRead)

        val descendingSections = groupChapterItemsByVolume(items, ascending = false)
        assertEquals(listOf(3, 2, 1, null), descendingSections.map { it.volumeNumber })

        val rawChapterSections = groupChaptersByVolume(items.map { it.chapter }, ascending = true)
        assertEquals(ascendingSections.map { it.volumeNumber }, rawChapterSections.map { it.volumeNumber })
        assertEquals(ascendingSections.map { it.readCount }, rawChapterSections.map { it.readCount })
    }

    @Test
    fun computesCompletedVolumeTrackerProgressAcrossPartialReadSkippedVolumesAndPrologue() {
        val prologue = chapter(10L, "Prologue", 0f, read = true, volume = "0")
        val v1c1 = chapter(11L, "Vol. 1 Ch. 1", 1f, read = true)
        val v1c2 = chapter(12L, "Vol. 1 Ch. 2", 2f, read = true)
        val v2c3 = chapter(13L, "Vol. 2 Ch. 3", 3f, read = true)
        val v2c4 = chapter(14L, "Vol. 2 Ch. 4", 4f, read = false)
        val v3c5 = chapter(15L, "Chapter 5", 5f, read = false, volume = "3")
        val v3c6 = chapter(16L, "Chapter 6", 6f, read = false, volume = "3")
        val v4c7 = chapter(17L, "Tome 4 - Ch. 7", 7f, read = false)
        val ungrouped = chapter(18L, "Omake", 99f, read = true)
        val allChapters = listOf(prologue, v1c1, v1c2, v2c3, v2c4, v3c5, v3c6, v4c7, ungrouped)

        assertEquals(
            VolumeTrackerProgress(
                highestCompletedVolume = 1,
                completedVolumes = listOf(1),
                totalVolumes = 4,
            ),
            computeSeriesVolumeTrackerProgress(allChapters),
        )

        v3c5.read = true
        v3c6.read = true
        assertEquals(
            VolumeTrackerProgress(
                highestCompletedVolume = 3,
                completedVolumes = listOf(1, 3),
                totalVolumes = 4,
            ),
            computeSeriesVolumeTrackerProgress(allChapters),
        )

        v2c4.read = true
        assertEquals(
            VolumeTrackerProgress(
                highestCompletedVolume = 3,
                completedVolumes = listOf(1, 2, 3),
                totalVolumes = 4,
            ),
            computeSeriesVolumeTrackerProgress(allChapters),
        )

        v4c7.read = true
        assertEquals(
            VolumeTrackerProgress(
                highestCompletedVolume = 4,
                completedVolumes = listOf(1, 2, 3, 4),
                totalVolumes = 4,
            ),
            computeSeriesVolumeTrackerProgress(allChapters),
        )

        assertEquals(
            VolumeTrackerProgress(0, emptyList(), 0),
            computeSeriesVolumeTrackerProgress(emptyList()),
        )
        assertEquals(
            VolumeTrackerProgress(0, emptyList(), 0),
            computeSeriesVolumeTrackerProgress(listOf(prologue, ungrouped)),
        )
    }

    @Test
    fun detectsMultipleVolumesScrollTypeFromVolumeGroupingEngineFormats() {
        val cjkVolumes =
            listOf(
                chapterItem(1L, "第1巻 第1話", 1f),
                chapterItem(2L, "第2巻 第6話", 6f),
            )
        assertEquals(MangaDetailsPresenter.MULTIPLE_VOLUMES, resolveChapterScrollType(cjkVolumes))

        val frenchVolumes =
            listOf(
                chapterItem(3L, "Tome 1 - Ch. 1", 1f),
                chapterItem(4L, "Tome 2 - Ch. 5", 5f),
            )
        assertEquals(MangaDetailsPresenter.MULTIPLE_VOLUMES, resolveChapterScrollType(frenchVolumes))

        val explicitVolumes =
            listOf(
                chapterItem(5L, "Chapter 1", 1f, volume = "1"),
                chapterItem(6L, "Chapter 10", 10f, volume = "2"),
            )
        assertEquals(MangaDetailsPresenter.MULTIPLE_VOLUMES, resolveChapterScrollType(explicitVolumes))

        val singleVolume =
            listOf(
                chapterItem(7L, "Vol. 1 Ch. 1", 1f),
                chapterItem(8L, "Vol. 1 Ch. 2", 2f),
            )
        assertEquals(0, resolveChapterScrollType(singleVolume))

        val seasonsOnly =
            listOf(
                chapterItem(9L, "Season 1 Episode 1", 1f),
                chapterItem(10L, "Season 2 Episode 1", 2f),
            )
        assertEquals(MangaDetailsPresenter.MULTIPLE_SEASONS, resolveChapterScrollType(seasonsOnly))

        val manyUngrouped =
            (1..25).map { idx ->
                chapterItem(idx.toLong(), "Chapter $idx", idx.toFloat())
            }
        assertEquals(MangaDetailsPresenter.TENS_OF_CHAPTERS, resolveChapterScrollType(manyUngrouped))
    }
}
