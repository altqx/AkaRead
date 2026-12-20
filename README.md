# <img src=".github/readme-images/app-icon.png" width="48" height="48" alt=""> AkaRead

AkaRead is an Android manga reader based on [TachiyomiJ2K](https://github.com/Jays2Kings/tachiyomiJ2K). If you follow the same series on two sites, you can compare their latest chapters in Global Search and tell the copies apart by their source icons in your library.

[Download AkaRead](https://github.com/altqx/AkaRead/releases) · Android 8.0 or later · [Build from source](#build-from-source)

## What AkaRead adds to TachiyomiJ2K

| Feature | [TachiyomiJ2K](https://github.com/Jays2Kings/tachiyomiJ2K/commit/b83defe42b2ac9f460667bda3a42fdd9d12e767e) (`b83defe42`) | AkaRead |
| --- | --- | --- |
| Long-press **Recents** | Opens the download queue when available | Reopens the last chapter you read |
| Long-press **Browse** | Opens the extensions panel | Opens Global Search |
| Global Search | Shows covers, titles, and library status | Can show the latest chapter number. Titles outside your library also get a chapter count. |
| Library badges | Unread chapters, downloads, and language | Adds the source icon in both grid and list views |
| Chapter downloads | One chapter at a time per source | Two by default, sharing the same page limit. The Recents badge shows the queue size. |
| Chapter files | Saves images in folders or CBZ archives | Also writes `ComicInfo.xml` by default and reads it back for local series |
| Automatic backups | Up to 5 copies, as often as every 6 hours | Up to 12 copies, as often as every hour |
| WebView | Back and forward navigation | Jump back to the source after a redirect or clear cookies for just the current site |
| Cloudflare verification | Starts verification on any 403 or 503 from a Cloudflare site | Checks for the challenge header first; requests to the same host share one check |
| DNS-over-HTTPS | 8 providers | 12 providers, including Mullvad, Control D, Njalla, and Shecan |
| Remote verification | Uses WebView | Optional self-hosted FlareSolverr server, with WebView fallback |

### In the reader

- Long-press another chapter in the reader's chapter list to mark it read or unread without leaving your page.
- Turn on **Settings → Reader → Show full controls on first tap** to bring up the top bar and bottom controls together.
- **Settings → Appearance → Show missing chapters** marks gaps in the full chapter list. Switch to unread chapters only and the warnings disappear, so chapters you've finished won't look missing.

### In your library

You'll find **Source badges** under **Library → Display → Badges**. For chapter counts in Global Search, enable **Show manga chapters count on search results** in **Settings → Browse**. It's off by default because AkaRead has to fetch a chapter list for each result.

Library search treats straight and curly apostrophes alike, so typing `King's` also finds `King’s`.

If you update your progress on a tracking site, AkaRead can mark those chapters as read in your library. Turn on experimental two-way sync in **Settings → Tracking**.

### Fixes

AkaRead [fixes a startup freeze with private extensions and a crash when refreshing grouped libraries](https://github.com/altqx/AkaRead/commit/57d540f64169098ebf8cf219e6e47605bbe842f0). It also retries broken cover downloads and refreshes outdated cover links as you browse or search.

### Network

J2K starts verification when a site using Cloudflare returns a 403 or 503 error. AkaRead checks for Cloudflare's challenge header first. Several requests to the same site can share one check, and retrying leaves your other login cookies intact.

**Settings → Advanced → Network** offers 12 DNS-over-HTTPS providers, including Mullvad, Control D, Njalla, and Shecan.

#### Optional FlareSolverr server

Enter a trusted [FlareSolverr](https://github.com/FlareSolverr/FlareSolverr) server URL in **Settings → Advanced → Network**. A base URL or one ending in `/v1` works. Saving the first address turns on **Use FlareSolverr**. Switch it off to keep the address for later, or reset the field to remove it. Both settings stay on this device.

For a Cloudflare check, AkaRead sends FlareSolverr only the site's scheme, host, and port. It leaves out page paths, search terms, login cookies, and request bodies. Cloudflare may require the server and your device to share a public IP address. If verification fails, AkaRead tries WebView.

## Getting started

AkaRead installs alongside TachiyomiJ2K under its own app ID (`app.akaread`). It supports devices with 16 KB memory pages and uses Material 3 Expressive.

- For online sources, add a trusted repository in **Settings → Browse → Extension stores**, then install an extension from **Browse → Extensions**. You can paste a supported series URL into Global Search.
- For local files, put each series in its own folder under `AkaRead/local/` in shared storage. Open **Browse → Local source**. AkaRead also scans `TachiyomiS97/local/` and `Tachiyomi/local/`.
- In **Settings → Downloads**, set the limits for sources and pages, switch back to one chapter per source, or turn off **Save ComicInfo.xml with chapters**. The file stores series and chapter details for other readers and comic managers.

<details>
<summary>Library, reader, and backup tips</summary>

Browse keeps recent searches. Tap the save icon beside a search to name it and keep its filters. Global Search can search pinned sources only or hide sources with no results.

In the library, try `unread>0`, `tag:"Slice of Life" -tag:Drama`, or `(score>=8 || score=0) unread>0`. Scores use a ten-point scale. `score=0` finds unrated titles. To edit status, series type, or tags in bulk, long-press an online title, select the others, then choose **Edit**.

Enable **Show "Duplicate" badge** in **Settings → Browse** to flag titles already in your library from another source. In **Settings → Library**, choose whether to mark duplicate chapters as read when you finish a chapter or fetch another release.

Choose paged or scrolling mode, change reading direction, or pair pages on a tablet. You can collapse the tablet sidebar for more room. **Settings → Reader** includes vertical progress controls and an optional e-ink flash with adjustable color, duration, and page interval. On a controller, use the shoulder buttons to navigate, Start to toggle the menu, and Select to open chapters.

Apply chapter filters before choosing **All chapters** or **All unread chapters**. Download ahead queues more unread chapters as you read a series in your library. The current and next chapters must already be downloaded.

AkaRead supports MyAnimeList, AniList, Kitsu, MangaUpdates, Shikimori, Bangumi, MangaBaka, and Hikka. Incognito mode in an extension's details pauses reading history and recent searches for that extension. Linked trackers can still update progress. Use **Track privately** on AniList, Kitsu, Bangumi, or MangaBaka to control visibility on the service.

Automatic backups include repository settings and exclude tracker credentials. For manual backups, leave **Include sensitive settings** unchecked unless you intend to transfer credentials. Keep backups private and copy downloaded files separately.

</details>

## Build from source

Use Git, JDK 17 or later, Android SDK Platform 37.2 (`platforms;android-37.2`), and Build Tools 37.0.0. Set `ANDROID_HOME` to your SDK directory or set `sdk.dir` in `local.properties`.

```sh
git clone https://github.com/altqx/AkaRead.git
cd AkaRead
./gradlew testAllUnitTests :app:assembleDevDebug -x formatKotlin
```

The development build uses English resources and disables the in-app updater. Find its APKs under `app/build/outputs/apk/dev/debug/`. The `-x formatKotlin` flag keeps the build from reformatting your checkout.

For all translations and the updater, run `./gradlew :app:assembleStandardDebug -x formatKotlin` separately. Firebase (`google-services.json`) is gitignored and enabled automatically when `app/google-services.json` is present (injected via `GOOGLE_SERVICES_JSON` in CI).

See the [J2K tracking notes](docs/j2k-improvements.md) for the merge workflow, toolchain versions, and verification.

## License and credits

Copyright 2015 Javier Tomás. Licensed under the [Apache License 2.0](LICENSE).

AkaRead started as a fork of [TachiyomiS97](https://github.com/Saud-97/TachiyomiS97) and merges changes directly from TachiyomiJ2K. Thanks to the contributors to both projects, the original [Tachiyomi](https://github.com/tachiyomiorg/tachiyomi), and [Mihon](https://github.com/mihonapp/mihon), whose networking and WebView code AkaRead adapts.

AkaRead is independent of the content providers available through extensions.
