package app.akaread.data.sync

import android.content.Context
import android.net.Uri
import app.akaread.data.backup.BackupConst
import app.akaread.data.backup.BackupCreator
import app.akaread.data.backup.BackupNotifier
import app.akaread.data.backup.BackupReader
import app.akaread.data.backup.BackupRestorer
import app.akaread.data.backup.BackupWriter
import app.akaread.data.backup.models.Backup
import app.akaread.data.backup.models.BackupManga
import app.akaread.data.backup.models.BackupProtoBuf
import app.akaread.data.bookmark.PageBookmarkManager
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.readinglist.CblReadingList
import app.akaread.data.readinglist.ReadingListManager
import app.akaread.di.AppGraph
import app.akaread.util.system.localeContext
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.protobuf.ProtoBuf
import okio.Buffer
import okio.GzipSink
import okio.GzipSource
import okio.buffer
import java.io.File
import java.util.UUID

enum class CloudSyncBackend {
    SYNC_YOMI,
    WEB_DAV,
    KO_SYNC,
    GOOGLE_DRIVE,
}

sealed interface CloudSyncBackendResult {
    val backend: CloudSyncBackend

    data class Skipped(
        override val backend: CloudSyncBackend,
        val reason: String,
    ) : CloudSyncBackendResult

    data class Success(
        override val backend: CloudSyncBackend,
        val detail: String = "",
    ) : CloudSyncBackendResult

    data class Conflict(
        override val backend: CloudSyncBackend,
        val detail: String,
    ) : CloudSyncBackendResult

    data class Failure(
        override val backend: CloudSyncBackend,
        val error: String,
    ) : CloudSyncBackendResult
}

data class CloudSyncReport(
    val results: List<CloudSyncBackendResult>,
) {
    val succeededCount: Int
        get() = results.count { it is CloudSyncBackendResult.Success }

    val failedCount: Int
        get() = results.count { it is CloudSyncBackendResult.Failure }

    val conflictCount: Int
        get() = results.count { it is CloudSyncBackendResult.Conflict }

    val skippedCount: Int
        get() = results.count { it is CloudSyncBackendResult.Skipped }

    val hasErrors: Boolean
        get() = failedCount > 0 || conflictCount > 0
}

data class GoogleDriveAuthRequest(
    val authorizationUrl: String,
    val codeVerifier: String,
    val codeChallenge: String,
    val state: String,
)

data class GoogleDriveDeltaSyncResult(
    val uploadedFile: DriveFileEntry,
    val remoteDeltas: List<DriveFileEntry>,
    val downloadedPayloads: Map<String, ByteArray>,
)

interface CloudSyncConfigStore {
    val syncExcludeDevicePreferences: Boolean
    val syncDeviceSkipKeys: Set<String>
    var syncDeviceId: String
    val syncYomiHost: String
    val syncYomiApiKey: String
    var syncYomiCursor: String
    val webDavUrl: String
    val webDavUsername: String
    val webDavPassword: String
    val webDavRemotePath: String
    var webDavLastEtag: String
    val googleDriveClientId: String
    var googleDriveAccessToken: String
    var googleDriveRefreshToken: String
    val koSyncServerUrl: String
    val koSyncUsername: String
    val koSyncPasswordHash: String
    val koSyncDeviceName: String
}

