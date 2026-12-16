# Tracking J2K in AkaRead

AkaRead started from TachiyomiS97. On 17 December 2026 it merged [J2K master](https://github.com/Jays2Kings/tachiyomiJ2K/commit/b83defe42) (`b83defe42`, 297 commits past the [shared base](https://github.com/Jays2Kings/tachiyomiJ2K/commit/ea19373c3)) with a normal `git merge`. Earlier hand-ported J2K features were replaced by J2K's upstream code wherever the two overlapped.

## Updating from J2K

```sh
git fetch j2k
git merge j2k/master
```

Keep `kotlinter` on the same version as J2K. A newer ktlint reformats most J2K files and turns every future merge into a conflict. `network/OkHttpExtensions.kt` is excluded from formatting because that ktlint version can't parse Kotlin 2.5 context parameters yet.

## What AkaRead keeps on top of J2K

- **Branding:** AkaRead name, the Bookmark launcher icon and splash, the notification icon, and an updater that reads `altqx/AkaRead` releases (`AkaRead-<abi>-v<version>.apk`).
- **S97 downloads:** split tall images (on by default), two chapters at a time per source sharing the page limit, download-ahead while reading, a forced Cloudflare bypass retry, and error details in notifications.
- **S97 library and search:** global search can show chapter counts (`fetchMangaChapters`), library search normalizes accents, and mass-update warnings stay disabled.
- **S97 navigation:** long-press **Recents** to resume the last chapter, long-press **Browse** to open Global Search, and the Recents badge shows the download count.
- **Tracking:** experimental two-way progress sync.
- **Webview:** a menu action that clears cookies for the current site.
- **Database:** the version 19 step skips `track.private` when an older migration already created it.
- **ComicInfo.xml:** downloads write one per chapter (toggle under Settings → Downloads, on by default) using Mihon's `ty`/`mh` extensions, and local manga read series metadata back from it.
- **Cover retry:** a cached cover that fails to decode (or a network response that isn't an image) is discarded and re-fetched, and browse/global-search refresh stale thumbnail URLs, instead of staying broken until the details page is opened.
- **Source badges:** an optional library badge (Display → Badges) showing each entry's source icon. Icons load off the main thread and are cached per source.

Open J2K pull requests applied on top, plus fixes for two confirmed J2K bugs (#1931 startup hang re-parsing private extensions, #1923 refresh crash on placeholder manga):

- #1937 `ACCESS_LOCAL_NETWORK` permission for local-server extensions on Android 17.
- #1938 Ignore stale scanlator groups in the chapter filter dialog.
- #1936 Stop the reader slider jumping when the chapter sheet closes.
- #1899 WebView action to return to the source page.
- #1905 Option to expand descriptions when opening manga from a source.
- #1760 Keep the migration list app bar visible after navigating back.

## Platform and toolchain

| Item | Version |
| ---- | ------- |
| minSdk / targetSdk / compileSdk | 26 / 37 / 37.2 |
| Gradle / AGP / Kotlin | 9.9.4 / 9.5.3 / 2.5.0 |
| Compose | BOM 2026.12.00 (UI 1.13.1, Material3 1.5.0) |

- **Views:** the XML themes use J2K's `Material3Expressive` bases.
- **Compose:** content uses `MaterialExpressiveTheme`, which applies the expressive motion scheme, with colors taken from the active app theme.

Some libraries are deliberately held back:

| Library | Held at | Reason |
| ------- | ------- | ------ |
| MPAndroidChart | 3.1.0 | 4.x is an incompatible Kotlin rewrite. |
| Coil | 2.7.0 | Coil 3 moved to new packages. |
| Conductor | 4.0.0-preview5 | Already newer than the stable 3.2.0. |
| Git-pinned libraries (FlexibleAdapter, QuickJS, image-decoder, unifile, storio) | J2K's revisions | Kept on the same revisions as J2K. |

## Verification

- **Unit tests:** `./gradlew :app:testDevDebugUnitTest` runs all 29 tests, and they pass.
- **16 KB pages:** the Standard debug ARM64 APK passes zip alignment, and all seven 64-bit native libraries have ≥ 16 KB ELF alignment.
- **Upgrade on an Android 15 emulator with 16 KB pages:** the new debug build was installed over the earlier AkaRead 1.7.5 debug build, keeping its database.
  - Library, Recents history, bookmarks, the missing-chapter divider and reading position survived.
  - The reader resumed at page 3 of 4.
  - The Compose library filter sheet rendered with expressive connected toggle buttons.
- **Release build:** the R8-minified Standard release build was smoke-tested on the same emulator.

Not yet checked: live extension sources, tracker sign-in, physical devices, and tablet layouts after the merge.
