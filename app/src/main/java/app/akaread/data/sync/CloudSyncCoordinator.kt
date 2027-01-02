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
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.History
import app.akaread.data.database.models.MangaChapterHistory
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.readinglist.CblEntry
import app.akaread.data.readinglist.CblReadingList
import app.akaread.data.readinglist.LibraryChapterRef
import app.akaread.data.readinglist.LibrarySeriesRef
import app.akaread.data.readinglist.ReadingListManager
import app.akaread.data.storage.LocalSourceFileSystem
import app.akaread.di.AppGraph
import app.akaread.source.LocalSource
import app.akaread.util.system.localeContext
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import okio.Buffer
import okio.ByteString.Companion.toByteString
import okio.GzipSink
import okio.GzipSource
import okio.buffer
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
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

data class KoSyncChapterSnapshot(
    val chapterId: Long,
    val mangaId: Long,
    val sourceId: Long,
    val mangaUrl: String,
    val chapterUrl: String,
    val lastPageRead: Int,
    val pagesLeft: Int,
    val read: Boolean,
    val lastReadMs: Long,
    val documentFile: File? = null,
)

interface KoSyncProgressStore {
    suspend fun getRecentChapters(limit: Int): List<KoSyncChapterSnapshot>

    suspend fun applyRemoteProgress(
        chapterId: Long,
        lastPageRead: Int,
        pagesLeft: Int,
        read: Boolean,
        remoteTimestampMs: Long,
    )
}