class PreferencesCloudSyncConfigStore(
    private val preferences: PreferencesHelper,
) : CloudSyncConfigStore {
    override val syncExcludeDevicePreferences: Boolean
        get() = preferences.syncExcludeDevicePreferences().get()

    override val syncDeviceSkipKeys: Set<String>
        get() = preferences.syncDeviceSkipKeys().get()

    override var syncDeviceId: String
        get() = preferences.syncDeviceId().get()
        set(value) {
            preferences.syncDeviceId().set(value)
        }

    override val syncYomiHost: String
        get() = preferences.syncYomiHost().get()

    override val syncYomiApiKey: String
        get() = preferences.syncYomiApiKey().get()

    override var syncYomiCursor: String
        get() = preferences.syncYomiCursor().get()
        set(value) {
            preferences.syncYomiCursor().set(value)
        }

    override val webDavUrl: String
        get() = preferences.webDavUrl().get()

    override val webDavUsername: String
        get() = preferences.webDavUsername().get()

    override val webDavPassword: String
        get() = preferences.webDavPassword().get()

    override val webDavRemotePath: String
        get() = preferences.webDavRemotePath().get()

    override var webDavLastEtag: String
        get() = preferences.webDavLastEtag().get()
        set(value) {
            preferences.webDavLastEtag().set(value)
        }

    override val googleDriveClientId: String
        get() = preferences.googleDriveClientId().get()

    override var googleDriveAccessToken: String
        get() = preferences.googleDriveAccessToken().get()
        set(value) {
            preferences.googleDriveAccessToken().set(value)
        }

    override var googleDriveRefreshToken: String
        get() = preferences.googleDriveRefreshToken().get()
        set(value) {
            preferences.googleDriveRefreshToken().set(value)
        }

    override val koSyncServerUrl: String
        get() = preferences.koSyncServerUrl().get()

    override val koSyncUsername: String
        get() = preferences.koSyncUsername().get()

    override val koSyncPasswordHash: String
        get() = preferences.koSyncPasswordHash().get()

    override val koSyncDeviceName: String
        get() = preferences.koSyncDeviceName().get()
}

interface CloudSyncBackupBridge {
    suspend fun createLocalBackupBytes(
        excludeDeviceSpecificPrefs: Boolean,
        extraSkipKeys: Set<String>,
    ): ByteArray

    suspend fun restoreBackupBytes(
        bytes: ByteArray,
        excludeDeviceSpecificPrefs: Boolean,
        extraSkipKeys: Set<String>,
    ): Boolean
}

class AndroidCloudSyncBackupBridge(
    private val context: Context,
    private val backupCreator: BackupCreator,
    private val backupRestorer: BackupRestorer,
) : CloudSyncBackupBridge {
    override suspend fun createLocalBackupBytes(
        excludeDeviceSpecificPrefs: Boolean,
        extraSkipKeys: Set<String>,
    ): ByteArray {
        val tempFile = File.createTempFile("akaread_cloud_sync_out_", ".akabk", context.cacheDir)
        return try {
            backupCreator.createBackup(
                uri = Uri.fromFile(tempFile),
                flags = BackupConst.BACKUP_ALL,
                isAutoBackup = false,
                createAutomaticSubdir = false,
                passphrase = null,
                excludeDeviceSpecificPrefs = excludeDeviceSpecificPrefs,
                extraSkipKeys = extraSkipKeys,
            )
            tempFile.readBytes()
        } finally {
            tempFile.delete()
        }
    }

    override suspend fun restoreBackupBytes(
        bytes: ByteArray,
        excludeDeviceSpecificPrefs: Boolean,
        extraSkipKeys: Set<String>,
    ): Boolean {
        if (bytes.isEmpty()) return true
        val tempFile = File.createTempFile("akaread_cloud_sync_in_", ".akabk", context.cacheDir)
        return try {
            tempFile.writeBytes(bytes)
            backupRestorer.restoreBackup(
                uri = Uri.fromFile(tempFile),
                flags = BackupConst.RESTORE_ALL,
                passphrase = null,
                excludeDeviceSpecificPrefs = excludeDeviceSpecificPrefs,
                extraSkipKeys = extraSkipKeys,
            )
        } finally {
            tempFile.delete()
        }
    }
}

