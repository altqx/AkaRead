package app.akaread.data.sync

import app.akaread.core.preferences.StoragePreferences
import app.akaread.data.backup.BackupConst
import app.akaread.data.backup.BackupCrypto
import app.akaread.data.backup.BackupDecryptionException
import app.akaread.data.backup.BackupPassphraseRequiredException
import app.akaread.data.backup.BackupReader
import app.akaread.data.backup.BackupWriter
import app.akaread.data.backup.models.Backup
import app.akaread.data.backup.models.BackupCategory
import app.akaread.data.backup.models.BackupExtensionItem
import app.akaread.data.backup.models.BackupManga
import app.akaread.data.backup.models.BackupPreference
import app.akaread.data.backup.models.BackupProtoBuf
import app.akaread.data.backup.models.BooleanPreferenceValue
import app.akaread.data.backup.models.IntPreferenceValue
import app.akaread.data.backup.models.StringPreferenceValue
import app.akaread.data.backup.openBackupWriteSink
import app.akaread.data.preference.PreferenceKeys
import app.akaread.util.BackupUtil
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToByteArray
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
import okio.sink
import okio.source
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom

class SyncAndBackupCryptoTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun backupCryptoRoundtripWrongPassphraseTamperDetectionAndPlaintextPassthrough() {
        val plaintext = "akaread-backup-payload".repeat(128).toByteArray()
        val passphrase = "correct horse battery staple".toCharArray()

        val encrypted = BackupCrypto.encrypt(plaintext, passphrase)
        assertTrue(BackupCrypto.isEncrypted(encrypted))
        assertArrayEquals(BackupCrypto.MAGIC_HEADER, encrypted.copyOfRange(0, BackupCrypto.MAGIC_HEADER.size))
        assertArrayEquals(plaintext, BackupCrypto.decrypt(encrypted, passphrase))

        assertThrows(BackupDecryptionException::class.java) {
            BackupCrypto.decrypt(encrypted, "wrong passphrase".toCharArray())
        }
        assertThrows(BackupPassphraseRequiredException::class.java) {
            BackupCrypto.decrypt(encrypted, charArrayOf())
        }

        val tamperedCiphertext = encrypted.copyOf().apply { this[lastIndex] = (this[lastIndex].toInt() xor 0x01).toByte() }
        assertThrows(BackupDecryptionException::class.java) {
            BackupCrypto.decrypt(tamperedCiphertext, passphrase)
        }
        val tamperedSalt = encrypted.copyOf().apply { this[BackupCrypto.MAGIC_HEADER.size] = (this[BackupCrypto.MAGIC_HEADER.size].toInt() xor 0xFF).toByte() }
        assertThrows(BackupDecryptionException::class.java) {
            BackupCrypto.decrypt(tamperedSalt, passphrase)
        }

        val sampleBackup =
            Backup(
                backupManga = listOf(BackupManga(source = 1L, url = "/series/1", title = "Series One")),
                backupCategories = listOf(BackupCategory(name = "Reading", order = 0, id = 1L)),
            )

        val encryptedStreamBuffer = Buffer()
        openBackupWriteSink(encryptedStreamBuffer, passphrase).use { sink ->
            val writer = BackupWriter(sink, BackupProtoBuf)
            sampleBackup.backupManga.forEach(writer::writeEntry)
            writer.writeMetadata(sampleBackup.copy(backupManga = emptyList()))
        }
        val encryptedStreamBytes = encryptedStreamBuffer.readByteArray()
        assertTrue(BackupCrypto.isEncrypted(encryptedStreamBytes))
        assertThrows(BackupPassphraseRequiredException::class.java) {
            BackupUtil.openBackupSource(Buffer().write(encryptedStreamBytes), passphrase = null) { "json" }
        }
        BackupUtil.openBackupSource(Buffer().write(encryptedStreamBytes), passphrase = passphrase) { "json" }.use { plain ->
            val reader = BackupReader(plain, BackupProtoBuf)
            val entries = mutableListOf<BackupManga>()
            while (reader.nextEntry()) entries += reader.readEntry()
            assertEquals(sampleBackup.backupManga, entries)
            assertEquals(sampleBackup.copy(backupManga = emptyList()), reader.readMetadata())
        }

