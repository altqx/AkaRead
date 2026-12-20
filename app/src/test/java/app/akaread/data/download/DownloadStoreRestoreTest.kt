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
}
