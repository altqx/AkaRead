# <img src=".github/readme-images/app-icon.png" width="48" height="48" alt=""> AkaRead

AkaRead is an Android manga reader for local files and online sources. Keep series from different sources in one library, download chapters for offline reading, and pick up where you left off from **Recents**.

AkaRead is a fork of [TachiyomiS97](https://github.com/Saud-97/TachiyomiS97), built on [TachiyomiJ2K](https://github.com/Jays2Kings/tachiyomiJ2K) and the original [Tachiyomi](https://github.com/tachiyomiorg/tachiyomi). It merges J2K upstream directly, so new J2K features arrive alongside S97's additions.

## Getting started

AkaRead runs on Android 8.0 and later, including devices with 16 KB memory pages. The interface uses Material 3 Expressive. Check [AkaRead releases](https://github.com/altqx/AkaRead/releases) for published APKs.

- **Local files** — Put each series in its own folder under `AkaRead/local/` in shared storage, then open **Browse → Local source**. AkaRead also scans `TachiyomiS97/local/` and `Tachiyomi/local/`.
- **Online sources** — Add a trusted repository in **Settings → Browse → Extension stores**, then install an extension from **Browse → Extensions**. Search across installed sources or paste a supported series URL into **Global Search**.
- **Offline reading** — Apply chapter filters before using **All chapters** or **All unread chapters**. In **Settings → Downloads**, choose how many sources and pages can download at once. By default, two chapters per source share the page limit.

## Moving from TachiyomiS97

AkaRead uses its own Android application ID (`app.akaread`), so it installs side by side with S97 instead of updating it in place. The two apps do not share data; migrate with a backup as below.

1. In S97, open **More → Settings → Backup and restore** and create a backup. Save a copy outside the app and keep a separate copy of your downloaded chapters.
2. Restore the backup in AkaRead. Reinstall missing extensions and sign back in to your trackers.
3. Check the download and backup locations. The defaults are now `AkaRead/downloads/` and `AkaRead/backup/`. To reuse existing downloads, select your old downloads folder in **Settings → Downloads**.

## Find and organize series

- **Browse** keeps recent searches. Tap the save icon beside a search to name it and keep its filters. Global Search can show pinned sources only or hide sources with no results.
- **Library** supports field searches and comparisons. Try `unread>0`, `tag:"Slice of Life" -tag:Drama`, or `(score>=8 || score=0) unread>0`. Scores use a ten-point scale. `score=0` finds unrated titles.
- **Bulk edit** lets you change status, series type, and tags for several online titles. Long-press a series, select the others, then choose Edit.
- Enable **Show "Duplicate" badge** in **Settings → Browse** to flag titles already in your library from another source. In **Settings → Library**, choose whether to mark duplicate chapters as read when you finish a chapter or fetch another release.

## Reading

- Use a paged or scrolling reader, change reading direction, or pair pages on a tablet. The tablet sidebar can collapse to leave more room for pages. Turn on **Show full controls on first tap** in **Settings → Reader** to show the top bar and bottom controls together with one tap.
- **Settings → Reader** includes vertical progress controls and an optional e-ink flash. Choose the flash color, duration, and page interval. With a controller, use the shoulder buttons to navigate, Start to toggle the menu, and Select to open chapters.
- **Settings → Appearance → Show missing chapters** adds a count and dividers to the complete chapter list. Filtering out releases suppresses gap warnings.
- Enable download ahead to queue more unread chapters while reading. The current and next chapters must already be downloaded.
- Downloads include a **ComicInfo.xml** with series and chapter details for other apps and comic managers. Toggle it in **Settings → Downloads → Save ComicInfo.xml with chapters**.

## Tracking, privacy, and backups

- Track with MyAnimeList, AniList, Kitsu, MangaUpdates, Shikimori, Bangumi, MangaBaka, or Hikka. Two-way progress sync is experimental.
- Turn on incognito mode in an extension’s details to pause reading history and recent searches for that extension. Linked trackers can still update progress. Use **Track privately** on AniList, Kitsu, Bangumi, or MangaBaka to control visibility on the service.
- Automatic backups include repository settings and exclude tracker credentials. When making a manual backup, leave **Include sensitive settings** unchecked unless you intend to transfer credentials. Keep backups private and copy downloaded files separately.

See [the J2K tracking notes](docs/j2k-improvements.md) for how AkaRead follows J2K, what it keeps from S97, and verification.

## Build from source

Use Git, JDK 17 or later, Android SDK Platform 37.2 (`platforms;android-37.2`), and Build Tools 37.0.0. Set `ANDROID_HOME` to your SDK directory or set `sdk.dir` in `local.properties`.

```sh
git clone https://github.com/altqx/AkaRead.git
cd AkaRead
./gradlew :app:testDevDebugUnitTest :app:assembleDevDebug -x formatKotlin
```

The development build uses English resources and disables the in-app updater. Find its APKs under `app/build/outputs/apk/dev/debug/`. To build with all translations and the updater, run `./gradlew :app:assembleStandardDebug -x formatKotlin` as a separate command. Building the Standard and Dev variants in one invocation fails because the Dev variant has no `google-services.json`. The `-x formatKotlin` flag keeps the build from reformatting your checkout.

## License and credits

Copyright 2015 Javier Tomás. Licensed under the [Apache License 2.0](LICENSE).

Thanks to the Tachiyomi, TachiyomiJ2K, and TachiyomiS97 contributors. AkaRead is independent of the content providers available through extensions.