        val unencryptedStreamBuffer = Buffer()
        openBackupWriteSink(unencryptedStreamBuffer, passphrase = null).use { sink ->
            val writer = BackupWriter(sink, BackupProtoBuf)
            sampleBackup.backupManga.forEach(writer::writeEntry)
            writer.writeMetadata(sampleBackup.copy(backupManga = emptyList()))
        }
        val unencryptedStreamBytes = unencryptedStreamBuffer.readByteArray()
        assertFalse(BackupCrypto.isEncrypted(unencryptedStreamBytes))
        BackupUtil.openBackupSource(Buffer().write(unencryptedStreamBytes), passphrase = null) { "json" }.use { plain ->
            val reader = BackupReader(plain, BackupProtoBuf)
            assertTrue(reader.nextEntry())
            assertEquals(sampleBackup.backupManga.single(), reader.readEntry())
            assertEquals(sampleBackup.copy(backupManga = emptyList()), reader.readMetadata())
        }
    }

    @Test
    fun koSyncPartialMd5MatchesExponentialOffsetSpecAndRetryQueueEvictsFifoAt200() {
        val small = ByteArray(600) { (it * 7).toByte() }
        val expectedSmall = MessageDigest.getInstance("MD5").digest(small).joinToString("") { "%02x".format(it) }
        assertEquals(expectedSmall, KoSyncClient.partialMd5(small))

        val multiMb = ByteArray(2 * 1024 * 1024) { ((it * 31) and 0xFF).toByte() }
        val expectedMultiMbMd5 = MessageDigest.getInstance("MD5")
        val expectedOffsets = listOf(0, 1024, 4096, 16384, 65536, 262144, 1048576)
        expectedOffsets.forEach { offset ->
            expectedMultiMbMd5.update(multiMb, offset, 1024)
        }
        val expectedMultiMbHex = expectedMultiMbMd5.digest().joinToString("") { "%02x".format(it) }
        assertEquals(expectedMultiMbHex, KoSyncClient.partialMd5(multiMb))

        val archiveFile = File(tempFolder.root, "sample.cbz").apply { writeBytes(multiMb) }
        assertEquals(expectedMultiMbHex, KoSyncClient.partialMd5(archiveFile))

        val mutatedBetweenSamples = multiMb.copyOf().apply { this[3000] = (this[3000].toInt() xor 0xFF).toByte() }
        assertEquals(expectedMultiMbHex, KoSyncClient.partialMd5(mutatedBetweenSamples))
        val mutatedAtSampledOffset = multiMb.copyOf().apply { this[1048576] = (this[1048576].toInt() xor 0xFF).toByte() }
        assertNotEquals(expectedMultiMbHex, KoSyncClient.partialMd5(mutatedAtSampledOffset))

        val queue = KoSyncRetryQueue()
        repeat(205) { idx ->
            queue.enqueue(
                KoSyncProgress(
                    document = "doc-$idx",
                    progress = "page-$idx",
                    percentage = idx / 205.0,
                    device = "tablet",
                ),
            )
        }
        assertEquals(KoSyncRetryQueue.MAX_ENTRIES, queue.size())
        val snapshot = queue.snapshot()
        assertEquals("doc-5", snapshot.first().document)
        assertEquals("doc-204", snapshot.last().document)

        val delivered = queue.drain { it.document.removePrefix("doc-").toInt() % 2 == 0 }
        assertEquals(100, delivered)
        assertEquals(100, queue.size())
        assertEquals("doc-5", queue.snapshot().first().document)
    }

    @Test
    fun koSyncRetryQueueCoalescesByDocumentAndStopsDrainOnFirstTransportFailure() {
        val queue = KoSyncRetryQueue(maxEntries = 10)
        repeat(100) { idx ->
            queue.enqueue(
                KoSyncProgress(
                    document = "same-doc",
                    progress = "p-$idx",
                    percentage = idx / 100.0,
                    device = "tablet",
                    timestamp = 1000L + idx,
                ),
            )
        }
        assertEquals(1, queue.size())
        assertEquals("p-99", queue.snapshot().single().progress)

        queue.enqueue(KoSyncProgress(document = "doc-b", progress = "b-1", percentage = 0.2, device = "tablet"))
        queue.enqueue(KoSyncProgress(document = "doc-c", progress = "c-1", percentage = 0.3, device = "tablet"))

        val attempted = mutableListOf<String>()
        val delivered =
            queue.drain { entry ->
                attempted += entry.document
                if (entry.document == "same-doc") {
                    queue.enqueue(KoSyncProgress(document = "doc-b", progress = "b-newer", percentage = 0.9, device = "tablet"))
                    true
                } else {
                    throw java.net.SocketTimeoutException("unreachable")
                }
            }
        assertEquals(1, delivered)
        assertEquals(listOf("same-doc", "doc-b"), attempted)
        assertEquals(listOf("doc-c", "doc-b"), queue.snapshot().map { it.document })
        assertEquals("b-newer", queue.snapshot().last().progress)

        val blackhole = java.net.ServerSocket(0, 8, java.net.InetAddress.getLoopbackAddress())
        val serverAttempts = java.util.concurrent.atomic.AtomicInteger(0)
        val held = mutableListOf<java.net.Socket>()
        val acceptThread =
            Thread {
                while (!blackhole.isClosed) {
                    val s =
                        try {
                            blackhole.accept()
                        } catch (_: Exception) {
                            break
                        }
                    serverAttempts.incrementAndGet()
                    synchronized(held) { held.add(s) }
                }
            }.apply { isDaemon = true; start() }
        val timeoutClient =
            okhttp3.OkHttpClient
                .Builder()
                .readTimeout(120, java.util.concurrent.TimeUnit.MILLISECONDS)
                .connectTimeout(120, java.util.concurrent.TimeUnit.MILLISECONDS)
                .build()
        try {
            val koSync = KoSyncClient(timeoutClient)
            repeat(10) { idx ->
                koSync.retryQueue.enqueue(
                    KoSyncProgress(document = "queued-$idx", progress = "p-1", percentage = 0.1, device = "tablet"),
                )
            }
            val synced = koSync.drainRetryQueue("http://127.0.0.1:${blackhole.localPort}", "u", "h")
            assertEquals(0, synced)
            assertEquals(1, serverAttempts.get())
            assertEquals(10, koSync.retryQueue.size())
        } finally {
            try {
                blackhole.close()
            } catch (_: Exception) {
            }
            synchronized(held) {
                held.forEach {
                    try {
                        it.close()
                    } catch (_: Exception) {
                    }
                }
            }
            timeoutClient.dispatcher.executorService.shutdown()
            acceptThread.join(1_000)
        }
    }

    @Test
    fun syncYomiV2CursorTombstonesRedirectRejectionQrPairingAndExtensionItemsRoundtrip() {
        val capturedRequests = mutableListOf<Request>()
        var capturedMergeBody: ByteArray = byteArrayOf()
        val serverBackup =
            Backup(
                backupManga = listOf(BackupManga(source = 7L, url = "/m/7", title = "Synced")),
                items =
                    listOf(
                        BackupExtensionItem(
                            namespace = BackupExtensionItem.NAMESPACE_NOTE,
                            key = "7:/m/7",
                            updatedAtMs = 1000L,
                            payload = """{"sourceId":7,"mangaUrl":"/m/7","body":"great arc","updatedAtMs":1000}""".toByteArray(),
                        ),
                    ),
            )

        val fakeClient =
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
                        val rawBuf = Buffer()
                        request.body!!.writeTo(rawBuf)
                        capturedMergeBody = rawBuf.readByteArray()
                        val responseGzip = Buffer()
                        GzipSink(responseGzip).buffer().use {
                            it.write(BackupProtoBuf.encodeToByteArray(Backup.serializer(), serverBackup))
                        }
                        Response
                            .Builder()
                            .request(request)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .header("Content-Encoding", "gzip")
                            .header(SyncYomiV2Client.HEADER_SYNC_CURSOR, "cur-3")
                            .body(responseGzip.readByteArray().toResponseBody("application/x-protobuf".toMediaType()))
                            .build()
                    }
                    else ->
                        Response
                            .Builder()
                            .request(request)
                            .protocol(Protocol.HTTP_1_1)
                            .code(302)
                            .message("Found")
                            .header("Location", "https://evil.example.com/steal")
                            .body(byteArrayOf().toResponseBody(null))
                            .build()
                }
            }

        val client = SyncYomiV2Client(fakeClient)
        val caps = client.probeCapabilities("https://sync.example.com", "secret-key")
        assertEquals(2, caps.protocolVersion)
        assertTrue(caps.supportsChunkedMerge)
        assertEquals("secret-key", capturedRequests.last().header(SyncYomiV2Client.HEADER_API_KEY))

        val deletionResult =
            client.pushDeletions(
                host = "https://sync.example.com",
                apiKey = "secret-key",
                deletions = listOf(SyncDeletion("series", "7:/m/old", 999L, "phone-1")),
                cursor = "cur-1",
            )
        assertEquals(1, deletionResult.accepted)
        assertEquals("cur-2", deletionResult.cursor)
        assertEquals("cur-1", capturedRequests.last().header(SyncYomiV2Client.HEADER_SYNC_CURSOR))

        val note = SyncNoteRecord(7L, "/m/7", "remember chapter 42", 2000L)
        val bookmark = SyncPageBookmarkRecord(7L, "/m/7", "/ch/42", 12, "panel", 2001L)
        val readingList = SyncReadingListRecord("list-1", "Favorites", listOf("7:/m/7"), 2002L)
        val outgoingBackup =
            Backup(
                backupManga = listOf(BackupManga(source = 7L, url = "/m/7", title = "Local")),
                items =
                    listOf(
                        client.encodeNoteItem(note),
                        client.encodePageBookmarkItem(bookmark),
                        client.encodeReadingListItem(readingList),
                    ),
            )
        val mergeResult = client.merge("https://sync.example.com", "secret-key", outgoingBackup, cursor = "cur-2")
        assertEquals("cur-3", mergeResult.cursor)
        assertEquals("cur-2", capturedRequests.last().header(SyncYomiV2Client.HEADER_SYNC_CURSOR))
        assertEquals("gzip", capturedRequests.last().header("Content-Encoding"))
        assertEquals(-1L, capturedRequests.last().body!!.contentLength())

        val decompressedRequest = GzipSource(Buffer().write(capturedMergeBody)).buffer().use { it.readByteArray() }
        val decodedRequestBackup = BackupProtoBuf.decodeFromByteArray<Backup>(decompressedRequest)
        assertEquals(listOf(note), client.decodeNotes(decodedRequestBackup.items))
        assertEquals(listOf(bookmark), client.decodePageBookmarks(decodedRequestBackup.items))
        assertEquals(listOf(readingList), client.decodeReadingLists(decodedRequestBackup.items))
        assertEquals(1, client.decodeNotes(mergeResult.backup.items).size)

        val redirectClient =
            SyncYomiV2Client(
                fakeOkHttpClient { request ->
                    Response
                        .Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(307)
                        .message("Temporary Redirect")
                        .header("Location", "https://attacker.example.com")
                        .body(byteArrayOf().toResponseBody(null))
                        .build()
                },
            )
        val redirectErr =
            assertThrows(SyncRedirectRejectedException::class.java) {
                redirectClient.probeCapabilities("https://sync.example.com", "secret-key")
            }
        assertEquals(307, redirectErr.statusCode)

        val pairing = SyncPairingInfo("https://sync.example.com", "api-123", protocolVersion = 2, deviceName = "Boox Tab")
        val akaUri = SyncYomiV2Client.buildPairingUri(pairing, SyncYomiV2Client.SCHEME_AKAREAD)
        assertTrue(akaUri.startsWith("akaread-sync://pair?"))
        assertEquals(pairing, SyncYomiV2Client.parsePairingUri(akaUri))

        val syUri = SyncYomiV2Client.buildPairingUri(pairing, SyncYomiV2Client.SCHEME_SYNCYOMI)
        assertTrue(syUri.startsWith("syncyomi://pair?"))
        assertEquals(pairing, SyncYomiV2Client.parsePairingUri(syUri))

        assertThrows(IllegalArgumentException::class.java) {
            SyncYomiV2Client.parsePairingUri("https://sync.example.com?key=abc")
        }
    }

    @Test
    fun webDavEtagLockingGoogleDrivePkceS256AndPerDeviceSkipListWork() {
        val seenHeaders = mutableListOf<Pair<String?, String?>>()
        var uploadAttempt = 0
        val webDav =
            WebDavSyncService(
                fakeOkHttpClient { request ->
                    seenHeaders += request.header("If-None-Match") to request.header("If-Match")
                    uploadAttempt++
                    when (uploadAttempt) {
                        1 ->
                            Response
                                .Builder()
                                .request(request)
                                .protocol(Protocol.HTTP_1_1)
                                .code(201)
                                .message("Created")
                                .header("ETag", "\"etag-1\"")
                                .body(byteArrayOf().toResponseBody(null))
                                .build()
                        else ->
                            Response
                                .Builder()
                                .request(request)
                                .protocol(Protocol.HTTP_1_1)
                                .code(412)
                                .message("Precondition Failed")
                                .header("ETag", "\"etag-2\"")
                                .body(byteArrayOf().toResponseBody(null))
                                .build()
                    }
                },
            )
        val config = WebDavConfig("https://dav.example.com/remote.php/dav/files/u", "u", "p")
        val first = webDav.upload(config, byteArrayOf(1, 2, 3), expectedEtag = null)
        assertEquals(WebDavUploadResult.Success("\"etag-1\""), first)
        assertEquals("*" to null, seenHeaders[0])

        val conflict = webDav.upload(config, byteArrayOf(4, 5, 6), expectedEtag = "\"etag-1\"")
        assertEquals(WebDavUploadResult.Conflict("\"etag-2\"", 412), conflict)
        assertEquals(null to "\"etag-1\"", seenHeaders[1])

        val webDav304 =
            WebDavSyncService(
                fakeOkHttpClient { request ->
                    Response
                        .Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(304)
                        .message("Not Modified")
                        .header("ETag", "\"etag-2\"")
                        .body(byteArrayOf().toResponseBody(null))
                        .build()
                },
            )
        assertEquals(
            WebDavFetchResult.NotModified("\"etag-2\""),
            webDav304.fetch(config, ifNoneMatch = "\"etag-2\""),
        )

        var seenDriveUploadUrl: String? = null
        var seenDriveContentType: String? = null
        val driveService =
            GoogleDrivePkceSyncService(
                fakeOkHttpClient { request ->
                    seenDriveUploadUrl = request.url.toString()
                    seenDriveContentType = request.body?.contentType()?.toString()
                    jsonResponse(request, 200, """{"id":"file-1","name":"series_test_dev.akabk"}""")
                },
            )
        val createdEntry =
            driveService.uploadSeriesDelta(
                accessToken = "tok",
                filename = "series_test_dev.akabk",
                payload = byteArrayOf(1, 2, 3),
                uploadBaseUrl = "https://drive.test",
            )
        assertEquals("file-1", createdEntry.id)
        assertTrue(seenDriveUploadUrl!!.contains("uploadType=multipart"))
        assertTrue(seenDriveContentType!!.startsWith("multipart/related"))

        val verifier = GoogleDrivePkceSyncService.generateCodeVerifier(SecureRandom.getInstance("SHA1PRNG").apply { setSeed(42L) })
        assertTrue(verifier.length in 43..128)
        assertFalse(verifier.contains('='))
        val challenge = GoogleDrivePkceSyncService.deriveCodeChallenge(verifier)
        assertEquals(43, challenge.length)
        assertFalse(challenge.contains('='))

        val authUrl =
            GoogleDrivePkceSyncService.buildAuthorizationUrl(
                clientId = "client-id",
                redirectUri = "app.akaread:/oauth2redirect",
                codeChallenge = challenge,
                state = "state-1",
            )
        assertTrue(authUrl.contains("code_challenge_method=S256"))
        assertTrue(authUrl.contains("drive.file"))

        val phoneDelta = GoogleDrivePkceSyncService.seriesDeltaFilename(101L, "/manga/one-piece", "Pixel 9 Pro")
        val tabletDelta = GoogleDrivePkceSyncService.seriesDeltaFilename(101L, "/manga/one-piece", "Boox Tab C")
        val otherSeriesDelta = GoogleDrivePkceSyncService.seriesDeltaFilename(101L, "/manga/berserk", "Pixel 9 Pro")
        assertNotEquals(phoneDelta, tabletDelta)
        assertNotEquals(phoneDelta, otherSeriesDelta)
        assertTrue(phoneDelta.endsWith(".akabk"))
        val parsedDelta = GoogleDrivePkceSyncService.parseSeriesDeltaFilename(phoneDelta)
        assertNotNull(parsedDelta)
        assertEquals("Pixel_9_Pro", parsedDelta!!.deviceId)

        val prefs =
            listOf(
                BackupPreference(PreferenceKeys.portraitColumns, IntPreferenceValue(4)),
                BackupPreference(PreferenceKeys.webgpuEinkPreset, IntPreferenceValue(2)),
                BackupPreference(PreferenceKeys.flashOnPageChange, BooleanPreferenceValue(true)),
                BackupPreference(StoragePreferences.KEY_BACKUPS_DIRECTORY, StringPreferenceValue("content://backups")),
                BackupPreference(PreferenceKeys.browseSearchHistory, StringPreferenceValue("secret")),
                BackupPreference(PreferenceKeys.syncYomiApiKey, StringPreferenceValue("token")),
                BackupPreference(PreferenceKeys.dohProvider, IntPreferenceValue(1)),
                BackupPreference(PreferenceKeys.autoUpdateMetadata, BooleanPreferenceValue(true)),
            )
        val exportedForSync = SyncDeviceSkipList.filterForSyncExport(prefs, includePrivate = false)
        assertEquals(
            setOf(PreferenceKeys.dohProvider, PreferenceKeys.autoUpdateMetadata),
            exportedForSync.map { it.key }.toSet(),
        )
        assertFalse(BackupConst.isAppPreference(StoragePreferences.KEY_BACKUPS_DIRECTORY))
        assertTrue(BackupConst.isPrivatePreference(PreferenceKeys.syncYomiApiKey))
        assertTrue(BackupConst.isPrivatePreference(PreferenceKeys.backupEncryptionPassphrase))

        val importedForSync = SyncDeviceSkipList.filterForSyncImport(prefs, extraExcludedKeys = setOf(PreferenceKeys.dohProvider))
        assertEquals(setOf(PreferenceKeys.autoUpdateMetadata), importedForSync.map { it.key }.toSet())
    }

    @Test
    fun syncYomiV2StreamingMergeRoundtripsGzipPlainAndEmptyAndSurvives128mHeap() {
        val sampleBackup =
            Backup(
                backupManga =
                    List(20) { i ->
                        BackupManga(
                            source = (i % 3 + 1).toLong(),
                            url = "/stream/$i",
                            title = "Streamed $i",
                        )
                    },
                backupCategories = listOf(BackupCategory(name = "Action", order = 0, id = 1L)),
                items =
                    listOf(
                        BackupExtensionItem(
                            namespace = BackupExtensionItem.NAMESPACE_NOTE,
                            key = "1:/stream/0",
                            updatedAtMs = 5000L,
                            payload = """{"sourceId":1,"mangaUrl":"/stream/0","body":"ok","updatedAtMs":5000}""".toByteArray(),
                        ),
                    ),
            )

        var firstWriteBytes = byteArrayOf()
        var secondWriteBytes = byteArrayOf()
        var mode = "gzip"
        val client =
            SyncYomiV2Client(
                fakeOkHttpClient { request ->
                    val b1 = Buffer()
                    request.body!!.writeTo(b1)
                    firstWriteBytes = b1.readByteArray()
                    val b2 = Buffer()
                    request.body!!.writeTo(b2)
                    secondWriteBytes = b2.readByteArray()

                    when (mode) {
                        "gzip" -> {
                            val gz = Buffer()
                            GzipSink(gz).buffer().use { sink ->
                                val w = BackupWriter(sink, BackupProtoBuf)
                                sampleBackup.backupManga.forEach(w::writeEntry)
                                w.writeMetadata(sampleBackup.copy(backupManga = emptyList()))
                            }
                            Response
                                .Builder()
                                .request(request)
                                .protocol(Protocol.HTTP_1_1)
                                .code(200)
                                .message("OK")
                                .header("Content-Encoding", "gzip")
                                .body(gz.readByteArray().toResponseBody("application/x-protobuf".toMediaType()))
                                .build()
                        }
                        "plain" -> {
                            val raw = Buffer()
                            val w = BackupWriter(raw, BackupProtoBuf)
                            sampleBackup.backupManga.forEach(w::writeEntry)
                            w.writeMetadata(sampleBackup.copy(backupManga = emptyList()))
                            Response
                                .Builder()
                                .request(request)
                                .protocol(Protocol.HTTP_1_1)
                                .code(200)
                                .message("OK")
                                .body(raw.readByteArray().toResponseBody("application/x-protobuf".toMediaType()))
                                .build()
                        }
                        else ->
                            Response
                                .Builder()
                                .request(request)
                                .protocol(Protocol.HTTP_1_1)
                                .code(200)
                                .message("OK")
                                .body(byteArrayOf().toResponseBody("application/x-protobuf".toMediaType()))
                                .build()
                    }
                },
            )

        val gzipResult = client.merge("https://sync.example.com", "key", sampleBackup)
        assertEquals(sampleBackup, gzipResult.backup)
        assertArrayEquals(
            GzipSource(Buffer().write(firstWriteBytes)).buffer().use { it.readByteArray() },
            GzipSource(Buffer().write(secondWriteBytes)).buffer().use { it.readByteArray() },
        )

        mode = "plain"
        assertEquals(sampleBackup, client.merge("https://sync.example.com", "key", sampleBackup).backup)

        mode = "empty"
        assertEquals(Backup(), client.merge("https://sync.example.com", "key", sampleBackup).backup)

        val javaBin = File(System.getProperty("java.home"), "bin/java").absolutePath
        val proc =
            ProcessBuilder(
                javaBin,
                "-Xmx128m",
                "-cp",
                System.getProperty("java.class.path"),
                SyncYomiLowHeapProbe::class.java.name,
                tempFolder.root.absolutePath,
            ).redirectErrorStream(true)
                .start()
        val output = proc.inputStream.bufferedReader().readText()
        assertTrue("Expected -Xmx128m child process to finish", proc.waitFor(60, java.util.concurrent.TimeUnit.SECONDS))
        assertEquals("Expected -Xmx128m streaming merge to succeed, output:\n$output", 0, proc.exitValue())
        assertTrue("Expected 5000 merged series in output:\n$output", output.contains("MERGED=5000"))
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
}

