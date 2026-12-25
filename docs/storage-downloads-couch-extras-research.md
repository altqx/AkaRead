# Storage, Downloads, Migration & Couch Extras — Primary-Source Research & Architecture Map

> **Research snapshot:** 2026-12-25 against AkaRead `HEAD` ([`e352d7465`](https://github.com/altqx/AkaRead/commit/e352d7465), `v0.3.3`, Room `DATABASE_VERSION = 29`, `compileSdk = 37`, `minSdk = 26`, `me.zhanghai.android.libarchive:library:1.1.7` / `libarchive 3.8.8` with mbedTLS).
>
> **Scope:** Track 2 (Storage, Downloads, Migration & Couch Extras — Sec. 3.4 of [`feature-roadmap-research.md`](./feature-roadmap-research.md)), covering 9 concrete deliverables:
> 1. DB-backed download index + per-**Series** storage breakdown (`mihon#4196`, `mihon#1974`)
> 2. Scheduled off-peak downloads, isolated Offline Library mode, and reading unfinished downloads (`OrpheusReader v2.2.0`, `mihon#4467`)
> 3. Split local tankōbon archives with folder-per-chapter (`mihon#4365`)
> 4. Encrypted archive password manager backed by Android Keystore (`OpenComic`, `libarchive 3.8.8`)
> 5. Export **Series** to **Local Source** and flat e-reader CBZ / Fixed-Layout EPUB 3.3 (`mihon#2390`, `mihon#3224`, W3C EPUB 3.3, KCC / Kindle Scribe presets)
> 6. Calibre wireless push over LAN (clean-room Smart Device App protocol spec from `kovidgoyal/calibre`)
> 7. Crash safe-mode — "Restart without extensions" (`mihon#2753`, AkaRead `a64cbbc92`)
> 8. Cast **Reader** to TV / local browser remote (`mihon#3961`, Android `Presentation` + dependency-free HTTP server)
> 9. **Yamtrack** self-hosted **Tracker** (`mihon#3254`, `FuzzyGrim/Yamtrack` OpenAPI `/api/v1/`)
>
> **Terminology:** Follows [`GLOSSARY.md`](../GLOSSARY.md) (**Series**, **Chapter**, **Library**, **Category**, **Source**, **Extension**, **Stub Source**, **Local Source**, **Reader**, **Viewer**, **Tracker**, **Download Queue**, **Chapter Artifact**, **Backup**).
>
> **Licensing & Clean-Room Rule:** All GPL-3.0 (`kovidgoyal/calibre`) and AGPL-3.0 (`koreader/koreader`) references are strictly behavioral/wire-protocol specifications. Zero code is copied from GPL/AGPL projects into Apache-2.0 AkaRead.

---

## Executive Summary & Architecture Decisions

| # | Feature | Room Schema Change | New Gradle Deps | Key Primary-Source Findings & Risks |
| --- | --- | --- | --- | --- |
| 1 | **DB-backed download index + per-Series storage breakdown** | **Yes (`v29 → v30`)**: add `download_index` table | None | Replaces `dl_index_cache_v3` ProtoBuf file + 1 h automatic SAF rescan; stores `size_bytes` and `page_count` so storage breakdown is an O(1) SQLite aggregation instead of an expensive SAF walk (`mihon#4196`, `mihon#1974`). |
| 2 | **Scheduled off-peak downloads, Offline Library mode & read unfinished downloads** | None (reuses `download_index`) | None (`work-runtime-ktx:2.12.0`) | WorkManager `OneTimeWorkRequest` + midnight-wrapping window calculator; isolated Offline Library shelf (`EXTRA_OFFLINE_SESSION`) suppresses tracking/download-ahead/auto-delete (`OrpheusReader v2.2.0`); `HttpPageLoader` reuses completed pages in `<chapterDir>_tmp` (`mihon#4467`). |
| 3 | **Split local tankōbon archives (folder-per-chapter)** | None | None | Split only when images sit in `≥2` folders and no folder mixes loose images with image-bearing subfolders (`mihon#4365`). URL `${manga.url}/${archiveName}/${folderPath}` is unambiguous; volume `ComicInfo.xml` contributes only `date_upload` + `scanlator`. |
| 4 | **Keystore-backed encrypted archive password manager** | None (Keystore-encrypted file in `noBackupFilesDir`) | None (`libarchive:1.1.7` already ships mbedTLS) | **Critical binary audit:** `libarchive-jni.so` (`libarchive 3.8.8` + mbedTLS) exposes `readAddPassphrase` and **decrypts encrypted ZIP/CBZ (ZipCrypto + WinZip AES)**, detects encryption on RAR/RAR5/7z (`readHasEncryptedEntries`), **but does NOT implement RAR/RAR5/7z data decryption** (`"Reading encrypted data is not currently supported"`). UI must communicate this clearly rather than failing opaquely. |
| 5 | **Export Series to Local Source + Flat CBZ / FXL-EPUB 3.3** | None | None (`ZipOutputStream`, `BitmapFactory`) | Exports into `<base>/local/` or `<base>/exports/` (with `.nomedia`). Pure-Kotlin W3C EPUB 3.3 FXL writer (`mimetype` STORED first, `rendition:layout=pre-paginated`, `page-progression-direction`, per-page viewport XHTML, KCC Kindle Scribe `1860×2480` & Kobo presets). |
| 6 | **Calibre wireless push (Smart Device App protocol)** | None | None (`NsdManager`, `DatagramSocket`, `Socket`) | Clean-room client implementing Calibre `PROTOCOL_VERSION = 1`: `_calibresmartdeviceapp._tcp.` mDNS + UDP broadcast on `[54982, 48123, 39001, 44044, 59678]`, `<byteLen>[opcode,{json}]` TCP framing, `SHA1(password + challenge)` auth, `SEND_BOOK` binary streaming into confined **Local Source** path. |
| 7 | **Crash safe-mode ("Restart without extensions")** | None | None | **Critical multi-process seam:** `CrashActivity` runs in `android:process=":error_handler"`. Passing safe-mode via an atomic flag file in `noBackupFilesDir` + `MainActivity` `Intent` extra avoids cross-process `SharedPreferences` staleness; `ExtensionManager.initExtensions()` skips all APK loading before `ExtensionLoader`. |
| 8 | **Cast Reader to TV / local browser remote** | None | None (`Presentation`, `ServerSocket`) | Android `Presentation` (`DISPLAY_CATEGORY_PRESENTATION`) for HDMI/Miracast/Cast Screen + dependency-free `ServerSocket` HTTP/SSE receiver. Strict security: opt-in only, CSPRNG session token, active-chapter-only memory serving (zero filesystem paths), `Cache-Control: no-store`, incognito warning. |
| 9 | **Yamtrack self-hosted Tracker** | None (existing `manga_sync`, `sync_id = 13`) | None (`okhttp:5.5.1`) | Extends `TrackService` directly (NOT `SelfHostedTrackService`/`EnhancedTrackService`, because it tracks any source). Verified `/api/v1/` OpenAPI: `Authorization: Bearer <token>`, `/api/v1/statistics/` login check, `/api/v1/search/manga/`, `POST /api/v1/media/manga/`, `PATCH/DELETE /api/v1/media/manga/{source}/{media_id}/`, statuses `0..4`, `Dns.SYSTEM`. |

**What AkaRead already shipped since `feature-roadmap-research.md` (`v0.2.3` → `v0.3.3`):**
- `InMemoryCbzBuilder.kt` (`SharedCbzMemoryBudget` 64 MiB + spill-to-disk) is already implemented and wired into `Downloader.kt:1050-1091`.
- `DownloadManager.migrateDownloadsInPlace()` and `DownloadMigrationHelper` are already implemented (`DownloadManager.kt:591-627`).
- `DownloadFallbackResolver` is already wired into `Downloader.kt:398-478`.
- `StorageManager.kt` already supports separate `backupsDirectory` (`KEY_BACKUPS_DIRECTORY`) alongside `baseStorageDirectory` (`StorageManager.kt:189-203`).
- `BackupCrypto.kt` already provides AES-256-GCM encrypted `.akabk` backups.
- `EpubFile.kt` already parses EPUB 3.3 FXL metadata (`rendition:layout`, `page-progression-direction`, `rendition:spread`) with confined path resolution (`EpubFile.kt:18-45, 224-380`).
- `AndroidManifest.xml:9` already declares `android.permission.ACCESS_LOCAL_NETWORK` (needed for Android 16/17 LAN access in Features 6, 8, and 9).

---

## 1. DB-Backed Download Index & Per-Series Storage Breakdown

### 1.1 Primary-Source Findings

- **[`mihonapp/mihon#4196`](https://github.com/mihonapp/mihon/pull/4196)** (*"Move download cache to the database"*, supersedes `#2037`, closes `#2030`): replaces the volatile filesystem-scanned cache and its automatic periodic rescan with a persistent SQL table `download_index(source_id, source_dir, manga_dir, chapter_dir, PRIMARY KEY(source_id, manga_dir, chapter_dir))`, updated transactionally on download completion, chapter deletion, manga folder rename, and manual "Reindex downloads".
- **[`mihonapp/mihon#1974`](https://github.com/mihonapp/mihon/pull/1974)** (*"Add storage overview"*, closes `#1894`): adds per-**Series** / per-**Category** storage breakdown in Data & Storage settings; its PR body explicitly notes that walking SAF directories on-demand to compute byte sizes is painfully slow on large libraries and recommends storing sizes directly in the persistent download index.

### 1.2 Current AkaRead Baseline & Codebase Seams

- **[`DownloadCache.kt`](../app/src/main/java/app/akaread/data/download/DownloadCache.kt):**
  - Holds `mangaFiles: ConcurrentHashMap<Long, MutableSet<String>>` and `mangaDownloadCounts: ConcurrentHashMap<Long, Int>` (lines 105–107).
  - Persists a single blob to `context.cacheDir/dl_index_cache_v3` using ProtoBuf + CRC32 (`DownloadCacheSnapshot`, lines 581–636), which Android may evict under storage pressure.
  - Auto-triggers full SAF directory walks every `renewInterval = 1 hour` (`lines 74, 297-315`) via `scanSourceDirectoriesParallel`.
  - Records **only lowercased chapter names** (stripped of `.cbz`); stores no `size_bytes`, `page_count`, `source_id`, or `is_cbz` flag.
- **[`AkaReadDatabase.kt`](../core/database/src/main/java/app/akaread/core/database/AkaReadDatabase.kt) & [`AkaReadMigrations.kt`](../core/database/src/main/java/app/akaread/core/database/AkaReadMigrations.kt):**
  - Currently at `DATABASE_VERSION = 29` (9 entities: `MangaEntity`, `ChapterEntity`, `TrackEntity`, `CategoryEntity`, `MangaCategoryEntity`, `HistoryEntity`, `StubSourceEntity`, `ReadingSessionEntity`, `PageBookmarkEntity`).
  - Uses `RequerySQLiteOpenHelperFactory` (`AkaReadDatabaseFactory.kt:12`) and `AkaReadDatabaseMigrationTest.kt` runs JDBC SQLite verification over every migration.
- **[`StorageInfo.kt`](../app/src/main/java/app/akaread/ui/setting/compose/backupsettings/StorageInfo.kt) & [`BackupSettingsScreen.kt`](../app/src/main/java/app/akaread/ui/setting/compose/backupsettings/BackupSettingsScreen.kt):**
  - Only render partition-level `StorageUsage(path, availableBytes, totalBytes)` from `StatFs`; no per-**Series** or per-**Source** download usage screen exists.
- **Mutation seams:** [`Downloader.kt:1031`](../app/src/main/java/app/akaread/data/download/Downloader.kt#L1031) (`cache.addChapter`), [`DownloadManager.kt:507,550,557,564,585,622,674`](../app/src/main/java/app/akaread/data/download/DownloadManager.kt) (`removeChapters`, `removeFolders`, `removeManga`, `renameChapter`, `migrateDownloadsInPlace`), [`DownloadProvider.kt:275`](../app/src/main/java/app/akaread/data/download/DownloadProvider.kt#L275) (`renameMangaFolder`).

### 1.3 Concrete Implementation Design

#### Room Migration `v29 → v30` (`MIGRATION_29_30`)

Add `DownloadIndexEntity` in `:core:database` (`app.akaread.core.database.entity.DownloadIndexEntity`) and `DownloadIndexDao`:

```sql
CREATE TABLE IF NOT EXISTS download_index(
    source_id INTEGER NOT NULL,
    manga_id INTEGER,
    source_dir TEXT NOT NULL,
    manga_dir TEXT NOT NULL,
    chapter_dir TEXT NOT NULL,
    is_cbz INTEGER NOT NULL DEFAULT 0,
    size_bytes INTEGER NOT NULL DEFAULT 0,
    page_count INTEGER NOT NULL DEFAULT 0,
    updated_at INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY(source_id, manga_dir, chapter_dir)
);
CREATE INDEX IF NOT EXISTS download_index_manga_id_index ON download_index(manga_id);
CREATE INDEX IF NOT EXISTS download_index_source_id_index ON download_index(source_id);
```

Design notes:
- **Why composite PK `(source_id, manga_dir, chapter_dir)` instead of FK to `chapters(_id)`:** Downloaded **Chapter Artifacts** can outlive chapter list refreshes or temporarily exist for non-library / unlinked **Series** (`manga_id` nullable). `chapter_dir` is stored normalized (`normalizeChapterCacheKey` — lowercased, without `.cbz`, matching `DownloadCache.kt:579`), while `is_cbz` records whether the on-disk artifact is a single `.cbz` file or a directory.
- **Byte-size computation without extra I/O:**
  - When `Downloader.ensureSuccessfulDownload()` finalizes a `.cbz` (`InMemoryCbzBuilder` returns `CbzBuildResult.totalBytes`, or `finalFile.length()`) or chapter directory (sum of written page + audio + `ComicInfo.xml` sizes), pass `(sizeBytes, pageCount, isCbz)` directly into `DownloadCache.addChapter(...)`.
  - During an explicit full reindex ("Reindex downloads" or storage-root change), `scanSourceDirectoriesParallel` records `file.length()` for `.cbz` files (O(1) from the directory entry) and sums child lengths for unpacked directories inside the bounded `Semaphore(4)` worker pool.
- **No automatic 1-hour SAF rescan:**
  - Remove `renewInterval`-triggered background rescans in `DownloadCache.checkRenew()`.
  - On cold start, `DownloadCache` hydrates its in-memory `ConcurrentHashMap` directly from `DownloadIndexDao.getAll()` (~5–20 ms from SQLite, even for 20,000+ chapters) and flips `isInitialized = true` immediately.
  - Trigger a full SAF reindex ONLY when: (a) `download_index` is empty and a one-time migration sentinel `download_index_migrated_v1` is unset, (b) `storageManager.changes` / `downloadsDirectory` changes, or (c) user taps **Settings → Data & Storage / Advanced → Reindex downloads**.
  - Delete obsolete `context.cacheDir/dl_index_cache_v3` on first DB hydration.
- **Per-Series & Per-Source Storage Breakdown UI:**
  - `DownloadIndexDao` exposes reactive `Flow` queries:
    - `observeStorageBySeries(): Flow<List<SeriesStorageSummary>>` (`GROUP BY manga_id` joined with `mangas` for title/cover/favorite/source, ordered by `SUM(size_bytes) DESC`).
    - `observeStorageBySource(): Flow<List<SourceStorageSummary>>` (`GROUP BY source_id`, including orphaned/unmatched downloads where `manga_id IS NULL`).
    - `observeTotalDownloadBytes(): Flow<Long>`.
  - Surface a **Storage Breakdown** screen reachable from `BackupSettingsScreen` (tapping a `StorageUsageCard` or dedicated "Storage breakdown" row) showing:
    1. Partition usage header (`StorageUsageCard`) + total AkaRead downloads, chapter cache, cover cache, and orphaned downloads.
    2. Filter chips: **All**, **By Series**, **By Source**, **Not in Library / Orphaned**.
    3. Per-**Series** rows with cover thumbnail, chapter count, formatted size, and one-tap **Delete downloads** (with confirmation dialog) and **Open Series**.
  - `DownloadManager.deleteManga`, `deleteChapters`, `cleanupChapters`, `renameChapter`, `renameMangaFolder`, and `migrateDownloadsInPlace` update `DownloadIndexRepository` atomically alongside the in-memory map.

---

## 2. Scheduled Off-Peak Downloads, Offline Library Mode & Read Unfinished Downloads

### 2.1 Primary-Source Findings

- **[`KRONOSERA/OrpheusReader v2.2.0`](https://github.com/KRONOSERA/OrpheusReader/blob/main/RELEASE-2.2.0.md)** & **[`v2.0.8`](https://github.com/KRONOSERA/OrpheusReader/releases/tag/v2.0.8)**:
  - **Offline Library:** Dedicated shelf reachable from Downloads `⋮ → Offline library` (and sidebar), searchable by title and sortable by title, chapter count, or storage size. **"Read offline"** opens the most recently read unfinished chapter, falling back to partially read → first unread → first saved chapter. Inside an offline session, the **Reader** restricts prev/next chapter navigation strictly to matched local/downloaded chapters, preserves local read progress (unless incognito), and **skips automatic tracking, download-ahead, and automatic post-read deletion**.
  - **Download tools:** Distinguishes storage vs. network vs. Wi-Fi failures; supports "Retry missing pages" and "Read saved pages" for incomplete chapters.
- **[`mihonapp/mihon#4467`](https://github.com/mihonapp/mihon/pull/4467)** (*"Load pages from unfinished downloads"*, closes `#4199`):
  - Touches `DownloadProvider`, `DownloadedPages`, `Downloader`, `ChapterLoader`, and `HttpPageLoader`. Allows reading a chapter while it is actively downloading (or paused/errored mid-download) by loading already-completed page files directly from the downloader's `_tmp` directory instead of re-downloading them over the network into `ChapterCache`.

### 2.2 Current AkaRead Baseline & Codebase Seams

- **[`DownloadJob.kt`](../app/src/main/java/app/akaread/data/download/DownloadJob.kt):**
  - Enqueues `OneTimeWorkRequestBuilder<DownloadJob>` with `OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST` and NO WorkManager `Constraints` (`lines 213-225`).
  - Checks `preferences.downloadOnlyOverWifi()` manually in `checkConnectivity()` (`lines 184-195`).
  - Already guards Android 15+ 6-hour `dataSync` FGS timeout via `DataSyncTimeoutGuard` (`lines 69, 157-166`).
- **[`Downloader.kt`](../app/src/main/java/app/akaread/data/download/Downloader.kt):**
  - Writes pages into `<mangaDir>/<chapterDirName>_tmp/` (`TMP_DIR_SUFFIX = "_tmp"`, `line 575`).
  - Naming convention: `formatPageNumber(page.number, pageCount)` -> `001.jpg` (or `001__001.jpg`, `001__002.jpg` when `splitTallImages` is on), with in-flight files named `001.tmp` until renamed upon completion (`lines 650-666`).
- **[`ChapterLoader.kt`](../app/src/main/java/app/akaread/ui/reader/loader/ChapterLoader.kt) & [`HttpPageLoader.kt`](../app/src/main/java/app/akaread/ui/reader/loader/HttpPageLoader.kt):**
  - `ChapterLoader.getPageLoader()` (`line 89`) checks `downloadManager.isChapterDownloaded(dbChapter, manga, skipCache = true)` (which ignores `_tmp` dirs); if false, falls back directly to `HttpPageLoader`, re-fetching every page over HTTP even when 20 of 25 pages are already sitting finalized in `<chapterDir>_tmp`.
- **[`ReaderActivity.kt`](../app/src/main/java/app/akaread/ui/reader/ReaderActivity.kt) / [`ReaderViewModel.kt`](../app/src/main/java/app/akaread/ui/reader/ReaderViewModel.kt):**
  - Handles chapter transitions, auto-tracking (`updateTrackChapterRead`), auto-delete (`deleteChapterIfNeeded`), and download-ahead (`downloadAheadIfNeeded`).

### 2.3 Concrete Implementation Design

#### A. Scheduled Off-Peak Downloads

1. **Preferences (`PreferenceKeys.kt` / `DownloadsSettingsScreen.kt`):**
   - `downloadScheduleEnabled: Boolean` (default `false`)
   - `downloadScheduleStartMinutes: Int` (minutes since midnight, `0..1439`, default `23 * 60 = 1380` = 23:00)
   - `downloadScheduleEndMinutes: Int` (default `6 * 60 = 360` = 06:00)
   - `downloadScheduleRequireCharging: Boolean` (default `false`)
   - `downloadScheduleRequireBatteryNotLow: Boolean` (default `true`)
   - `downloadScheduleRequireUnmetered: Boolean` (default `true`)
2. **Pure Schedule Calculator (`DownloadScheduleCalculator.kt`):**
   - Inputs: `(now: ZonedDateTime, startMinutes: Int, endMinutes: Int)`.
   - Handles both same-day windows (`01:00 → 05:00`) and midnight-crossing windows (`23:00 → 06:00`), as well as DST spring-forward/fall-back transitions via `java.time.ZonedDateTime`.
   - Returns `ScheduleWindowState(isInsideWindow: Boolean, delayUntilStartMs: Long, remainingWindowMs: Long)`.
   - Degenerate window `startMinutes == endMinutes` is treated as always-open (`isInsideWindow = true`, no window cap).
3. **WorkManager Integration (`DownloadJob.kt` + `ScheduledDownloadWorker.kt`):**
   - When `Downloader.queueChapters(..., autoStart = true)` runs:
     - If `downloadScheduleEnabled` is `true` and `!DownloadScheduleCalculator.evaluate(...).isInsideWindow`, do **not** start `DownloadJob` immediately unless the user explicitly invoked *"Download now"* (passing `bypassSchedule = true`). Instead enqueue `ScheduledDownloadWorker` (`ExistingWorkPolicy.REPLACE`, unique name `"ScheduledDownloader"`) with `setInitialDelay(delayUntilStartMs, TimeUnit.MILLISECONDS)` and WorkManager `Constraints`:
       - `NetworkType.UNMETERED` if `downloadScheduleRequireUnmetered || preferences.downloadOnlyOverWifi()`, else `NetworkType.CONNECTED`
       - `setRequiresCharging(downloadScheduleRequireCharging)`
       - `setRequiresBatteryNotLow(downloadScheduleRequireBatteryNotLow)`
     - Emit a quiet queue-status notification/banner (*"Downloads scheduled for 23:00"* with a **"Download now"** action).
   - Inside `DownloadJob.awaitUntilFinishedOrOffline()`:
     - When started by schedule (not bypassed), compute `windowRemainingMs = minOf(timeoutGuard.remainingMs(), scheduleState.remainingWindowMs)`. When the off-peak window closes, cleanly pause downloads and re-enqueue `ScheduledDownloadWorker` for the next window if `queue.isNotEmpty()`.

#### B. Isolated Offline Library Mode

1. **Data Layer (`OfflineLibraryRepository.kt`):**
   - Queries `DownloadIndexDao` joined with `MangaDao` + `ChapterDao` + `HistoryDao` (plus `LocalSource` **Series** in `mangas` where `source == LocalSource.ID`). **Zero network calls, zero extension invocation.**
   - Supports search by title, sort by Title / Downloaded Chapter Count / Storage Size / Last Read, and computes smart-resume target chapter using the deterministic precedence:
     1. Most recently read downloaded chapter that is `!read && last_page_read > 0`
     2. Any partially read downloaded chapter
     3. First unread downloaded chapter (by `source_order` / chapter number)
     4. First downloaded chapter
2. **UI Entry Points:**
   - Reachable from Downloads queue overflow menu (`⋮ → Offline Library`) and toolbar icon when queue is empty; also toggleable via a Library filter / Quick Access pill.
   - Displays clear **"Offline Mode"** indicator chip and per-**Series** storage badge (`14 ch · 182 MB`).
3. **Reader Session Isolation (`EXTRA_OFFLINE_SESSION`):**
   - Launching `ReaderActivity` from Offline Library passes `EXTRA_OFFLINE_SESSION = true`.
   - In `ReaderViewModel` / `ReaderActivity`:
     - Filter `chapterList` strictly to chapters where `source is LocalSource || downloadManager.isChapterDownloaded(chapter, manga, skipCache = false)`.
     - Guard `updateTrackChapterRead`, `enqueueDeleteReadChapters`, and `downloadAhead` with `if (!isOfflineSession)`.
     - Still persist local `chapter.read`, `chapter.last_page_read`, `chapter.last_page_scroll_fraction`, and `History` unless `incognitoMode` is active.

#### C. Reading Unfinished Downloads (`mihon#4467`)

1. **Pure Page Scanner (`PartialDownloadPages.kt`):**
   - Given a `_tmp` directory's child `(name, uri)` pairs and expected page count, maps each finalized image file back to its 0-based page index using `Downloader`'s exact naming scheme:
     - Matches `^(\d{3,})(?:__(\d{3}))?\.([a-zA-Z0-9]+)$` (excluding `.tmp`, `.nomedia`, `ComicInfo.xml`, `bgm.json`, `audio/`).
     - Groups split parts (`001__001.jpg`, `001__002.jpg`) in natural order under page index `0`; ignores any page index that still has a sibling `<digits>.tmp` file (write still in progress!).
   - Returns `Map<Int, List<UniFile>>` (completed local page files per page index).
2. **`DownloadProvider` & `HttpPageLoader` Integration:**
   - Add `DownloadProvider.findTempChapterDir(chapter, manga, source): UniFile?` checking `<validChapterDirName>_tmp`.
   - In `ChapterLoader.getPageLoader()`:
     - If `isDownloaded` -> `DownloadPageLoader` (unchanged).
     - Else if `source is HttpSource`, pass `tempChapterDirProvider = { downloadProvider.findTempChapterDir(dbChapter, manga, source) }` into `HttpPageLoader`.
     - If the device is **offline** (or user explicitly tapped *"Read saved pages"* on a paused/errored download) and `tempChapterDir` has `≥1` completed page, allow `PartialDownloadPageLoader` (or `HttpPageLoader` offline fallback) to open the completed pages sorted by page number without failing on `source.getPageList()`!
   - In `HttpPageLoader.loadPage(page)`:
     - Before calling `chapterCache` or `source.getImage(page)`, check `PartialDownloadPages.findCompletedPage(tempDir, page.index)`.
     - If found, set `page.stream = { openWithFinalizedFallback(uri, chapter, manga, source) }` and `page.status = Page.State.READY`.
     - **Race-condition safety (downloader finishes mid-read):** If opening the `_tmp` `Uri` throws `FileNotFoundException` or `IOException` because `Downloader` atomically renamed `_tmp` → final directory or `.cbz`, fall back transparently to `DownloadProvider.findChapterDir(chapter, manga, source)` (or `ArchiveReader` if CBZ) before falling back to HTTP!

---

## 3. Split Local Tankōbon Archives with Folder-per-Chapter

### 3.1 Primary-Source Findings

- **[`mihonapp/mihon#4365`](https://github.com/mihonapp/mihon/pull/4365)** (*"Split local archives with a folder per chapter into chapters"*, part of `#4325`):
  - **Exact splitting predicate:** Split an archive into one **Chapter** per folder **only when**:
    1. Its image entries live in **at least 2 distinct folders**, AND
    2. **No folder** (including the archive root `""`) holds loose image files of its own while also containing/being alongside another image-bearing folder.
    3. A single wrapping volume directory (e.g., `Vol 01/Ch 001/001.jpg`, `Vol 01/Ch 002/001.jpg`) **is** split, because `Vol 01/` itself holds zero direct images and its image-bearing folders (`Vol 01/Ch 001`, `Vol 01/Ch 002`) are disjoint leaf folders.
    4. Flat archives (`001.jpg, 002.jpg`), single-folder archives (`Ch 001/001.jpg`), or archives with a loose root cover next to chapter folders (`cover.jpg`, `Ch 001/001.jpg`, `Ch 002/001.jpg`) stay a **single chapter** (preventing unintended breakage of loose-cover archives).
  - **Chapter URL encoding:** `${manga.url}/${archiveFile.name}/${normalizedFolderPath}`. Because POSIX/Android filenames cannot contain `/`, the second path segment uniquely identifies the archive file and everything after it identifies the internal archive folder.
  - **Metadata rule:** Archive-root `ComicInfo.xml` describes the whole volume, so split chapters inherit **only** `date_upload` and `scanlator` (never overriding per-chapter `name` or `chapter_number`!).
  - **Ordering rule:** Sort chapters by archive file natural order first, then by folder natural order inside each archive so multi-volume tankōbon chapters never interleave.

### 3.2 Current AkaRead Baseline & Codebase Seams

- **[`LocalSource.kt`](../app/src/main/java/app/akaread/source/LocalSource.kt):**
  - `getChapterList()` (`lines 552-586`) maps each `File` from `listChapterFiles()` 1-to-1 to a single `SChapter` with `url = "${manga.url}/${chapterFile.name}"`.
  - `getFormat(chapter: SChapter)` (`lines 590-600`) calls `resolveSafeChild(dir, chapter.url)` directly; currently assumes `chapter.url` points to a real filesystem entry.
  - `Format.Archive` (`line 807`) holds only `val file: File`.
- **[`ArchivePageLoader.kt`](../app/src/main/java/app/akaread/ui/reader/loader/ArchivePageLoader.kt):**
  - `getPages()` (`lines 33-78`) enumerates all non-hidden image entries across the entire archive.
- **[`ChapterLoader.kt:99`](../app/src/main/java/app/akaread/ui/reader/loader/ChapterLoader.kt#L99):**
  - Constructs `ArchivePageLoader(format.file.archiveReader(), context.cacheDir)`.

### 3.3 Concrete Implementation Design

1. **Pure Splitting Analyzer (`LocalArchiveChapterSplitter.kt` in `:core:storage` or `:app`):**
   - Input: `entries: Sequence<ArchiveEntry>` (path + `isFile`).
   - Normalize each entry path (`\` → `/`, strip leading/trailing `/`, reject any entry containing `..` or `\u0000`), ignore hidden dot-entries (`ArchiveFormat.isHiddenEntry`), `__MACOSX/*`, `ComicInfo.xml`, and audio sidecars.
   - Filter to image entries by extension (`LocalSource.SUPPORTED_IMAGE_EXTENSIONS`, avoiding expensive full-stream magic-byte probing during chapter-list enumeration unless extension is absent).
   - Extract parent folder path `dir = path.substringBeforeLast('/', "")` for every image entry.
   - Collect `imageDirs: Set<String>`.
   - **Split eligibility check:**
     - Must have `imageDirs.size >= 2`.
     - `"" !in imageDirs` (no loose root images).
     - For every pair `(a, b)` in `imageDirs` with `a != b`, `!b.startsWith("$a/")` (no folder with images is an ancestor of another image-bearing folder).
   - Compute `commonPrefix` (e.g., `Vol 01/`) and strip it for chapter display names (`Ch 001` or `Vol 01 - Ch 001` when archive name has volume context, preserving original relative `folderPath` in `chapter.url`!).
   - Return `SplitResult.SingleChapter` or `SplitResult.SplitChapters(folders: List<ArchiveChapterFolder>)` sorted by `folderPath.compareToCaseInsensitiveNaturalOrder(...)`.
2. **Path-Safe Resolution in `LocalSource.kt`:**
   - Extend `LocalSource.Format.Archive(val file: File, val entryFolderPrefix: String? = null)`.
   - Add `resolveChapterTarget(baseDirs: List<File>, chapterUrl: String): ResolvedLocalChapter?`:
     - First try exact file match via `resolveSafeChild(dir, chapterUrl)`.
     - If not found and `chapterUrl` has ≥3 `/`-separated segments (`<mangaDir>/<archiveFile>/<folder...>`):
       - Split `<mangaDir>/<archiveFile>` vs `<entryFolder>`.
       - Verify `<mangaDir>/<archiveFile>` via `resolveSafeChild(dir, mangaAndArchive)` (ensuring strict canonical prefix confinement inside `baseDir`!).
       - Validate `<entryFolder>` has no `..`, `\u0000`, leading `/`, or Windows drive prefix (`C:`).
       - Confirm resolved file is a regular file with `ArchiveFormat.isSupportedArchiveExtension(file.extension)`.
   - In `getChapterList()`:
     - For each `Format.Archive`, run `LocalArchiveChapterSplitter.analyze(...)` inside `reader.useEntries { ... }` (gracefully catching `EncryptedArchiveException` → emit single unsplit chapter so locked archives remain visible!).
     - If split: create one `SChapter` per folder with `url = "${manga.url}/${chapterFile.name}/${folder.normalizedPath}"`, `name = folder.displayName`, `date_upload = chapterFile.lastModified()`.
     - Apply root `ComicInfo.xml` ONLY for `date_upload` and `scanlator` (and apply folder-local `<folderPath>/ComicInfo.xml` in full if present).
     - Sort chapters by `(archiveFile.chapterDisplayName() DESC/ASC natural, folder.normalizedPath natural)` before running `ChapterRecognition.parseChapterNumbers`.
3. **Scoped `ArchivePageLoader`:**
   - Add `private val entryFolderPrefix: String? = null` constructor parameter.
   - When non-null (`normalizedPrefix = "$prefix/"`), filter `fileEntries` to those whose normalized path starts with `normalizedPrefix` and has no further `/` subdirectory (direct children of that chapter folder), and scope BGM/SFX sidecar resolution to that folder first with archive-root fallback.
4. **Migration / UX Guardrail:**
   - Existing users with tankōbon archives will see single-volume chapters replaced by per-folder chapters on next refresh (losing single-chapter read markers, as documented in `mihon#4365`). Gate behind a preference `splitLocalTankobonArchives` (default `true` for new installs, clearly explained in Local Source / Library settings so users who prefer single-volume chapters can opt out).

---

## 4. Encrypted Archive Password Manager Backed by Android Keystore

### 4.1 Primary-Source Findings & Binary Verification of `libarchive 3.8.8`

- **Direct binary & JNI inspection of AkaRead's bundled `me.zhanghai.android.libarchive:library:1.1.7`:**
  - Inspected `classes.jar` (`javap`) and `arm64-v8a/libarchive-jni.so` (`strings`) in the local Gradle cache.
  - **Compiled version & crypto backend:** `libarchive 3.8.8` linked against **`mbedTLS`** (`archive_mbedtls_version`, `mbedtls_aes_crypt_cbc/ctr/ecb/gcm`, hardware `mbedtls_aesce_*` AESCE acceleration).
  - **JNI methods ALREADY exposed in `me.zhanghai.android.libarchive.Archive` & `ArchiveEntry`:**
    - `Archive.readAddPassphrase(long archive, byte[] passphrase)`
    - `Archive.readSetPassphraseCallback(long archive, T clientData, Archive.PassphraseCallback<T> callback)`
    - `Archive.readHasEncryptedEntries(long archive): int` (returns `READ_FORMAT_ENCRYPTION_UNSUPPORTED = -2`, `READ_FORMAT_ENCRYPTION_DONT_KNOW = -1`, `0` = none, `> 0` = encrypted entries count)
    - `ArchiveEntry.isDataEncrypted(long entry): boolean`
    - `ArchiveEntry.isMetadataEncrypted(long entry): boolean`
    - `ArchiveEntry.isEncrypted(long entry): boolean`
    - `ArchiveException.getCode(): int` & `Archive.errorString(long archive): byte[]`
  - **CRITICAL FORMAT LIMITATION (verified against `libarchive/libarchive` source and binary strings in `libarchive-jni.so`):**
    - `libarchive-jni.so` contains the exact upstream diagnostic strings: `"Reading encrypted data is not currently supported"` and `"The %s is encrypted, but currently not supported"`.
    - **ZIP / CBZ:** **Fully supported** — traditional ZipCrypto AND WinZip AES-128/192/256 decryption work out-of-the-box via `Archive.readAddPassphrase()`.
    - **RAR / CBR (RAR4 & RAR5) and 7z / CB7:** `libarchive 3.8.8` can parse headers and detect encryption (`readHasEncryptedEntries > 0`, `ArchiveEntry.isEncrypted`), **but data decryption is NOT implemented in upstream libarchive** (reading entry data throws `ArchiveException` with code `ERRNO_FAILED` and message `"Reading encrypted data is not currently supported"`).
    - **Licensing note on alternatives:** Do **not** bundle RARLAB's `UnRAR` library (its source license prohibits reverse-engineering/creating RAR compressors and conflicts with strict FOSS/Apache-2.0 distribution). Apache Commons Compress (`org.apache.commons:commons-compress`) supports 7z AES-256 + SHA-256 KDF in pure Java if 7z decryption is ever prioritized later, but Phase 1 needs **0 new dependencies** by supporting encrypted **ZIP/CBZ** natively in `libarchive` while surfacing a clear, typed error for encrypted RAR/7z.
- **[`ollm/OpenComic`](https://github.com/ollm/OpenComic) (`scripts/file-manager/file-password.js`, `templates/dialog.file.pass.html`):**
  - UX pattern: When opening a locked archive, automatically try (1) the password stored specifically for that archive, (2) any password stored for the parent **Series**, and (3) the user's saved password list (MRU order) before prompting with a password dialog offering *"Remember for this file / Remember for this series / Save to password vault"*.
- **Android Keystore primary docs (`android.security.keystore.KeyGenParameterSpec`):**
  - `minSdk = 26` guarantees native `AndroidKeyStore` AES-256-GCM hardware-backed key generation (`KeyProperties.KEY_ALGORITHM_AES`, `BLOCK_MODE_GCM`, `ENCRYPTION_PADDING_NONE`, `setKeySize(256)`, `setRandomizedEncryptionRequired(true)`).
  - Never persist Keystore-encrypted blobs in AkaRead `.akabk` **Backups** or Android Auto Backup (hardware keys are device-bound and non-exportable).

### 4.2 Current AkaRead Baseline & Codebase Seams

- **[`ArchiveReader.kt`](../core/storage/src/main/java/app/akaread/util/storage/archive/ArchiveReader.kt) & [`ArchiveInputStream.kt`](../core/storage/src/main/java/app/akaread/util/storage/archive/ArchiveInputStream.kt):**
  - `ArchiveInputStream` calls `Archive.readNew()` → `setCharset(UTF-8)` → `readSupportFilterAll` → `readSupportFormatAll` → `readOpenMemoryUnsafe(buffer, size)` (`lines 21-25`) without calling `readAddPassphrase`.
  - Any encrypted archive fails with a raw `ArchiveException` when `Archive.readData` is called (in `ImageUtil.isImage` during `ArchivePageLoader.getPages()` or during `LocalSource` cover/ComicInfo extraction).
- **[`LocalSource.kt`](../app/src/main/java/app/akaread/source/LocalSource.kt):**
  - `browseLocalManga` (`line 277`), `resolveMangaMetadata` (`line 369`), `getChapterList` (`line 572`), and `openFirstChapterImage` (`line 646`) all open archives unconditionally.
- **[`ChapterLoader.kt`](../app/src/main/java/app/akaread/ui/reader/loader/ChapterLoader.kt) & [`ReaderActivity.kt`](../app/src/main/java/app/akaread/ui/reader/ReaderActivity.kt):**
  - Errors thrown by `PageLoader.getPages()` transition `ReaderChapter.State.Error(e)`; no interactive password-prompt recovery flow exists yet.
- **[`backup_rules.xml`](../app/src/main/res/xml/backup_rules.xml):**
  - Includes only `akaread.db` and `tachiyomi.db`, so files in `context.noBackupFilesDir` are excluded from Android Auto Backup by default.

### 4.3 Concrete Implementation Design

#### A. Android Keystore Vault (`ArchivePasswordVault.kt` in `:core:storage`)

- **Crypto abstraction:** Inject `interface KeystoreCipher { fun encrypt(plaintext: ByteArray, aad: ByteArray): ByteArray; fun decrypt(ciphertext: ByteArray, aad: ByteArray): ByteArray }` so JVM unit tests run deterministically with a software AES-256-GCM test key while production uses `AndroidKeystoreCipher(alias = "akaread_archive_vault_v1")`.
- **Android Keystore key parameters:**
  - `KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")`
  - `KeyGenParameterSpec.Builder(alias, PURPOSE_ENCRYPT or PURPOSE_DECRYPT)`
  - `setBlockModes(BLOCK_MODE_GCM)`, `setEncryptionPaddings(ENCRYPTION_PADDING_NONE)`, `setKeySize(256)`, `setRandomizedEncryptionRequired(true)`.
  - Wire format of `context.noBackupFilesDir/archive_passwords.enc`: `magic("AKAP", 0x01) || ivLen(1 byte, 12) || iv(12 bytes) || gcmCiphertextWith128BitTag`, with AAD = `magic || alias`. Written atomically via temp file + rename.
  - Handle `KeyPermanentlyInvalidatedException` / corrupted vault gracefully by resetting the vault file and notifying the user rather than crashing.
- **Stored Vault Schema (JSON encrypted inside the GCM blob):**
  - `byArchiveKey: Map<String, String>` — key = `sha256(canonicalArchivePath)` (or SAF `Uri` string)
  - `bySeriesKey: Map<String, String>` — key = `sha256(seriesUrl)`
  - `savedPasswords: List<SavedPasswordEntry>` — `{ id, label, password, lastUsedAt }` ordered MRU
- **Security invariants:**
  - Zero transient `ByteArray` / `CharArray` passphrases after `Archive.readAddPassphrase()` returns.
  - Strictly excluded from AkaRead `.akabk` **Backups** (lives in `noBackupFilesDir`, not in `PreferenceStore` or Room) and from Android Auto Backup.
  - Never log passwords, filenames with passwords, or vault contents in `Timber` or crash logs.

#### B. `ArchiveReader` & `ArchiveInputStream` Encryption Support

- Add typed exception in `:core:storage`:
  ```kotlin
  enum class EncryptedArchiveErrorReason {
      PASSPHRASE_REQUIRED,
      WRONG_PASSPHRASE,
      FORMAT_UNSUPPORTED, // e.g., encrypted RAR/RAR5/7z on libarchive 3.8.8
  }

  class EncryptedArchiveException(
      val reason: EncryptedArchiveErrorReason,
      val archiveFormat: String? = null,
      cause: Throwable? = null,
  ) : IOException(...)
  ```
- Update `ArchiveReader(pfd: ParcelFileDescriptor, passphrases: List<CharArray> = emptyList())` (copying and wiping internal `CharArray`s in `close()`):
  - In `ArchiveInputStream` init, BEFORE `Archive.readOpenMemoryUnsafe`:
    - For each passphrase in `passphrases`, encode UTF-8 bytes, call `Archive.readAddPassphrase(archive, utf8Bytes)`, and immediately `utf8Bytes.fill(0)`.
  - In `ArchiveInputStream.read(...)` / `getNextEntry()`:
    - Catch `ArchiveException`; inspect `Archive.errorString(archive)` and `Archive.readHasEncryptedEntries(archive)` / `ArchiveEntry.isEncrypted(entry)`:
      - If message contains `"not currently supported"` or `"Encryption is not supported"` or `readHasEncryptedEntries == READ_FORMAT_ENCRYPTION_UNSUPPORTED` → throw `EncryptedArchiveException(FORMAT_UNSUPPORTED, format)`.
      - If message contains `"Passphrase required"` or `"Encryption needs passphrase"` → throw `EncryptedArchiveException(PASSPHRASE_REQUIRED)`.
      - If message contains `"Incorrect passphrase"` or `"Wrong passphrase"` (or data decryption fails while `passphrases.isNotEmpty()`) → throw `EncryptedArchiveException(WRONG_PASSPHRASE)`.
- **Auto-trial order when opening an archive:**
  1. Archive-specific password from `ArchivePasswordVault`
  2. Series-specific password from `ArchivePasswordVault`
  3. MRU global vault passwords (capped at e.g. 20 entries to prevent UI stalls on high-iteration PBKDF2 WinZip AES headers)
  4. If all fail → throw `EncryptedArchiveException(PASSPHRASE_REQUIRED or WRONG_PASSPHRASE)`.
- **UI Touchpoints:**
  - `ReaderActivity`: When `ReaderChapter.State.Error(e)` carries `EncryptedArchiveException`:
    - If `FORMAT_UNSUPPORTED`: show clear error state (*"Encrypted RAR/7z archives aren't supported yet; re-pack as encrypted CBZ or decrypt first"*).
    - If `PASSPHRASE_REQUIRED` / `WRONG_PASSPHRASE`: open Compose password prompt dialog (masked input, scope selector: *This session only / This archive / This series / Vault*) → save if opted-in → retry `ChapterLoader.loadChapter()`.
  - `SecuritySettingsScreen`: Add **"Archive Password Vault"** management screen (gated behind app biometric/device credential lock when enabled) to list labels, add/delete saved passwords, or wipe the vault.
  - `LocalSource`: Catch `EncryptedArchiveException` in `browseLocalManga` (skip cover extraction), `resolveMangaMetadata` (skip `ComicInfo.xml` extraction), and `getChapterList` (skip splitting, list as single chapter).

---

## 5. Export Series to Local Source & Flat E-Reader CBZ / FXL-EPUB 3.3

### 5.1 Primary-Source Findings

- **[`mihonapp/mihon#2390`](https://github.com/mihonapp/mihon/pull/2390)** (*"Adding option to export to local source"*, closes `#2166`): adds a **Series** toolbar action copying every downloaded chapter (folder or `.cbz`), cover image, and `ComicInfo.xml` metadata into the **Local Source** folder without needing migration or manual file-manager moves.
- **[`mihonapp/mihon#3224`](https://github.com/mihonapp/mihon/pull/3224)** (*"Add 'Export for e-reader' feature to export downloaded/local manga as single `*.cbz`"*):
  - Single flat CBZ with all pages at archive root (no subdirectories) using zero-padded `<chapterIdx>_<pageIdx>.<ext>` filenames (`0001_0001.jpg`) for universal Tolino/Kobo/Kindle/KOReader sorting.
  - Transparently reads both folder and archive downloaded chapters AND **Local Source** chapters.
  - Writes to `<base storage>/exports/` with `.nomedia` (or user-picked SAF destination).
- **[W3C EPUB 3.3 Specification](https://www.w3.org/TR/epub-33/) (Fixed-Layout Documents)**:
  - ZIP container requirement: `mimetype` MUST be the **first** entry, uncompressed (`STORED`, no extra field), exact UTF-8 ASCII bytes `application/epub+zip`.
  - Required container files: `META-INF/container.xml` → `OEBPS/content.opf`, `OEBPS/nav.xhtml` (`properties="nav"`).
  - Required FXL OPF metadata:
    - `<meta property="rendition:layout">pre-paginated</meta>`
    - `<meta property="rendition:spread">landscape</meta>` (or `none` / `auto`)
    - `<meta property="rendition:orientation">auto</meta>`
    - `<meta property="dcterms:modified">YYYY-MM-DDThh:mm:ssZ</meta>`
    - `<spine page-progression-direction="rtl">` (for manga) or `"ltr"` (for Western comics/webtoons)
    - Per-spine-item `properties="page-spread-right"` / `"page-spread-left"` / `"page-spread-center"` (for double-page spreads where `width > height`).
  - Per-page XHTML (`OEBPS/xhtml/p0001.xhtml`) MUST include `<meta name="viewport" content="width=W, height=H"/>` matching the actual image pixel dimensions (or target device preset dimensions).
- **[Kindle Comic Converter (`ciromattia/kcc`)](https://github.com/ciromattia/kcc) Device Presets:**
  - Kindle Scribe: **`1860 × 2480`** (300 PPI, 10.2″); Kindle Paperwhite 11/12: `1236 × 1648` / `1264 × 1680`; Kobo Sage: `1440 × 1920`; Kobo Libra 2 / Colour: `1264 × 1680`; Kobo Elipsa 2E: `1404 × 1872`.
  - Kindle/Send-to-Kindle FXL compatibility metadata in `content.opf`: `<meta name="fixed-layout" content="true"/>`, `<meta name="original-resolution" content="1860x2480"/>`, `<meta name="book-type" content="comic"/>`, `<meta name="RegionMagnification" content="false"/>`, `<meta name="primary-writing-mode" content="horizontal-rl"/>` (when RTL).

### 5.2 Current AkaRead Baseline & Codebase Seams

- **[`StorageManager.kt`](../core/storage/src/main/java/app/akaread/data/storage/StorageManager.kt):** Manages `autobackup`, `local`, and `downloads` under `baseStorageDirectory` (`lines 249-253`). Adding `EXPORTS_PATH = "exports"` + `getExportsDirectory()` with `createNoMedia = true` fits cleanly.
- **[`LibraryExporter.kt`](../core/storage/src/main/java/app/akaread/data/export/LibraryExporter.kt):** Currently CSV-only.
- **[`EpubFile.kt`](../core/storage/src/main/java/app/akaread/util/storage/EpubFile.kt):** Already reads EPUB 3.3 FXL (`EpubFixedLayoutMetadata`, `parseFixedLayoutMetadata`) — can be used directly in JVM unit tests to roundtrip-validate every EPUB produced by the new writer!
- **[`InMemoryCbzBuilder.kt`](../app/src/main/java/app/akaread/data/download/InMemoryCbzBuilder.kt) & [`ZipWriter.kt`](../core/storage/src/main/java/app/akaread/util/storage/archive/ZipWriter.kt):** Existing STORED ZIP builders; note `ZipOutputStream` in `java.util.zip` is pure JVM and lets us write `mimetype` STORED + XHTML/OPF DEFLATED + images STORED in one streaming pass!

### 5.3 Concrete Implementation Design

1. **Unified Export Pipeline (`SeriesExporter` + `SeriesExportJob` WorkManager FGS):**
   - Runs as a `CoroutineWorker` with `FOREGROUND_SERVICE_TYPE_DATA_SYNC`, `DataSyncTimeoutGuard`, and progress notification (chapter X of Y, cancellable).
   - Shared `ChapterPageSource` abstraction that streams ordered pages from:
     - Downloaded directory chapter (`DownloadProvider.findChapterDir`)
     - Downloaded `.cbz` chapter (`ArchiveReader`)
     - **Local Source** chapter (Directory, Archive incl. split tankōbon folder, EPUB, PDF)
   - User-selectable export scope: **All downloaded/local chapters**, **Selected chapters**, or **Unread downloaded chapters**, honoring the **Series**'s chapter sort order (ascending by chapter number by default for e-readers!).
2. **Target 1 — Export to Local Source (`LocalSourceExporter.kt`):**
   - Target dir: `StorageManager.getLocalSourceDirectory()` → `DiskUtil.buildValidFilename(manga.title)` (verified via `LocalSource.resolveSafeChild` to prevent path traversal).
   - Copies each chapter (preserving `.cbz` or packing unpacked folder to `.cbz` if requested), copies cover from `CoverCache` → `cover.jpg`, writes `ComicInfo.xml` via `LocalSource.writeComicInfoMetadata`, and ensures `.nomedia`.
   - Atomic per-chapter copy via `.tmp` + rename so cancellation never leaves half-written archives in **Local Source**.
3. **Target 2 — Flat E-Reader CBZ (`FlatCbzExporter.kt`):**
   - Output file: `<exports>/<sanitizedTitle>.cbz` (or user SAF `ACTION_CREATE_DOCUMENT` URI).
   - Streaming `ZipOutputStream` with `ZipEntry.STORED` (precomputed CRC32/size per image via streaming buffer or temp file — bounded memory, never loading whole volume into RAM!):
     - Optional `0000_0000_cover.<ext>`
     - Entries named `${chapterNumPadded}_${pageNumPadded}.${ext}` (e.g. `0001_0001.jpg`, widening digits if `>9999`)
     - Optional root `ComicInfo.xml` with `Series`, `Writer`, `Penciller`, `Summary`, `Genre`, `LanguageISO`, `PageCount`, `Manga = YesAndRightToLeft` when RTL.
4. **Target 3 — Fixed-Layout EPUB 3.3 (`EpubFxlExporter.kt` in `:core:storage`):**
   - Pure Kotlin/JVM core (`EpubFxlWriter`) decoupled from Android `Bitmap` via an injectable `PageImageTranscoder` interface so the EPUB structure, XML escaping, `mimetype` STORED invariant, TOC, RTL/LTR spine, and `EpubFile` roundtrip are 100% testable in plain JUnit 4!
   - **Device Presets (`EreaderExportPreset` enum):**
     - `ORIGINAL` (passthrough bytes, inspect dimensions with `BitmapFactory.Options.inJustDecodeBounds = true`)
     - `KINDLE_SCRIBE` (`1860×2480`, JPEG Q85, optional 16-level grayscale)
     - `KINDLE_PAPERWHITE` (`1264×1680`)
     - `KOBO_SAGE` (`1440×1920`)
     - `KOBO_LIBRA` (`1264×1680`)
     - `KOBO_ELIPSA` (`1404×1872`)
   - **EPUB 3.3 structure emitted:**
     - Entry 0: `mimetype` (`STORED`, `application/epub+zip`, exact 20 bytes, CRC32 `0x2cab616f`).
     - `META-INF/container.xml` (`DEFLATED`).
     - `OEBPS/content.opf` (`DEFLATED`, valid XML 1.0 with strict entity escaping on title/author/description, `rendition:layout=pre-paginated`, `rendition:spread=landscape`, `page-progression-direction=rtl|ltr`, Kindle FXL meta tags when a Kindle preset is chosen).
     - `OEBPS/nav.xhtml` (`DEFLATED`, EPUB 3 `<nav epub:type="toc">` linking every exported **Chapter**'s first page!).
     - `OEBPS/style.css` (`DEFLATED`, zero margins, `width: 100%; height: 100%; object-fit: contain`).
     - `OEBPS/images/c0001_p0001.jpg` (`STORED` — already compressed imagery, zero wasted CPU) + `OEBPS/xhtml/c0001_p0001.xhtml` (`DEFLATED`, `<meta name="viewport" content="width=W, height=H"/>`).
     - Automatic `page-spread-center` on landscape double-page spreads (`width > height`) and alternating `page-spread-right` / `page-spread-left` (RTL) or `left`/`right` (LTR) on single pages.
   - **Memory cap:** Transcode & write one page at a time; recycle each `Bitmap` immediately after compressing into the entry buffer; enforce max output pixel dimensions to avoid OOM on tall webtoon strips (auto-split tall strips > 3× preset height into page-sized slices when exporting to FXL EPUB).

---

## 6. Calibre Wireless Push (Clean-Room Smart Device App Protocol)

### 6.1 Primary-Source Wire Protocol Specification

Verified directly against Calibre's official Smart Device App driver specification (`kovidgoyal/calibre`, `src/calibre/devices/smart_device_app/driver.py`, `PROTOCOL_VERSION = 1`). **Zero GPL code is copied**; below is the clean-room wire-protocol contract that any interoperable client must speak with Calibre desktop's *"Connect/share → Start wireless device connection"*.

#### A. LAN Discovery

1. **mDNS / DNS-SD:** Calibre publishes service type `_calibresmartdeviceapp._tcp.` with its listening TCP port (default `9090`). On Android, browse via `android.net.nsd.NsdManager`.
2. **UDP Broadcast Fallback:** Calibre listens on the first available port in `BROADCAST_PORTS = [54982, 48123, 39001, 44044, 59678]`. Client broadcasts a short UDP datagram (e.g., `"hi there"`) to `255.255.255.255` (or subnet broadcast) across those 5 ports. Calibre replies directly to the sender's IP/port with UTF-8:
   ```text
   calibre wireless device client (on <hostname>);<content_server_port>,<wireless_port>
   ```
3. **Manual Entry Fallback:** User enters `<host>:<port>` directly (e.g., for VLANs/Tailscale where broadcast/mDNS does not traverse).

#### B. TCP Framing

Every JSON control message in both directions is framed as:

```text
<ascii_decimal_byte_length>[<opcode_int>,<json_object>]
```

- There is **no delimiter or newline** between the ASCII digits and the opening `[` (`0x5B`).
- `<ascii_decimal_byte_length>` is the exact UTF-8 byte length of the JSON array `[opcode, payload]`.
- To parse: read bytes digit-by-digit (`'0'..'9'`) until `[` (bounded to e.g. 10 digits / max 16 MiB control frame to prevent DoS), parse `length`, then read exact `length - 1` remaining bytes after `[` and decode UTF-8 JSON array `[opcode, payload]`.

#### C. Verified Opcode Table (`PROTOCOL_VERSION = 1`)

| Opcode | Name | Direction | Purpose |
| --- | --- | --- | --- |
| `0` | `OK` | Client → Server | Success response carrying JSON payload |
| `1` | `SET_CALIBRE_DEVICE_INFO` | Server → Client | Push device metadata (UUID, name, date) |
| `2` | `SET_CALIBRE_DEVICE_NAME` | Server → Client | Rename device |
| `3` | `GET_DEVICE_INFORMATION` | Server → Client | Query `device_info`, `version`, `device_version` |
| `4` | `TOTAL_SPACE` | Server → Client | Query total bytes |
| `5` | `FREE_SPACE` | Server → Client | Query `free_space_on_device` (bytes) |
| `6` | `GET_BOOK_COUNT` | Server → Client | Query count + stream existing books' metadata (`count`, `willStream`, `willScan`) |
| `7` | `SEND_BOOKLISTS` | Server → Client | Sync collections/booklists |
| `8` | `SEND_BOOK` | Server → Client | Push a book file (`lpath`, `length`, `metadata`, `thisBook`, `totalBooks`, `willStreamBooks`, `willStreamBinary`, `wantsSendOkToSendbook`) followed by `length` raw binary bytes |
| `9` | `GET_INITIALIZATION_INFO` | Server → Client | Initial handshake + capability negotiation + password challenge |
| `11` | `BOOK_DONE` | Bidirectional | End-of-book signal |
| `12` | `NOOP` | Server → Client | Keepalive / progress / eject (`{"ejecting": true}`) |
| `13` | `DELETE_BOOK` | Server → Client | Request deletion of `lpaths: [...]` (client replies `OK` + one `{uuid}` per deleted book) |
| `14` | `GET_BOOK_FILE_SEGMENT` | Server → Client | Fetch book from device (optional; may return `ERROR` if receive-only) |
| `15` | `GET_BOOK_METADATA` | Server → Client | Request metadata for book |
| `16` | `SEND_BOOK_METADATA` | Server → Client | Server sends updated metadata for a book |
| `17` | `DISPLAY_MESSAGE` | Server → Client | `messageKind`: `1=PASSWORD_ERROR`, `2=UPDATE_NEEDED`, `3=SHOW_TOAST` |
| `18` | `CALIBRE_BUSY` | Server → Client | Another device is connected (`otherDevice`) |
| `19` | `SET_LIBRARY_INFO` | Server → Client | Library name, UUID, `otherInfo` |
| `20` | `ERROR` | Client → Server | Error response `{"message": "..."}` |
| `21`/`22` | `GET_COLLECTIONS` / `UPDATE_COLLECTIONS` | Server → Client | Collection sync |

#### D. Handshake, Auth & Binary Upload Flow

1. Client opens TCP socket to Calibre (`<host>:<wireless_port>`).
2. Calibre immediately sends `GET_INITIALIZATION_INFO (9)` with `{serverProtocolVersion: 1, validExtensions, passwordChallenge, currentLibraryName, currentLibraryUUID, calibre_version, canSupportUpdateBooks, canSupportLpathChanges}`.
3. **Password authentication (protocol-mandated SHA-1):** If `passwordChallenge` is non-empty, client computes:
   ```kotlin
   // Protocol constraint: Calibre smart_device_app verifies lowercase hex SHA-1(UTF8(password) + UTF8(challenge)).
   passwordHash = sha1Hex(password.toByteArray(UTF_8) + challenge.toByteArray(UTF_8))
   ```
   *(Because Calibre's wireless protocol runs over plaintext LAN TCP without TLS, display a visible warning when connecting on non-private/untrusted networks.)*
4. Client replies `OK (0)` with required capability flags (`driver.py` rejects clients unless all 4 streaming flags are `true`):
   - `versionOK = (serverProtocolVersion == 1)`
   - `appName = "AkaRead"`
   - `acceptedExtensions = ["cbz", "cbr", "cb7", "cbt", "epub", "pdf"]`
   - `maxBookContentPacketLen = 65536`
   - `passwordHash = computedHash`
   - `canStreamBooks = true`, `canStreamMetadata = true`, `canReceiveBookBinary = true`, `canDeleteMultipleBooks = true`
   - `canSendOkToSendbook = true`, `canAcceptLibraryInfo = true`, `canUseCachedMetadata = false`
5. Calibre sends `GET_DEVICE_INFORMATION (3)` → `SET_LIBRARY_INFO (19)` → `FREE_SPACE (5)` → `GET_BOOK_COUNT (6)` (client reports books currently in AkaRead's **Local Source** or `count = 0` for pure inbox mode) → `SEND_BOOKLISTS (7)`.
6. When the desktop user clicks **"Send to device"** in Calibre:
   - Calibre sends `SEND_BOOK (8)` with `{lpath, length, metadata, thisBook, totalBooks, willStreamBooks: true, willStreamBinary: true, wantsSendOkToSendbook: true}`.
   - Because `canSendOkToSendbook = true`, Calibre waits for client's `OK (0)` `{lpath: finalLpath}` (or `ERROR (20)` `{message}` to reject).
   - Calibre then streams **exact `length` raw bytes** on the same TCP socket (no length prefixes around binary chunks!).
   - Client reads exact `length` bytes into a `.tmp` file, atomically renames into **Local Source**, and waits for the next control frame.

### 6.2 Current AkaRead Baseline & Codebase Seams

- **[`LocalSource.kt`](../app/src/main/java/app/akaread/source/LocalSource.kt) & [`LocalArchiveImporter.kt`](../app/src/main/java/app/akaread/source/LocalArchiveImporter.kt):** Existing **Local Source** import & safe path resolution (`LocalSource.resolveSafeChild`, `StorageManager.getLocalSourceDirectory()`).
- **[`AndroidManifest.xml:9`](../app/src/main/AndroidManifest.xml#L9):** Already declares `android.permission.ACCESS_LOCAL_NETWORK` (required on Android 16/17 for LAN sockets + mDNS!).
- **Zero existing Calibre code** in AkaRead.

### 6.3 Concrete Implementation Design

- **Module & Classes (`app.akaread.data.calibre`):**
  - `CalibreWireCodec.kt` (pure JVM): encodes/decodes `<byteLen>[opcode, json]`, enforces max control frame size (`16 MiB`), computes `passwordHash`, validates `CalibreBroadcastResponse.parse(...)`.
  - `CalibrePathSanitizer.kt` (pure JVM): maps Calibre's `(lpath, metadata.series, metadata.title)` into a strictly confined **Local Source** path `<sanitizedSeries>/<sanitizedFilename>.<ext>`:
    - Rejects disallowed extensions (allowlist: `cbz`, `cbr`, `cb7`, `cbt`, `epub`, `pdf`).
    - Strips leading `/`, rejects `..`, `\u0000`, drive letters, and verifies canonical path stays strictly under `localSourceDir`.
    - Enforces `length >= 0` and checks available disk space (`DiskUtil.getAvailableStorageSpace` >= `length + MIN_FREE_MARGIN`) before replying `OK`.
  - `CalibreDiscoveryClient.kt`: runs Android `NsdManager` (`_calibresmartdeviceapp._tcp.`) + UDP broadcast probe on `BROADCAST_PORTS` concurrently, returning discovered `(displayName, host, port)` entries.
  - `CalibreWirelessSession.kt`: clean-room TCP state machine running inside a foreground `CalibreSyncService` (`FOREGROUND_SERVICE_DATA_SYNC`, user-initiated only, auto-disconnects on idle/eject/stop).
  - **Remote deletion safety:** By default, reject `DELETE_BOOK` with `ERROR` (*"Remote deletion disabled in AkaRead"*) unless user explicitly enables *"Allow Calibre to delete pushed files"* AND only for paths tracked in AkaRead's Calibre-received ledger.
  - **Metadata enrichment:** On completed `SEND_BOOK`, optionally write/merge `ComicInfo.xml` in the **Local Source** **Series** directory from Calibre's `metadata` (`series`, `authors`, `comments`, `tags`, `languages`) if no `ComicInfo.xml` exists yet.
  - **Password storage:** Remembered Calibre wireless password stored under `Preference.privateKey("calibre_wireless_password")` (excluded from **Backup**).
  - **UI Entry Point:** **"Receive from Calibre"** action in **Local Source** browse toolbar + **Settings → Data & Storage** showing discovered servers, manual IP:port, optional password, connection state, and live transfer progress.

---

## 7. Crash Safe-Mode ("Restart Without Extensions")

### 7.1 Primary-Source Findings

- **[`mihonapp/mihon#2753`](https://github.com/mihonapp/mihon/pull/2753)** (*"Add an option to restart the app without extensions in the crash screen"*, closes `#2445`):
  - Adds a **"Restart without extensions"** button on `CrashScreen` / `CrashActivity` AND a launcher shortcut (`sc_safe_mode` in `shortcuts.xml`) for cases where an extension crashes startup before `CrashActivity` can even launch.
  - When active, `ExtensionLoader` / `ExtensionManager` skips loading third-party extension APKs and surfaces an active safe-mode banner on Browse/Extensions so the user can uninstall or disable the faulty extension and restart normally.

### 7.2 Current AkaRead Baseline & Critical Multi-Process Seam

- **[`GlobalExceptionHandler.kt`](../app/src/main/java/app/akaread/crash/GlobalExceptionHandler.kt)** (hardened in `a64cbbc92`): captures stack trace (capped at 64 KiB), logs via Timber/Crashlytics, launches `CrashActivity` with `FLAG_ACTIVITY_CLEAR_TOP | FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TASK`, and delegates to the default handler.
- **[`AndroidManifest.xml:365`](../app/src/main/AndroidManifest.xml#L365):**
  ```xml
  <activity
      android:name=".crash.CrashActivity"
      android:exported="false"
      android:process=":error_handler" />
  ```
- **[`App.kt:85-100`](../app/src/main/java/app/akaread/App.kt#L85-L100):** Detects `isErrorHandlerProcess()` and returns early so `:error_handler` does not initialize WorkManager or `ExtensionManager`.
- **[`CrashActivity.kt:100-104`](../app/src/main/java/app/akaread/crash/CrashActivity.kt#L100-L104) & [`CrashScreen.kt:132-142`](../app/src/main/java/app/akaread/crash/compose/CrashScreen.kt#L132-L142):** Currently exposes only **Copy**, **Share crash logs**, and **Restart application** (launches `MainActivity`).
- **[`ExtensionManager.kt:190-210`](../app/src/main/java/app/akaread/extension/ExtensionManager.kt#L190-L210):** `initExtensions()` unconditionally runs `ExtensionLoader.loadExtensions(context)` in `init {}` as soon as `appGraph.extensionManager` is first accessed (which happens in `App.kt:116` via `appGraph.sourceManager` after a 1.5 s delay or earlier on Browse open).
- **CRITICAL MULTI-PROCESS TRAP:** Because `CrashActivity` runs in `:error_handler` while `MainActivity` / `ExtensionManager` run in the main process, mutating `SharedPreferences` from `CrashActivity` is **unsafe** across processes (Android deprecated `MODE_MULTI_PROCESS` in API 23; the main process may still be shutting down or hold a stale in-memory `SharedPreferences` map).

### 7.3 Concrete Implementation Design

1. **Process-Safe State Controller (`ExtensionSafeMode.kt` in `app.akaread.crash`):**
   - Stores a tiny atomic marker file `File(context.noBackupFilesDir, "extension_safe_mode.flag")` (written via temp file + atomic rename; deleted on exit from safe mode).
   - **Why `noBackupFilesDir` file instead of `SharedPreferences`:**
     - Zero cross-process caching staleness between `:error_handler` and main process.
     - Automatically excluded from both AkaRead `.akabk` **Backups** and Android Auto Backup.
     - Readable synchronously in <1 ms during `App.onCreate()` / `ExtensionManager.initExtensions()`.
   - Also tracks rapid crash loops via `File(context.noBackupFilesDir, "startup_crash_timestamps.txt")`: `GlobalExceptionHandler` appends current epoch ms (keeping last 3 entries). If `≥2` crashes occurred within `15_000 ms` of process start (`App.processStartElapsedMs`), `CrashActivity` sets `suggestSafeMode = true` so *"Restart without extensions"* is visually emphasized (filled tonal button) on `CrashScreen`.
2. **Handoff & Launcher Shortcut:**
   - On `CrashActivity`: clicking **"Restart without extensions"** calls `ExtensionSafeMode.enable(this)` AND launches `MainActivity` with `EXTRA_START_IN_SAFE_MODE = true` + `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TASK`, then `finishAffinity()`.
   - `MainActivity.onCreate()` also honors `ACTION_SAFE_MODE` (`app.akaread.action.SAFE_MODE`) from a static launcher shortcut (`res/xml/shortcuts.xml`, registered on the launcher `<activity-alias>` in `AndroidManifest.xml`), calling `ExtensionSafeMode.enable(this)` **before** accessing `appGraph.sourceManager` / `appGraph.extensionManager`.
3. **`ExtensionManager` & `SourceManager` Behavior in Safe Mode:**
   - `ExtensionManager` exposes `val safeModeActive: StateFlow<Boolean>`.
   - In `initExtensions()`:
     - Check `ExtensionSafeMode.isEnabled(context)`.
     - If `true`: **DO NOT call `ExtensionLoader.loadExtensions(context)`** (zero third-party DEX/APK `PathClassLoader` creation!). Instead:
       - Set `_safeModeActive.value = true`.
       - Publish `emptyList()` to `_installedExtensionsFlow`.
       - Populate a lightweight package-only inventory (optional `PackageManager` metadata only, zero `ClassLoader` instantiation!) so the **Extensions** tab still lists installed extension APKs and lets the user **Uninstall** the suspected culprit!
       - Mark `_isInitialized.value = true` and `initialLoadComplete.complete(Unit)` so `SourceManager` finishes loading cleanly.
   - `SourceManager` naturally falls back to `LocalSource`, built-in self-hosted sources, and `StubSource` (preserving **Library** browsing, **Backup** creation, and reading downloaded/local chapters!).
   - Provide `ExtensionManager.exitSafeModeAndReload()`: calls `ExtensionSafeMode.disable(context)`, sets `_safeModeActive.value = false`, and runs `reloadInstalledExtensions()` (or clean app restart).
4. **UI Banner:**
   - Persistent M3 Expressive warning banner at the top of Browse / Extensions (and Library when `safeModeActive == true`): *"Safe mode — extensions are disabled"* with two buttons: **Extensions** (to uninstall offending APK) and **Exit safe mode**.

---

## 8. Cast Reader to TV / Local Browser Remote

### 8.1 Primary-Source Findings

- **[`mihonapp/mihon#3961`](https://github.com/mihonapp/mihon/pull/3961)** (*"Cast to TV: external display and web receiver casting with remote and auto-scroll"*):
  - Zero Google Cast SDK dependency (FOSS-clean, no Play Services bloat).
  - Dual targets behind one shared controller:
    1. **External display target:** Android `android.app.Presentation` on any `DisplayManager.DISPLAY_CATEGORY_PRESENTATION` display (HDMI/USB-C DP Alt Mode, Miracast / Samsung Smart View, Android system Cast Screen to Chromecast / Google TV).
    2. **Web receiver target:** Dependency-free embedded HTTP server serving a receiver HTML page synced via long-polling or SSE, compatible with any Smart TV, console (PS5/Xbox/Switch), or laptop browser on the same LAN.
  - Phone becomes a remote (touchpad pan, page/chapter nav, play/pause auto-scroll, cast-only orientation/fit/background settings that do not alter phone layout) + foreground service notification with Prev / Next / Stop controls.
- **[Android `Presentation` & `DisplayManager` Docs](https://developer.android.com/reference/android/app/Presentation):**
  - Query `DisplayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)` and register `DisplayManager.DisplayListener` in `onStart()`/`onResume()`, unregister in `onStop()`/`onPause()`.
  - Pass Activity context to `Presentation(activity, display)` (never Application context; `Presentation` requires a display window token); dismiss unconditionally in `onStop()` and `onDisplayRemoved()` to avoid `WindowLeaked` / `InvalidDisplayException`.

### 8.2 Current AkaRead Baseline & Codebase Seams

- **[`ReaderActivity.kt`](../app/src/main/java/app/akaread/ui/reader/ReaderActivity.kt) & [`ReaderViewModel.kt`](../app/src/main/java/app/akaread/ui/reader/ReaderViewModel.kt):**
  - Owns current `ReaderChapter`, `ReaderPage` list, active page index, `Viewer` callbacks (`ReaderHost`), and auto-scroll (`AutoScrollSpeed.kt`).
- **[`ReaderComposeChrome.kt`](../app/src/main/java/app/akaread/ui/reader/compose/ReaderComposeChrome.kt):**
  - Top bar / overflow menu seam for a **Cast** action icon + bottom sheet remote overlay.
- **[`AndroidManifest.xml:9`](../app/src/main/AndroidManifest.xml#L9):** Already declares `ACCESS_LOCAL_NETWORK` and `FOREGROUND_SERVICE_DATA_SYNC`.
- **[`SettingsReaderController.kt:272`](../app/src/main/java/app/akaread/ui/setting/SettingsReaderController.kt#L272):** Already accesses `DisplayManager`.

### 8.3 Concrete Implementation Design

#### A. Shared Cast State & Coordinator (`app.akaread.ui.reader.cast`)

- `CastPresentationConfig`: `{ orientation: LANDSCAPE | PORTRAIT | LANDSCAPE_FLIPPED | PORTRAIT_FLIPPED, fitMode: FIT_SCREEN | FIT_WIDTH | FIT_HEIGHT | ORIGINAL, zoom: Float, panX: Float, panY: Float, backgroundColor: Int, imageQuality: Int }`. Completely independent of phone `Viewer` prefs.
- `CastSessionState`: `{ mode: IDLE | EXTERNAL_DISPLAY | WEB_RECEIVER, seriesTitle, chapterName, chapterId, pageIndex, totalPages, pageVersion: Long, config: CastPresentationConfig, serverUrl: String?, pairingToken: String?, connectedClients: Int }`.
- `ReaderCastCoordinator`: observes active `ReaderPage` + `ReaderChapter` from `ReaderViewModel`, pushes updates to active target, and dispatches remote commands (`NEXT_PAGE`, `PREV_PAGE`, `NEXT_CHAPTER`, `PREV_CHAPTER`, `PAN_DELTA`, `SET_ZOOM`, `TOGGLE_AUTOSCROLL`, `STOP`) back to `ReaderHost`.

#### B. Target 1 — External Display (`ReaderExternalPresentation.kt`)

- Subclasses `android.app.Presentation(activity, display)`.
- Displays current page image(s) (decoded off-main-thread at display dimensions with `BitmapFactory` / `inSampleSize`, or tiled for very tall webtoon strips) with independent rotation, fit mode, zoom/pan matrix, and background fill — zero phone chrome.
- Registers `DisplayManager.DisplayListener` in `ReaderActivity`; automatically dismisses on `onDisplayRemoved` or `onStop` (unless user keeps screen on / foreground service active while screen stays awake — note Android destroys `Presentation` when the hosting Activity stops, so keep `FLAG_KEEP_SCREEN_ON` active on phone while casting to `Presentation`).

#### C. Target 2 — Dependency-Free Local HTTP Web Receiver (`LocalCastHttpServer.kt`)

- Pure Kotlin using `java.net.ServerSocket` + coroutine worker pool (`Dispatchers.IO`, bounded `Semaphore(8)` concurrent sockets, 15 s read timeout, max HTTP request header size 8 KiB) — **zero new dependencies** (no Ktor/NanoHTTPD needed!).
- **Bind policy:** Never started until user explicitly selects *"Cast → Web browser receiver"*. Binds to active Wi-Fi LAN IPv4 address (or `0.0.0.0` ephemeral/configured port default `8765`, falling back to OS-assigned free port if busy). Stops immediately on Reader exit, notification **Stop**, or 30-minute idle timeout.
- **Security Hardening (MANDATORY INVARIANTS):**
  1. **Per-session CSPRNG token:** Generate 128-bit token via `SecureRandom` (base64url, 22 chars) + optional human-typeable 6-digit PIN (`000000..999999`, rate-limited to 5 attempts/min per IP with constant-time `MessageDigest.isEqual` check) exchanging for an `HttpOnly; SameSite=Strict` session cookie.
  2. **All routes authenticated** (except minimal `/pair` PIN entry page if PIN mode is used, and `/` when carrying valid `?t=<token>` which immediately sets the session cookie and redirects to `/` stripping the query token from browser history!). Missing/invalid token returns `401 Unauthorized`.
  3. **Zero filesystem / path-traversal surface:** `/api/page/{chapterId}/{pageIndex}` resolves ONLY against the **currently active** `ReaderChapter`'s in-memory `List<ReaderPage>` (`page.stream?.invoke()`). Rejects any non-matching `chapterId`, out-of-bounds `pageIndex`, or non-numeric segment with `404`. Never maps URLs to disk paths!
  4. **Hardened HTTP response headers:**
     - `Cache-Control: no-store, no-cache, must-revalidate` (prevents TV browsers from caching pages on disk)
     - `X-Content-Type-Options: nosniff`
     - `X-Frame-Options: DENY`
     - `Content-Security-Policy: default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src 'self' blob: data:; connect-src 'self'`
     - Validate `Host` header and reject cross-origin `Origin` headers (`403 Forbidden`) to block DNS-rebinding & LAN CSRF from malicious websites open on the user's PC!
  5. **Incognito & `FLAG_SECURE` guard:** If `preferences.incognitoMode().get()` or `securityPreferences.secureScreen()` is active, show an explicit confirmation dialog warning that casting transmits pages unencrypted over local Wi-Fi before starting `LocalCastHttpServer`.
- **Receiver Web Page & Sync Protocol:**
  - Single embedded self-contained HTML/CSS/JS string (~4 KB) served at `/`.
  - Uses long-polling `GET /api/state?since=<version>` (20 s server hold, wakes immediately on `MutableStateFlow` change) — works reliably across legacy Smart TV WebKit/Tizen/webOS/PlayStation browsers where WebSockets or SSE often stall!
  - Preloads `pageIndex + 1` in background `Image()` for instant zero-flicker page turns.
  - Phone UI displays LAN URL + QR code (either tiny pure-Kotlin QR v2–v4 generator or optional copy/share URL) + Remote Control bottom sheet (touchpad pan, prev/next, zoom, fit, rotation, stop) + ongoing foreground notification (`FOREGROUND_SERVICE_DATA_SYNC`) with Prev / Next / Stop actions.

---

## 9. Yamtrack Self-Hosted Tracker

### 9.1 Primary-Source Verification (`FuzzyGrim/Yamtrack` `dev` OpenAPI + `mihon#3254`)

Verified directly against `FuzzyGrim/Yamtrack` (`dev` branch): [`docs/api/api.md`](https://github.com/FuzzyGrim/Yamtrack/blob/dev/docs/api/api.md), [`docs/api/endpoints.md`](https://github.com/FuzzyGrim/Yamtrack/blob/dev/docs/api/endpoints.md), [`src/api/authentication.py`](https://github.com/FuzzyGrim/Yamtrack/blob/dev/src/api/authentication.py), [`src/api/helpers.py`](https://github.com/FuzzyGrim/Yamtrack/blob/dev/src/api/helpers.py), [`openapi.yaml`](https://github.com/FuzzyGrim/Yamtrack/blob/dev/openapi.yaml), and [`mihonapp/mihon#3254`](https://github.com/mihonapp/mihon/pull/3254).

- **API Namespace:** `/api/v1/` (relative to user-configured `baseUrl`, normalized without trailing `/`).
- **Authentication (`src/api/authentication.py`):**
  - Accepts **either** `Authorization: Bearer <token>` (`BearerAuthentication`) **or** `X-API-Key: <token>` (`APIKeyAuthentication`). Both resolve `User.objects.get(token=token)`.
  - Token is generated in Yamtrack's web UI under `Settings → Integrations`.
  - Invalid/missing token → `401 Unauthorized`; unauthorized resource → `403 Forbidden`.
- **Verified Endpoints & Schemas (`openapi.yaml`):**

| Operation | Method & Path | Query / Request JSON | Response Schema / Key Fields |
| --- | --- | --- | --- |
| **Verify login** | `GET /api/v1/statistics/` | *(none)* | `200 OK` `StatisticsResponse` (`StatisticsMediaCount`); `401` on bad token |
| **Search manga** | `GET /api/v1/search/manga/` | `?search=<q>&limit=20&offset=0` (optional `&source=`) | `SearchResponse { pagination, results: [{ media_id, source, media_type, title, image }] }` |
| **Get / Refresh** | `GET /api/v1/media/manga/{source}/{media_id}/` | *(none)* | `CompleteMedia { id, media_id, source, source_url, title, max_progress, image, tracked, consumptions_number, consumptions: [{ consumption_id, score, progress, status, start_date, end_date, progressed_at }] }` |
| **Add / Bind** | `POST /api/v1/media/manga/` | `TrackMediaRequest { source, media_id, title?, image?, status?, progress?, score?, start_date?, end_date?, notes? }` | `Media { id, consumption_id, tracked, status, progress, score, start_date, end_date, ... }` |
| **Update** | `PATCH /api/v1/media/manga/{source}/{media_id}/` | `PatchedUpdateMangaRequest { status?, progress?, score?, start_date?, end_date?, notes? }` | `CompleteMedia` |
| **Delete** | `DELETE /api/v1/media/manga/{source}/{media_id}/` | *(none)* | `200` / `204` |

- **Status Mapping (`src/api/helpers.py` `MEDIA_STATUS_MAP` — verified exact integers):**
  - `0` = `Planning`
  - `1` = `In progress` (Reading)
  - `2` = `Paused`
  - `3` = `Completed`
  - `4` = `Dropped`
- **Important Edge Cases (verified in `serializers.py` & `mihon#3254`):**
  - `media_id` is **alphanumeric string** (`ItemSerializer.get_media_id` preserves non-numeric provider IDs such as MangaUpdates/manual UUIDs), and entries are uniquely keyed by the pair `(source, media_id)` (e.g., `mal/13`, `anilist/30002`, `mangaupdates/12345`, `manual/<uuid>`).
  - `max_progress == 1` is Yamtrack's placeholder for ongoing manga with unknown chapter count → map `max_progress <= 1` to `total_chapters = 0` so the **Reader** / tracker chapter picker is not capped at 1.
  - `score`: Float `0.0..10.0` (0.1 increments; submit `null` or omit when `0f`).
  - Dates: ISO-8601 UTC (`yyyy-MM-dd` or `yyyy-MM-dd'T'HH:mm:ss'Z'`); `supportsReadingDates = true`.
  - Manual entry fallback: when upstream providers don't return a match, offer a synthetic `source = "manual"` search result (`POST /api/v1/media/manga/` with `source = "manual"`, `title = query`) mirroring Yamtrack's web UI.

### 9.2 Current AkaRead Baseline & Codebase Seams

- **[`TrackManager.kt`](../app/src/main/java/app/akaread/data/track/TrackManager.kt):**
  - Currently defines IDs `1..12` (`MYANIMELIST = 1` through `COMICK = 12`). Next canonical ID is **`YAMTRACK = 13`**.
  - Existing self-hosted trackers (`Komga = 6`, `Kavita = 8`, `Suwayomi = 9`) extend `SelfHostedTrackService` → `EnhancedTrackService` (auto-bound strictly to matching Komga/Kavita/Suwayomi catalogue sources).
- **[`TrackService.kt`](../app/src/main/java/app/akaread/data/track/TrackService.kt):**
  - Base class for universal trackers (`Anilist`, `MyAnimeList`, `Kitsu`, `MangaUpdates`, `Shikimori`, `Bangumi`, `Hikka`, `MangaBaka`, `Comick`).
  - **CRITICAL DESIGN POINT:** Yamtrack tracks manga from **any** source (online extensions, **Local Source**, self-hosted), so `Yamtrack` MUST extend **`TrackService`** (NOT `SelfHostedTrackService` / `EnhancedTrackService`) and appear in the main `services` list in `SettingsTrackingController.kt:95-106`!
- **[`TrackPreferences.kt`](../app/src/main/java/app/akaread/data/track/TrackPreferences.kt):**
  - `trackUsername(syncId)` and `trackPassword(syncId)` ALREADY use `Preference.privateKey(...)`, so storing `baseUrl` in `trackUsername(YAMTRACK)` and the API token in `trackPassword(YAMTRACK)` automatically excludes both from standard `.akabk` **Backups** via `BackupConst.isPrivatePreference`!
- **[`Komga.kt:23-27`](../app/src/main/java/app/akaread/data/track/komga/Komga.kt#L23-L27):** Overrides `client` with `.dns(Dns.SYSTEM)` so LAN `.local`/`.lan`/Tailscale/Split-DNS self-hosted URLs bypass DoH!
- **[`network_security_config.xml`](../app/src/main/res/xml/network_security_config.xml):** Already trusts both `system` and `user` CAs (supports self-hosted HTTPS with private CAs) and permits LAN HTTP.

### 9.3 Concrete Implementation Design

- **Package:** `app.akaread.data.track.yamtrack`:
  - `Yamtrack.kt` (`TrackService(id = TrackManager.YAMTRACK)`):
    - `override val supportsReadingDates = true`, `override fun canRemoveFromService() = true`.
    - `override val client: OkHttpClient` built from `networkService.client.newBuilder().dns(Dns.SYSTEM).addInterceptor(YamtrackInterceptor(this)).build()`.
    - `login(username = hostUrl, password = apiToken)`: normalizes `hostUrl` (requires `http://` or `https://`, strips trailing `/` and accidental `/api/v1` suffix, rejects credentials embedded in URL), calls `api.verifyCredentials(normalizedHost, apiToken)` (`GET /api/v1/statistics/`), and saves credentials only on `200 OK`.
    - `bind(track)`: calls `GET /api/v1/media/manga/{source}/{media_id}/` first; if `tracked == true`, merges & `PATCH`es; else `POST /api/v1/media/manga/`.
    - `update(track, setToRead)`: calls `updateTrackStatus(...)` then `PATCH /api/v1/media/manga/{source}/{media_id}/`.
    - `refresh(track)`: calls `GET /api/v1/media/manga/{source}/{media_id}/`, reads latest entry in `consumptions`, updates `status`, `last_chapter_read`, `score`, `started_reading_date`, `finished_reading_date`, and `total_chapters` (`0` when `max_progress <= 1`).
    - `removeFromService(track)`: calls `DELETE /api/v1/media/manga/{source}/{media_id}/`.
    - `resolveByRemoteId(remoteId)`: supports `"<source>:<media_id>"` or `"<source>/<media_id>"` for direct lookup via `GET /api/v1/media/manga/{source}/{media_id}/`.
  - `YamtrackInterceptor.kt`: attaches `Authorization: Bearer <token>` and `Accept: application/json`; on `401` calls `yamtrack.markAuthExpired()`.
  - `YamtrackApi.kt` & `YamtrackModels.kt` (`@Serializable` DTOs):
    - Strictly URL-encodes `{source}` and `{media_id}` via `HttpUrl.Builder().addPathSegment(...)` (never raw string interpolation — prevents path traversal/injection in `{media_id}`!).
    - Deterministic 64-bit positive `media_id` hash (`stableRemoteId(source, mediaId): Long` via SHA-256 first 8 bytes masked to non-negative `Long`) + canonical `tracking_url = "$baseUrl/details/$source/manga/$mediaId"` (or `api` key parser supporting both `/details/{source}/manga/{media_id}` and `/media/manga/{source}/{media_id}`).
- **Login UI Seam:**
  - Extend `TrackLoginDialog` / `TrackLoginDialogContent.kt` (currently takes `(service, usernameLabelRes)`) with optional `passwordLabelRes = R.string.api_token` and URL hint (`https://yamtrack.example.com`) so `SettingsTrackingController.kt` can launch it cleanly for `trackManager.yamtrack` without adding a new Activity or manifest entry.
- **Backup Compatibility:**
  - `BackupTracking` serializes `syncId = 13`, `mediaId`, `trackingUrl`, `status`, `lastChapterRead`, `score`, dates — zero protobuf schema change needed! Credentials remain excluded by `TrackPreferences` private keys.

---

## 10. Consolidated Shared-File Touchpoints

| Shared File | Features Touching It | Exact Changes Needed |
| --- | --- | --- |
| [`gradle/libs.versions.toml`](../gradle/libs.versions.toml) | **None** | **0 new dependencies required** across all 9 features. (Optional later: pure-Kotlin QR encoder for Cast URL avoids adding `zxing:core`.) |
| [`AkaReadDatabase.kt`](../core/database/src/main/java/app/akaread/core/database/AkaReadDatabase.kt) & [`AkaReadMigrations.kt`](../core/database/src/main/java/app/akaread/core/database/AkaReadMigrations.kt) | #1 (DB download index) | Bump `DATABASE_VERSION` `29 → 30`; add `DownloadIndexEntity`, `DownloadIndexDao`, `DownloadIndexRepository`, `MIGRATION_29_30`, register in `AkaReadMigrations.ALL`, export Room schema `30.json`. |
| [`StorageManager.kt`](../core/storage/src/main/java/app/akaread/data/storage/StorageManager.kt) | #5 (E-reader export) | Add `EXPORTS_PATH = "exports"` and `getExportsDirectory()` with `.nomedia`. |
| [`PreferenceKeys.kt`](../app/src/main/java/app/akaread/data/preference/PreferenceKeys.kt), [`PreferencesHelper.kt`](../app/src/main/java/app/akaread/data/preference/PreferencesHelper.kt), [`StoragePreferences.kt`](../core/preferences/src/main/java/app/akaread/core/preferences/StoragePreferences.kt) | #2, #3, #5, #6, #8 | Add off-peak schedule prefs, `splitLocalTankobonArchives`, e-reader export default preset, `calibreWirelessPassword` (`Preference.privateKey`), `calibreAllowRemoteDelete` (default `false`), cast defaults (`castReceiverPort`, `castImageQuality`, `castDefaultFitMode`). |
| [`BackupConst.kt`](../app/src/main/java/app/akaread/data/backup/BackupConst.kt) & [`PreferenceBackupMetadata.kt`](../core/preferences/src/main/java/app/akaread/core/preferences/PreferenceBackupMetadata.kt) | #1, #4, #6, #7, #9 | Add `download_index_migrated_v1` to `APP_STATE_PREFERENCE_KEYS`; ensure `calibre_wireless_password` and `TrackPreferences` Yamtrack keys use `Preference.privateKey(...)`; confirm Keystore vault & safe-mode flag live in `noBackupFilesDir` (never backed up). |
| [`AkaReadAppGraph.kt`](../app/src/main/java/app/akaread/di/AkaReadAppGraph.kt) | #1, #2, #4, #5, #6, #8 | Provide `DownloadIndexDao`, `DownloadIndexRepository`, `OfflineLibraryRepository`, `ArchivePasswordVault`, `SeriesExporter`, `CalibreDiscoveryClient`, `ReaderCastCoordinator`. |
| [`AndroidManifest.xml`](../app/src/main/AndroidManifest.xml) | #6, #7, #8 | Declare `CalibreSyncService` and `ReaderCastService` (`exported="false"`, `foregroundServiceType="dataSync"`). Add `<meta-data android:name="android.app.shortcuts" android:resource="@xml/shortcuts" />` on launcher alias for Safe Mode shortcut. (`ACCESS_LOCAL_NETWORK` & `FOREGROUND_SERVICE_DATA_SYNC` are already declared.) |
| [`DownloadCache.kt`](../app/src/main/java/app/akaread/data/download/DownloadCache.kt), [`DownloadManager.kt`](../app/src/main/java/app/akaread/data/download/DownloadManager.kt), [`Downloader.kt`](../app/src/main/java/app/akaread/data/download/Downloader.kt), [`DownloadProvider.kt`](../app/src/main/java/app/akaread/data/download/DownloadProvider.kt), [`DownloadJob.kt`](../app/src/main/java/app/akaread/data/download/DownloadJob.kt) | #1, #2 | Persist index to `DownloadIndexRepository` with byte sizes; remove 1 h auto-rescan; add `ScheduledDownloadWorker` & window check; expose `findTempChapterDir`. |
| [`ArchiveReader.kt`](../core/storage/src/main/java/app/akaread/util/storage/archive/ArchiveReader.kt), [`ArchiveInputStream.kt`](../core/storage/src/main/java/app/akaread/util/storage/archive/ArchiveInputStream.kt), [`LocalSource.kt`](../app/src/main/java/app/akaread/source/LocalSource.kt), [`ArchivePageLoader.kt`](../app/src/main/java/app/akaread/ui/reader/loader/ArchivePageLoader.kt), [`ChapterLoader.kt`](../app/src/main/java/app/akaread/ui/reader/loader/ChapterLoader.kt), [`HttpPageLoader.kt`](../app/src/main/java/app/akaread/ui/reader/loader/HttpPageLoader.kt) | #2, #3, #4 | Passphrase injection + `EncryptedArchiveException`; tankōbon folder-per-chapter splitting + `entryFolderPrefix`; partial `_tmp` page reuse with finalized-rename fallback. |
| [`CrashActivity.kt`](../app/src/main/java/app/akaread/crash/CrashActivity.kt), [`CrashScreen.kt`](../app/src/main/java/app/akaread/crash/compose/CrashScreen.kt), [`GlobalExceptionHandler.kt`](../app/src/main/java/app/akaread/crash/GlobalExceptionHandler.kt), [`ExtensionManager.kt`](../app/src/main/java/app/akaread/extension/ExtensionManager.kt), `MainActivity.kt` | #7 | Process-safe `ExtensionSafeMode` flag file + crash-loop detector + Safe Mode UI button/banner + skip `ExtensionLoader` in `initExtensions()`. |
| [`TrackManager.kt`](../app/src/main/java/app/akaread/data/track/TrackManager.kt), [`SettingsTrackingController.kt`](../app/src/main/java/app/akaread/ui/setting/SettingsTrackingController.kt), [`TrackingScreen.kt`](../app/src/main/java/app/akaread/ui/setting/compose/trackingsettings/TrackingScreen.kt), `TrackLoginDialog.kt` | #9 | Register `YAMTRACK = 13`; add host+token login dialog parameters; add Yamtrack brand drawable. |
| [`ReaderActivity.kt`](../app/src/main/java/app/akaread/ui/reader/ReaderActivity.kt), [`ReaderViewModel.kt`](../app/src/main/java/app/akaread/ui/reader/ReaderViewModel.kt), [`ReaderComposeChrome.kt`](../app/src/main/java/app/akaread/ui/reader/compose/ReaderComposeChrome.kt) | #2, #4, #8 | Offline session isolation (`EXTRA_OFFLINE_SESSION`); encrypted archive password prompt recovery; Cast button, `Presentation` lifecycle hooks, and remote bottom sheet. |
| [`strings.xml`](../app/src/main/res/values/strings.xml) & Settings screens (`DownloadsSettingsScreen`, `BackupSettingsScreen`, `SecuritySettingsScreen`, `ReaderSettingsScreen`) | #1–#9 | Localized labels for storage breakdown, off-peak schedule, offline library, tankōbon split toggle, archive password vault, export options, Calibre wireless, safe mode banner/button, cast remote, Yamtrack tracker. |

---

## 11. High-Signal JVM Unit Test Plan (`AGENTS.md`-Compliant)

All tests below are plain JUnit 4 JVM suites placed in the owning module mirroring `src/main/java/`, using deterministic fakes / virtual `Clock` / temp dirs (zero `Thread.sleep`, zero Robolectric, zero cosmetic UI assertions):

| Module & Test File | High-Signal Invariants Verified |
| --- | --- |
| `:core:database` — [`AkaReadDatabaseMigrationTest.kt`](../core/database/src/test/java/app/akaread/core/database/AkaReadDatabaseMigrationTest.kt) | Add `v29 → v30` JDBC SQLite migration test verifying `download_index` table columns, composite PK `(source_id, manga_dir, chapter_dir)`, both indexes (`manga_id`, `source_id`), zero FK violations, and exact Room `30.json` schema parity. |
| `:app` — `data/download/DownloadIndexStorageAggregationTest.kt` | Per-**Series** and per-**Source** byte-size aggregation, orphaned-download accounting (`manga_id = NULL`), rename/delete/migrate index updates, and zero-row cleanup invariants. |
| `:app` — `data/download/DownloadScheduleCalculatorTest.kt` | Same-day windows, midnight-crossing windows (`23:00 → 06:00`), exact boundary inclusivity (`start` inclusive, `end` exclusive), DST spring-forward/fall-back transitions, and degenerate `start == end` always-open window (using fixed `ZoneId` + `ZonedDateTime`). |
| `:app` — `data/download/PartialDownloadPagesTest.kt` | Maps `001.jpg`, `001__001.jpg`/`001__002.jpg` splits to page indices; **excludes** in-flight `002.tmp`, `.nomedia`, `ComicInfo.xml`, and `audio/`; returns deterministic offline-readable page ordering and handles `_tmp` → final fallback. |
| `:app` — `source/LocalArchiveChapterSplitterTest.kt` | Verifies all `mihon#4365` invariants: splits `≥2` disjoint chapter folders (both root-level and wrapped in a single `Vol 01/` folder); refuses to split flat archives, single-folder archives, loose root cover + folders, and nested folder-with-images; rejects `..`/null-byte traversal entries; verifies archive-then-folder sort order and `ComicInfo.xml` date/scanlator-only inheritance. |
| `:core:storage` — `util/storage/archive/ArchivePasswordVaultTest.kt` | AES-256-GCM roundtrip with deterministic test `KeystoreCipher`, tamper detection (corrupted ciphertext/AAD throws), precedence order (archive-specific → series-specific → MRU global), passphrase array zeroing, and verification that vault path is under `noBackupFilesDir` (excluded from `BackupConst`). |
| `:core:storage` — `data/export/EpubFxlWriterTest.kt` | Generates real FXL EPUB 3.3 ZIP into `TemporaryFolder` and validates: (1) Entry 0 is `mimetype` with `ZipEntry.STORED`, exact 20 bytes, CRC32 `0x2cab616f`; (2) XML-escaping of special characters (`& < > " '`) in title/author/summary; (3) RTL/LTR `page-progression-direction`, `rendition:layout=pre-paginated`, `page-spread-center` on wide spreads, TOC links in `nav.xhtml`; (4) **Full roundtrip through AkaRead's own [`EpubFile`](../core/storage/src/main/java/app/akaread/util/storage/EpubFile.kt)** (`getFixedLayoutMetadata()` + `getImagesFromPages()`). |
| `:app` — `data/export/FlatCbzExporterTest.kt` | Exports mixed folder + CBZ chapters into single flat root CBZ (`0001_0001.jpg`..), rejects path traversal in chapter/entry names, preserves sort order, writes valid `ComicInfo.xml`. |
| `:app` — `data/calibre/CalibreWireCodecAndPathTest.kt` | Exact wire framing encode/decode (`<byteLen>[opcode, json]`), multi-byte UTF-8 byte-length accuracy (CJK titles!), oversized frame rejection (>16 MiB), `SHA-1(password + challenge)` test vector matching Calibre `driver.py`, UDP broadcast reply parser (`host;contentPort,wirelessPort`), and **Local Source** path-confinement rejection of `../`, absolute paths, null bytes, and disallowed extensions (`.apk`, `.sh`). |
| `:app` — `crash/ExtensionSafeModeTest.kt` | Flag file enable/disable idempotency across simulated separate processes, rapid crash-loop threshold detection (`≥2` crashes within 15 s triggers suggestion; old crashes outside window do not), and `BackupConst` exclusion verification. |
| `:app` — `ui/reader/cast/LocalCastHttpServerTest.kt` | Starts `LocalCastHttpServer` on `127.0.0.1:0` (ephemeral loopback port): verifies `401` without token, `200` with valid token, `403` on cross-origin `Origin` header, `404` on wrong `chapterId` / out-of-bounds page / path-traversal payload (`../../etc/passwd`), `Cache-Control: no-store` header, and clean socket shutdown. |
| `:app` — `data/track/yamtrack/YamtrackApiTest.kt` | Realistic Yamtrack `/api/v1/` JSON fixtures (`SearchResponse`, `CompleteMedia`, `Media`, `StatisticsResponse`, `401` error): verifies `Bearer` header injection, `baseUrl` normalization & scheme validation, status mapping `0..4`, `max_progress == 1 → 0`, alphanumeric `media_id` path-segment encoding, deterministic 64-bit `remoteId` stability, ISO date parsing, and `TrackPreferences` private-key backup exclusion. |

---

## 12. Open Tradeoffs & Non-Blocking Risks to Flag

1. **Encrypted RAR/RAR5 & 7z archives (Feature 4):** Because AkaRead's `libarchive 3.8.8` binary does not decrypt RAR/RAR5 or 7z data streams, Phase 1 supports encrypted **ZIP/CBZ** natively (0 new deps) and surfaces an explicit, helpful error for encrypted RAR/7z. Adding 7z AES-256 decryption later via Apache Commons Compress is clean (Apache-2.0); adding RAR decryption is discouraged due to UnRAR licensing constraints.
2. **Calibre wireless plaintext LAN TCP & SHA-1 auth (Feature 6):** Both are dictated by Calibre's `PROTOCOL_VERSION = 1` server (`kovidgoyal/calibre`). AkaRead must never weaken local confinement, must keep remote `DELETE_BOOK` off by default, and should display a clear LAN-trust hint in the connect sheet.
3. **Existing single-chapter read state on tankōbon split (Feature 3):** Enabling `splitLocalTankobonArchives` replaces a previously indexed single-archive chapter with per-folder chapters on next refresh (`mihon#4365`). Keeping a preference toggle lets power users opt out or migrate deliberately.
4. **QR code rendering for Cast Web Receiver (Feature 8):** A small (~150 LOC) pure-Kotlin QR encoder (Byte mode, versions 2–5, ECC-M) keeps new Gradle dependencies at **zero** while rendering crisp QR codes for `http://192.168.x.y:8765/?t=<22-char-token>` (~46 bytes).
5. **Yamtrack API stability (Feature 9):** Yamtrack's own `docs/api/api.md` carries a notice that `/api/v1/` is still evolving. Parsing unknown JSON fields leniently (`ignoreUnknownKeys = true`, already configured in `AkaReadAppGraph.provideJson()`) and handling both `yyyy-MM-dd` and full ISO-8601 UTC timestamps insulates AkaRead from minor server updates.
