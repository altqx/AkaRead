# <img src=".github/readme-images/app-icon.png" width="48" height="48" alt=""> AkaRead

AkaRead is an Android manga reader written in Kotlin and Jetpack Compose with Material 3 Expressive. It started from [TachiyomiJ2K](https://github.com/Jays2Kings/tachiyomiJ2K) and now runs on its own modular architecture under `app.akaread` while keeping compatibility with existing Tachiyomi/Mihon extension APKs.

[Download AkaRead](https://github.com/altqx/AkaRead/releases) · Android 8.0 or later · [Build from source](#build-from-source)

<table>
  <tr>
    <td align="center"><img src=".github/readme-images/library.png" width="240" alt="Library"><br><sub>Library</sub></td>
    <td align="center"><img src=".github/readme-images/manga-details.png" width="240" alt="Series details"><br><sub>Series details</sub></td>
    <td align="center"><img src=".github/readme-images/recents.png" width="240" alt="Recents"><br><sub>Recents</sub></td>
  </tr>
  <tr>
    <td align="center"><img src=".github/readme-images/themes.png" width="240" alt="Material 3 themes"><br><sub>Material 3 themes</sub></td>
    <td align="center"><img src=".github/readme-images/bulk-actions.png" width="240" alt="Bulk actions with backdrop blur"><br><sub>Bulk actions &amp; blur</sub></td>
    <td align="center"><img src=".github/readme-images/release-schedule.png" width="240" alt="Release schedule"><br><sub>Release schedule</sub></td>
  </tr>
</table>

## What AkaRead adds over TachiyomiJ2K

### Interface and themes

- Rebuilt in Jetpack Compose with Material 3 Expressive: two-stage morphing headers that collapse on scroll and expand at the top, expressive loading and pull-to-refresh indicators, concentric M3 Expressive popup context menus, a redesigned Settings hub (grouped categories with tone badges, live summaries, and search) and About screen (hero header, update states, debug-info sharing, and issue reporting), unified bottom peek sheets, predictive back transitions, swipe-to-dismiss snackbars, a two-pane tablet layout for Settings, and a first-run onboarding guide.
- Z-indexed frosted Haze backdrop and window blur (Android 12+) across layout-sliding top/bottom bars, selection bulk-action bars, dialogs, and docked sheets.
- Five new light and dark themes (Catppuccin, Nord, Green Apple, Tidal Wave, and Monochrome) plus a **True E-Ink UI mode** (zero elevation, blur, ripples, or window transitions; pure `#FFFFFF`/`#000000` surfaces with crisp borders; optional ≥14sp bold typography; reflection-only Onyx/Qualcomm EPD waveform & hardware frontlight controllers; and paginated Library navigation).
- Separate portrait and landscape grid column counts (shared with Browse), an independent **Local** badge toggle, an unseen updates badge, and a foldable cover-screen Glance widget alongside the home-screen updates widget.
- Rich series details: panorama banners, Markdown descriptions with clickable links and inline images, structured publisher/magazine/language info chips, a source-native related-series carousel, aspect-ratio-aware chapter thumbnails (with global and per-series toggles), relative timestamp cutoffs, and custom time formats.
- Samsung DeX and Chromebook ergonomics: `Space` / `Shift+Space` paging, `Ctrl+F` and `/` search/chapter-list focus, `Ctrl+1..4` tab switching, layered `Esc` dismiss/back-jump handling, mouse wheel and right-click context actions, and drag-and-drop or `ACTION_VIEW` local archive import.

### Reader

- Opt-in **WebGPU renderer** (`WebGpuViewer`) with full standard-reader UX parity, clean chapter transitions, scoped color filters, and a composable **WGSL compute shader pack** — **Anime4K 2×** line-art restore/upscale, multi-pass **Auto-Levels** (faded-scan contrast stretch, white-threshold dewatermark, paper white-balance), zero-ML **Duotone Gradient-Map** B&W colorization with chroma detection, and a **Kaleido 3** color e-ink & Bayer 4×4 dither preset — alongside paged viewing and striped webtoon rendering (evicting off-screen bitmaps above 64 MB), backed by a unified `imagedecoder` pipeline.
- **M3 Expressive seek bars & exact long-strip resume:** Continuous sub-page scrubbing within tall webtoon strips, corner-docked vertical seek bars with adaptive auto-scroll clearance, and exact sub-page scroll position persisted across restarts and backups in both standard and WebGPU continuous modes.
- **Optical & tactile reader craft:** **Smart (Page)** background powered by perimeter-mode ambient page-edge sampling, floating magnifying loupe (`2.0×`–`3.0×`), zoom-safe **3D book page-flip animation** across single-page paged, double-page spread, and WebGPU modes (plus spread gap and 1-tap virtual blank page at start), scheduled night color filter (overnight window support), 14dp micro status bar (clock, conditional low-battery indicator, page count, chapter ETA, session-start notch), in-reader back-jump stack, and a pixel-exact **WYSIWYG panel crop-and-share studio** (corner/edge/move handles, live pixel readout, `Full`/`1:1`/`4:3`/`16:9` presets) plus vertical 2–3 strip webtoon stitch-and-share across all viewers.
- **Page & cropped-panel visual bookmarks:** Corner dog-ear page indicator, tagged Markdown note sheet (`Favorite`, `Theory`, `Question`, `Important`, `Quote`, `Custom`), expandable **Chapter Page Thumbnail Scrubber** (grid + curved wheel backed by downsampled keyed Coil thumbnails and online seek-on-release), and numeric **Go to Page** dialog.
- **Opt-in Chapter & Series Discussions:** Strictly on-tap (zero background requests, toggled under **Settings → Browse → Community & discussions**) discussion links on the Series Details screen, chapter transitions, and the Reader overflow menu supporting cross-Source MangaDex chapter and series forum threads, AniList threads, MyAnimeList forums, and Reddit `r/manga` search URLs.
- **Webtoon background music (BGM):** Streams continuous soundtracks across adjacent pages sharing a `Page.musicKey` (e.g., Webtoons.com), displays a music-note icon on chapters with BGM (`SChapter.hasMusic`), downloads audio tracks with `bgm.json` sidecars for offline reading, and supports local `bgm.json` / `sfx.json` sidecars.
- **Guided View, smart gutter splitting & OCR/language tools:** Pure-Kotlin recursive XY-cut Guided View panel detector (RTL/LTR), row-variance/Sobel smart tall-image webtoon gutter splitting, `.mokuro` JSON sidecar and self-hosted OwOCR backends with in-chapter OCR text search, streaming low-memory Yomitan `.zip` dictionary import and lookup with Japanese deinflection, and a built-in SM-2 SRS vocabulary builder with AnkiDroid TSV/CSV export.
- Auto-scroll with play/pause controls and adjustable speed, concurrent rolling load-ahead (with a Wi-Fi-only cap), separate dual-page split/invert/rotate-wide-pages toggles, webtoon double-tap zoom toggle, tap-zones overlay on reader start, image copy to clipboard, and long-press chapter actions in the reader's chapter drawer (with chapter thumbnails, BGM badges, and `contentAccess` indicators), or enable **Settings → Reader → Show full controls on first tap**.

### Library, chapters, and recents

- **Smart Library & Category intelligence:** Per-Category **Incognito** (pauses History recording) and **Biometric Lock** flags, `/` delimiter nested Category tree picker on long-press of Category tabs with rolled-up unread totals, **"Up Next"** smart horizontal shelf in Recents (prioritizing mid-chapter resumes, fresh 1-unread drops, active 7-day binges, and hiatus returns while excluding hidden/locked Categories), plus **Smart Categories** (`LibrarySearchAst`), Category sub-folders, and **Auto-Move** lifecycle rules.
- **Calendar-aware automatic refresh, alerts & `.ics` export:** Self-healing VPN-safe automatic library updates coordinated with smart release schedules (per-series interval overrides, automatic-only outside-release-period skipping with a 1–3 day late-release grace window, due-first Source queue ordering, and automatic stale-schedule reconciliation), dedicated **hiatus-return (>60d dormancy), series-completed, and cancelled** notifications, plus direct **Check due** fetching and one-tap zero-permission RFC 5545 **`.ics` Release Schedule export** from the **Upcoming releases** sheet.
- **Merged multi-Source Series, Scanlator Priority & Reading Lists:** Linked multi-Source Series merging (preserving unrecognized chapter numbers from deduplication), numeric **Scanlator Priority** (`0..N`, `-1` exclude, whitelist/blacklist, exclude blank scanlators, duplicate-chapter read-flag sync), Volume grouping & completed-volume tracker progress, and cross-Series **`.cbl` XML / `json-cbl` v1.0 Reading Lists** (core vs. tie-in filtering and ghost placeholder auto-relinking).
- **Deep reading analytics (`reading_sessions`):** Outlier-clamped reading session tracking (`5s`–`120s` per-page dwell cap, 50-turn batched flushes, freeze-finished-series option), daily activity heatmap, 24-hour hourly timeline, rolling 30-day goals and streaks, personal Catch-Up ETA, Year/Month in Review summaries, and privacy-safe CSV export (zero Series titles or URLs).
- Paid and early-access chapter controls (`SChapter.contentAccess`): `Open` / `Unlocked` / `Locked` / `Scheduled` filter chips, badges, and tap/download guards across Series details, Recents, and the Reader drawer.
- Rich chapter metadata (`volume`, `number`, `language`, `note`, `stats`, multi-scanlator bridging) and chapter language filter chips, plus library search indexing for `altTitles`, `language`, `originalLanguage`, `contentRating`, `extraInfo`, and personal Markdown notes.
- Fast category hopper and grid-aware fast scrollbar built for large libraries, multi-select blurred bulk action bars across Library, Recents, and Series details, configurable chapter swipe actions, persistent Updates filters, alphabetical chapter sorting, **Dropped** and **Upcoming** statuses, a duplicate-series carousel sheet, and an inline add-to-library button in History.
- Independent per-tracker tri-state library filters, **Tracker mean** / **Random** / **Last update** sorts, language grouping preferring `SManga.language`, and list-aware chapter recognition with gap filling and missing-chapter warnings.
- Library CSV export and storage disk-usage cards under **Settings → Backup and restore**.
- Long-press **Recents** to reopen your last chapter; long-press **Browse** to open Global Search.

### Downloads, local files, and storage

- Unified storage folder (`AkaRead/` with `downloads/`, `autobackup/`, and `local/`) managed via SAF—with support for a **separate Backups directory** independent of downloads—paired with a crash-safe `AtomicFile` + CRC32 download index, parallel directory scanning, and a non-blocking indexing banner.
- Two concurrent chapter downloads per source by default, HTTP 206 partial image resume with 416 fallback, **deferred download provider fallback** across merged Sources/scanlators, a 64 MiB-budget **In-Memory CBZ Builder** (with disk-spill fallback), offline BGM audio + `bgm.json` downloading, a docked source-grouped drag-to-reorder download queue, optional unread-only auto-downloads, a confirmation prompt for batches of 25 or more chapters, Android 15+ foreground-service timeout guards, and an option to clear the chapter cache on launch.
- Native mutex-serialized **`PdfPageLoader`** (`PdfRenderer`) with a bounded temp-file LRU cache, hardened **W3C EPUB 3.3 Fixed-Layout (FXL)** parsing (`pre-paginated`, `rtl` progression, `rendition:spread`, CJK percent-decoding, root confinement) with fast image-tag scanning, O(1) seekable ZIP/CBZ archive reading (zero full-file `mmap`) with `libarchive` fallback for RAR5, 7z, TAR, and encrypted ZIPs, SAX-based `ComicInfo.xml` read/write and `MetronInfo.xml` v1.2 `<Arcs>`/`<IDS>` parsing, an OkHttp **WebDAV** remote library provider with nested Master Folder (`Publisher/Series/Arc/Vol.cbz`) parsing and disk LRU cache, and a parallel single-pass Local Source scanner with `.noxml` and legacy JSON migration.

### Browse, extensions, trackers, and migration

- Full **`tachiyomix 1.7` extension ABI** support alongside existing Tachiyomi/Mihon/Keiyoushi APKs: `SMangaUpdate`, chapter thumbnails, `Page.musicKey` / `HttpSource.musicRequest`, `SChapter.contentAccess`, `HttpSource.getHomeUrl()`, zero-search tracker auto-binding (`SManga.trackers`), and automatic `SourceMigrator` execution (`tachiyomix.migratorClass`).
- **Built-in self-hosted Sources:** Native **Komga**, **Kavita**, **Suwayomi**, and **OPDS 1.2 / 2.0 / OPDS-PSE** support with `X-Auth-Token` and Cloudflare Access headers, base-URL remapping, QR onboarding, same-origin credential stripping, and private-preference credential storage.
- **Discovery & update triage:** Franchise prequel/sequel/spin-off/anime relation graph (AniList, MAL, MangaBaka, Shikimori, Kitsu with 7-day cache and Library matching), **Saved Search Feeds** with global tag/keyword blacklist, and categorized **Update Error Triage**.
- Extension Store v2 support, signing-key verification, atomic private installs, graduated content rating caps and content warning filters, multi-field extension search, a legacy/MIUI installer option, and `NotLoaded` diagnostics.
- URL deep link resolver (`akaread://`, `tachiyomi://open`, `mihon://open`) plus repository deep links (`akaread://add-repo`, `akaread://extension-store`, `tachiyomi://add-repo`, and `mihon://extension-store`).
- Non-blocking, cancellable migration with deep search, drag-to-reorder sources, **in-place downloaded chapter migration** with `+N`/`-N` chapter-count delta badges, optional download cleanup, and preserved chapter, rich metadata, and viewer flags.
- 12 trackers: MyAnimeList, AniList, Kitsu, MangaUpdates, Shikimori, Bangumi, Komga, Kavita, Suwayomi, Hikka, MangaBaka, and Comick. Supports direct `id:` search across all trackers, automatic binding from extension-provided tracker IDs, 3-state auto-track confirmation, Kitsu score formats, MangaBaka default status, auth-expiry warnings, and experimental two-way progress sync.

### Backups, network, and privacy

- Streaming `.akabk` backups (up to 12 automatic copies, as often as hourly) with optional **AES-256-GCM passphrase encryption**, `Backup.items` (`11001`) namespaced extension records, per-device sync preference skip-list, `tachiyomix 1.7` rich manga/chapter metadata, merged Series entries, extension store entries, source languages, persistent stub sources, category-ID remapping, and non-library entries. Restoring Mihon, `.tachibk`, and `.proto.gz` backups keeps working.
- **Cross-device sync protocol suite:** Built-in clients for **SyncYomi v2** (delta cursor merge, tombstones, QR pairing), **WebDAV** (`If-None-Match` / `If-Match` ETag optimistic locking), **Google Drive PKCE** (multipart uploads + per-Series delta files), and **KOSync** (`partialMD5` hashing + 200-entry offline retry queue).
- 12 DNS-over-HTTPS providers (including Mullvad, Control D, Njalla, and Shecan), **source-scoped HTTP 429 exponential backoff** (`Retry-After` aware per host), dynamic WebView Chrome major-version UA floor, deduplicated Client Hints, challenge-header Cloudflare checks shared per host, source-client image fetching for covers/banners/thumbnails, a multi-window WebView popup tab stack, verbose HTTP logging with header redaction, and an optional self-hosted [FlareSolverr](https://github.com/FlareSolverr/FlareSolverr) server with WebView fallback.
- When FlareSolverr runs a Cloudflare check, AkaRead sends only the site's scheme, host, and port — never page paths, search queries, login cookies, or request bodies. Both FlareSolverr settings stay on the device.
- Lock-after biometric timeout, per-extension and per-Category incognito mode, biometric-locked Categories, and opt-in crash/analytics controls in **Settings → Security**.

### Performance and reliability

- **Cold start & runtime overhead:** Gated WebView package-name spoofing eliminates per-call `getPackageName()` stack walks, `Komga` initializes its HTTP client lazily without throwaway DoH client builds, WebView adblock filter lists and proxy/base-URL host tables load lazily on demand, cold-start extension update checks respect the 6-hour throttle, and cover metadata persists vibrant colors with dirty-tracked off-main-thread saves.
- **Large Library, Recents & Series Details:** Index-driven SQL queries and progressive tiered loading accelerate Updates, History, Recents, and the **Up Next** shelf while caching Up Next across UI-only rebuilds. Library search memoizes locale language terms and pre-compiled date bounds with debounced input; collapsed Categories, Bulk Edit, `moveCategories()`, fast-scroll bubbles, Statistics aggregation, and Reading List ghost relinking run in single-pass or batched off-main-thread pipelines. Series Details uses O(N) next-unread selection, per-row live download and selection state, pre-compiled Scanlator Priority lookups, and diff-only chapter order sync.
- **Reader, archives & offline storage:** Seekable O(1) CBZ/ZIP reading removes full-archive `mmap` pressure and quadratic header scans across the Reader, single-open series export, and Local Source scans. Online reading caches partial-download `_tmp` probes, bounds rolling load-ahead to prevent `ChapterDiskCache` self-eviction stalls, checks disk cache hits without journal writes, preserves in-window WebGPU downloads across page turns, parallelizes WebGPU and striped webtoon decoding, and runs single-pass SAF `DocumentsContract` download indexing and same-volume atomic download moves.
- **Network, Trackers & Sync resilience:** Structural proxy authenticators restore OkHttp connection pooling and eliminate relay worker leaks, `LocalProxyRelay` reclaims half-open sockets quickly, all Tracker API writes close response bodies for socket reuse, cancellable rate-limit backoff caps per-host waiters to prevent healthy-host starvation, Cloudflare challenges coordinate lock-free per host, MyAnimeList queries request inline `fields=`, self-hosted Tracker/Global Search/Migration/Discussion fetches bound concurrency with per-source timeouts and circuit breakers, `KOSync` coalesces duplicate offline updates and aborts on transport failures, and `SyncYomi v2` streams gzip backups without full-payload heap spikes.

## Getting started

AkaRead installs under its own app ID (`app.akaread`) and supports devices with 16 KB memory pages. Existing installs migrate their database automatically while keeping home-screen shortcuts, widgets, preferences, and local folders intact.

- **Online sources:** Add a trusted repository in **Settings → Browse → Extension stores** (or tap an `akaread://`, `tachiyomi://add-repo`, or `mihon://extension-store` link), then install extensions from **Browse → Extensions**.
- **Local files:** Pick a storage folder in **Settings → Backup and restore → Storage location** and place each series in its own subfolder under `local/`. AkaRead also scans legacy `AkaRead/local/`, `TachiyomiS97/local/`, and `Tachiyomi/local/` directories.
- **Downloads:** Adjust source and page concurrency, switch back to one chapter per source, or turn off `ComicInfo.xml` export in **Settings → Downloads**.

<details>
<summary>Library, reader, and backup tips</summary>

Browse keeps recent searches. Tap the save icon beside a search to name it and keep its filters. Global Search can search pinned sources only, hide sources with no results, and show latest chapter numbers or chapter counts for titles outside your library.

In the library, search treats straight and curly apostrophes alike (`King's` matches `King’s`) and accepts queries like `unread>0`, `tag:"Slice of Life" -tag:Drama`, or `(score>=8 || score=0) unread>0`. Scores use a ten-point scale, with `score=0` for unrated titles.

Choose paged, scrolling, or WebGPU rendering, pair pages on a tablet, or collapse the tablet sidebar for more space. **Settings → Reader** also includes vertical progress controls and an optional e-ink flash with configurable color, duration, and page interval. On a controller, use the shoulder buttons to turn pages, Start to toggle the menu, and Select to open chapters.

Apply chapter filters before choosing **All chapters** or **All unread chapters**. Download ahead queues unread chapters as you read when the current and next chapters are already downloaded.

Automatic backups include repository settings and exclude tracker credentials. For manual backups, leave **Include sensitive settings** unchecked unless you intend to move credentials to another device. Keep backups private and copy downloaded files separately.

</details>

## Architecture

AkaRead is organized as an 11-module Gradle project under `app.akaread.*` using [Room](https://developer.android.com/training/data-storage/room), [Metro](https://zacsweers.github.io/metro/) compile-time DI, Jetpack Compose, and Navigation 3:

- `:app` — Application shell, Metro `AkaReadAppGraph`, Compose screens, WorkManager jobs, and manifest.
- `:extension-abi` — Quarantined binary-compatible seam (`eu.kanade.tachiyomi.*`) so existing Tachiyomi/Mihon/Keiyoushi extension APKs keep loading without leaking into app code.
- `:core:common`, `:core:model`, `:core:preferences`, `:core:network`, `:core:storage`, `:core:database`, `:core:navigation`, `:core:ui` — Focused core modules with explicit seams and JVM tests.
- `:domain:chapter` — Pure chapter recognition and release-pattern logic.

See [GLOSSARY.md](GLOSSARY.md) for domain terms and [docs/adr/](docs/adr/) for architecture decision records.

## Build from source

Use Git, JDK 17 or later (JDK 21 in CI), Android SDK Platform 37.2 (`platforms;android-37.2`), and Build Tools 37.0.0. Set `ANDROID_HOME` or put `sdk.dir=...` in `local.properties`.

```sh
git clone https://github.com/altqx/AkaRead.git
cd AkaRead
./gradlew testAllUnitTests :app:assembleDevDebug -x formatKotlin
```

The `dev` flavor keeps English resources only and disables the in-app updater. APKs are written to `app/build/outputs/apk/dev/debug/`. Passing `-x formatKotlin` keeps Gradle from reformatting your working tree.

For all translations and the updater, run `./gradlew :app:assembleStandardDebug -x formatKotlin`. Firebase (`app/google-services.json`) is gitignored and enabled automatically whenever present (injected via the `GOOGLE_SERVICES_JSON` secret in CI).

Extension binary ABI checks and end-to-end Keiyoushi emulator runs live under [scripts/test/](scripts/test/) (`verify_keiyoushi_abi.py` and `run_keiyoushi_emulator_gauntlet.py`).

## License and credits

Copyright 2015 Javier Tomás. Licensed under the [Apache License 2.0](LICENSE).

AkaRead began as a fork of [TachiyomiS97](https://github.com/Saud-97/TachiyomiS97) and [TachiyomiJ2K](https://github.com/Jays2Kings/tachiyomiJ2K). Thanks to the contributors to both projects, the original [Tachiyomi](https://github.com/tachiyomiorg/tachiyomi), and [Mihon](https://github.com/mihonapp/mihon), whose ideas and networking/WebView code inspired many of AkaRead's features.

AkaRead is independent of the content providers available through extensions.