internal object SyncYomiLowHeapProbe {
    @JvmStatic
    fun main(args: Array<String>) {
        val dir = File(args[0])
        val responseFile = File(dir, "probe-response.pb.gz")
        val uploadFile = File(dir, "probe-upload.pb.gz")
        val baseDesc = "A".repeat(9000)
        val manga =
            List(5000) { i ->
                BackupManga(
                    source = (i % 10 + 1).toLong(),
                    url = "/s/$i",
                    title = "Series $i",
                    description = "$baseDesc#$i",
                )
            }
        val backup = Backup(backupManga = manga)
        responseFile.sink().buffer().use { raw ->
            GzipSink(raw).buffer().use { gz ->
                val writer = BackupWriter(gz, BackupProtoBuf)
                backup.backupManga.forEach(writer::writeEntry)
                writer.writeMetadata(backup.copy(backupManga = emptyList()))
            }
        }
        val client =
            SyncYomiV2Client(
                OkHttpClient
                    .Builder()
                    .addInterceptor { chain ->
                        val req = chain.request()
                        uploadFile.sink().buffer().use { s -> req.body!!.writeTo(s) }
                        Response
                            .Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .header("Content-Encoding", "gzip")
                            .body(
                                object : okhttp3.ResponseBody() {
                                    override fun contentType() = "application/x-protobuf".toMediaType()
                                    override fun contentLength() = responseFile.length()
                                    override fun source() = responseFile.source().buffer()
                                },
                            ).build()
                    }.build(),
            )
        val merged = client.merge("https://sync.example.com", "key", backup)
        println("MERGED=${merged.backup.backupManga.size}")
    }
}
