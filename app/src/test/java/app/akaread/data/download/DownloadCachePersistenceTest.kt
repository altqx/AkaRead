package app.akaread.data.download

import android.database.Cursor
import android.provider.DocumentsContract
import app.akaread.core.database.entity.DownloadIndexEntity
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.protobuf.ProtoBuf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.CRC32

class DownloadCachePersistenceTest {
    private val protoBuf = ProtoBuf

    @Test
    fun snapshotRoundtripAndFreshnessContract() {
        val snapshot =
            DownloadCacheSnapshot(
                directory = "content://com.android.externalstorage.documents/tree/primary%3ADownloads",
                scannedAt = 1_700_000_000_000L,
                mangaFiles =
                    mapOf(
                        1L to listOf("ch.1", "ch.2", "話_003"),
                        2L to emptyList(),
                        42L to listOf("scan_chapter 10.5"),
                    ),
            )

        val encoded = snapshot.encode(protoBuf)
        val decoded = DownloadCacheSnapshot.decodeOrNull(encoded, protoBuf)

        assertEquals(snapshot, decoded)
        assertTrue(decoded!!.isFreshFor(snapshot.directory, snapshot.scannedAt, 3_600_000L))
        assertTrue(decoded.isFreshFor(snapshot.directory, snapshot.scannedAt + 3_599_999L, 3_600_000L))
        assertFalse(decoded.isFreshFor(snapshot.directory, snapshot.scannedAt + 3_600_000L, 3_600_000L))
        assertFalse(decoded.isFreshFor(snapshot.directory, snapshot.scannedAt - 1L, 3_600_000L))
        assertFalse(decoded.isFreshFor("content://other/tree", snapshot.scannedAt + 1_000L, 3_600_000L))
    }

