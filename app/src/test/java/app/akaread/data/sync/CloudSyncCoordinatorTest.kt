package app.akaread.data.sync

import app.akaread.data.backup.BackupReader
import app.akaread.data.backup.BackupWriter
import app.akaread.data.backup.models.Backup
import app.akaread.data.backup.models.BackupManga
import app.akaread.data.backup.models.BackupProtoBuf
import app.akaread.data.preference.InMemoryPreferenceStore
import app.akaread.data.readinglist.CblEntry
import app.akaread.data.readinglist.CblReadingList
import app.akaread.data.readinglist.LibraryChapterRef
import app.akaread.data.readinglist.LibrarySeriesRef
import app.akaread.data.readinglist.ReadingListManager
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.GzipSink
import okio.GzipSource
import okio.buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class CloudSyncCoordinatorTest {
    @Test
    fun unconfiguredBackendsAreSkippedWithoutNetworkOrBackupCalls() =
        runBlocking {
            var httpCalls = 0
            val failingClient =
                fakeOkHttpClient { request ->
                    httpCalls++
                    emptyResponse(request, 500)
                }
            val config = InMemoryCloudSyncConfigStore()
            val bridge = FakeCloudSyncBackupBridge()
            val coordinator = createCoordinator(config, failingClient, bridge)

            val report = coordinator.syncAllConfigured()

            assertEquals(4, report.results.size)
            assertEquals(
                listOf(
                    CloudSyncBackend.SYNC_YOMI,
                    CloudSyncBackend.WEB_DAV,
                    CloudSyncBackend.KO_SYNC,
                    CloudSyncBackend.GOOGLE_DRIVE,
                ),
                report.results.map { it.backend },
            )
            assertEquals(4, report.skippedCount)
            assertEquals(0, report.succeededCount)
            assertEquals(0, report.failedCount)
            assertEquals(0, report.conflictCount)
            assertFalse(report.hasErrors)
            assertEquals(0, httpCalls)
            assertEquals(0, bridge.createCalls)
            assertEquals(0, bridge.restoredPayloads.size)
        }

    @Test
    fun syncYomiV2ProbesCapabilitiesPushesDeletionsMergesExtensionItemsRestoresAndPersistsCursor() =
        runBlocking {
            val capturedRequests = mutableListOf<Request>()
            var capturedMergeBody = byteArrayOf()
            val readingListManager = ReadingListManager(InMemoryPreferenceStore())
            readingListManager.saveList(
                CblReadingList(
                    id = "local-list",
                    name = "Weekend Reads",
                    entries = listOf(CblEntry(series = "Berserk", number = "1", linkedMangaId = 42L, linkedChapterId = 99L)),
                ),
            )

            val helperClient = SyncYomiV2Client(fakeOkHttpClient { emptyResponse(it, 200) })
            val remoteListItem =
                helperClient.encodeReadingListItem(
                    SyncReadingListRecord(
                        id = "remote-list",
                        name = "Remote Event Order",
                        seriesKeys = listOf("7:/series/remote"),
                        updatedAtMs = 5000L,
                    ),
                )
            val remoteNoteItem =
                helperClient.encodeNoteItem(
                    SyncNoteRecord(sourceId = 7L, mangaUrl = "/series/remote", body = "Arc climax", updatedAtMs = 5001L),
                )
            val serverBackup =
                Backup(
                    backupManga = listOf(BackupManga(source = 7L, url = "/series/remote", title = "Remote Title")),
                    items = listOf(remoteListItem, remoteNoteItem),
                )

            val okHttp =
                fakeOkHttpClient { request ->
                    capturedRequests += request
                    when (request.url.encodedPath) {
                        "/api/sync/v2/capabilities" ->
                            jsonResponse(
                                request,
                                200,
                                """{"protocol_version":2,"supports_deletions":true,"supports_chunked_merge":true,"supports_extension_items":true}""",
                            )
                        "/api/sync/v2/deletions" ->
                            jsonResponse(request, 200, """{"accepted":1,"cursor":"cur-2"}""")
                                .newBuilder()
                                .header(SyncYomiV2Client.HEADER_SYNC_CURSOR, "cur-2")
                                .build()
                        "/api/sync/v2/merge" -> {
                            val buf = Buffer()
                            request.body!!.writeTo(buf)
                            capturedMergeBody = buf.readByteArray()
                            Response
                                .Builder()
                                .request(request)
                                .protocol(Protocol.HTTP_1_1)
                                .code(200)
                                .message("OK")
                                .header("Content-Encoding", "gzip")
                                .header(SyncYomiV2Client.HEADER_SYNC_CURSOR, "cur-3")
                                .body(encodeGzippedBackup(serverBackup).toResponseBody("application/x-protobuf".toMediaType()))
                                .build()
                        }
                        else -> emptyResponse(request, 404)
                    }
                }

            val config =
                InMemoryCloudSyncConfigStore(
                    syncYomiHost = "https://sync.example.com",
                    syncYomiApiKey = "secret-api-key",
                    syncYomiCursor = "cur-1",
                )
            val localBackup =
                Backup(backupManga = listOf(BackupManga(source = 1L, url = "/series/local", title = "Local Title")))
            val bridge = FakeCloudSyncBackupBridge(localBytes = encodeGzippedBackup(localBackup))
            val coordinator = createCoordinator(config, okHttp, bridge, readingListManager = readingListManager)

            val result =
                coordinator.syncSyncYomi(
                    pendingDeletions = listOf(SyncDeletion("series", "1:/series/old", 1000L, "dev-1")),
                    noteRecords = listOf(SyncNoteRecord(1L, "/series/local", "Local note", 2000L)),
                    bookmarkRecords = listOf(SyncPageBookmarkRecord(1L, "/series/local", "/ch/1", 5, "Favorite", 2001L)),
                )

            assertTrue("Expected Success, got $result", result is CloudSyncBackendResult.Success)
            assertEquals("cur-3", config.syncYomiCursor)
            assertEquals(3, capturedRequests.size)
            assertEquals("secret-api-key", capturedRequests[0].header(SyncYomiV2Client.HEADER_API_KEY))
            assertEquals("cur-1", capturedRequests[1].header(SyncYomiV2Client.HEADER_SYNC_CURSOR))
            assertEquals("cur-2", capturedRequests[2].header(SyncYomiV2Client.HEADER_SYNC_CURSOR))

            val sentBackup = decodeGzippedBackup(capturedMergeBody)
            assertEquals(1, helperClient.decodeNotes(sentBackup.items).size)
            assertEquals(1, helperClient.decodePageBookmarks(sentBackup.items).size)
            assertEquals(listOf("local-list"), helperClient.decodeReadingLists(sentBackup.items).map { it.id })

            assertEquals(1, bridge.restoredPayloads.size)
            val restoredBackup = decodeGzippedBackup(bridge.restoredPayloads.single())
            assertEquals(listOf("Remote Title"), restoredBackup.backupManga.map { it.title })
            assertNotNull(readingListManager.getList("remote-list"))
            assertEquals("Remote Event Order", readingListManager.getList("remote-list")!!.name)
            assertEquals(listOf("7:/series/remote"), readingListManager.getList("remote-list")!!.entries.map { it.series })
        }

    @Test
    fun syncYomiReadingListsPreserveEntriesRelinkAndRespectUpdatedAtTimestamps() =
        runBlocking {
            var now = 10_000L
            var serverRecords =
                listOf(
                    SyncReadingListRecord(
                        id = "event-1",
                        name = "Event Order v1",
                        seriesKeys = listOf("Berserk:1", "Vagabond:2"),
                        updatedAtMs = 5_000L,
                    ),
                )
            val sentReadingLists = mutableListOf<List<SyncReadingListRecord>>()
            val helperClient = SyncYomiV2Client(fakeOkHttpClient { emptyResponse(it, 200) })

            val okHttp =
                fakeOkHttpClient { request ->
                    when (request.url.encodedPath) {
                        "/api/sync/v2/capabilities" ->
                            jsonResponse(
                                request,
                                200,
                                """{"protocol_version":2,"supports_deletions":true,"supports_chunked_merge":true,"supports_extension_items":true}""",
                            )
                        "/api/sync/v2/merge" -> {
                            val buf = Buffer()
                            request.body!!.writeTo(buf)
                            val outgoing = decodeGzippedBackup(buf.readByteArray())
                            sentReadingLists += helperClient.decodeReadingLists(outgoing.items)
                            val serverBackup = Backup(items = serverRecords.map(helperClient::encodeReadingListItem))
                            Response
                                .Builder()
                                .request(request)
                                .protocol(Protocol.HTTP_1_1)
                                .code(200)
                                .message("OK")
                                .header("Content-Encoding", "gzip")
                                .body(encodeGzippedBackup(serverBackup).toResponseBody("application/x-protobuf".toMediaType()))
                                .build()
                        }
                        else -> emptyResponse(request, 404)
                    }
                }

            val readingListManager = ReadingListManager(InMemoryPreferenceStore())
            val config =
                InMemoryCloudSyncConfigStore(
                    syncYomiHost = "https://sync.example.com",
                    syncYomiApiKey = "secret-api-key",
                )
            val coordinator =
                createCoordinator(
                    config = config,
                    okHttpClient = okHttp,
                    bridge = FakeCloudSyncBackupBridge(localBytes = encodeGzippedBackup(Backup())),
                    readingListManager = readingListManager,
                    readingListRelinkCatalogProvider = {
                        listOf(LibrarySeriesRef(mangaId = 10L, title = "Berserk")) to
                            listOf(LibraryChapterRef(chapterId = 101L, mangaId = 10L, chapterNumber = 1f, name = "Ch. 1"))
                    },
                    clockMillis = { now },
                )

            val first = coordinator.syncSyncYomi()
            assertTrue(first is CloudSyncBackendResult.Success)
            val imported = readingListManager.getList("event-1")
            assertNotNull(imported)
            assertEquals("Event Order v1", imported!!.name)
            assertEquals(2, imported.entries.size)
            assertEquals("Berserk", imported.entries[0].series)
            assertEquals("1", imported.entries[0].number)
            assertEquals(10L, imported.entries[0].linkedMangaId)
            assertEquals(101L, imported.entries[0].linkedChapterId)
            assertEquals("Vagabond", imported.entries[1].series)
            assertEquals("2", imported.entries[1].number)
            assertTrue(imported.entries[1].isGhost)

            now = 20_000L
            serverRecords =
                listOf(
                    SyncReadingListRecord(
                        id = "event-1",
                        name = "Stale Name",
                        seriesKeys = listOf("Old:9"),
                        updatedAtMs = 4_000L,
                    ),
                )
            val second = coordinator.syncSyncYomi()
            assertTrue(second is CloudSyncBackendResult.Success)
            assertEquals(5_000L, sentReadingLists[1].single().updatedAtMs)
            assertEquals("Event Order v1", readingListManager.getList("event-1")!!.name)
            assertEquals(2, readingListManager.getList("event-1")!!.entries.size)

            now = 30_000L
            serverRecords =
                listOf(
                    SyncReadingListRecord(
                        id = "event-1",
                        name = "Event Order v2",
                        seriesKeys = listOf("Berserk:1", "Monster:3"),
                        updatedAtMs = 8_000L,
                    ),
                )
            val third = coordinator.syncSyncYomi()
            assertTrue(third is CloudSyncBackendResult.Success)
            val updated = readingListManager.getList("event-1")!!
            assertEquals("Event Order v2", updated.name)
            assertEquals(listOf("Berserk" to "1", "Monster" to "3"), updated.entries.map { it.series to it.number })
            assertEquals(10L, updated.entries[0].linkedMangaId)
            assertEquals(101L, updated.entries[0].linkedChapterId)
        }

    @Test
    fun webDavHandlesInitialUploadNotModifiedRemoteMergeAndEtagConflict() =
        runBlocking {
            val remotePayload = "remote-backup-bytes".toByteArray(StandardCharsets.UTF_8)
            val localPayload = "local-backup-bytes".toByteArray(StandardCharsets.UTF_8)
            val seenPutHeaders = mutableListOf<Pair<String?, String?>>()
            var scenario = 1

            val okHttp =
                fakeOkHttpClient { request ->
                    when (request.method) {
                        "GET" ->
                            when (scenario) {
                                1 -> emptyResponse(request, 404)
                                2 ->
                                    emptyResponse(request, 304)
                                        .newBuilder()
                                        .header("ETag", "\"etag-1\"")
                                        .build()
                                3 ->
                                    Response
                                        .Builder()
                                        .request(request)
                                        .protocol(Protocol.HTTP_1_1)
                                        .code(200)
                                        .message("OK")
                                        .header("ETag", "\"etag-3\"")
                                        .body(remotePayload.toResponseBody("application/octet-stream".toMediaType()))
                                        .build()
                                else ->
                                    emptyResponse(request, 304)
                                        .newBuilder()
                                        .header("ETag", "\"etag-4\"")
                                        .build()
                            }
                        "PUT" -> {
                            seenPutHeaders += request.header("If-None-Match") to request.header("If-Match")
                            when (scenario) {
                                1 -> emptyResponse(request, 201).newBuilder().header("ETag", "\"etag-1\"").build()
                                2 -> emptyResponse(request, 200).newBuilder().header("ETag", "\"etag-2\"").build()
                                3 -> emptyResponse(request, 200).newBuilder().header("ETag", "\"etag-4\"").build()
                                else -> emptyResponse(request, 412).newBuilder().header("ETag", "\"etag-99\"").build()
                            }
                        }
                        else -> emptyResponse(request, 405)
                    }
                }

            val config =
                InMemoryCloudSyncConfigStore(
                    webDavUrl = "https://dav.example.com/remote.php/dav/files/reader",
                    webDavUsername = "reader",
                    webDavPassword = "pw",
                    webDavRemotePath = "akaread-sync.akabk",
                )
            val bridge = FakeCloudSyncBackupBridge(localBytes = localPayload)
            val coordinator = createCoordinator(config, okHttp, bridge)

            scenario = 1
            val r1 = coordinator.syncWebDav()
            assertTrue(r1 is CloudSyncBackendResult.Success)
            assertEquals("\"etag-1\"", config.webDavLastEtag)
            assertEquals("*" to null, seenPutHeaders[0])
            assertEquals(0, bridge.restoredPayloads.size)

            scenario = 2
            val r2 = coordinator.syncWebDav()
            assertTrue(r2 is CloudSyncBackendResult.Success)
            assertEquals("\"etag-2\"", config.webDavLastEtag)
            assertEquals(null to "\"etag-1\"", seenPutHeaders[1])
            assertEquals(0, bridge.restoredPayloads.size)

            scenario = 3
            val r3 = coordinator.syncWebDav()
            assertTrue(r3 is CloudSyncBackendResult.Success)
            assertEquals("\"etag-4\"", config.webDavLastEtag)
            assertEquals(null to "\"etag-3\"", seenPutHeaders[2])
            assertEquals(1, bridge.restoredPayloads.size)
            assertArrayEquals(remotePayload, bridge.restoredPayloads.single())

            scenario = 4
            val r4 = coordinator.syncWebDav()
            assertTrue("Expected Conflict, got $r4", r4 is CloudSyncBackendResult.Conflict)
            assertEquals("\"etag-4\"", config.webDavLastEtag)
            assertEquals(null to "\"etag-4\"", seenPutHeaders[3])
        }

    @Test
    fun koSyncQueuesFailedPushDrainsRetryQueueOnRecoveryAndPullsProgress() =
        runBlocking {
            var serverHealthy = false
            val pushedDocuments = mutableListOf<String>()
            var lastAuthHeaderPair: Pair<String?, String?>? = null

            val okHttp =
                fakeOkHttpClient { request ->
                    lastAuthHeaderPair =
                        request.header(KoSyncClient.HEADER_AUTH_USER) to request.header(KoSyncClient.HEADER_AUTH_KEY)
                    when {
                        request.method == "PUT" && request.url.encodedPath == "/syncs/progress" -> {
                            val buf = Buffer()
                            request.body!!.writeTo(buf)
                            val body = buf.readUtf8()
                            if (serverHealthy) {
                                val docMatch = Regex("\"document\":\"([^\"]+)\"").find(body)
                                docMatch?.groupValues?.get(1)?.let { pushedDocuments += it }
                                emptyResponse(request, 200)
                            } else {
                                emptyResponse(request, 503)
                            }
                        }
                        request.method == "GET" && request.url.encodedPath == "/syncs/progress/doc-abc" ->
                            jsonResponse(
                                request,
                                200,
                                """{"document":"doc-abc","progress":"page-14","percentage":0.56,"device":"Kindle","device_id":"k1","timestamp":1700000000}""",
                            )
                        else -> emptyResponse(request, 404)
                    }
                }

            val passwordHash = KoSyncClient.hashPassword("s3cr3t")
            val config =
                InMemoryCloudSyncConfigStore(
                    syncDeviceId = "akaread-test",
                    koSyncServerUrl = "https://kosync.example.com",
                    koSyncUsername = "alice",
                    koSyncPasswordHash = passwordHash,
                    koSyncDeviceName = "Pixel",
                )
            val koSyncClient = KoSyncClient(okHttp)
            val coordinator = createCoordinator(config, okHttp, FakeCloudSyncBackupBridge(), koSyncClient = koSyncClient)

            val failedResult = coordinator.syncKoSyncProgress("doc-queued", "page-3", 0.15)
            assertTrue("Expected Failure when server returns 503, got $failedResult", failedResult is CloudSyncBackendResult.Failure)
            assertEquals(1, koSyncClient.retryQueue.size())
            assertTrue(pushedDocuments.isEmpty())

            serverHealthy = true
            val recoveredResult = coordinator.syncKoSyncProgress("doc-live", "page-9", 0.45)
            assertTrue("Expected Success on recovery, got $recoveredResult", recoveredResult is CloudSyncBackendResult.Success)
            assertEquals(0, koSyncClient.retryQueue.size())
            assertEquals(listOf("doc-live", "doc-queued"), pushedDocuments)
            assertEquals("alice" to passwordHash, lastAuthHeaderPair)

            val pulled = coordinator.pullKoSyncProgress("doc-abc")
            assertNotNull(pulled)
            assertEquals("page-14", pulled!!.progress)
            assertEquals(0.56, pulled.percentage, 0.0001)
        }

    @Test
    fun syncKoSyncActivelyPullsAheadRemoteProgressPushesLocalProgressAndDrainsQueue() =
        runBlocking {
            val chapterRemoteAhead =
                KoSyncChapterSnapshot(
                    chapterId = 1L,
                    mangaId = 10L,
                    sourceId = 1L,
                    mangaUrl = "/manga/one",
                    chapterUrl = "/ch/1",
                    lastPageRead = 4,
                    pagesLeft = 16,
                    read = false,
                    lastReadMs = 1_700_000_000_000L,
                )
            val chapterLocalAhead =
                KoSyncChapterSnapshot(
                    chapterId = 2L,
                    mangaId = 10L,
                    sourceId = 1L,
                    mangaUrl = "/manga/one",
                    chapterUrl = "/ch/2",
                    lastPageRead = 15,
                    pagesLeft = 5,
                    read = false,
                    lastReadMs = 1_700_000_100_000L,
                )
            val hashRemoteAhead = CloudSyncCoordinator.computeKoSyncDocumentHash(chapterRemoteAhead)
            val hashLocalAhead = CloudSyncCoordinator.computeKoSyncDocumentHash(chapterLocalAhead)
            val pushedDocs = mutableListOf<String>()
            var failPushes = false

            val okHttp =
                fakeOkHttpClient { request ->
                    when {
                        request.method == "GET" && request.url.encodedPath == "/syncs/progress/$hashRemoteAhead" ->
                            jsonResponse(
                                request,
                                200,
                                """{"document":"$hashRemoteAhead","progress":"page-12","percentage":0.6,"device":"Kobo","device_id":"k1","timestamp":1700000500}""",
                            )
                        request.method == "GET" && request.url.encodedPath == "/syncs/progress/$hashLocalAhead" ->
                            emptyResponse(request, 404)
                        request.method == "PUT" && request.url.encodedPath == "/syncs/progress" -> {
                            val buf = Buffer()
                            request.body!!.writeTo(buf)
                            val body = buf.readUtf8()
                            if (failPushes) {
                                emptyResponse(request, 503)
                            } else {
                                Regex("\"document\":\"([^\"]+)\"").find(body)?.groupValues?.get(1)?.let { pushedDocs += it }
                                emptyResponse(request, 200)
                            }
                        }
                        else -> emptyResponse(request, 404)
                    }
                }

            val progressStore = FakeKoSyncProgressStore(listOf(chapterRemoteAhead, chapterLocalAhead))
            val koSyncClient = KoSyncClient(okHttp)
            koSyncClient.retryQueue.enqueue(
                KoSyncProgress(document = "doc-queued-before", progress = "page-2", percentage = 0.1, device = "Pixel"),
            )
            val config =
                InMemoryCloudSyncConfigStore(
                    syncDeviceId = "akaread-test",
                    koSyncServerUrl = "https://kosync.example.com",
                    koSyncUsername = "alice",
                    koSyncPasswordHash = KoSyncClient.hashPassword("pw"),
                    koSyncDeviceName = "Pixel",
                )
            val coordinator =
                createCoordinator(
                    config = config,
                    okHttpClient = okHttp,
                    bridge = FakeCloudSyncBackupBridge(),
                    koSyncClient = koSyncClient,
                    koSyncProgressStore = progressStore,
                )

            val result = coordinator.syncKoSync()
            assertTrue("Expected Success, got $result", result is CloudSyncBackendResult.Success)
            assertEquals(listOf("doc-queued-before", hashLocalAhead), pushedDocs)
            assertEquals(0, koSyncClient.retryQueue.size())
            assertEquals(1, progressStore.appliedUpdates.size)
            val applied = progressStore.appliedUpdates.single()
            assertEquals(1L, applied.chapterId)
            assertEquals(12, applied.lastPageRead)
            assertEquals(8, applied.pagesLeft)
            assertFalse(applied.read)

            failPushes = true
            val failedSync = coordinator.syncKoSync()
            assertTrue("Expected Failure on push 503, got $failedSync", failedSync is CloudSyncBackendResult.Failure)
            assertEquals(1, koSyncClient.retryQueue.size())
            assertEquals(hashLocalAhead, koSyncClient.retryQueue.snapshot().single().document)
        }

    @Test
    fun googleDrivePkceAuthExchangeRefreshAndPeerDeltaSyncWorkEndToEnd() =
        runBlocking {
            val peerPayload = "peer-delta-bytes".toByteArray(StandardCharsets.UTF_8)
            val ownLocalPayload = "own-delta-bytes".toByteArray(StandardCharsets.UTF_8)
            val ownFilename = GoogleDrivePkceSyncService.seriesDeltaFilename(0L, "library", "phone-1")
            val peerFilename = GoogleDrivePkceSyncService.seriesDeltaFilename(0L, "library", "tablet-2")
            val unrelatedFilename = GoogleDrivePkceSyncService.seriesDeltaFilename(99L, "/other", "tablet-2")
            val seenFormBodies = mutableListOf<String>()
            var uploadMethod = ""
            var uploadPath = ""

            val okHttp =
                fakeOkHttpClient { request ->
                    when {
                        request.url.encodedPath == "/token" -> {
                            val buf = Buffer()
                            request.body!!.writeTo(buf)
                            val form = buf.readUtf8()
                            seenFormBodies += form
                            if (form.contains("grant_type=authorization_code")) {
                                jsonResponse(
                                    request,
                                    200,
                                    """{"access_token":"tok-initial","refresh_token":"ref-1","expires_in":3600}""",
                                )
                            } else {
                                jsonResponse(
                                    request,
                                    200,
                                    """{"access_token":"tok-refreshed","expires_in":3600}""",
                                )
                            }
                        }
                        request.method == "GET" && request.url.encodedPath == "/drive/v3/files" ->
                            jsonResponse(
                                request,
                                200,
                                """{"files":[{"id":"own-id","name":"$ownFilename"},{"id":"peer-id","name":"$peerFilename"},{"id":"other-id","name":"$unrelatedFilename"}]}""",
                            )
                        request.url.encodedPath.startsWith("/upload/drive/v3/files") -> {
                            uploadMethod = request.method
                            uploadPath = request.url.encodedPath
                            jsonResponse(request, 200, """{"id":"own-id","name":"$ownFilename"}""")
                        }
                        request.method == "GET" && request.url.encodedPath == "/drive/v3/files/peer-id" ->
                            Response
                                .Builder()
                                .request(request)
                                .protocol(Protocol.HTTP_1_1)
                                .code(200)
                                .message("OK")
                                .body(peerPayload.toResponseBody("application/octet-stream".toMediaType()))
                                .build()
                        else -> emptyResponse(request, 404)
                    }
                }

            val config =
                InMemoryCloudSyncConfigStore(
                    syncDeviceId = "phone-1",
                    googleDriveClientId = "client-123",
                )
            val bridge = FakeCloudSyncBackupBridge(localBytes = ownLocalPayload)
            val coordinator = createCoordinator(config, okHttp, bridge)

            val authRequest =
                coordinator.buildGoogleDriveAuthRequest(
                    clientId = "client-123",
                    redirectUri = CloudSyncCoordinator.DEFAULT_GOOGLE_DRIVE_REDIRECT_URI,
                    state = "state-xyz",
                )
            assertEquals(
                GoogleDrivePkceSyncService.deriveCodeChallenge(authRequest.codeVerifier),
                authRequest.codeChallenge,
            )
            assertTrue(authRequest.authorizationUrl.contains("code_challenge_method=S256"))
            assertTrue(authRequest.authorizationUrl.contains("state=state-xyz"))

            val token =
                coordinator.completeGoogleDriveAuth(
                    clientId = "client-123",
                    redirectUri = CloudSyncCoordinator.DEFAULT_GOOGLE_DRIVE_REDIRECT_URI,
                    authorizationCode = "auth-code-1",
                    codeVerifier = authRequest.codeVerifier,
                    tokenEndpoint = "https://oauth.test/token",
                )
            assertEquals("tok-initial", token.accessToken)
            assertEquals("tok-initial", config.googleDriveAccessToken)
            assertEquals("ref-1", config.googleDriveRefreshToken)
            assertTrue(seenFormBodies.first().contains("code_verifier=${authRequest.codeVerifier}"))

            config.googleDriveAccessToken = ""
            val syncResult =
                coordinator.syncGoogleDrive(
                    apiBaseUrl = "https://drive.test",
                    uploadBaseUrl = "https://drive.test",
                    tokenEndpoint = "https://oauth.test/token",
                )

            assertTrue("Expected Success, got $syncResult", syncResult is CloudSyncBackendResult.Success)
            assertEquals("tok-refreshed", config.googleDriveAccessToken)
            assertEquals("PATCH", uploadMethod)
            assertEquals("/upload/drive/v3/files/own-id", uploadPath)
            assertEquals(1, bridge.restoredPayloads.size)
            assertArrayEquals(peerPayload, bridge.restoredPayloads.single())
        }

    @Test
    fun googleDriveRefreshesOnHttp401AndRetriesSync() =
        runBlocking {
            val ownFilename = GoogleDrivePkceSyncService.seriesDeltaFilename(0L, "library", "phone-1")
            var refreshCalls = 0
            var listCalls = 0
            val seenAuthHeaders = mutableListOf<String?>()

            val okHttp =
                fakeOkHttpClient { request ->
                    when {
                        request.url.encodedPath == "/token" -> {
                            refreshCalls++
                            jsonResponse(
                                request,
                                200,
                                """{"access_token":"tok-fresh","expires_in":7200}""",
                            )
                        }
                        request.method == "GET" && request.url.encodedPath == "/drive/v3/files" -> {
                            listCalls++
                            val auth = request.header("Authorization")
                            seenAuthHeaders += auth
                            if (auth == "Bearer tok-stale") {
                                emptyResponse(request, 401)
                            } else {
                                jsonResponse(request, 200, """{"files":[{"id":"own-id","name":"$ownFilename"}]}""")
                            }
                        }
                        request.url.encodedPath.startsWith("/upload/drive/v3/files") ->
                            jsonResponse(request, 200, """{"id":"own-id","name":"$ownFilename"}""")
                        else -> emptyResponse(request, 404)
                    }
                }

            val now = 1_700_000_000_000L
            val config =
                InMemoryCloudSyncConfigStore(
                    syncDeviceId = "phone-1",
                    googleDriveClientId = "client-123",
                    googleDriveAccessToken = "tok-stale",
                    googleDriveRefreshToken = "ref-1",
                )
            val coordinator =
                createCoordinator(
                    config = config,
                    okHttpClient = okHttp,
                    bridge = FakeCloudSyncBackupBridge(localBytes = "local".toByteArray(StandardCharsets.UTF_8)),
                    clockMillis = { now },
                )

            val result =
                coordinator.syncGoogleDrive(
                    apiBaseUrl = "https://drive.test",
                    uploadBaseUrl = "https://drive.test",
                    tokenEndpoint = "https://oauth.test/token",
                )

            assertTrue("Expected Success after 401 refresh, got $result", result is CloudSyncBackendResult.Success)
            assertEquals(1, refreshCalls)
            assertEquals(2, listCalls)
            assertEquals(listOf("Bearer tok-stale", "Bearer tok-fresh"), seenAuthHeaders)
            assertEquals("tok-fresh", config.googleDriveAccessToken)
            assertEquals(now + 7_200_000L, config.googleDriveAccessTokenExpiryMs)
        }

    @Test
    fun googleDriveSkipsUnchangedPeerDeltaWatermarksAndRestoresWhenPeerChanges() =
        runBlocking {
            val ownFilename = GoogleDrivePkceSyncService.seriesDeltaFilename(0L, "library", "phone-1")
            val peerFilename = GoogleDrivePkceSyncService.seriesDeltaFilename(0L, "library", "tablet-2")
            var peerModifiedTime = "2026-05-01T10:00:00Z"
            var peerPayload = "peer-v1".toByteArray(StandardCharsets.UTF_8)
            var peerDownloads = 0

            val okHttp =
                fakeOkHttpClient { request ->
                    when {
                        request.method == "GET" && request.url.encodedPath == "/drive/v3/files" ->
                            jsonResponse(
                                request,
                                200,
                                """{"files":[{"id":"own-id","name":"$ownFilename","modifiedTime":"2026-05-01T09:00:00Z"},{"id":"peer-id","name":"$peerFilename","modifiedTime":"$peerModifiedTime"}]}""",
                            )
                        request.url.encodedPath.startsWith("/upload/drive/v3/files") ->
                            jsonResponse(request, 200, """{"id":"own-id","name":"$ownFilename"}""")
                        request.method == "GET" && request.url.encodedPath == "/drive/v3/files/peer-id" -> {
                            peerDownloads++
                            Response
                                .Builder()
                                .request(request)
                                .protocol(Protocol.HTTP_1_1)
                                .code(200)
                                .message("OK")
                                .body(peerPayload.toResponseBody("application/octet-stream".toMediaType()))
                                .build()
                        }
                        else -> emptyResponse(request, 404)
                    }
                }

            val config =
                InMemoryCloudSyncConfigStore(
                    syncDeviceId = "phone-1",
                    googleDriveClientId = "client-123",
                    googleDriveAccessToken = "tok-valid",
                )
            val bridge = FakeCloudSyncBackupBridge(localBytes = "own".toByteArray(StandardCharsets.UTF_8))
            val coordinator = createCoordinator(config, okHttp, bridge)

            val first = coordinator.syncGoogleDrive(apiBaseUrl = "https://drive.test", uploadBaseUrl = "https://drive.test")
            assertTrue(first is CloudSyncBackendResult.Success)
            assertEquals(1, peerDownloads)
            assertEquals(1, bridge.restoredPayloads.size)
            assertArrayEquals(peerPayload, bridge.restoredPayloads[0])

            val second = coordinator.syncGoogleDrive(apiBaseUrl = "https://drive.test", uploadBaseUrl = "https://drive.test")
            assertTrue(second is CloudSyncBackendResult.Success)
            assertEquals(1, peerDownloads)
            assertEquals(1, bridge.restoredPayloads.size)

            peerModifiedTime = "2026-05-02T12:00:00Z"
            peerPayload = "peer-v2".toByteArray(StandardCharsets.UTF_8)
            val third = coordinator.syncGoogleDrive(apiBaseUrl = "https://drive.test", uploadBaseUrl = "https://drive.test")
            assertTrue(third is CloudSyncBackendResult.Success)
            assertEquals(2, peerDownloads)
            assertEquals(2, bridge.restoredPayloads.size)
            assertArrayEquals(peerPayload, bridge.restoredPayloads[1])
        }

    @Test
    fun googleDriveRedirectAuthAndDisconnectClearAllStoredState() =
        runBlocking {
            val okHttp =
                fakeOkHttpClient { request ->
                    if (request.url.encodedPath == "/token") {
                        jsonResponse(
                            request,
                            200,
                            """{"access_token":"tok-redirect","refresh_token":"ref-redirect","expires_in":3600}""",
                        )
                    } else {
                        emptyResponse(request, 404)
                    }
                }

            val config =
                InMemoryCloudSyncConfigStore(
                    googleDriveClientId = "client-redirect",
                    googleDrivePeerWatermarks = mapOf("peer-id" to "series_abc_tablet.akabk|mtime:2026-05-01T00:00:00Z"),
                )
            val coordinator = createCoordinator(config, okHttp, FakeCloudSyncBackupBridge())

            val authRequest =
                coordinator.buildGoogleDriveAuthRequest(
                    clientId = "client-redirect",
                    redirectUri = CloudSyncCoordinator.DEFAULT_GOOGLE_DRIVE_REDIRECT_URI,
                    state = "st-1",
                )
            assertEquals(authRequest.codeVerifier, config.googleDrivePkceVerifier)

            val token =
                coordinator.completeGoogleDriveAuthFromRedirect(
                    authorizationCode = "code-redirect",
                    returnedState = "st-1",
                    tokenEndpoint = "https://oauth.test/token",
                )
            assertEquals("tok-redirect", token.accessToken)
            assertEquals("tok-redirect", config.googleDriveAccessToken)
            assertEquals("ref-redirect", config.googleDriveRefreshToken)
            assertEquals("", config.googleDrivePkceVerifier)
            assertTrue(config.googleDriveAccessTokenExpiryMs > 0L)

            config.googleDrivePkceVerifier = "leftover-verifier"
            coordinator.disconnectGoogleDrive()

            assertEquals("", config.googleDriveAccessToken)
            assertEquals("", config.googleDriveRefreshToken)
            assertEquals(0L, config.googleDriveAccessTokenExpiryMs)
            assertEquals("", config.googleDrivePkceVerifier)
            assertEquals("", config.googleDrivePkceRedirectUri)
            assertEquals("", config.googleDrivePkceState)
            assertTrue(config.googleDrivePeerWatermarks.isEmpty())

            val afterDisconnect = coordinator.syncGoogleDrive(apiBaseUrl = "https://drive.test", uploadBaseUrl = "https://drive.test")
            assertTrue("Expected Skipped after disconnect, got $afterDisconnect", afterDisconnect is CloudSyncBackendResult.Skipped)
        }

    @Test
    fun syncAllConfiguredAggregatesMixedBackendOutcomesInOrder() =
        runBlocking {
            val okHttp =
                fakeOkHttpClient { request ->
                    when {
                        request.url.encodedPath == "/api/sync/v2/capabilities" ->
                            jsonResponse(request, 200, """{"protocol_version":2}""")
                        request.url.encodedPath == "/api/sync/v2/merge" ->
                            Response
                                .Builder()
                                .request(request)
                                .protocol(Protocol.HTTP_1_1)
                                .code(200)
                                .message("OK")
                                .header("Content-Encoding", "gzip")
                                .header(SyncYomiV2Client.HEADER_SYNC_CURSOR, "cur-ok")
                                .body(encodeGzippedBackup(Backup()).toResponseBody("application/x-protobuf".toMediaType()))
                                .build()
                        request.method == "GET" && request.url.encodedPath.endsWith("akaread-sync.akabk") ->
                            emptyResponse(request, 304).newBuilder().header("ETag", "\"e1\"").build()
                        request.method == "PUT" && request.url.encodedPath.endsWith("akaread-sync.akabk") ->
                            emptyResponse(request, 412).newBuilder().header("ETag", "\"e2\"").build()
                        request.url.encodedPath == "/syncs/progress" ->
                            emptyResponse(request, 500)
                        else -> emptyResponse(request, 404)
                    }
                }

            val config =
                InMemoryCloudSyncConfigStore(
                    syncYomiHost = "https://sync.example.com",
                    syncYomiApiKey = "k",
                    webDavUrl = "https://dav.example.com",
                    webDavLastEtag = "\"e1\"",
                    koSyncServerUrl = "https://kosync.example.com",
                    koSyncUsername = "u",
                    koSyncPasswordHash = KoSyncClient.hashPassword("p"),
                )
            val koSyncClient = KoSyncClient(okHttp)
            koSyncClient.retryQueue.enqueue(
                KoSyncProgress(document = "doc-1", progress = "p1", percentage = 0.2, device = "d"),
            )
            val coordinator = createCoordinator(config, okHttp, FakeCloudSyncBackupBridge(), koSyncClient = koSyncClient)

            val report = coordinator.syncAllConfigured()

            assertEquals(1, report.succeededCount)
            assertEquals(1, report.conflictCount)
            assertEquals(1, report.failedCount)
            assertEquals(1, report.skippedCount)
            assertTrue(report.hasErrors)
            assertTrue(report.results[0] is CloudSyncBackendResult.Success)
            assertTrue(report.results[1] is CloudSyncBackendResult.Conflict)
            assertTrue(report.results[2] is CloudSyncBackendResult.Failure)
            assertTrue(report.results[3] is CloudSyncBackendResult.Skipped)
        }

    private fun createCoordinator(
        config: CloudSyncConfigStore,
        okHttpClient: OkHttpClient,
        bridge: CloudSyncBackupBridge,
        koSyncClient: KoSyncClient = KoSyncClient(okHttpClient),
        readingListManager: ReadingListManager? = null,
        koSyncProgressStore: KoSyncProgressStore? = null,
        readingListRelinkCatalogProvider: (suspend () -> Pair<List<LibrarySeriesRef>, List<LibraryChapterRef>>)? = null,
        clockMillis: () -> Long = { 1_700_000_000_000L },
    ): CloudSyncCoordinator =
        CloudSyncCoordinator(
            configStore = config,
            syncYomiV2Client = SyncYomiV2Client(okHttpClient),
            webDavSyncService = WebDavSyncService(okHttpClient),
            koSyncClient = koSyncClient,
            googleDriveSyncService = GoogleDrivePkceSyncService(okHttpClient),
            backupBridge = bridge,
            readingListManager = readingListManager,
            koSyncProgressStore = koSyncProgressStore,
            readingListRelinkCatalogProvider = readingListRelinkCatalogProvider,
            clockMillis = clockMillis,
        )

    private fun encodeGzippedBackup(backup: Backup): ByteArray {
        val buf = Buffer()
        GzipSink(buf).buffer().use { gz ->
            val writer = BackupWriter(gz, BackupProtoBuf)
            backup.backupManga.forEach(writer::writeEntry)
            writer.writeMetadata(backup.copy(backupManga = emptyList()))
            gz.flush()
        }
        return buf.readByteArray()
    }

    private fun decodeGzippedBackup(bytes: ByteArray): Backup =
        GzipSource(Buffer().write(bytes)).buffer().use { source ->
            val reader = BackupReader(source, BackupProtoBuf)
            val entries = mutableListOf<BackupManga>()
            while (reader.nextEntry()) {
                entries += reader.readEntry()
            }
            reader.readMetadata().copy(backupManga = entries)
        }

    private fun fakeOkHttpClient(handler: (Request) -> Response): OkHttpClient =
        OkHttpClient
            .Builder()
            .addInterceptor(Interceptor { chain -> handler(chain.request()) })
            .build()

    private fun jsonResponse(
        request: Request,
        code: Int,
        body: String,
    ): Response =
        Response
            .Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("OK")
            .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
            .build()

    private fun emptyResponse(
        request: Request,
        code: Int,
    ): Response =
        Response
            .Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("Status $code")
            .body(byteArrayOf().toResponseBody(null))
            .build()
}

