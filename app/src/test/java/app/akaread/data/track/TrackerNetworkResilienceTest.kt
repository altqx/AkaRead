package app.akaread.data.track

import app.akaread.data.database.models.Track
import app.akaread.data.track.kavita.KavitaApi
import app.akaread.data.track.komga.KomgaApi
import app.akaread.data.track.myanimelist.MyAnimeListApi
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.EventListener
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class TrackerNetworkResilienceTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun myAnimeListSearchAndListUseInlineFieldsAndFallBackOnlyWhenMissingRequiredFields() =
        runBlocking {
            val requestedPaths = Collections.synchronizedList(mutableListOf<String>())
            val server =
                startLocalHttpServer { path ->
                    requestedPaths.add(path)
                    when {
                        path.startsWith("/manga?") -> {
                            assertTrue(path.contains("fields="))
                            assertTrue(path.contains("media_type"))
                            val inlineNodes =
                                (1..9).joinToString(",") { id ->
                                    """{"node":{"id":$id,"title":"Inline $id","synopsis":"desc $id","num_chapters":$id,"main_picture":{"large":"https://img/$id.jpg"},"status":"currently_publishing","media_type":"manga","start_date":"2020-01-01"}}"""
                                }
                            val novelNode =
                                """{"node":{"id":99,"title":"Novel","synopsis":"ln","num_chapters":5,"status":"finished","media_type":"light_novel"}}"""
                            val incompleteNode = """{"node":{"id":10,"title":"Needs Detail"}}"""
                            """{"data":[$inlineNodes,$novelNode,$incompleteNode]}"""
                        }
                        path.startsWith("/manga/10?") ->
                            """{"id":10,"title":"Detailed 10","synopsis":"fetched","num_chapters":42,"main_picture":{"large":"https://img/10.jpg"},"status":"finished","media_type":"manga","start_date":"2021-02-03"}"""
                        path.startsWith("/users/@me/mangalist?") -> {
                            assertTrue(path.contains("media_type"))
                            val items =
                                (1..80).joinToString(",") { id ->
                                    """{"node":{"id":$id,"title":"List Match $id","synopsis":"s","num_chapters":20,"main_picture":{"large":"https://img/$id.jpg"},"status":"finished","media_type":"manga","start_date":"2019-01-01"}}"""
                                }
                            """{"data":[$items],"paging":{}}"""
                        }
                        else -> "{}"
                    }
                }
            val client = OkHttpClient.Builder().build()
            val api = MyAnimeListApi(client, interceptor = null, baseApiUrl = "http://127.0.0.1:${server.port}", jsonProvider = { json })
            try {
                val searchResults = api.search("Inline")
                assertEquals(10, searchResults.size)
                assertEquals("Inline 1", searchResults[0].title)
                assertEquals("Detailed 10", searchResults[9].title)
                assertEquals(42, searchResults[9].total_chapters)
                assertEquals(2, requestedPaths.size)

                requestedPaths.clear()
                val listResults = api.findListItems("List Match")
                assertEquals(80, listResults.size)
                assertEquals(1, requestedPaths.size)
            } finally {
                server.close()
                client.dispatcher.executorService.shutdown()
            }
        }

    @Test
    fun closingTrackerWriteResponsesReusesSingleConnectionAcrossSequentialUpdates() =
        runBlocking {
            val server =
                startLocalHttpServer { path ->
                    when {
                        path.contains("/read-progress/tachiyomi") ->
                            """{"booksCount":10,"booksReadCount":5,"booksUnreadCount":5,"booksInProgressCount":0,"lastReadContinuousNumberSort":5.0,"maxNumberSort":10.0}"""
                        path.contains("/api/v1/series/") ->
                            """{"id":"1","libraryId":"1","name":"Komga","created":null,"lastModified":null,"fileLastModified":"","booksCount":10,"booksReadCount":5,"booksUnreadCount":5,"booksInProgressCount":0,"metadata":{"status":"ONGOING","created":null,"lastModified":null,"title":"Komga","titleSort":"Komga","summary":"desc","summaryLock":false,"readingDirection":"LEFT_TO_RIGHT","readingDirectionLock":false,"publisher":"","publisherLock":false,"ageRating":null,"ageRatingLock":false,"language":"en","languageLock":false,"genres":[],"genresLock":false,"tags":[],"tagsLock":false},"booksMetadata":{"authors":[],"releaseDate":null,"summary":"","summaryNumber":"","created":"","lastModified":""}}"""
                        else -> """{"deleted":true}"""
                    }
                }
            val connects = AtomicInteger(0)
            val pool = ConnectionPool(16, 5, TimeUnit.MINUTES)
            val client =
                OkHttpClient
                    .Builder()
                    .connectionPool(pool)
                    .eventListener(
                        object : EventListener() {
                            override fun connectStart(
                                call: Call,
                                inetSocketAddress: InetSocketAddress,
                                proxy: Proxy,
                            ) {
                                connects.incrementAndGet()
                            }
                        },
                    ).build()
            val malApi = MyAnimeListApi(client, interceptor = null, baseApiUrl = "http://127.0.0.1:${server.port}", jsonProvider = { json })
            val komgaApi = KomgaApi(client, jsonProvider = { json })
            try {
                repeat(15) { idx ->
                    val track = Track.create(TrackManager.MYANIMELIST).apply { media_id = idx.toLong() + 1L }
                    assertTrue(malApi.remove(track))
                }
                assertEquals(1, connects.get())

                val komgaTrack =
                    Track.create(TrackManager.KOMGA).apply {
                        tracking_url = "http://127.0.0.1:${server.port}/api/v1/series/1"
                        last_chapter_read = 5f
                    }
                repeat(5) {
                    komgaApi.updateProgress(komgaTrack)
                }
                assertTrue("Expected pooled connections <= 2 across parallel getTrackSearch, got ${connects.get()}", connects.get() <= 2)
            } finally {
                server.close()
                client.dispatcher.executorService.shutdown()
                pool.evictAll()
            }
        }

    @Test
    fun kavitaAndKomgaGetTrackSearchExecutePerSeriesEndpointsConcurrently() =
        runBlocking {
            val kavitaBarrier = CountDownLatch(3)
            val kavitaServer =
                startLocalHttpServer { path ->
                    kavitaBarrier.countDown()
                    assertTrue("Kavita endpoints did not execute concurrently", kavitaBarrier.await(3, TimeUnit.SECONDS))
                    when {
                        path.contains("/Series/volumes") ->
                            """[{"id":1,"number":1,"name":"Vol 1","pages":100,"pagesRead":50,"lastModified":"","created":"","seriesId":1,"chapters":[{"id":1,"range":"12","number":"12","pages":20,"isSpecial":false,"title":"Ch 12","pagesRead":20,"volumeId":1}]}]"""
                        path.contains("/Tachiyomi/latest-chapter") ->
                            """{"id":1,"range":"7","number":"7","pages":20,"isSpecial":false,"title":"Ch 7","pagesRead":20,"volumeId":1}"""
                        else ->
                            """{"id":1,"name":"Kavita Title","originalName":"Kavita Title","localizedName":"","sortName":"","pages":100,"coverImageLocked":false,"pagesRead":50,"userRating":0,"userReview":"","format":0,"created":"","sortNameLocked":false,"localizedNameLocked":false,"wordCount":0,"libraryId":1,"libraryName":"","minHoursToRead":0,"maxHoursToRead":0,"avgHoursToRead":0,"folderPath":"","lastFolderScanned":"","thumbnail_url":"http://img"}"""
                    }
                }
            val komgaBarrier = CountDownLatch(2)
            val komgaServer =
                startLocalHttpServer { path ->
                    komgaBarrier.countDown()
                    assertTrue("Komga endpoints did not execute concurrently", komgaBarrier.await(3, TimeUnit.SECONDS))
                    if (path.contains("/read-progress/tachiyomi")) {
                        """{"booksCount":10,"booksReadCount":5,"booksUnreadCount":5,"booksInProgressCount":0,"lastReadContinuousNumberSort":5.0,"maxNumberSort":10.0}"""
                    } else {
                        """{"id":"1","libraryId":"1","name":"Komga Title","created":null,"lastModified":null,"fileLastModified":"","booksCount":10,"booksReadCount":5,"booksUnreadCount":5,"booksInProgressCount":0,"metadata":{"status":"ONGOING","created":null,"lastModified":null,"title":"Komga Title","titleSort":"Komga Title","summary":"desc","summaryLock":false,"readingDirection":"LEFT_TO_RIGHT","readingDirectionLock":false,"publisher":"","publisherLock":false,"ageRating":null,"ageRatingLock":false,"language":"en","languageLock":false,"genres":[],"genresLock":false,"tags":[],"tagsLock":false},"booksMetadata":{"authors":[],"releaseDate":null,"summary":"","summaryNumber":"","created":"","lastModified":""}}"""
                    }
                }

            val client = OkHttpClient.Builder().build()
            val kavitaApi = KavitaApi(client, interceptor = null, jsonProvider = { json })
            val komgaApi = KomgaApi(client, jsonProvider = { json })
            try {
                val kavitaTrack = kavitaApi.getTrackSearch("http://127.0.0.1:${kavitaServer.port}/api/Series/1")
                assertEquals("Kavita Title", kavitaTrack.title)
                assertEquals(12, kavitaTrack.total_chapters)
                assertEquals(7f, kavitaTrack.last_chapter_read)

                val komgaTrack = komgaApi.getTrackSearch("http://127.0.0.1:${komgaServer.port}/api/v1/series/1")
                assertEquals("Komga Title", komgaTrack.title)
                assertEquals(10, komgaTrack.total_chapters)
                assertEquals(5f, komgaTrack.last_chapter_read)
            } finally {
                kavitaServer.close()
                komgaServer.close()
                client.dispatcher.executorService.shutdown()
            }
        }

    private class LocalHttpServer(
        private val server: ServerSocket,
        private val running: AtomicBoolean,
        private val thread: Thread,
    ) : AutoCloseable {
        val port: Int get() = server.localPort

        override fun close() {
            running.set(false)
            try {
                server.close()
            } catch (_: Exception) {
            }
            thread.join(1_000)
        }
    }

    private fun startLocalHttpServer(responder: (String) -> String): LocalHttpServer {
        val server = ServerSocket(0, 64, InetAddress.getLoopbackAddress())
        val running = AtomicBoolean(true)
        val thread =
            Thread {
                while (running.get() && !server.isClosed) {
                    val s =
                        try {
                            server.accept()
                        } catch (_: Exception) {
                            break
                        }
                    Thread {
                        try {
                            s.use { sock ->
                                sock.soTimeout = 5_000
                                val input = BufferedInputStream(sock.getInputStream())
                                val output = sock.getOutputStream()
                                while (running.get() && !sock.isClosed) {
                                    val header = readHttpHeaderBlock(input) ?: break
                                    val contentLength =
                                        header
                                            .lines()
                                            .firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
                                            ?.substringAfter(':')
                                            ?.trim()
                                            ?.toIntOrNull()
                                            ?: 0
                                    var rem = contentLength
                                    val scratch = ByteArray(1024)
                                    while (rem > 0) {
                                        val r = input.read(scratch, 0, minOf(rem, scratch.size))
                                        if (r == -1) break
                                        rem -= r
                                    }
                                    val path = header.substringBefore("\r\n").split(' ').getOrNull(1).orEmpty()
                                    val bodyBytes = responder(path).toByteArray(Charsets.UTF_8)
                                    output.write(
                                        (
                                            "HTTP/1.1 200 OK\r\n" +
                                                "Content-Type: application/json\r\n" +
                                                "Content-Length: ${bodyBytes.size}\r\n" +
                                                "Connection: keep-alive\r\n\r\n"
                                        ).toByteArray(Charsets.ISO_8859_1),
                                    )
                                    output.write(bodyBytes)
                                    output.flush()
                                }
                            }
                        } catch (_: Exception) {
                        }
                    }.apply { isDaemon = true; start() }
                }
            }.apply { isDaemon = true; start() }
        return LocalHttpServer(server, running, thread)
    }

    private fun readHttpHeaderBlock(input: InputStream): String? {
        val out = ByteArrayOutputStream()
        var state = 0
        while (true) {
            val b = input.read()
            if (b == -1) return null
            out.write(b)
            state =
                when (state) {
                    0 -> if (b == '\r'.code) 1 else 0
                    1 -> if (b == '\n'.code) 2 else if (b == '\r'.code) 1 else 0
                    2 -> if (b == '\r'.code) 3 else 0
                    3 -> if (b == '\n'.code) 4 else if (b == '\r'.code) 1 else 0
                    else -> 0
                }
            if (state == 4) return out.toByteArray().toString(Charsets.ISO_8859_1)
        }
    }
}