class AndroidKoSyncProgressStore(
    private val db: DatabaseHelper,
    private val localSourceFileSystem: LocalSourceFileSystem? = null,
) : KoSyncProgressStore {
    override suspend fun getRecentChapters(limit: Int): List<KoSyncChapterSnapshot> {
        val recent = db.getHistoryUngrouped(search = "", offset = 0, isResuming = false).executeAsBlocking()
        return recent.take(limit).mapNotNull { item ->
            val chapterId = item.chapter.id ?: return@mapNotNull null
            val mangaId = item.manga.id ?: return@mapNotNull null
            KoSyncChapterSnapshot(
                chapterId = chapterId,
                mangaId = mangaId,
                sourceId = item.manga.source,
                mangaUrl = item.manga.url,
                chapterUrl = item.chapter.url,
                lastPageRead = item.chapter.last_page_read,
                pagesLeft = item.chapter.pages_left,
                read = item.chapter.read,
                lastReadMs = item.history.last_read,
                documentFile = resolveLocalDocumentFile(item),
            )
        }
    }

    override suspend fun applyRemoteProgress(
        chapterId: Long,
        lastPageRead: Int,
        pagesLeft: Int,
        read: Boolean,
        remoteTimestampMs: Long,
    ) {
        val chapter = db.getChapter(chapterId).executeAsBlocking() ?: return
        chapter.last_page_read = lastPageRead
        chapter.pages_left = pagesLeft
        chapter.read = read
        db.updateChapterProgress(chapter).executeAsBlocking()
        val history =
            History.create(chapter).apply {
                last_read = remoteTimestampMs
                time_read = 0L
            }
        db.upsertHistoryReadingProgress(history).executeAsBlocking()
    }

    private fun resolveLocalDocumentFile(item: MangaChapterHistory): File? {
        if (item.manga.source != LocalSource.ID) return null
        val fs = localSourceFileSystem ?: return null
        val targetName = item.chapter.url.substringAfterLast('/')
        if (targetName.isBlank()) return null
        val match = fs.getFilesInMangaDirectory(item.manga.url).firstOrNull { it.name == targetName }
        return match?.filePath?.let(::File)?.takeIf { it.isFile && it.canRead() && it.length() > 0L }
    }
}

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
    var googleDriveAccessTokenExpiryMs: Long
    var googleDrivePkceVerifier: String
    var googleDrivePkceRedirectUri: String
    var googleDrivePkceState: String
    var googleDrivePeerWatermarks: Map<String, String>
    var readingListSyncMetadata: Map<String, String>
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

    override var googleDriveAccessTokenExpiryMs: Long
        get() = preferences.getStringPref(KEY_GOOGLE_DRIVE_TOKEN_EXPIRY_MS, "0").get().toLongOrNull() ?: 0L
        set(value) {
            preferences.getStringPref(KEY_GOOGLE_DRIVE_TOKEN_EXPIRY_MS, "0").set(value.toString())
        }

    override var googleDrivePkceVerifier: String
        get() = preferences.getStringPref(KEY_GOOGLE_DRIVE_PKCE_VERIFIER, "").get()
        set(value) {
            preferences.getStringPref(KEY_GOOGLE_DRIVE_PKCE_VERIFIER, "").set(value)
        }

    override var googleDrivePkceRedirectUri: String
        get() = preferences.getStringPref(KEY_GOOGLE_DRIVE_PKCE_REDIRECT_URI, "").get()
        set(value) {
            preferences.getStringPref(KEY_GOOGLE_DRIVE_PKCE_REDIRECT_URI, "").set(value)
        }

    override var googleDrivePkceState: String
        get() = preferences.getStringPref(KEY_GOOGLE_DRIVE_PKCE_STATE, "").get()
        set(value) {
            preferences.getStringPref(KEY_GOOGLE_DRIVE_PKCE_STATE, "").set(value)
        }

    override var googleDrivePeerWatermarks: Map<String, String>
        get() = decodeStringMap(preferences.getStringPref(KEY_GOOGLE_DRIVE_PEER_WATERMARKS, "").get())
        set(value) {
            preferences.getStringPref(KEY_GOOGLE_DRIVE_PEER_WATERMARKS, "").set(encodeStringMap(value))
        }

    override var readingListSyncMetadata: Map<String, String>
        get() = decodeStringMap(preferences.getStringPref(KEY_READING_LIST_SYNC_META, "").get())
        set(value) {
            preferences.getStringPref(KEY_READING_LIST_SYNC_META, "").set(encodeStringMap(value))
        }

    override val koSyncServerUrl: String
        get() = preferences.koSyncServerUrl().get()

    override val koSyncUsername: String
        get() = preferences.koSyncUsername().get()

    override val koSyncPasswordHash: String
        get() = preferences.koSyncPasswordHash().get()

    override val koSyncDeviceName: String
        get() = preferences.koSyncDeviceName().get()

    private companion object {
        private const val KEY_GOOGLE_DRIVE_TOKEN_EXPIRY_MS = "__APP_STATE_gdrive_token_expiry_ms"
        private const val KEY_GOOGLE_DRIVE_PKCE_VERIFIER = "__APP_STATE_gdrive_pkce_verifier"
        private const val KEY_GOOGLE_DRIVE_PKCE_REDIRECT_URI = "__APP_STATE_gdrive_pkce_redirect_uri"
        private const val KEY_GOOGLE_DRIVE_PKCE_STATE = "__APP_STATE_gdrive_pkce_state"
        private const val KEY_GOOGLE_DRIVE_PEER_WATERMARKS = "__APP_STATE_gdrive_peer_watermarks"
        private const val KEY_READING_LIST_SYNC_META = "__APP_STATE_reading_list_sync_meta"

        private val stringMapJson =
            Json {
                ignoreUnknownKeys = true
            }
        private val stringMapSerializer = MapSerializer(String.serializer(), String.serializer())

        private fun encodeStringMap(map: Map<String, String>): String =
            if (map.isEmpty()) "" else stringMapJson.encodeToString(stringMapSerializer, map)

        private fun decodeStringMap(raw: String): Map<String, String> {
            if (raw.isBlank()) return emptyMap()
            return runCatching { stringMapJson.decodeFromString(stringMapSerializer, raw) }.getOrDefault(emptyMap())
        }
    }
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
    private val koSyncProgressStore: KoSyncProgressStore? = null,
    private val readingListRelinkCatalogProvider: (suspend () -> Pair<List<LibrarySeriesRef>, List<LibraryChapterRef>>)? = null,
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
        koSyncProgressStore: KoSyncProgressStore? = null,
        readingListRelinkCatalogProvider: (suspend () -> Pair<List<LibrarySeriesRef>, List<LibraryChapterRef>>)? = null,
    ) : this(
        configStore = PreferencesCloudSyncConfigStore(preferences),
        syncYomiV2Client = syncYomiV2Client,
        webDavSyncService = webDavSyncService,
        koSyncClient = koSyncClient,
        googleDriveSyncService = googleDriveSyncService,
        backupBridge = AndroidCloudSyncBackupBridge(backupCreator.context, backupCreator, backupRestorer),
        readingListManager = readingListManager,
        pageBookmarkManager = pageBookmarkManager,
        koSyncProgressStore = koSyncProgressStore,
        readingListRelinkCatalogProvider = readingListRelinkCatalogProvider,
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
            val storedReadingListMeta = configStore.readingListSyncMetadata
            val outgoingReadingListMeta = LinkedHashMap<String, Pair<Long, String>>()

            val outgoingBackup =
                if (capabilities.supportsExtensionItems) {
                    val now = clockMillis()
                    val encodedReadingLists =
                        readingListManager
                            ?.getLists()
                            .orEmpty()
                            .map { list ->
                                val seriesKeys = list.entries.map(::encodeReadingListEntryKey).filter { it.isNotBlank() }
                                val fingerprint = readingListFingerprint(list.name, seriesKeys)
                                val previous = parseReadingListSyncMeta(storedReadingListMeta[list.id])
                                val outgoingTimestamp =
                                    if (previous != null && previous.second == fingerprint) {
                                        previous.first
                                    } else {
                                        now
                                    }
                                outgoingReadingListMeta[list.id] = outgoingTimestamp to fingerprint
                                syncYomiV2Client.encodeReadingListItem(
                                    SyncReadingListRecord(
                                        id = list.id,
                                        name = list.name,
                                        seriesKeys = seriesKeys,
                                        updatedAtMs = outgoingTimestamp,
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

            val mergedBytes = encodeBackupBytes(mergeResult.backup)
            val restored = backupBridge.restoreBackupBytes(mergedBytes, excludeDevicePrefs, extraSkipKeys)
            if (!restored) {
                return CloudSyncBackendResult.Failure(CloudSyncBackend.SYNC_YOMI, "Failed to restore merged backup")
            }

            var decodedNoteCount = 0
            var decodedBookmarkCount = 0
            val nextReadingListMeta = storedReadingListMeta.toMutableMap()
            for ((listId, metaPair) in outgoingReadingListMeta) {
                nextReadingListMeta[listId] = formatReadingListSyncMeta(metaPair.first, metaPair.second)
            }
            if (capabilities.supportsExtensionItems && mergeResult.backup.items.isNotEmpty()) {
                decodedNoteCount = syncYomiV2Client.decodeNotes(mergeResult.backup.items).size
                decodedBookmarkCount = syncYomiV2Client.decodePageBookmarks(mergeResult.backup.items).size
                val decodedReadingLists = syncYomiV2Client.decodeReadingLists(mergeResult.backup.items)
                applyMergedReadingLists(decodedReadingLists, storedReadingListMeta, nextReadingListMeta)
            }
            if (nextReadingListMeta != storedReadingListMeta) {
                configStore.readingListSyncMetadata = nextReadingListMeta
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

    suspend fun syncKoSync(recentChapterLimit: Int = KOSYNC_RECENT_CHAPTER_LIMIT): CloudSyncBackendResult {
        val serverUrl = configStore.koSyncServerUrl.trim()
        val username = configStore.koSyncUsername.trim()
        val passwordHash = configStore.koSyncPasswordHash.trim()
        if (serverUrl.isBlank() || username.isBlank() || passwordHash.isBlank()) {
            return CloudSyncBackendResult.Skipped(CloudSyncBackend.KO_SYNC, "Not configured")
        }

        return try {
            val drainedBefore =
                if (koSyncClient.retryQueue.size() > 0) {
                    koSyncClient.drainRetryQueue(serverUrl, username, passwordHash)
                } else {
                    0
                }

            val deviceName = configStore.koSyncDeviceName.trim().ifBlank { DEFAULT_DEVICE_NAME }
            val deviceId = ensureDeviceId()
            val recentChapters = koSyncProgressStore?.getRecentChapters(recentChapterLimit).orEmpty()

            var pulledCount = 0
            var pushedCount = 0
            var failedPushCount = 0

            for (snapshot in recentChapters) {
                val documentHash = computeKoSyncDocumentHash(snapshot)
                val localTotalPages =
                    if (snapshot.pagesLeft > 0) {
                        snapshot.lastPageRead + snapshot.pagesLeft
                    } else {
                        (snapshot.lastPageRead + 1).coerceAtLeast(1)
                    }
                val localPercentage =
                    if (snapshot.read) {
                        1.0
                    } else {
                        (snapshot.lastPageRead.toDouble() / localTotalPages.toDouble()).coerceIn(0.0, 1.0)
                    }
                val localTimestampSec = (snapshot.lastReadMs / 1000L).coerceAtLeast(0L)

                val remote =
                    try {
                        koSyncClient.pullProgress(serverUrl, username, passwordHash, documentHash)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: SyncRedirectRejectedException) {
                        throw e
                    } catch (_: IOException) {
                        null
                    }

                if (remote != null) {
                    val remotePage = parseKoSyncPageIndex(remote, localTotalPages)
                    val remoteRead = remote.percentage >= 0.999
                    val remoteAhead =
                        remotePage > snapshot.lastPageRead ||
                            remote.percentage > localPercentage + 0.001 ||
                            (remoteRead && !snapshot.read)
                    val localAhead =
                        snapshot.lastPageRead > remotePage ||
                            localPercentage > remote.percentage + 0.001 ||
                            (snapshot.read && !remoteRead)

                    if (remoteAhead) {
                        val newPage = maxOf(snapshot.lastPageRead, remotePage)
                        val newRead = snapshot.read || remoteRead
                        val newPagesLeft = if (newRead) 0 else (localTotalPages - newPage).coerceAtLeast(0)
                        val remoteTimestampMs =
                            if (remote.timestamp > 0L) {
                                maxOf(snapshot.lastReadMs, remote.timestamp * 1000L)
                            } else {
                                maxOf(snapshot.lastReadMs, clockMillis())
                            }
                        koSyncProgressStore?.applyRemoteProgress(
                            chapterId = snapshot.chapterId,
                            lastPageRead = newPage,
                            pagesLeft = newPagesLeft,
                            read = newRead,
                            remoteTimestampMs = remoteTimestampMs,
                        )
                        pulledCount++
                        continue
                    }

                    val localChangedAndNewer =
                        localTimestampSec > remote.timestamp &&
                            (snapshot.lastPageRead != remotePage || snapshot.read != remoteRead)
                    if (!localAhead && !localChangedAndNewer) {
                        continue
                    }
                }

                val payload =
                    KoSyncProgress(
                        document = documentHash,
                        progress = "page-${snapshot.lastPageRead}",
                        percentage = localPercentage,
                        device = deviceName,
                        deviceId = deviceId,
                        timestamp = if (localTimestampSec > 0L) localTimestampSec else clockMillis() / 1000L,
                    )
                val pushed =
                    koSyncClient.pushProgress(
                        serverUrl = serverUrl,
                        username = username,
                        passwordHash = passwordHash,
                        progress = payload,
                        enqueueOnFailure = true,
                    )
                if (pushed) {
                    pushedCount++
                } else {
                    failedPushCount++
                }
            }

            val drainedAfter =
                if (koSyncClient.retryQueue.size() > 0 && failedPushCount == 0) {
                    koSyncClient.drainRetryQueue(serverUrl, username, passwordHash)
                } else {
                    0
                }
            val totalDrained = drainedBefore + drainedAfter
            val remaining = koSyncClient.retryQueue.size()

            if (failedPushCount > 0 || (remaining > 0 && totalDrained == 0 && pushedCount == 0 && pulledCount == 0)) {
                CloudSyncBackendResult.Failure(
                    backend = CloudSyncBackend.KO_SYNC,
                    error = "$remaining queued updates remain undelivered",
                )
            } else {
                CloudSyncBackendResult.Success(
                    backend = CloudSyncBackend.KO_SYNC,
                    detail = "Pulled $pulledCount, pushed $pushedCount, drained $totalDrained",
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CloudSyncBackendResult.Failure(CloudSyncBackend.KO_SYNC, e.message ?: e::class.java.simpleName)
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

    fun pendingGoogleDriveCodeVerifier(): String = configStore.googleDrivePkceVerifier.trim()

    fun buildGoogleDriveAuthRequest(
        clientId: String,
        redirectUri: String,
        state: String = UUID.randomUUID().toString(),
    ): GoogleDriveAuthRequest {
        val trimmedRedirectUri = redirectUri.trim().ifBlank { DEFAULT_GOOGLE_DRIVE_REDIRECT_URI }
        val verifier = GoogleDrivePkceSyncService.generateCodeVerifier()
        val challenge = GoogleDrivePkceSyncService.deriveCodeChallenge(verifier)
        val url =
            GoogleDrivePkceSyncService.buildAuthorizationUrl(
                clientId = clientId.trim(),
                redirectUri = trimmedRedirectUri,
                codeChallenge = challenge,
                state = state,
            )
        configStore.googleDrivePkceVerifier = verifier
        configStore.googleDrivePkceRedirectUri = trimmedRedirectUri
        configStore.googleDrivePkceState = state
        return GoogleDriveAuthRequest(
            authorizationUrl = url,
            codeVerifier = verifier,
            codeChallenge = challenge,
            state = state,
        )
    }

    suspend fun completeGoogleDriveAuthFromRedirect(
        authorizationCode: String,
        returnedState: String? = null,
        fallbackRedirectUri: String = DEFAULT_GOOGLE_DRIVE_REDIRECT_URI,
        tokenEndpoint: String = GoogleDrivePkceSyncService.GOOGLE_TOKEN_ENDPOINT,
    ): GoogleDriveTokenResponse {
        val clientId = configStore.googleDriveClientId.trim()
        val codeVerifier = configStore.googleDrivePkceVerifier.trim()
        val expectedState = configStore.googleDrivePkceState.trim()
        val redirectUri = configStore.googleDrivePkceRedirectUri.trim().ifBlank { fallbackRedirectUri }
        require(clientId.isNotBlank()) { "Google Drive OAuth client ID is not configured" }
        require(codeVerifier.isNotBlank()) { "No pending Google Drive authorization session" }
        if (expectedState.isNotBlank() && !returnedState.isNullOrBlank() && returnedState.trim() != expectedState) {
            throw IllegalStateException("Google Drive OAuth state mismatch")
        }
        return completeGoogleDriveAuth(
            clientId = clientId,
            redirectUri = redirectUri,
            authorizationCode = authorizationCode,
            codeVerifier = codeVerifier,
            tokenEndpoint = tokenEndpoint,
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
            persistGoogleDriveTokens(tokenResponse)
            configStore.googleDrivePkceVerifier = ""
            configStore.googleDrivePkceRedirectUri = ""
            configStore.googleDrivePkceState = ""
            tokenResponse
        } catch (e: CancellationException) {
            throw e
        }

    fun disconnectGoogleDrive() {
        configStore.googleDriveAccessToken = ""
        configStore.googleDriveRefreshToken = ""
        configStore.googleDriveAccessTokenExpiryMs = 0L
        configStore.googleDrivePkceVerifier = ""
        configStore.googleDrivePkceRedirectUri = ""
        configStore.googleDrivePkceState = ""
        configStore.googleDrivePeerWatermarks = emptyMap()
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
            persistGoogleDriveTokens(response)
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
        knownPeerWatermarks: Map<String, String> = emptyMap(),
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
                    val modifiedTime = entry.modifiedTime?.trim().orEmpty()
                    if (modifiedTime.isNotEmpty() &&
                        knownPeerWatermarks[entry.id] == peerModifiedWatermark(entry.name, modifiedTime)
                    ) {
                        continue
                    }
                    val bytes = googleDriveSyncService.downloadFile(accessToken, entry.id, apiBaseUrl)
                    if (modifiedTime.isEmpty() &&
                        knownPeerWatermarks[entry.id] == peerHashWatermark(entry.name, bytes)
                    ) {
                        continue
                    }
                    downloaded[entry.id] = bytes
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
            val expiryMs = configStore.googleDriveAccessTokenExpiryMs
            val tokenExpired = expiryMs > 0L && clockMillis() >= expiryMs - TOKEN_EXPIRY_SKEW_MS
            val canRefresh =
                configStore.googleDriveClientId.trim().isNotBlank() &&
                    configStore.googleDriveRefreshToken.trim().isNotBlank()

            if (accessToken.isBlank() || (tokenExpired && canRefresh)) {
                val refreshed = refreshGoogleDriveAccessToken(tokenEndpoint)
                if (refreshed != null) {
                    accessToken = refreshed.accessToken.trim()
                } else if (accessToken.isBlank()) {
                    return CloudSyncBackendResult.Skipped(CloudSyncBackend.GOOGLE_DRIVE, "Not configured")
                }
            }

            val excludeDevicePrefs = configStore.syncExcludeDevicePreferences
            val extraSkipKeys = configStore.syncDeviceSkipKeys
            val localBytes = backupBridge.createLocalBackupBytes(excludeDevicePrefs, extraSkipKeys)
            val knownWatermarks = configStore.googleDrivePeerWatermarks

            val deltaResult =
                try {
                    syncGoogleDriveDelta(
                        accessToken = accessToken,
                        seriesKey = LIBRARY_SNAPSHOT_SERIES_KEY,
                        payloadBytes = localBytes,
                        apiBaseUrl = apiBaseUrl,
                        uploadBaseUrl = uploadBaseUrl,
                        knownPeerWatermarks = knownWatermarks,
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IOException) {
                    if (!isHttp401(e)) throw e
                    val refreshed = refreshGoogleDriveAccessToken(tokenEndpoint) ?: throw e
                    accessToken = refreshed.accessToken.trim()
                    syncGoogleDriveDelta(
                        accessToken = accessToken,
                        seriesKey = LIBRARY_SNAPSHOT_SERIES_KEY,
                        payloadBytes = localBytes,
                        apiBaseUrl = apiBaseUrl,
                        uploadBaseUrl = uploadBaseUrl,
                        knownPeerWatermarks = knownWatermarks,
                    )
                }

            val remoteById = deltaResult.remoteDeltas.associateBy { it.id }
            val updatedWatermarks =
                knownWatermarks
                    .filterKeys { it in remoteById }
                    .toMutableMap()

            for ((fileId, remotePayload) in deltaResult.downloadedPayloads) {
                if (remotePayload.isNotEmpty()) {
                    val restored = backupBridge.restoreBackupBytes(remotePayload, excludeDevicePrefs, extraSkipKeys)
                    if (!restored) {
                        configStore.googleDrivePeerWatermarks = updatedWatermarks
                        return CloudSyncBackendResult.Failure(
                            CloudSyncBackend.GOOGLE_DRIVE,
                            "Failed to restore peer delta",
                        )
                    }
                }
                val entry = remoteById[fileId]
                if (entry != null) {
                    val modifiedTime = entry.modifiedTime?.trim().orEmpty()
                    updatedWatermarks[fileId] =
                        if (modifiedTime.isNotEmpty()) {
                            peerModifiedWatermark(entry.name, modifiedTime)
                        } else {
                            peerHashWatermark(entry.name, remotePayload)
                        }
                }
            }
            configStore.googleDrivePeerWatermarks = updatedWatermarks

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
                syncKoSync(),
                syncGoogleDrive(),
            )
        return CloudSyncReport(results)
    }

    private fun persistGoogleDriveTokens(tokenResponse: GoogleDriveTokenResponse) {
        configStore.googleDriveAccessToken = tokenResponse.accessToken
        tokenResponse.refreshToken?.takeIf { it.isNotBlank() }?.let {
            configStore.googleDriveRefreshToken = it
        }
        configStore.googleDriveAccessTokenExpiryMs =
            if (tokenResponse.expiresInSeconds > 0L) {
                clockMillis() + tokenResponse.expiresInSeconds * 1000L
            } else {
                0L
            }
    }

    private fun isHttp401(error: Throwable): Boolean = error.message?.contains("HTTP 401") == true

    private fun peerModifiedWatermark(
        name: String,
        modifiedTime: String,
    ): String = "$name|mtime:$modifiedTime"

    private fun peerHashWatermark(
        name: String,
        payload: ByteArray,
    ): String = "$name|sha256:${payload.toByteString().sha256().hex()}"

    private suspend fun applyMergedReadingLists(
        records: List<SyncReadingListRecord>,
        previousMeta: Map<String, String>,
        nextMeta: MutableMap<String, String>,
    ) {
        val manager = readingListManager ?: return
        var relinkCatalog: Pair<List<LibrarySeriesRef>, List<LibraryChapterRef>>? = null
        var catalogLoaded = false

        for (record in records) {
            val existing = manager.getList(record.id)
            val previousEntry = parseReadingListSyncMeta(previousMeta[record.id])
            val effectiveLocalTs =
                when {
                    existing == null -> Long.MIN_VALUE
                    previousEntry == null -> 0L
                    else -> {
                        val existingKeys = existing.entries.map(::encodeReadingListEntryKey).filter { it.isNotBlank() }
                        val existingFp = readingListFingerprint(existing.name, existingKeys)
                        if (existingFp == previousEntry.second) {
                            previousEntry.first
                        } else {
                            parseReadingListSyncMeta(nextMeta[record.id])?.first ?: previousEntry.first
                        }
                    }
                }
            if (existing != null && record.updatedAtMs <= effectiveLocalTs) {
                continue
            }

            val rebuiltEntries = rebuildEntriesFromSeriesKeys(record.seriesKeys, existing?.entries.orEmpty())
            val updatedList =
                existing?.copy(
                    name = record.name,
                    entries = rebuiltEntries,
                ) ?: CblReadingList(
                    id = record.id,
                    name = record.name,
                    entries = rebuiltEntries,
                )
            manager.saveList(updatedList)

            if (!catalogLoaded) {
                relinkCatalog = readingListRelinkCatalogProvider?.invoke()
                catalogLoaded = true
            }
            val catalog = relinkCatalog
            val finalList =
                if (catalog != null && updatedList.entries.any { it.isGhost }) {
                    manager.relinkGhosts(record.id, catalog.first, catalog.second)?.updatedList ?: updatedList
                } else {
                    updatedList
                }
            val finalKeys = finalList.entries.map(::encodeReadingListEntryKey).filter { it.isNotBlank() }
            val finalFp = readingListFingerprint(finalList.name, finalKeys)
            nextMeta[record.id] = formatReadingListSyncMeta(record.updatedAtMs, finalFp)
        }
    }

    private fun rebuildEntriesFromSeriesKeys(
        seriesKeys: List<String>,
        existingEntries: List<CblEntry>,
    ): List<CblEntry> {
        val existingByKey =
            existingEntries.associateBy { entry ->
                encodeReadingListEntryKey(entry)
            }
        val existingByMangaId =
            existingEntries
                .mapNotNull { entry -> entry.linkedMangaId?.let { it to entry } }
                .toMap()

        return seriesKeys.mapNotNull { rawKey ->
            val trimmed = rawKey.trim()
            if (trimmed.isEmpty()) return@mapNotNull null

            existingByKey[trimmed]?.let { return@mapNotNull it }

            if (trimmed.startsWith("manga:")) {
                val parts = trimmed.split(':')
                val mangaId = parts.getOrNull(1)?.toLongOrNull()
                val chapterId = parts.getOrNull(2)?.toLongOrNull()
                if (mangaId != null) {
                    existingByMangaId[mangaId]?.let { return@mapNotNull it }
                    return@mapNotNull CblEntry(
                        series = "manga:$mangaId",
                        number = "",
                        linkedMangaId = mangaId,
                        linkedChapterId = chapterId,
                    )
                }
            }

            val firstColon = trimmed.indexOf(':')
            if (firstColon > 0) {
                val prefix = trimmed.substring(0, firstColon)
                val suffix = trimmed.substring(firstColon + 1)
                if (prefix.toLongOrNull() != null &&
                    (suffix.startsWith("/") || suffix.startsWith("http://") || suffix.startsWith("https://"))
                ) {
                    return@mapNotNull CblEntry(
                        series = trimmed,
                        number = "",
                        databaseIds = mapOf(READING_LIST_SERIES_KEY_DB_ID to trimmed),
                    )
                }
            }

            val lastColon = trimmed.lastIndexOf(':')
            if (lastColon > 0) {
                val series = trimmed.substring(0, lastColon).trim()
                val number = trimmed.substring(lastColon + 1).trim()
                if (series.isNotEmpty()) {
                    return@mapNotNull CblEntry(series = series, number = number)
                }
            }

            CblEntry(series = trimmed, number = "")
        }
    }

    private fun encodeReadingListEntryKey(entry: CblEntry): String {
        val series = entry.series.trim()
        val number = entry.number.trim()
        if (series.isNotEmpty()) {
            return if (number.isNotEmpty()) "$series:$number" else series
        }
        val mangaId = entry.linkedMangaId
        val chapterId = entry.linkedChapterId
        return when {
            mangaId != null && chapterId != null -> "manga:$mangaId:$chapterId"
            mangaId != null -> "manga:$mangaId"
            else -> ""
        }
    }

    private fun parseReadingListSyncMeta(raw: String?): Pair<Long, String>? {
        if (raw.isNullOrBlank()) return null
        val sep = raw.indexOf('|')
        if (sep <= 0) return null
        val ts = raw.substring(0, sep).toLongOrNull() ?: return null
        return ts to raw.substring(sep + 1)
    }

    private fun formatReadingListSyncMeta(
        updatedAtMs: Long,
        fingerprint: String,
    ): String = "$updatedAtMs|$fingerprint"

    private fun readingListFingerprint(
        name: String,
        seriesKeys: List<String>,
    ): String =
        buildString {
            append(name)
            append('\n')
            seriesKeys.forEach {
                append(it)
                append('\n')
            }
        }.toByteArray(StandardCharsets.UTF_8).toByteString().sha256().hex()

    private fun parseKoSyncPageIndex(
        remote: KoSyncProgress,
        totalPages: Int,
    ): Int {
        val trimmed = remote.progress.trim()
        val pageMatch = KOSYNC_PAGE_REGEX.matchEntire(trimmed)
        if (pageMatch != null) {
            val parsed = pageMatch.groupValues[1].toIntOrNull()
            if (parsed != null && parsed >= 0) {
                return if (totalPages > 0) parsed.coerceAtMost(totalPages - 1) else parsed
            }
        }
        val numeric = trimmed.toIntOrNull()
        if (numeric != null && numeric >= 0) {
            return if (totalPages > 0) numeric.coerceAtMost(totalPages - 1) else numeric
        }
        if (totalPages > 0 && remote.percentage > 0.0) {
            val estimated = (remote.percentage.coerceIn(0.0, 1.0) * totalPages).toInt()
            return estimated.coerceIn(0, totalPages - 1)
        }
        return 0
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
        private const val KOSYNC_RECENT_CHAPTER_LIMIT = 50
        private const val TOKEN_EXPIRY_SKEW_MS = 60_000L
        private const val READING_LIST_SERIES_KEY_DB_ID = "akaread_series"
        private const val GZIP_MAGIC_0: Byte = 0x1f
        private const val GZIP_MAGIC_1: Byte = 0x8b.toByte()
        private val KOSYNC_PAGE_REGEX = Regex("^page[-_:\\s]?(\\d+)$", RegexOption.IGNORE_CASE)

        fun computeKoSyncDocumentHash(snapshot: KoSyncChapterSnapshot): String {
            val file = snapshot.documentFile
            if (file != null && file.isFile && file.canRead() && file.length() > 0L) {
                return KoSyncClient.partialMd5(file)
            }
            val canonicalKey = "${snapshot.sourceId}:${snapshot.mangaUrl}:${snapshot.chapterUrl}"
            return KoSyncClient.partialMd5(canonicalKey.toByteArray(StandardCharsets.UTF_8))
        }

        fun fromAppGraph(context: Context): CloudSyncCoordinator {
            val graph = AppGraph.get()
            val appContext = context.applicationContext
            val db = graph.databaseHelper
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
                koSyncProgressStore = AndroidKoSyncProgressStore(db, graph.localSourceFileSystem),
                readingListRelinkCatalogProvider = {
                    val libraryMangas = db.getLibraryMangas().executeAsBlocking()
                    val distinctMangas = libraryMangas.distinctBy { it.id }
                    val mangaIds = distinctMangas.mapNotNull { it.id }
                    val chapters = db.getChapters(mangaIds).executeAsBlocking()
                    val seriesCatalog =
                        distinctMangas.mapNotNull { manga ->
                            val mangaId = manga.id ?: return@mapNotNull null
                            LibrarySeriesRef(
                                mangaId = mangaId,
                                title = manga.title,
                                altTitles = manga.altTitles,
                                trackerIds = mapOf(READING_LIST_SERIES_KEY_DB_ID to "${manga.source}:${manga.url}"),
                            )
                        }
                    val chapterRefs =
                        chapters.mapNotNull { chapter ->
                            val chapterId = chapter.id ?: return@mapNotNull null
                            val mangaId = chapter.manga_id ?: return@mapNotNull null
                            LibraryChapterRef(
                                chapterId = chapterId,
                                mangaId = mangaId,
                                chapterNumber = chapter.chapter_number,
                                name = chapter.name,
                                read = chapter.read,
                            )
                        }
                    seriesCatalog to chapterRefs
                },
            )
        }
    }
}