    @Test
    fun corruptTruncatedAndVersionMismatchedSnapshotsReturnNull() {
        val valid =
            DownloadCacheSnapshot(
                directory = "content://downloads",
                scannedAt = 10_000L,
                mangaFiles =
                    mapOf(
                        1L to listOf("chapter 1", "chapter 2"),
                        2L to listOf("chapter 3", "chapter 4"),
                    ),
            ).encode(protoBuf)

        val flippedPayload = valid.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0x01).toByte() }
        val wrongVersion =
            valid.copyOf().also {
                ByteBuffer.wrap(it).putInt(0, 999)
            }
        val badProtoPayload = byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x7F.toByte())
        val badProtoCrc = CRC32().apply { update(badProtoPayload) }.value.toInt()
        val validEnvelopeBadProto =
            ByteBuffer
                .allocate(Int.SIZE_BYTES * 2 + badProtoPayload.size)
                .putInt(3)
                .putInt(badProtoCrc)
                .put(badProtoPayload)
                .array()

        assertNull(DownloadCacheSnapshot.decodeOrNull(byteArrayOf(), protoBuf))
        assertNull(DownloadCacheSnapshot.decodeOrNull(valid.copyOfRange(0, 4), protoBuf))
        assertNull(DownloadCacheSnapshot.decodeOrNull(valid.copyOfRange(0, 8), protoBuf))
        assertNull(DownloadCacheSnapshot.decodeOrNull(valid.copyOfRange(0, valid.size - 1), protoBuf))
        assertNull(DownloadCacheSnapshot.decodeOrNull(valid.copyOfRange(0, valid.size / 2), protoBuf))
        assertNull(DownloadCacheSnapshot.decodeOrNull(flippedPayload, protoBuf))
        assertNull(DownloadCacheSnapshot.decodeOrNull(wrongVersion, protoBuf))
        assertNull(DownloadCacheSnapshot.decodeOrNull(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9), protoBuf))
        assertNull(DownloadCacheSnapshot.decodeOrNull(validEnvelopeBadProto, protoBuf))
    }

    @Test
    fun parallelScanAggregatesMatchesAndEnforcesBoundedConcurrency() {
        data class FakeNode(
            val name: String?,
            val children: List<FakeNode> = emptyList(),
        )

        val mangaDirs =
            listOf(
                FakeNode(
                    "Dup Title",
                    listOf(
                        FakeNode("Ch1.CBZ"),
                        FakeNode("Ch2"),
                        FakeNode("Ch3.cbz_tmp"),
                        FakeNode("Ch4_tmp"),
                        FakeNode(".nomedia"),
                    ),
                ),
                FakeNode("Old Name", listOf(FakeNode("Vol1.cbz"))),
                FakeNode("Series C", listOf(FakeNode("C1.cbz"))),
                FakeNode("Series D", listOf(FakeNode("D1"))),
                FakeNode("Series E", listOf(FakeNode("E1.cbz"))),
                FakeNode("Series F", listOf(FakeNode("F1.cbz"))),
                FakeNode("Not In Library", listOf(FakeNode("ShouldNotBeListed.cbz"))),
            )
        val source1DirA = FakeNode("Source1", mangaDirs.take(4) + mangaDirs.last())
        val source1DirB = FakeNode("Source1 (Legacy)", mangaDirs.subList(4, 6) + FakeNode("New Name", listOf(FakeNode("Vol2.cbz"))))
        val unmatchedSourceDir = FakeNode("UnknownSource", listOf(FakeNode("Ignored")))

        val knownMangaBySource =
            mapOf(
                10L to
                    listOf(
                        Triple(1L, false, setOf("Dup Title")),
                        Triple(2L, true, setOf("Dup Title")),
                        Triple(3L, true, setOf("Old Name", "New Name")),
                        Triple(4L, false, setOf("Series C")),
                        Triple(5L, false, setOf("Series D")),
                        Triple(6L, false, setOf("Series E")),
                        Triple(7L, false, setOf("Series F")),
                        Triple(8L, false, setOf("Missing On Disk")),
                    ),
            )

        val active = AtomicInteger(0)
        val peak = AtomicInteger(0)
        val chapterCalls = AtomicInteger(0)
        val firstThreeEntered = CountDownLatch(3)
        val listedNames = java.util.Collections.synchronizedSet(mutableSetOf<String?>())
        val executor = Executors.newFixedThreadPool(6)

        try {
            val results =
                runBlocking {
                    scanSourceDirectoriesParallel(
                        sourceDirGroups =
                            mapOf(
                                10L to listOf(source1DirA, source1DirB),
                                99L to listOf(unmatchedSourceDir),
                            ),
                        knownMangaBySource = knownMangaBySource,
                        listChildren = { node ->
                            listedNames += node.name
                            val isMangaDir = node !== source1DirA && node !== source1DirB && node !== unmatchedSourceDir
                            val current = active.incrementAndGet()
                            peak.accumulateAndGet(current, ::maxOf)
                            try {
                                if (isMangaDir && chapterCalls.incrementAndGet() <= 3) {
                                    firstThreeEntered.countDown()
                                    assertTrue(firstThreeEntered.await(5, TimeUnit.SECONDS))
                                }
                                node.children
                            } finally {
                                active.decrementAndGet()
                            }
                        },
                        dirName = { it.name },
                        maxConcurrency = 3,
                        dispatcher = executor.asCoroutineDispatcher(),
                    )
                }

            assertEquals(1, results.size)
            val sourceResult = results.single()
            assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L), sourceResult.knownMangaIds)
            assertEquals(setOf("ch1", "ch2"), sourceResult.filesByMangaId[2L])
            assertNull(sourceResult.filesByMangaId[1L])
            assertEquals(setOf("vol1", "vol2"), sourceResult.filesByMangaId[3L])
            assertEquals(setOf("c1"), sourceResult.filesByMangaId[4L])
            assertEquals(setOf("d1"), sourceResult.filesByMangaId[5L])
            assertEquals(setOf("e1"), sourceResult.filesByMangaId[6L])
            assertEquals(setOf("f1"), sourceResult.filesByMangaId[7L])
            assertNull(sourceResult.filesByMangaId[8L])
            assertEquals(3, peak.get())
            assertFalse("Not In Library" in listedNames)
            assertFalse("UnknownSource" in listedNames)
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun shallowIndexScanPreservesExistingFolderSizesSkipsRecursionAndBoundsConcurrency() {
        data class FakeManga(
            val name: String,
            val artifacts: List<ScannedChapterArtifact>,
        )
        data class FakeSource(
            val name: String,
            val mangas: List<FakeManga>,
        )

        val sources =
            listOf(
                FakeSource(
                    "TestSource",
                    listOf(
                        FakeManga(
                            "Series A",
                            listOf(
                                ScannedChapterArtifact("Chapter 1", isDirectory = true, sizeBytes = 0L),
                                ScannedChapterArtifact("Chapter 2", isDirectory = true, sizeBytes = 0L),
                                ScannedChapterArtifact("Chapter 3.cbz", isDirectory = false, sizeBytes = 4_500_000L),
                                ScannedChapterArtifact("Chapter 4_tmp", isDirectory = true, sizeBytes = 0L),
                                ScannedChapterArtifact(".nomedia", isDirectory = false, sizeBytes = 0L),
                            ),
                        ),
                        FakeManga("Series B", listOf(ScannedChapterArtifact("B1.cbz", isDirectory = false, sizeBytes = 1_200L))),
                        FakeManga("Series C", listOf(ScannedChapterArtifact("C1", isDirectory = true, sizeBytes = 0L))),
                        FakeManga("Series D", listOf(ScannedChapterArtifact("D1.cbz", isDirectory = false, sizeBytes = 900L))),
                        FakeManga(".hidden", listOf(ScannedChapterArtifact("ignored", isDirectory = true, sizeBytes = 0L))),
                    ),
                ),
            )

        val existingEntries =
            mapOf(
                DownloadIndexKey(10L, "series a", "chapter 1") to
                    DownloadIndexEntity(
                        sourceId = 10L,
                        mangaId = 1L,
                        sourceDir = "TestSource",
                        mangaDir = "Series A",
                        chapterDir = "chapter 1",
                        isCbz = false,
                        sizeBytes = 8_192_000L,
                        pageCount = 24,
                        updatedAt = 100L,
                    ),
                DownloadIndexKey(10L, "series a", "chapter 3") to
                    DownloadIndexEntity(
                        sourceId = 10L,
                        mangaId = 1L,
                        sourceDir = "TestSource",
                        mangaDir = "Series A",
                        chapterDir = "chapter 3",
                        isCbz = true,
                        sizeBytes = 4_000_000L,
                        pageCount = 19,
                        updatedAt = 100L,
                    ),
            )

        val active = AtomicInteger(0)
        val peak = AtomicInteger(0)
        val mangaScans = AtomicInteger(0)
        val barrier = CountDownLatch(2)
        val executor = Executors.newFixedThreadPool(4)

        try {
            val entries =
                runBlocking {
                    scanDownloadIndexEntriesParallel(
                        sourceDirs = sources,
                        sourceDirName = { it.name },
                        sourceIdByDirName = mapOf("testsource" to 10L),
                        knownMangaBySource = mapOf(10L to listOf(Triple(1L, true, setOf("Series A")))),
                        existingEntries = existingEntries,
                        nowMs = 999L,
                        listMangaDirs = { it.mangas },
                        mangaDirName = { it.name },
                        listChapterArtifacts = { manga ->
                            val cur = active.incrementAndGet()
                            peak.accumulateAndGet(cur, ::maxOf)
                            try {
                                if (mangaScans.incrementAndGet() <= 2) {
                                    barrier.countDown()
                                    assertTrue(barrier.await(5, TimeUnit.SECONDS))
                                }
                                manga.artifacts
                            } finally {
                                active.decrementAndGet()
                            }
                        },
                        maxConcurrency = 2,
                        dispatcher = executor.asCoroutineDispatcher(),
                    )
                }

            val byKey = entries.associateBy { "${it.mangaDir}/${it.chapterDir}" }
            assertEquals(6, byKey.size)
            assertEquals(2, peak.get())

            val ch1 = byKey.getValue("Series A/chapter 1")
            assertFalse(ch1.isCbz)
            assertEquals(8_192_000L, ch1.sizeBytes)
            assertEquals(24, ch1.pageCount)
            assertEquals(1L, ch1.mangaId)

            val ch2 = byKey.getValue("Series A/chapter 2")
            assertFalse(ch2.isCbz)
            assertEquals(0L, ch2.sizeBytes)
            assertEquals(0, ch2.pageCount)

            val ch3 = byKey.getValue("Series A/chapter 3")
            assertTrue(ch3.isCbz)
            assertEquals(4_500_000L, ch3.sizeBytes)
            assertEquals(19, ch3.pageCount)

            assertNull(byKey["Series A/chapter 4_tmp"])
            assertNull(byKey["Series A/.nomedia"])
            assertNull(byKey[".hidden/ignored"])
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun parseSafChildrenCursorExtractsMetadataAndRejectsMissingColumns() {
        val columns =
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
            )
        val rows =
            listOf(
                arrayOf<Any?>("doc-1", "Chapter 1", DocumentsContract.Document.MIME_TYPE_DIR, null),
                arrayOf<Any?>("doc-2", "Chapter 2.cbz", "application/zip", 2_048_576L),
                arrayOf<Any?>(null, "NoId.cbz", "application/octet-stream", -5L),
            )
        val parsed = parseSafChildrenCursor(fakeCursor(columns, rows))
        assertEquals(
            listOf(
                SafChildDocument("doc-1", "Chapter 1", isDirectory = true, sizeBytes = 0L),
                SafChildDocument("doc-2", "Chapter 2.cbz", isDirectory = false, sizeBytes = 2_048_576L),
                SafChildDocument(null, "NoId.cbz", isDirectory = false, sizeBytes = 0L),
            ),
            parsed,
        )

        assertNull(parseSafChildrenCursor(fakeCursor(arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), emptyList())))
    }

    private fun fakeCursor(
        columns: Array<String>,
        rows: List<Array<Any?>>,
    ): Cursor {
        var position = -1
        return Proxy.newProxyInstance(
            Cursor::class.java.classLoader,
            arrayOf(Cursor::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getColumnIndex" -> columns.indexOf(args[0] as String)
                "moveToNext" -> (++position) < rows.size
                "isNull" -> rows[position][args[0] as Int] == null
                "getString" -> rows[position][args[0] as Int] as? String
                "getLong" -> (rows[position][args[0] as Int] as Number).toLong()
                "close" -> Unit
                else -> error("Unexpected Cursor method: ${method.name}")
            }
        } as Cursor
    }
}
