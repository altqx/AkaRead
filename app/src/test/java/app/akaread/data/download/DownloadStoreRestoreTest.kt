package app.akaread.data.download

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadStoreRestoreTest {
    private val json = Json

    @Test
    fun restoresLoadedSourcesInOrderWhilePreservingUnloadedAndPruningStaleEntries() {
        val rawEntries: Map<String, Any?> =
            linkedMapOf(
                "102" to json.encodeToString(DownloadStore.DownloadObject(mangaId = 1L, chapterId = 102L, order = 2)),
                "101" to json.encodeToString(DownloadStore.DownloadObject(mangaId = 1L, chapterId = 101L, order = 0)),
                "104" to json.encodeToString(DownloadStore.DownloadObject(mangaId = 1L, chapterId = 104L, order = 4)),
                "201" to json.encodeToString(DownloadStore.DownloadObject(mangaId = 2L, chapterId = 201L, order = 5)),
                "301" to json.encodeToString(DownloadStore.DownloadObject(mangaId = 3L, chapterId = 301L, order = 1)),
                "103" to json.encodeToString(DownloadStore.DownloadObject(mangaId = 1L, chapterId = 103L, order = 3)),
                "bad-json" to "{not-valid",
                "non-string" to 42,
            )

        val mangaSources = mapOf(1L to 10L, 2L to 20L)
        val existingChapters = setOf(101L, 102L, 104L, 201L)
        val restrictedChapters = setOf(104L)
        val loadedSources = mapOf(10L to "SourceA")

        var mangaLookups = 0
        val plan =
            planDownloadStoreRestore(
                rawEntries = rawEntries,
                deserialize = { raw -> runCatching { json.decodeFromString<DownloadStore.DownloadObject>(raw) }.getOrNull() },
                getManga = { id ->
                    mangaLookups++
                    mangaSources[id]?.let { id to it }
                },
                getChapter = { chapterId -> chapterId.takeIf { it in existingChapters } },
                getSource = { (_, sourceId) -> loadedSources[sourceId] },
                createDownload = { source, (mangaId, _), chapterId -> "$source:$mangaId:$chapterId" },
                isChapterAccessible = { chapterId -> chapterId !in restrictedChapters },
            )

        assertEquals(listOf("SourceA:1:101", "SourceA:1:102"), plan.restored)
        assertEquals(
            setOf("104", "301", "103", "bad-json", "non-string"),
            plan.keysToRemove.toSet(),
        )
        assertEquals(6, plan.nextCounter)
        assertEquals(3, mangaLookups)
    }

    @Test
    fun emptyStoreProducesEmptyPlan() {
        val plan =
            planDownloadStoreRestore<Long, Long, String, String>(
                rawEntries = emptyMap(),
                deserialize = { null },
                getManga = { error("unused") },
                getChapter = { error("unused") },
                getSource = { error("unused") },
                createDownload = { _, _, _ -> error("unused") },
            )

        assertEquals(emptyList<String>(), plan.restored)
        assertEquals(emptyList<String>(), plan.keysToRemove)
        assertEquals(0, plan.nextCounter)
    }

    @Test
    fun batchedRestoreFetchesMangasAndChaptersOnceInOrderAndSkipsMissingMangaChapters() {
        val rawEntries: Map<String, Any?> =
            linkedMapOf(
                "503" to json.encodeToString(DownloadStore.DownloadObject(mangaId = 2L, chapterId = 503L, order = 3)),
                "501" to json.encodeToString(DownloadStore.DownloadObject(mangaId = 1L, chapterId = 501L, order = 1)),
                "502" to json.encodeToString(DownloadStore.DownloadObject(mangaId = 1L, chapterId = 502L, order = 2)),
                "999" to json.encodeToString(DownloadStore.DownloadObject(mangaId = 99L, chapterId = 999L, order = 0)),
                "504" to json.encodeToString(DownloadStore.DownloadObject(mangaId = 2L, chapterId = 504L, order = 4)),
            )

        var mangaBatchCalls = 0
        var chapterBatchCalls = 0
        var requestedChapterMangaIds: List<Long> = emptyList()
        var requestedChapterIds: List<Long> = emptyList()

        val plan =
            planDownloadStoreRestore(
                rawEntries = rawEntries,
                deserialize = { raw -> runCatching { json.decodeFromString<DownloadStore.DownloadObject>(raw) }.getOrNull() },
                getMangas = { ids ->
                    mangaBatchCalls++
                    ids.filter { it == 1L || it == 2L }.associateWith { it to 10L }
                },
                getChapters = { mangaIds, chapterIds ->
                    chapterBatchCalls++
                    requestedChapterMangaIds = mangaIds
                    requestedChapterIds = chapterIds
                    chapterIds.filter { it != 504L }.associateWith { it }
                },
                getSource = { (_, sourceId) -> "Src$sourceId" },
                createDownload = { src, (mangaId, _), chapterId -> "$src:$mangaId:$chapterId" },
            )

        assertEquals(1, mangaBatchCalls)
        assertEquals(1, chapterBatchCalls)
        assertEquals(listOf(1L, 2L), requestedChapterMangaIds)
        assertEquals(listOf(501L, 502L, 503L, 504L), requestedChapterIds)
        assertEquals(listOf("Src10:1:501", "Src10:1:502", "Src10:2:503"), plan.restored)
        assertEquals(setOf("999", "504"), plan.keysToRemove.toSet())
        assertEquals(4, plan.nextCounter)
    }
}