private class InMemoryCloudSyncConfigStore(
    override val syncExcludeDevicePreferences: Boolean = true,
    override val syncDeviceSkipKeys: Set<String> = emptySet(),
    override var syncDeviceId: String = "",
    override val syncYomiHost: String = "",
    override val syncYomiApiKey: String = "",
    override var syncYomiCursor: String = "",
    override val webDavUrl: String = "",
    override val webDavUsername: String = "",
    override val webDavPassword: String = "",
    override val webDavRemotePath: String = WebDavConfig.DEFAULT_REMOTE_FILENAME,
    override var webDavLastEtag: String = "",
    override val googleDriveClientId: String = "",
    override var googleDriveAccessToken: String = "",
    override var googleDriveRefreshToken: String = "",
    override var googleDriveAccessTokenExpiryMs: Long = 0L,
    override var googleDrivePkceVerifier: String = "",
    override var googleDrivePkceRedirectUri: String = "",
    override var googleDrivePkceState: String = "",
    override var googleDrivePeerWatermarks: Map<String, String> = emptyMap(),
    override var readingListSyncMetadata: Map<String, String> = emptyMap(),
    override val koSyncServerUrl: String = "",
    override val koSyncUsername: String = "",
    override val koSyncPasswordHash: String = "",
    override val koSyncDeviceName: String = "",
) : CloudSyncConfigStore