class CloudSyncCoordinator(
    private val configStore: CloudSyncConfigStore,
    private val syncYomiV2Client: SyncYomiV2Client,
    private val webDavSyncService: WebDavSyncService,
    private val koSyncClient: KoSyncClient,
    private val googleDriveSyncService: GoogleDrivePkceSyncService,
    private val backupBridge: CloudSyncBackupBridge,
    private val readingListManager: ReadingListManager? = null,
    internal val pageBookmarkManager: PageBookmarkManager? = null,
    private val protoBuf: ProtoBuf = BackupProtoBuf,
    private val clockMillis: () -> Long = System::currentTimeMillis,
) {
    constructor(
        preferences: PreferencesHelper,
        syncYomiV2Client: SyncYomiV2Client,
        webDavSyncService: WebDavSyncService,
        koSyncClient: KoSyncClient,
        googleDriveSyncService: GoogleDrivePkceSyncService,
        backupCreator: BackupCreator,
        backupRestorer: BackupRestorer,
        readingListManager: ReadingListManager,
        pageBookmarkManager: PageBookmarkManager,
    ) : this(
        configStore = PreferencesCloudSyncConfigStore(preferences),
        syncYomiV2Client = syncYomiV2Client,
        webDavSyncService = webDavSyncService,
        koSyncClient = koSyncClient,
        googleDriveSyncService = googleDriveSyncService,
        backupBridge = AndroidCloudSyncBackupBridge(backupCreator.context, backupCreator, backupRestorer),
        readingListManager = readingListManager,
        pageBookmarkManager = pageBookmarkManager,
    )

    suspend fun syncSyncYomi(
        pendingDeletions: List<SyncDeletion> = emptyList(),
        noteRecords: List<SyncNoteRecord> = emptyList(),
        bookmarkRecords: List<SyncPageBookmarkRecord> = emptyList(),
    ): CloudSyncBackendResult {
        val host = configStore.syncYomiHost.trim()
        val apiKey = configStore.syncYomiApiKey.trim()
        if (host.isBlank() || apiKey.isBlank()) {
            return CloudSyncBackendResult.Skipped(CloudSyncBackend.SYNC_YOMI, "Not configured")
        }

        return try {
            val capabilities = syncYomiV2Client.probeCapabilities(host, apiKey)
            var cursor = configStore.syncYomiCursor.trim().ifBlank { null }

            if (capabilities.supportsDeletions && pendingDeletions.isNotEmpty()) {
                val deletionResult = syncYomiV2Client.pushDeletions(host, apiKey, pendingDeletions, cursor)
                cursor = deletionResult.cursor?.takeIf { it.isNotBlank() } ?: cursor
            }

            val excludeDevicePrefs = configStore.syncExcludeDevicePreferences
            val extraSkipKeys = configStore.syncDeviceSkipKeys
            val localBytes = backupBridge.createLocalBackupBytes(excludeDevicePrefs, extraSkipKeys)
            val localBackup = decodeBackupBytes(localBytes)

            val outgoingBackup =
                if (capabilities.supportsExtensionItems) {
                    val now = clockMillis()
                    val encodedReadingLists =
                        readingListManager
                            ?.getLists()
                            .orEmpty()
                            .map { list ->
                                syncYomiV2Client.encodeReadingListItem(
                                    SyncReadingListRecord(
                                        id = list.id,
                                        name = list.name,
                                        seriesKeys =
                                            list.entries.map { entry ->
                                                entry.linkedMangaId?.let { "manga:$it" } ?: "${entry.series}:${entry.number}"
                                            },
                                        updatedAtMs = now,
                                    ),
                                )
                            }
                    val encodedNotes = noteRecords.map(syncYomiV2Client::encodeNoteItem)
                    val encodedBookmarks = bookmarkRecords.map(syncYomiV2Client::encodePageBookmarkItem)
                    localBackup.copy(items = localBackup.items + encodedNotes + encodedBookmarks + encodedReadingLists)
                } else {
                    localBackup
                }

            val mergeResult = syncYomiV2Client.merge(host, apiKey, outgoingBackup, cursor)

            var decodedNoteCount = 0
            var decodedBookmarkCount = 0
            if (capabilities.supportsExtensionItems && mergeResult.backup.items.isNotEmpty()) {
                decodedNoteCount = syncYomiV2Client.decodeNotes(mergeResult.backup.items).size
                decodedBookmarkCount = syncYomiV2Client.decodePageBookmarks(mergeResult.backup.items).size
                val decodedReadingLists = syncYomiV2Client.decodeReadingLists(mergeResult.backup.items)
                applyMergedReadingLists(decodedReadingLists)
            }

            val mergedBytes = encodeBackupBytes(mergeResult.backup)
            val restored = backupBridge.restoreBackupBytes(mergedBytes, excludeDevicePrefs, extraSkipKeys)
            if (!restored) {
                return CloudSyncBackendResult.Failure(CloudSyncBackend.SYNC_YOMI, "Failed to restore merged backup")
            }

            val nextCursor = mergeResult.cursor?.takeIf { it.isNotBlank() } ?: cursor
            if (nextCursor != null) {
                configStore.syncYomiCursor = nextCursor
            }

            CloudSyncBackendResult.Success(
                backend = CloudSyncBackend.SYNC_YOMI,
                detail =
                    "Merged ${mergeResult.backup.backupManga.size} series, " +
                        "$decodedNoteCount notes, $decodedBookmarkCount bookmarks (v${capabilities.protocolVersion})",
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CloudSyncBackendResult.Failure(CloudSyncBackend.SYNC_YOMI, e.message ?: e::class.java.simpleName)
        }
    }

    suspend fun syncWebDav(): CloudSyncBackendResult {
        val url = configStore.webDavUrl.trim()
        if (url.isBlank()) {
            return CloudSyncBackendResult.Skipped(CloudSyncBackend.WEB_DAV, "Not configured")
        }

        val config =
            WebDavConfig(
                baseUrl = url,
                username = configStore.webDavUsername,
                password = configStore.webDavPassword,
                remotePath = configStore.webDavRemotePath.trim().ifBlank { WebDavConfig.DEFAULT_REMOTE_FILENAME },
            )
        val excludeDevicePrefs = configStore.syncExcludeDevicePreferences
        val extraSkipKeys = configStore.syncDeviceSkipKeys
        val previousEtag = configStore.webDavLastEtag.trim().ifBlank { null }

        return try {
            var expectedEtag = previousEtag
            var downloadedRemote = false

            when (val fetchResult = webDavSyncService.fetch(config, ifNoneMatch = previousEtag)) {
                is WebDavFetchResult.Found -> {
                    if (fetchResult.bytes.isNotEmpty()) {
                        val restored = backupBridge.restoreBackupBytes(fetchResult.bytes, excludeDevicePrefs, extraSkipKeys)
                        if (!restored) {
                            return CloudSyncBackendResult.Failure(CloudSyncBackend.WEB_DAV, "Failed to restore remote backup")
                        }
                        downloadedRemote = true
                    }
                    expectedEtag = fetchResult.etag ?: expectedEtag
                }
                is WebDavFetchResult.NotModified -> {
                    expectedEtag = fetchResult.etag ?: expectedEtag
                }
                WebDavFetchResult.NotFound -> {
                    expectedEtag = null
                }
            }

            val localBytes = backupBridge.createLocalBackupBytes(excludeDevicePrefs, extraSkipKeys)
            when (val uploadResult = webDavSyncService.upload(config, localBytes, expectedEtag = expectedEtag)) {
                is WebDavUploadResult.Success -> {
                    val updatedEtag = uploadResult.etag?.takeIf { it.isNotBlank() } ?: expectedEtag
                    if (updatedEtag != null) {
                        configStore.webDavLastEtag = updatedEtag
                    }
                    CloudSyncBackendResult.Success(
                        backend = CloudSyncBackend.WEB_DAV,
                        detail = if (downloadedRemote) "Merged remote and uploaded" else "Uploaded local snapshot",
                    )
                }
                is WebDavUploadResult.Conflict -> {
                    CloudSyncBackendResult.Conflict(
                        backend = CloudSyncBackend.WEB_DAV,
                        detail = "Upload conflict (HTTP ${uploadResult.statusCode})",
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CloudSyncBackendResult.Failure(CloudSyncBackend.WEB_DAV, e.message ?: e::class.java.simpleName)
        }
    }

    suspend fun authenticateKoSync(
        serverUrl: String,
        username: String,
        password: String,
    ): Boolean =
        try {
            koSyncClient.authenticate(serverUrl.trim(), username.trim(), password)
        } catch (e: CancellationException) {
            throw e
        }

    suspend fun syncKoSyncProgress(
        documentHash: String,
        progress: String,
        percentage: Double,
    ): CloudSyncBackendResult {
        val serverUrl = configStore.koSyncServerUrl.trim()
        val username = configStore.koSyncUsername.trim()
        val passwordHash = configStore.koSyncPasswordHash.trim()
        if (serverUrl.isBlank() || username.isBlank() || passwordHash.isBlank()) {
            return CloudSyncBackendResult.Skipped(CloudSyncBackend.KO_SYNC, "Not configured")
        }

        val deviceName = configStore.koSyncDeviceName.trim().ifBlank { DEFAULT_DEVICE_NAME }
        val deviceId = ensureDeviceId()
        val payload =
            KoSyncProgress(
                document = documentHash,
                progress = progress,
                percentage = percentage.coerceIn(0.0, 1.0),
                device = deviceName,
                deviceId = deviceId,
                timestamp = clockMillis() / 1000L,
            )

        return try {
            val pushed =
                koSyncClient.pushProgress(
                    serverUrl = serverUrl,
                    username = username,
                    passwordHash = passwordHash,
                    progress = payload,
                    enqueueOnFailure = true,
                )
            if (!pushed) {
                return CloudSyncBackendResult.Failure(
                    backend = CloudSyncBackend.KO_SYNC,
                    error = "Queued for retry (${koSyncClient.retryQueue.size()} pending)",
                )
            }
            val drained = koSyncClient.drainRetryQueue(serverUrl, username, passwordHash)
            CloudSyncBackendResult.Success(
                backend = CloudSyncBackend.KO_SYNC,
                detail = if (drained > 0) "Pushed progress and drained $drained queued" else "Pushed progress",
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CloudSyncBackendResult.Failure(CloudSyncBackend.KO_SYNC, e.message ?: e::class.java.simpleName)
        }
    }

    suspend fun pullKoSyncProgress(documentHash: String): KoSyncProgress? {
        val serverUrl = configStore.koSyncServerUrl.trim()
        val username = configStore.koSyncUsername.trim()
        val passwordHash = configStore.koSyncPasswordHash.trim()
        if (serverUrl.isBlank() || username.isBlank() || passwordHash.isBlank()) {
            return null
        }
        return try {
            koSyncClient.pullProgress(serverUrl, username, passwordHash, documentHash)
        } catch (e: CancellationException) {
            throw e
        }
    }

    suspend fun drainKoSyncRetryQueue(): CloudSyncBackendResult {
        val serverUrl = configStore.koSyncServerUrl.trim()
        val username = configStore.koSyncUsername.trim()
        val passwordHash = configStore.koSyncPasswordHash.trim()
        if (serverUrl.isBlank() || username.isBlank() || passwordHash.isBlank()) {
            return CloudSyncBackendResult.Skipped(CloudSyncBackend.KO_SYNC, "Not configured")
        }
        val pendingBefore = koSyncClient.retryQueue.size()
        if (pendingBefore == 0) {
            return CloudSyncBackendResult.Success(CloudSyncBackend.KO_SYNC, "No queued progress")
        }
        return try {
            val drained = koSyncClient.drainRetryQueue(serverUrl, username, passwordHash)
            val remaining = koSyncClient.retryQueue.size()
            if (drained == 0 && remaining > 0) {
                CloudSyncBackendResult.Failure(CloudSyncBackend.KO_SYNC, "$remaining queued updates remain undelivered")
            } else {
                CloudSyncBackendResult.Success(CloudSyncBackend.KO_SYNC, "Drained $drained queued updates")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CloudSyncBackendResult.Failure(CloudSyncBackend.KO_SYNC, e.message ?: e::class.java.simpleName)
        }
    }

    fun buildGoogleDriveAuthRequest(
        clientId: String,
        redirectUri: String,
        state: String = UUID.randomUUID().toString(),
    ): GoogleDriveAuthRequest {
        val verifier = GoogleDrivePkceSyncService.generateCodeVerifier()
        val challenge = GoogleDrivePkceSyncService.deriveCodeChallenge(verifier)
        val url =
            GoogleDrivePkceSyncService.buildAuthorizationUrl(
                clientId = clientId.trim(),
                redirectUri = redirectUri.trim(),
                codeChallenge = challenge,
                state = state,
            )
        return GoogleDriveAuthRequest(
            authorizationUrl = url,
            codeVerifier = verifier,
            codeChallenge = challenge,
            state = state,
        )
    }

    suspend fun completeGoogleDriveAuth(
        clientId: String,
        redirectUri: String,
        authorizationCode: String,
        codeVerifier: String,
        tokenEndpoint: String = GoogleDrivePkceSyncService.GOOGLE_TOKEN_ENDPOINT,
    ): GoogleDriveTokenResponse =
        try {
            val tokenResponse =
                googleDriveSyncService.exchangeAuthorizationCode(
                    clientId = clientId.trim(),
                    redirectUri = redirectUri.trim(),
                    authorizationCode = authorizationCode.trim(),
                    codeVerifier = codeVerifier,
                    tokenEndpoint = tokenEndpoint,
                )
            configStore.googleDriveAccessToken = tokenResponse.accessToken
            tokenResponse.refreshToken?.takeIf { it.isNotBlank() }?.let {
                configStore.googleDriveRefreshToken = it
            }
            tokenResponse
        } catch (e: CancellationException) {
            throw e
        }

    suspend fun refreshGoogleDriveAccessToken(
        tokenEndpoint: String = GoogleDrivePkceSyncService.GOOGLE_TOKEN_ENDPOINT,
    ): GoogleDriveTokenResponse? {
        val clientId = configStore.googleDriveClientId.trim()
        val refreshToken = configStore.googleDriveRefreshToken.trim()
        if (clientId.isBlank() || refreshToken.isBlank()) {
            return null
        }
        return try {
            val response = googleDriveSyncService.refreshAccessToken(clientId, refreshToken, tokenEndpoint)
            configStore.googleDriveAccessToken = response.accessToken
            response.refreshToken?.takeIf { it.isNotBlank() }?.let {
                configStore.googleDriveRefreshToken = it
            }
            response
        } catch (e: CancellationException) {
            throw e
        }
    }

    suspend fun syncGoogleDriveDelta(
        accessToken: String,
        seriesKey: String,
        payloadBytes: ByteArray,
        apiBaseUrl: String = GoogleDrivePkceSyncService.GOOGLE_DRIVE_API_BASE,
        uploadBaseUrl: String = GoogleDrivePkceSyncService.GOOGLE_DRIVE_UPLOAD_BASE,
    ): GoogleDriveDeltaSyncResult =
        try {
            val (sourceId, mangaUrl) = parseSeriesKey(seriesKey)
            val deviceId = ensureDeviceId()
            val filename = GoogleDrivePkceSyncService.seriesDeltaFilename(sourceId, mangaUrl, deviceId)
            val localParsed = GoogleDrivePkceSyncService.parseSeriesDeltaFilename(filename)

            val remoteDeltas = googleDriveSyncService.listSeriesDeltas(accessToken, apiBaseUrl)
            val existingOwnFile = remoteDeltas.firstOrNull { it.name == filename }
            val uploaded =
                googleDriveSyncService.uploadSeriesDelta(
                    accessToken = accessToken,
                    filename = filename,
                    payload = payloadBytes,
                    existingFileId = existingOwnFile?.id,
                    uploadBaseUrl = uploadBaseUrl,
                )

            val downloaded = LinkedHashMap<String, ByteArray>()
            for (entry in remoteDeltas) {
                if (entry.id == uploaded.id || entry.name == filename) continue
                val parsed = GoogleDrivePkceSyncService.parseSeriesDeltaFilename(entry.name) ?: continue
                if (localParsed != null && parsed.seriesHash == localParsed.seriesHash) {
                    downloaded[entry.id] = googleDriveSyncService.downloadFile(accessToken, entry.id, apiBaseUrl)
                }
            }

            GoogleDriveDeltaSyncResult(
                uploadedFile = uploaded,
                remoteDeltas = remoteDeltas,
                downloadedPayloads = downloaded,
            )
        } catch (e: CancellationException) {
            throw e
        }

    suspend fun syncGoogleDrive(
        apiBaseUrl: String = GoogleDrivePkceSyncService.GOOGLE_DRIVE_API_BASE,
        uploadBaseUrl: String = GoogleDrivePkceSyncService.GOOGLE_DRIVE_UPLOAD_BASE,
        tokenEndpoint: String = GoogleDrivePkceSyncService.GOOGLE_TOKEN_ENDPOINT,
    ): CloudSyncBackendResult {
        return try {
            var accessToken = configStore.googleDriveAccessToken.trim()
            if (accessToken.isBlank()) {
                accessToken = refreshGoogleDriveAccessToken(tokenEndpoint)?.accessToken.orEmpty().trim()
            }
            if (accessToken.isBlank()) {
                return CloudSyncBackendResult.Skipped(CloudSyncBackend.GOOGLE_DRIVE, "Not configured")
            }

            val excludeDevicePrefs = configStore.syncExcludeDevicePreferences
            val extraSkipKeys = configStore.syncDeviceSkipKeys
            val localBytes = backupBridge.createLocalBackupBytes(excludeDevicePrefs, extraSkipKeys)
            val deltaResult =
                syncGoogleDriveDelta(
                    accessToken = accessToken,
                    seriesKey = LIBRARY_SNAPSHOT_SERIES_KEY,
                    payloadBytes = localBytes,
                    apiBaseUrl = apiBaseUrl,
                    uploadBaseUrl = uploadBaseUrl,
                )
            for (remotePayload in deltaResult.downloadedPayloads.values) {
                if (remotePayload.isNotEmpty()) {
                    backupBridge.restoreBackupBytes(remotePayload, excludeDevicePrefs, extraSkipKeys)
                }
            }
            CloudSyncBackendResult.Success(
                backend = CloudSyncBackend.GOOGLE_DRIVE,
                detail = "Uploaded ${deltaResult.uploadedFile.name}, pulled ${deltaResult.downloadedPayloads.size} peer deltas",
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CloudSyncBackendResult.Failure(CloudSyncBackend.GOOGLE_DRIVE, e.message ?: e::class.java.simpleName)
        }
    }

    suspend fun syncAllConfigured(context: Context? = null): CloudSyncReport {
        val results =
            listOf(
                syncSyncYomi(),
                syncWebDav(),
                drainKoSyncRetryQueue(),
                syncGoogleDrive(),
            )
        return CloudSyncReport(results)
    }

    private fun applyMergedReadingLists(records: List<SyncReadingListRecord>) {
        val manager = readingListManager ?: return
        for (record in records) {
            if (manager.getList(record.id) == null) {
                manager.saveList(
                    CblReadingList(
                        id = record.id,
                        name = record.name,
                    ),
                )
            }
        }
    }

    private fun ensureDeviceId(): String {
        val existing = configStore.syncDeviceId.trim()
        if (existing.isNotEmpty()) return existing
        val generated = "akaread-${UUID.randomUUID().toString().take(8)}"
        configStore.syncDeviceId = generated
        return generated
    }

    private fun encodeBackupBytes(backup: Backup): ByteArray {
        val buffer = Buffer()
        GzipSink(buffer).buffer().use { gzipped ->
            val writer = BackupWriter(gzipped, protoBuf)
            backup.backupManga.forEach(writer::writeEntry)
            writer.writeMetadata(backup.copy(backupManga = emptyList()))
            gzipped.flush()
        }
        return buffer.readByteArray()
    }

    private fun decodeBackupBytes(bytes: ByteArray): Backup {
        if (bytes.isEmpty()) return Backup()
        val raw = Buffer().write(bytes)
        val isGzip = bytes.size >= 2 && bytes[0] == GZIP_MAGIC_0 && bytes[1] == GZIP_MAGIC_1
        val source = if (isGzip) GzipSource(raw).buffer() else raw
        return source.use { decoded ->
            if (decoded.exhausted()) {
                Backup()
            } else {
                val reader = BackupReader(decoded, protoBuf)
                val entries = mutableListOf<BackupManga>()
                while (reader.nextEntry()) {
                    entries += reader.readEntry()
                }
                reader.readMetadata().copy(backupManga = entries)
            }
        }
    }

    private fun parseSeriesKey(seriesKey: String): Pair<Long, String> {
        val separatorIndex = seriesKey.indexOf(':')
        if (separatorIndex > 0) {
            val sourceId = seriesKey.substring(0, separatorIndex).toLongOrNull()
            if (sourceId != null) {
                return sourceId to seriesKey.substring(separatorIndex + 1)
            }
        }
        return 0L to seriesKey
    }

    companion object {
        const val DEFAULT_GOOGLE_DRIVE_REDIRECT_URI = "app.akaread:/oauth2redirect"
        private const val DEFAULT_DEVICE_NAME = "AkaRead"
        private const val LIBRARY_SNAPSHOT_SERIES_KEY = "0:library"
        private const val GZIP_MAGIC_0: Byte = 0x1f
        private const val GZIP_MAGIC_1: Byte = 0x8b.toByte()

        fun fromAppGraph(context: Context): CloudSyncCoordinator {
            val graph = AppGraph.get()
            val appContext = context.applicationContext
            return CloudSyncCoordinator(
                preferences = graph.preferencesHelper,
                syncYomiV2Client = graph.syncYomiV2Client,
                webDavSyncService = graph.webDavSyncService,
                koSyncClient = graph.koSyncClient,
                googleDriveSyncService = graph.googleDrivePkceSyncService,
                backupCreator = BackupCreator(appContext),
                backupRestorer = BackupRestorer(appContext, BackupNotifier(appContext.localeContext)),
                readingListManager = graph.readingListManager,
                pageBookmarkManager = graph.pageBookmarkManager,
            )
        }
    }
}
