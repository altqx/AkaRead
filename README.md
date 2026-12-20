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

- Rebuilt in Jetpack Compose with Material 3 Expressive: two-stage morphing headers that collapse on scroll and expand at the top, expressive loading and pull-to-refresh indicators, concentric M3 Expressive popup context menus, predictive back transitions, swipe-to-dismiss snackbars, a two-pane tablet layout for Settings, and a first-run onboarding guide.
- Z-indexed frosted Haze backdrop and window blur (Android 12+) across top/bottom bars, selection bulk-action bars, dialogs, and docked sheets.
- Five new light and dark themes: Catppuccin, Nord, Green Apple, Tidal Wave, and Monochrome.
- Separate portrait and landscape grid column counts (shared with Browse), an independent **Local** badge toggle, an unseen updates badge, and a foldable cover-screen Glance widget alongside the home-screen updates widget.
- Rich series details: panorama banners, Markdown descriptions with clickable links and inline images, structured publisher/magazine/language info chips, a source-native related-series carousel, aspect-ratio-aware chapter thumbnails (with global and per-series toggles), relative timestamp cutoffs, and custom time formats.
- Samsung DeX and Chromebook ergonomics: `Space` / `Shift+Space` paging, `Ctrl+F` search focus, mouse wheel and right-click context actions, and drag-and-drop or `ACTION_VIEW` local archive import.

### Reader

- Opt-in WebGPU renderer with scoped color filters alongside paged viewing and striped webtoon rendering (evicting off-screen bitmaps above 64 MB), backed by a unified `imagedecoder` pipeline.
- **Webtoon background music (BGM):** Streams continuous soundtracks across adjacent pages sharing a `Page.musicKey` (e.g., Webtoons.com), displays a music-note icon on chapters with BGM (`SChapter.hasMusic`), downloads audio tracks with `bgm.json` sidecars for offline reading, and supports local `bgm.json` / `sfx.json` sidecars.
- Auto-scroll with play/pause controls and adjustable speed, concurrent rolling load-ahead (with a Wi-Fi-only cap), and per-chapter reading duration tracked in **Stats**.
- Separate dual-page split, invert, and rotate-wide-pages-to-fit toggles for paged and webtoon modes, plus a switch to turn off webtoon double-tap zoom.
- Tap-zones overlay on reader start, image copy to clipboard, top-bar actions, and long-press chapter actions in the reader's chapter drawer (with chapter thumbnails, BGM badges, and `contentAccess` indicators), or enable **Settings → Reader → Show full controls on first tap**.

### Library, chapters, and recents

- Smart release-schedule updates with per-series interval overrides, outside-release-period skipping, and an **Upcoming releases** sheet in Recents.
- Paid and early-access chapter controls (`SChapter.contentAccess`): `Open` / `Unlocked` / `Locked` / `Scheduled` filter chips, badges, and tap/download guards across Series details, Recents, and the Reader drawer.
- Rich chapter metadata (`volume`, `number`, `language`, `note`, `stats`, multi-scanlator bridging) and chapter language filter chips, plus library search indexing for `altTitles`, `language`, `originalLanguage`, `contentRating`, `extraInfo`, and personal Markdown notes.
- Fast category hopper and grid-aware fast scrollbar built for large libraries, multi-select blurred bulk action bars across Library, Recents, and Series details, configurable chapter swipe actions, persistent Updates filters, alphabetical chapter sorting, **Dropped** and **Upcoming** statuses, a duplicate-series carousel sheet, and an inline add-to-library button in History.
- Independent per-tracker tri-state library filters, **Tracker mean** / **Random** / **Last update** sorts, language grouping preferring `SManga.language`, and list-aware chapter recognition with gap filling and missing-chapter warnings.
- Library CSV export and storage disk-usage cards under **Settings → Backup and restore**.
- Long-press **Recents** to reopen your last chapter; long-press **Browse** to open Global Search.

### Downloads, local files, and storage

- Unified storage folder (`AkaRead/` with `downloads/`, `autobackup/`, and `local/`) managed via SAF, paired with a crash-safe `AtomicFile` + CRC32 download index, parallel directory scanning, and a non-blocking indexing banner.
- Two concurrent chapter downloads per source by default, HTTP 206 partial image resume with 416 fallback, offline BGM audio + `bgm.json` downloading, a docked source-grouped drag-to-reorder download queue, optional unread-only auto-downloads, a confirmation prompt for batches of 25 or more chapters, Android 15+ foreground-service timeout guards, and an option to clear the chapter cache on launch.
- `libarchive` support for RAR5, 7z, TAR, UTF-8 ZIP, and streaming CBZ archives, expanded `ComicInfo.xml` read/write (volume, language, reading direction, multiple translators), and a parallel Local Source scanner with `.noxml` and legacy JSON migration.

### Browse, extensions, trackers, and migration

- Full **`tachiyomix 1.7` extension ABI** support alongside existing Tachiyomi/Mihon/Keiyoushi APKs: `SMangaUpdate`, chapter thumbnails, `Page.musicKey` / `HttpSource.musicRequest`, `SChapter.contentAccess`, `HttpSource.getHomeUrl()`, zero-search tracker auto-binding (`SManga.trackers`), and automatic `SourceMigrator` execution (`tachiyomix.migratorClass`).
- Extension Store v2 support, signing-key verification, atomic private installs, graduated content rating caps and content warning filters, multi-field extension search, a legacy/MIUI installer option, and `NotLoaded` diagnostics.
- URL deep link resolver (`akaread://`, `tachiyomi://open`, `mihon://open`) plus repository deep links (`akaread://add-repo`, `akaread://extension-store`, `tachiyomi://add-repo`, and `mihon://extension-store`).
- Non-blocking, cancellable migration with deep search, drag-to-reorder sources, optional download cleanup, and preserved chapter, rich metadata, and viewer flags.
- 12 trackers: MyAnimeList, AniList, Kitsu, MangaUpdates, Shikimori, Bangumi, Komga, Kavita, Suwayomi, Hikka, MangaBaka, and Comick. Supports direct `id:` search across all trackers, automatic binding from extension-provided tracker IDs, 3-state auto-track confirmation, Kitsu score formats, MangaBaka default status, auth-expiry warnings, and experimental two-way progress sync.

### Backups, network, and privacy

- Streaming `.akabk` backups (up to 12 automatic copies, as often as hourly) preserving `tachiyomix 1.7` rich manga/chapter metadata, extension store entries, source languages, persistent stub sources, category-ID remapping, and non-library entries. Restoring Mihon, `.tachibk`, and `.proto.gz` backups keeps working.
- 12 DNS-over-HTTPS providers (including Mullvad, Control D, Njalla, and Shecan), deduplicated Client Hints, challenge-header Cloudflare checks shared per host, source-client image fetching for covers/banners/thumbnails, a multi-window WebView popup tab stack, verbose HTTP logging with header redaction, and an optional self-hosted [FlareSolverr](https://github.com/FlareSolverr/FlareSolverr) server with WebView fallback.
- When FlareSolverr runs a Cloudflare check, AkaRead sends only the site's scheme, host, and port — never page paths, search queries, login cookies, or request bodies. Both FlareSolverr settings stay on the device.
- Lock-after biometric timeout, per-extension incognito mode, and opt-in crash/analytics controls in **Settings → Security**.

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