private data class AppliedKoSyncUpdate(
    val chapterId: Long,
    val lastPageRead: Int,
    val pagesLeft: Int,
    val read: Boolean,
    val remoteTimestampMs: Long,
)

private class FakeKoSyncProgressStore(
    private val chapters: List<KoSyncChapterSnapshot>,
) : KoSyncProgressStore {
    val appliedUpdates = mutableListOf<AppliedKoSyncUpdate>()

    override suspend fun getRecentChapters(limit: Int): List<KoSyncChapterSnapshot> = chapters.take(limit)

    override suspend fun applyRemoteProgress(
        chapterId: Long,
        lastPageRead: Int,
        pagesLeft: Int,
        read: Boolean,
        remoteTimestampMs: Long,
    ) {
        appliedUpdates += AppliedKoSyncUpdate(chapterId, lastPageRead, pagesLeft, read, remoteTimestampMs)
    }
}

private class FakeCloudSyncBackupBridge(
    private val localBytes: ByteArray = byteArrayOf(),
    private val restoreResult: Boolean = true,
) : CloudSyncBackupBridge {
    var createCalls: Int = 0
        private set

    val restoredPayloads = mutableListOf<ByteArray>()

    override suspend fun createLocalBackupBytes(
        excludeDeviceSpecificPrefs: Boolean,
        extraSkipKeys: Set<String>,
    ): ByteArray {
        createCalls++
        return localBytes
    }

    override suspend fun restoreBackupBytes(
        bytes: ByteArray,
        excludeDeviceSpecificPrefs: Boolean,
        extraSkipKeys: Set<String>,
    ): Boolean {
        restoredPayloads += bytes
        return restoreResult
    }
}
