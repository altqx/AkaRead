# Discussions Lookup Research

Investigation into why AkaRead's Discussions feature ([ChapterDiscussionService.kt](../app/src/main/java/app/akaread/data/community/ChapterDiscussionService.kt)) frequently fails to resolve discussions, why MangaDex links hit "Page not found", why Reddit `r/manga` searches return "no results found", and where AniList and MyAnimeList lookups break.

All findings below were verified against primary sources: AkaRead's own source code, live HTTP responses from `api.mangadex.org`, `forums.mangadex.org`, `mangadex.org`, `graphql.anilist.co`, `api.myanimelist.net`, `myanimelist.net`, `reddit.com`, PullPush Reddit archive data, upstream `keiyoushi/extensions-source` (`MangaDex.kt`), and `8Protons/POWBlock` documentation.

---

## Executive Summary

| Provider | User Symptom | Primary Root Causes (Verified Live) |
| --- | --- | --- |
| **MangaDex** | Always falls back to search; clicking links hits **"Page not found"** or **"No results found"** | **1. Browser UA triggers POWBlock on all 6 MangaDex API/forum endpoints** (`302 -> mangadex.org/edge/challenge`, body literally says: `"(if this isn't a browser, don't send a browser UA)"`). Direct lookup fails 100% of the time.<br>**2. Cross-subdomain POWBlock redirect bug on `forums.mangadex.org`**: uncookied browsers hitting `forums.mangadex.org/threads/...` or `/search/search?...` are redirected to `https://mangadex.org/edge/challenge?src=<path-only>`, dropping the `forums.` host and landing on `https://mangadex.org/threads/...` (404 SPA route).<br>**3. Forum search & parsing bugs**: English titles fail on romaji-titled forum threads (`No results found.`); `parseMangaDexForumSearchHtml` checks wrong slug (`manga-discussions` instead of `series-discussions.57`); non-English 0-reply API threads suppress forum-search scraping; `parseMangaDexMangaSearchMatch` returns unrelated `data[0]` on miss. |
| **Reddit (`r/manga`)** | Search opens to **"no results found"** | **1. Exact-phrase quoting `"<SeriesTitle>"`** breaks whenever the source title differs from the `r/manga` poster's title (e.g. `"Frieren: Beyond Journey's End"` vs `[DISC] Frieren at the Funeral :: Chapter 130 :: Kirei Cake`).<br>**2. `flair:DISC` fragility**: breaks on Reddit's Shreddit (`www.reddit.com`) search parser with quoted terms, and excludes posts whose flair was overwritten by `r/manga`'s `chapters = ...` AutoMod command or left unflaired.<br>**3. Quoted `"<chapterToken>"` & `chapterLabel` leak**: fails on `Ch.130` (no space) and on `chapter_number < 0f` where `preferredChapterName` injects a full title string in quotes. |
| **AniList** | Missing when untracked; wrong chapters on tracked series | **1. Skipped entirely when `anilistMediaId == null`** even though unauthenticated GraphQL `Page.media` resolves both `id` and `idMal`.<br>**2. `sort: REPLIED_AT_DESC, perPage: 10`** only sees the 10 most recently replied threads, missing older chapters; `Page.threads` supports `search: String` (verified via GraphQL introspection). |
| **MyAnimeList** | Returns anime episodes, trailers, or future-chapter spoilers instead of the requested chapter | **1. Missing `subboard_id=4` (`Manga Series`)** returns anime episode threads and trailers.<br>**2. 4-char full-text minimum (`ft_min_word_len = 4`)**: live A/B test (`One Piece 1000`/`1001` vs `999`/`998`) proved MAL silently ignores all 1–3 digit chapter numbers, returning latest chapters (spoilers).<br>**3. English titles fail on romaji-titled MAL threads** (`Frieren: Beyond Journey's End` -> 1 anime trailer); `GET /v2/manga?q=...` works with `X-MAL-CLIENT-ID` alone and resolves `malId` + canonical romaji title. |

---

## 1. MangaDex Investigation

### 1.1 Root Cause M1 (Critical): `NetworkHelper.client` Browser User-Agent Breaks 100% of MangaDex Lookups

**Code path:**
- [AkaReadAppGraph.kt](../app/src/main/java/app/akaread/di/AkaReadAppGraph.kt#L441-L444) constructs `ChapterDiscussionService(networkHelper.client, json)`.
- [NetworkHelper.kt](../extension-abi/src/main/java/eu/kanade/tachiyomi/network/NetworkHelper.kt#L33-L35) defines:
  ```kotlin
  const val DEFAULT_USER_AGENT =
      "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"
  ```
- [UserAgentInterceptor.kt](../core/network/src/main/java/app/akaread/network/interceptor/UserAgentInterceptor.kt#L11-L21) injects `DEFAULT_USER_AGENT` onto every request that does not already carry a `User-Agent` header.
- None of the 6 MangaDex request builders in [ChapterDiscussionService.kt](../app/src/main/java/app/akaread/data/community/ChapterDiscussionService.kt) (`buildMangaDexMangaSearchRequest`, `buildMangaDexChapterFeedRequest`, `buildMangaDexStatisticsRequest`, `buildMangaDexBatchChapterStatisticsRequest`, `buildMangaDexMangaStatisticsRequest`, `fetchMangaDexForumSearchThreads`) set a `User-Agent` header.

**Observed live HTTP responses (no redirects followed):**

| Endpoint | With AkaRead `DEFAULT_USER_AGENT` (Chrome) | With App UA (`AkaRead/1.0 (Android)`) |
| --- | --- | --- |
| `GET https://api.mangadex.org/manga?title=One+Piece&limit=1` | `302` -> `https://mangadex.org/edge/challenge?src=L21hbmdhP3RpdGxlPU9uZStQaWVjZSZsaW1pdD0x`<br>Body: `Redirecting to bot challenge page... (if this isn't a browser, don't send a browser UA)` | `200 OK` JSON (`{"result":"ok","response":"collection",...}`) |
| `GET https://api.mangadex.org/statistics/manga/{uuid}` | `302` -> `https://mangadex.org/edge/challenge?src=...` (same body) | `200 OK` JSON (`{"result":"ok","statistics":{...}}`) |
| `GET https://api.mangadex.org/chapter?manga={uuid}&chapter=1100&limit=5` | `302` -> `https://mangadex.org/edge/challenge?src=...` (same body) | `200 OK` JSON |
| `GET https://api.mangadex.org/statistics/chapter/{uuid}` | `302` -> `https://mangadex.org/edge/challenge?src=...` (same body) | `200 OK` JSON |
| `GET https://forums.mangadex.org/threads/511107` | `302` -> `https://mangadex.org/edge/challenge?src=L3RocmVhZHMvNTExMTA3` (same body) | `301` -> `https://forums.mangadex.org/threads/sousou-no-frieren.511107/` (`200 OK`) |
| `GET https://forums.mangadex.org/search/search?keywords=One+Piece&t=post&c%5Btitle_only%5D=1` | `302` -> `https://mangadex.org/edge/challenge?src=...` (same body) | `303` -> `https://forums.mangadex.org/search/38720689/?q=One+Piece&c[title_only]=1&o=relevance` (`200 OK`) |

**Why it fails silently in AkaRead:**
1. OkHttp follows the `302` redirect to `https://mangadex.org/edge/challenge?src=...`.
2. That challenge page returns **`HTTP 200 OK`** with `Content-Type: text/html` (the POWBlock browser-verification HTML).
3. `awaitSuccess()` succeeds on `200 OK`.
4. `json.parseToJsonElement(payload)` fails on HTML (returns `null`) and `parseMangaDexForumSearchHtml` finds 0 `li.block-row` elements (returns `emptyList()`).
5. `foundDirectMangaDexThread` is **always `false`**, so AkaRead **always** falls through to the external search fallback link.

**Primary-source confirmation:**
- MangaDex's own HTTP `302` response body explicitly instructs API clients: **`(if this isn't a browser, don't send a browser UA)`**.
- Upstream Keiyoushi MangaDex extension ([`keiyoushi/extensions-source` `MangaDex.kt:119`](https://raw.githubusercontent.com/keiyoushi/extensions-source/main/src/all/mangadex/src/eu/kanade/tachiyomi/extension/all/mangadex/MangaDex.kt)) sets `User-Agent: Tachiyomi <http.agent>` rather than a Chrome UA for the same reason.

---

### 1.2 Root Cause M2 (Critical): Why Clicking MangaDex Links in a Browser Hits "Page not found"

When a user taps a MangaDex link in the Discussion sheet, `openInBrowser(link.url)` ([ContextExtensions.kt](../app/src/main/java/app/akaread/util/system/ContextExtensions.kt#L401-L435)) opens a Chrome Custom Tab.

**Observed live redirect chain for a browser without an `MD-Edge-ID` cookie:**
1. Browser sends `GET https://forums.mangadex.org/threads/511107` (or `GET https://forums.mangadex.org/search/search?keywords=...&t=post&c%5Btitle_only%5D=1`) with a Chrome `User-Agent`.
2. `forums.mangadex.org` replies:
   ```http
   HTTP/1.1 302 Found
   Location: https://mangadex.org/edge/challenge?src=L3RocmVhZHMvNTExMTA3
   (no Set-Cookie header)
   ```
   Base64url decoding `src`:
   - `L3RocmVhZHMvNTExMTA3` -> `/threads/511107` (**path only — hostname `forums.mangadex.org` is discarded**).
   - `L3NlYXJjaC9zZWFyY2g_a2V5d29yZHM9T25lK1BpZWNlJnQ9cG9zdCZjJTVCdGl0bGVfb25seSU1RD0x` -> `/search/search?keywords=One+Piece&t=post&c%5Btitle_only%5D=1` (**path only**).
3. Compare with requesting `https://mangadex.org/threads/511107` directly:
   ```http
   HTTP/1.1 302 Found
   Location: https://mangadex.org/edge/challenge?src=L3RocmVhZHMvNTExMTA3
   ```
   The redirect `Location` is **bit-for-bit identical** regardless of whether the request originated on `forums.mangadex.org` or `mangadex.org`. Furthermore, `https://forums.mangadex.org/edge/challenge` returns `HTTP 400`.
4. The challenge page (`https://mangadex.org/edge/challenge`, powered by [`8Protons/POWBlock`](https://github.com/8Protons/POWBlock)) runs [`challenge-assets/challenge.js`](https://mangadex.org/edge/challenge-assets/challenge.js) (lines 139–153), which navigates on `mangadex.org` via:
   ```js
   location.replace(url.pathname + "?" + query + url.hash);
   ```
   submitting `powblock=<nonce>&pbchal=<token>` to `https://mangadex.org/edge/challenge?src=...` (at which point even `Referer` is `https://mangadex.org/`).
5. Upon verifying the token, POWBlock sets `MD-Edge-ID` on `.mangadex.org` and redirects to the decoded `src` on **`mangadex.org`**:
   - `https://mangadex.org/threads/511107` or `https://mangadex.org/search/search?keywords=...`
6. `mangadex.org` is a Vue SPA (`<title>MangaDex</title>`) with no `/threads/*` or `/search/search` routes -> renders **404 "Page Not Found"**.
7. MangaDex users on the official forums independently report POWBlock breaking specifically on the `forums` subdomain (especially on mobile data / changing IPs / fresh browser sessions):
   - [`forums.mangadex.org/threads/powblock.2763140/post-31835974`](https://forums.mangadex.org/threads/powblock.2763140/post-31835974): *"the strangest thing is that the site itself wasn't too affected... it's the forums subdomain that disrupts PB the most."*
   - [`forums.mangadex.org/threads/forum-the-forum-site-cannot-load-at-all-on-mobile-data-while-manga-pages-are-fine.2768429/`](https://forums.mangadex.org/threads/forum-the-forum-site-cannot-load-at-all-on-mobile-data-while-manga-pages-are-fine.2768429/)

**Additional XenForo behaviors observed (with non-browser UA / valid cookie):**
- `GET https://forums.mangadex.org/threads/<numericId>` (no slug, no trailing slash) **does work**: returns `301 -> https://forums.mangadex.org/threads/<slug>.<numericId>/` -> `200 OK` (verified on `511107`, `1730186`, `1776107`, `1910247`, `874173`).
- `GET https://forums.mangadex.org/search/search?keywords=...&t=post&c%5Btitle_only%5D=1` **does work** for guests without `_xfToken` CSRF when matches exist (`303 -> /search/<ephemeral-id>/?q=...&c[title_only]=1&o=relevance` -> `200 OK`). Note that `t=post` is ignored/dropped by XenForo on redirect; both encoded `c%5Btitle_only%5D=1` and unencoded `c[title_only]=1` behave identically.
- `GET https://forums.mangadex.org/search/1/` (expired search ID) returns `404` (`Oops! We ran into some problems. / The requested page could not be found.`). Never cache or share `/search/<numeric-id>/` URLs.
- `GET https://forums.mangadex.org/search/search?keywords=&...` (empty keywords) returns `200` (`Oops! We ran into some problems. / Please specify a search query or the name of a member.`).
- `GET https://forums.mangadex.org/search/search?keywords=Frieren%3A+Beyond+Journey%27s+End+Ch.+130&t=post&c%5Btitle_only%5D=1` returns `200` with `blockMessage: No results found.` (see M3 below).

---

### 1.3 Root Cause M3: MangaDex API, Title Resolution, and Forum Scraping Bugs

Live probes against `api.mangadex.org` and `forums.mangadex.org` (using `AkaRead-Research/1.0`) uncovered five additional defects in `ChapterDiscussionService.kt`:

1. **English localized titles fail on `forums.mangadex.org` search:**
   MangaDex auto-creates forum threads using the manga's **canonical MangaDex primary title** (often romaji: `Sousou no Frieren`, `Kusuriya no Hitorigoto`, `Na Honjaman Level-Up`), not English localized titles.
   - `forums.mangadex.org/search/search?keywords=Frieren%3A+Beyond+Journey%27s+End+Ch.+130&...` -> **`No results found.`**
   - `forums.mangadex.org/search/search?keywords=Sousou+no+Frieren+130&...` -> **4 threads** (including `Sousou no Frieren - Ch. 130 - Beneath the Surface`, 156 replies)
   - `forums.mangadex.org/search/search?keywords=The+Apothecary+Diaries+Ch.+50&...` -> **`No results found.`**
   - `forums.mangadex.org/search/search?keywords=Kusuriya+no+Hitorigoto+Ch.+50&...` -> **3 threads**
   Yet `api.mangadex.org/manga?title=...` already resolves `"Frieren: Beyond Journey's End"` -> `Sousou no Frieren` (`b0b721ff-c388-4486-aa0f-c2b0bb321512`) and `"The Apothecary Diaries"` -> `Kusuriya no Hitorigoto` (`e18fe8c6-f6dc-4f05-8462-7b2083ff9a6c`). Currently `resolveMangaDexMangaUuidByTitle` discards `attributes.title`!

2. **Wrong forum slug in `parseMangaDexForumSearchHtml` ([ChapterDiscussionService.kt:661-664](../app/src/main/java/app/akaread/data/community/ChapterDiscussionService.kt#L661-L664)):**
   ```kotlin
   val isMangaForum =
       forumHref.contains("manga-discussions", ignoreCase = true) ||
           forumHref.contains("/forums/manga", ignoreCase = true)
   ```
   Live HTML from `https://forums.mangadex.org/` and thread `511107` shows official MangaDex series comment threads live in **`/forums/series-discussions.57/`** (not `/forums/manga-discussions.59/`), while `/forums/chapter-discussions.60/` holds chapter threads and `/forums/manga.39/` is the general Manga discussion board. As a result, `isMangaForum` is `false` for all official series threads!

3. **Licensed / DMCA'd / MangaPlus series return 0 English chapters on `/chapter`, and 0-reply non-English threads short-circuit forum search:**
   Live results from `/chapter?manga={id}&chapter={n}&includeUnavailable=1` + `/statistics/chapter`:

   | Series & Ch. | `/chapter` langs returned | `/statistics/chapter` threads | `forums.mangadex.org` search |
   | --- | --- | --- | --- |
   | `One Piece` Ch. 1100 | `ca, ar, he, es-la, pt-br, uk` (**no `en`**) | 2 threads, **both `repliesCount: 0`** | Finds `One Piece - Ch. 1100 - Thank You, Bonney` (`1545758`, EN) |
   | `Kagurabachi` Ch. 50 | `es-la, mn, vi, ar, cs, pt-br` (**no `en`**) | 2 threads (`ar`: 0, `pt-br`: 6) | Finds `Kagurabachi - Ch. 50 - Interception` (`1910034`, EN) |
   | `Sakamoto Days` Ch. 150 | `vi, pt-br` (**no `en`**) | **0 threads** | Finds `Sakamoto Days - Ch. 150 - Bullies` (`1587696`, EN) |
   | `Chainsaw Man` Ch. 150 | `vi, hu, es-la, it, uk, cs, pt-br` (**no `en`**) | 2 threads (1 reply each) | Finds EN chapter thread |
   | `Frieren` Ch. 130 | `cs, vi, ar, es-la, fr, en, pt-br` | 3 threads (`en`: 156 replies) | Finds EN thread (with romaji title) |
   | `Solo Leveling` Ch. 100 | `pt-br, es-la, vi, hi, hu, en, ru` | 5 threads (up to 12 replies) | Finds 5 threads |

   Because [ChapterDiscussionService.kt:111-116](../app/src/main/java/app/akaread/data/community/ChapterDiscussionService.kt#L111-L116) sets `foundDirectMangaDexThread = true` whenever `fetchMangaDexChapterThreadsByNumber` returns *any* thread (even a 0-reply Catalan/Arabic thread), it skips `fetchMangaDexForumSearchThreads` and misses the real English chapter discussion thread (whose chapter was deleted/unavailable on the API, leaving only the forum thread intact).

4. **`parseMangaDexMangaSearchMatch` returns unrelated `data[0]` when a series is not on MangaDex ([ChapterDiscussionService.kt:618-621](../app/src/main/java/app/akaread/data/community/ChapterDiscussionService.kt#L618-L621)):**
   When a title has no exact match in `data` (e.g., OEL comics or webtoons absent from MangaDex), `fallbackId` returns the highest-`followedCount` partial match — completely unrelated manga (e.g. searching `"The Beginning After the End"` with `order[followedCount]=desc` puts `Jinsei Gyakuten...` at `data[0]`, ahead of `The Beginning After the End` at `data[1]`, and `"Kingdom"` puts `Genjitsushugi Yuusha no Oukoku Saikenki` at `data[0]` ahead of `Kingdom` at `data[1]`). If no title/altTitle matches (exact or strong token overlap), returning `null` is safer than attaching an unrelated series' forum thread.

5. **Extension URL formats (verified clean):**
   Upstream Keiyoushi `MangaDex.kt` (L330, L390, L542) sets `manga.url = "/manga/$id"` (`getMangaUrl` -> `/title/$id`) and `chapter.url = "/chapter/$id"`. `ChapterDiscussionService.MANGADEX_MANGA_URL_REGEX` (`/(?:title|manga)/<uuid>`) and `MANGADEX_CHAPTER_URL_REGEX` (`/chapter/<uuid>`) already match both formats.

6. **Unparsed `chapter_number` (`-1f`) pollutes `chapterToken`:**
   In [ReaderActivity.kt:3572-3573](../app/src/main/java/app/akaread/ui/reader/ReaderActivity.kt#L3572-L3573), when `chapter.chapter_number < 0f`, `chapterNumber` is `null` and `chapterLabel` is `chapter.preferredChapterName(...)` (e.g. `"Vol. 12 Ch. 130 - Beneath the Surface"`). `formatChapterToken` returns that entire string, which is then passed to MangaDex `/chapter?chapter=...`, appended as `Ch. <full label>` in forum search, and quoted in Reddit search.

---

## 2. Reddit `r/manga` Investigation

### 2.1 Current Implementation

[ChapterDiscussionService.kt:412-434](../app/src/main/java/app/akaread/data/community/ChapterDiscussionService.kt#L412-L434):
```kotlin
// Current URL pattern:
// https://www.reddit.com/r/manga/search/?q=flair%3ADISC+%22Title%22+%22123%22&restrict_sr=1&sort=new
```

### 2.2 Live Verification of `r/manga` Flairs, Title Conventions, and Endpoints

1. **Direct API/RSS/HTML scraping from AkaRead is blocked by Reddit:**
   - `GET https://www.reddit.com/r/manga/search.json?...` -> **`HTTP 403`**
   - `GET https://www.reddit.com/r/manga/new.rss` / `search.rss` -> **`HTTP 429`** (and `/new/.rss` -> `HTTP 404`)
   - `GET https://old.reddit.com/r/manga/new/` (datacenter IP) -> **`302` to `/login/?reason=lor2`**
   - `https://www.reddit.com/r/manga/search/` in headless/automated Chromium -> **"Prove your humanity" CAPTCHA**
   - Third-party archive `api.pullpush.io` timed out on 5/7 queries (15–25s read timeouts), making it unsuitable for interactive app requests.
   - **Conclusion:** Keeping Reddit as an external search link (`isExternalSearch = true`) opened via `openInBrowser` (user's own browser/Reddit app) remains the right approach.

2. **Actual `r/manga` post titles & flairs (verified via PullPush archive records + indexed `r/manga` threads):**
   - `[DISC] Kagurabachi - Chapter 50` (`link_flair_text = "DISC"`, 148 comments)
   - `[DISC] Frieren at the Funeral :: Chapter 130 :: Kirei Cake` (`link_flair_text = "DISC"`, 269 comments)
   - `[DISC] Jujutsu Kaisen - Chapter 236` (`link_flair_text = "DISC"`, 11 comments)
   - `[DISC] One Piece - Chapter 1100`
   - `[DISC] SAKAMOTO DAYS - Chapter 150`
   - `[DISC] Chainsaw Man - Chapter 150`
   - `[DISC] Omniscient Reader's Viewpoint - Chapter: 150`

### 2.3 Why `flair:DISC "Title" "123"` Shows "No Results Found"

Four compounding causes:

1. **Exact-phrase quoting `"<SeriesTitle>"` fails on title/subtitle/localization mismatches (biggest hit-rate killer):**
   - Reading *Frieren* under its official English title `"Frieren: Beyond Journey's End"` searches `"Frieren: Beyond Journey's End"`, while `r/manga`'s thread is `[DISC] Frieren at the Funeral :: Chapter 130 :: Kirei Cake` -> **0 results**.
   - Reading `"The Apothecary Diaries"` vs `[DISC] Kusuriya no Hitorigoto`, `"Kaguya-sama: Love Is War"` vs `[DISC] Kaguya Wants to Be Confessed To`, `"Omniscient Reader's Viewpoint"` vs `[DISC] Omniscient Reader`, or any title with a colon subtitle (`Title: Subtitle`), bracketed prefix (`[Oshi no Ko]`), smart apostrophe vs ASCII `'`, or hyphenation (`One-Punch Man` vs `One Punch Man`) -> **0 results** because double quotes force an exact contiguous phrase match.

2. **`flair:DISC` is brittle on `r/manga` and broken in Shreddit search edge cases:**
   - While AutoModerator applies `DISC` flair to many `[DISC]` submissions, `r/manga`'s own FAQ documents that OPs update post flairs via comment commands (e.g. `chapters = 10-15`), which **replaces** the `DISC` flair text with chapter ranges/status text; older or manually-posted `[DISC]` threads also lack the `DISC` flair.
   - Reddit's desktop/mobile web (`www.reddit.com` / Shreddit) search has documented regressions with `flair:` / `flair_name:` operators returning empty results when mixed with quoted phrases; `r/manga` users routinely search for `[DISC]` / `DISC` in the query instead of `flair:DISC`.

3. **Quoting `"<chapterToken>"` and `chapterLabel` leakage:**
   - Posters format chapters inconsistently (`Chapter 130`, `Ch. 130`, `Ch.130`, `Chapter: 150`, `Chapters 129-130`, `Ch. 12.5`). Quoting `"130"` adds unnecessary strictness (especially against `Ch.130` or ranges), and when `chapter_number < 0f`, quoting the raw `chapterLabel` (`"Vol. 12 Ch. 130 - Beneath the Surface"`) guarantees 0 results.

4. **`sort=new` buries the chapter thread when searching broadly:**
   - For a specific chapter query (e.g. `DISC Frieren 130`), `sort=new` surfaces recent unrelated posts that happen to mention `130` (volume sales, hiatus posts, fan art, later chapter threads referencing chapter 130 in comments) ahead of the actual chapter 130 `[DISC]` thread. `sort=relevance` is much better for chapter-specific searches, while `sort=new` makes sense for series-level searches (no chapter number).

### 2.4 Recommended Reddit Search Query Format

- Drop `flair:DISC` -> use `DISC` (matches `[DISC]` in every `r/manga` chapter discussion title without depending on flair state or Shreddit's `flair:` parser).
- Do **not** wrap the full series title or chapter number in double quotes.
- Simplify the title for search:
  - Strip trailing subtitles after `:`, `—`, `–`, or parenthetical suffixes like `(Official)` / `(Colored)` when the base title before the separator is at least 4 characters (e.g. `"Frieren: Beyond Journey's End"` -> `"Frieren"`, which matches *both* `"Frieren at the Funeral"` and `"Sousou no Frieren"` and `"Frieren: Beyond Journey's End"`!).
  - Strip surrounding decorative brackets (`[Oshi no Ko]` / `【Oshi no Ko】` -> `Oshi no Ko`).
- Only append a numeric/short chapter token (regex `^\d+(?:\.\d+)?$` extracted from `chapterNumber` or parsed from `chapterLabel`, never a raw full chapter title string).
- Use `sort=relevance` when a chapter number is present, and `sort=new` for series-level searches:
  - Chapter example: `https://www.reddit.com/r/manga/search/?q=DISC+Frieren+130&restrict_sr=1&sort=relevance`
  - Series example: `https://www.reddit.com/r/manga/search/?q=DISC+Frieren&restrict_sr=1&sort=new`

---

## 3. AniList & MyAnimeList Investigation

### 3.1 AniList (`https://graphql.anilist.co/`)

**Observed live behavior:**

1. **Untracked series get zero AniList results ([ChapterDiscussionService.kt:132](../app/src/main/java/app/akaread/data/community/ChapterDiscussionService.kt#L132)):**
   `fetchDiscussions` and `fetchSeriesDiscussions` only query AniList if `request.anilistMediaId` is already present in `trackRepository`.
   - **Verified live:** Unauthenticated `POST https://graphql.anilist.co/` resolves titles via `Page.media`:
     ```graphql
     query ($search: String) {
       Page(page: 1, perPage: 5) {
         media(search: $search, type: MANGA, sort: [SEARCH_MATCH, POPULARITY_DESC]) {
           id
           idMal
           popularity
           title { romaji english }
         }
       }
     }
     ```
   - **Important pitfall verified live:** Querying singular `Media(search: "Frieren: Beyond Journey's End", type: MANGA)` returned the low-popularity spinoff `Sousou no Frieren: Betsutan` (`id=220518`, `popularity=1367`) instead of the main series `Sousou no Frieren` (`id=118586`, `popularity=88234`). Fetching `Page(perPage: 5)` and selecting an exact title match (or highest `popularity` among matches) resolves `118586` (`idMal=126287`) accurately across all tested titles (`One Piece` -> `30013`, `Kagurabachi` -> `169355`, `Solo Leveling` -> `105398`, `Sakamoto Days` -> `125828`, `Omniscient Reader's Viewpoint` -> `119257`).
   - Bonus: AniList's `idMal` field also gives the **MyAnimeList ID** in the same single request!

2. **Older chapter threads are missed by `sort: REPLIED_AT_DESC, perPage: 10`:**
   - Live test: `threads(mediaCategoryId: 169355, sort: REPLIED_AT_DESC)` for `Kagurabachi` only returned Ch. 143, 142, 141 — missing Ch. 50 completely.
   - GraphQL introspection of `Page.threads` confirmed it accepts **`search: String`** alongside `mediaCategoryId: Int`!
   - Live test of `threads(mediaCategoryId: $mediaId, search: "Chapter <N>", sort: SEARCH_MATCH)`:
     - `Kagurabachi` (`169355`), `"Chapter 50"` -> **`[Spoilers] Kagurabachi - Chapter 50 Discussion`** (`id=76963`)
     - `Frieren` (`118586`), `"Chapter 130"` -> **`[Spoilers] Frieren: Beyond Journey’s End - Chapter 130 Discussion`** (`id=73737`)
     - `Chainsaw Man` (`105778`), `"Chapter 150"` -> **`[Spoilers] Chainsaw Man - Chapter 150 Discussion`** (`id=70032`)
   - When `search` returns 0 hits (e.g. `One Piece Ch. 1100`, `Solo Leveling Ch. 100` where no dedicated chapter thread exists on AniList), fall back to `REPLIED_AT_DESC` for series threads (or skip irrelevant future-chapter threads when reading an earlier chapter).

### 3.2 MyAnimeList (`https://api.myanimelist.net/v2/`)

**Observed live behavior (using `X-MAL-CLIENT-ID` only, no user OAuth):**

1. **Missing `subboard_id=4` (`Manga Series`) returns anime episodes & trailers:**
   - `GET /v2/forum/boards` confirmed: Board `19` (`Series Discussion`) -> Subboard `1` (`Anime Series`), Subboard **`4` (`Manga Series`)**.
   - Without `subboard_id=4`:
     - `q="One Piece 1100"` -> `One Piece Episode 1100 Discussion` (anime) ranked #1 ahead of `One Piece Chapter 1100 Discussion`.
     - `q="Chainsaw Man 150"` -> `Chainsaw Man Episode 12 Discussion`, `Episode 5 Discussion` (anime).
   - With `subboard_id=4`, results are restricted to manga series threads.

2. **English localized titles fail on MAL forum search:**
   - `q="Frieren: Beyond Journey's End Chapter 130"` -> 1 result (an anime PV trailer), **0 manga threads**.
   - `GET /v2/manga?q=Frieren%3A+Beyond+Journey%27s+End&limit=5&fields=id,title,alternative_titles,num_list_users` works with `X-MAL-CLIENT-ID` alone and returns `id=126287`, canonical MAL title **`Sousou no Frieren`**, `num_list_users=181942`. Same for `"The Apothecary Diaries"` -> `id=107562`, **`Kusuriya no Hitorigoto`**.

3. **MAL's 4-character full-text search token minimum (`ft_min_word_len = 4`) drops chapter numbers `< 1000`:**
   Live A/B test on `/v2/forum/topics?subboard_id=4`:
   - `q="One Piece 1000"` (4 digits) -> `3 hits`: `['One Piece Chapter 1000 Discussion', ...]`
   - `q="One Piece 1001"` (4 digits) -> `1 hit`: `['One Piece Chapter 1001 Discussion']`
   - `q="One Piece 1100"` (4 digits) -> `1 hit`: `['One Piece Chapter 1100 Discussion']` (whereas `q="One Piece Chapter 1100"` returned Ch. 1000, 1007, 1107 first because `"Chapter"` broadened the match!)
   - `q="One Piece 999"` (3 digits) -> **ignores `999`**, returns Ch. 1202, 1200, 527!
   - `q="One Piece 998"` (3 digits) -> **ignores `998`**, returns Ch. 1202, 1200, 527!
   - `q="Kagurabachi 50"`, `q="Sousou no Frieren 130"`, `q="Sakamoto Days 150"`, `q="Chainsaw Man 150"`, `q="Jujutsu Kaisen 236"` -> **all ignore the chapter number** and return the latest chapter threads (Ch. 143, 147, 284, 232, 245 — active **spoilers** for readers on earlier chapters!).

4. **Direct MAL series forum page works for untracked series once `malId` is resolved:**
   - `GET https://myanimelist.net/forum/?mangaid=126287` returns `200 OK` (`Sousou no Frieren - Forums - MyAnimeList.net`) with 50 real forum topics. Currently `fetchSeriesDiscussions` only emits this link if the user already tracks the manga on MAL.

---

## 4. Concrete Recommended Fixes

### Priority 1 — Fix MangaDex User-Agent (Fixes 100% of MangaDex API & Forum Scraping)
1. Define a dedicated non-browser `User-Agent` header constant in `ChapterDiscussionService` (e.g., `"AkaRead/${BuildConfig.VERSION_NAME} (Android)"`, or passed via constructor with default `"AkaRead/1.0 (Android)"`) and attach it to **all** requests targeting `api.mangadex.org` and `forums.mangadex.org` so `UserAgentInterceptor` does not inject Chrome's `DEFAULT_USER_AGENT`.
2. Verify `contentType` / guard against HTML responses in MangaDex JSON parsers (already returns `null` safely, and with the app UA `api.mangadex.org` returns `200 OK` JSON directly).

### Priority 2 — Fix MangaDex Canonical Title, Forum Slug, Fallback Logic, and POWBlock Exposure
1. Have `resolveMangaDexMangaByTitle` return a small model `(uuid: String, canonicalTitle: String?)` instead of just `String`, extracting the primary `attributes.title` value.
2. In `parseMangaDexMangaSearchMatch`: **do not** blindly return `data[0]` when no title/altTitle matches; require an exact normalized match (or strong normalized containment when searching with `order[relevance]=desc` as a fallback) so non-MangaDex series don't link to unrelated manga.
3. Fix `isMangaForum` in `parseMangaDexForumSearchHtml` to check `forumHref.contains("series-discussions", ignoreCase = true)` (in addition to `manga-discussions` and `/forums/manga`).
4. In `fetchDiscussions`:
   - Pass the resolved MangaDex `canonicalTitle` (if available) to `fetchMangaDexForumSearchThreads` and `buildMangaDexForumSearchUrl`, falling back to `cleanTitle` if canonical title lookup fails or yields 0 hits.
   - Do **not** skip `fetchMangaDexForumSearchThreads` just because `/chapter` + `/statistics/chapter` returned non-English or 0-reply threads (e.g., if none of the API chapter threads are English or have `replyCount > 0`, also run `fetchMangaDexForumSearchThreads` and merge/deduplicate by thread ID, preferring higher reply count / English).
5. **Handling MangaDex's server-side POWBlock cross-subdomain 404 bug:**
   - Because `forums.mangadex.org` redirects uncookied browsers to `https://mangadex.org/edge/challenge?src=<path-only>` (a server-side MangaDex edge bug outside AkaRead's control), AkaRead cannot prevent the 404 on a first-ever visit to `forums.mangadex.org` from a browser without `MD-Edge-ID`.
   - However, fixing Priority 1 eliminates the broken search fallback in most cases by resolving direct `https://forums.mangadex.org/threads/<id>` links with real titles & reply counts.
   - For series-level fallback when no direct forum thread is found (and `resolvedMangaUuid != null`), consider linking to `https://mangadex.org/title/$resolvedMangaUuid` (same host as `mangadex.org/edge/challenge`, so POWBlock redirects cleanly without 404, and users can tap Comments directly on the title page) rather than `forums.mangadex.org/search/search?...`.

### Priority 3 — Fix Reddit `r/manga` Search URL
1. Replace `flair:DISC "Full Title" "Ch"` in `buildRedditSearchUrl` with:
   - Prefix `DISC` (no `flair:`)
   - Simplified, unquoted series title (strip subtitle after `:`, `—`, `–`, or trailing `(...)` when base title length >= 4; strip surrounding `[...]` / `【...】`)
   - Unquoted numeric chapter token only (never leak raw `chapterLabel` sentences when `chapter_number < 0f`; parse a numeric token from `chapterLabel` if `chapterNumber == null`, otherwise omit chapter token)
   - `sort=relevance` when a chapter token is present; `sort=new` for series-level searches.

### Priority 4 — Fix AniList & MyAnimeList Lookups
1. **AniList:**
   - When `anilistMediaId == null`, resolve it via `Page(page: 1, perPage: 5) { media(search: $title, type: MANGA, sort: [SEARCH_MATCH, POPULARITY_DESC]) { id idMal popularity title { romaji english } } }`, picking exact title match or highest popularity.
   - For chapter discussions (`chapterToken != null`), query `threads(mediaCategoryId: $mediaId, search: "Chapter $chapterToken", sort: SEARCH_MATCH)` first; only include threads matching the requested chapter number (avoid showing future chapter spoilers!).
2. **MyAnimeList:**
   - Add `subboard_id=4` (`Manga Series`) to `buildMalForumTopicsRequest`.
   - When `malMediaId == null`, reuse `idMal` from AniList (if resolved) or query `GET /v2/manga?q=...&fields=id,title,alternative_titles,num_list_users` using `X-MAL-CLIENT-ID` to obtain both `malId` and the canonical MAL romaji title.
   - For chapter queries with 4+ digit chapter numbers (`chapterToken.length >= 4`), query `"$malTitle $chapterToken"` (omitting `"Chapter"`, which degrades MAL ranking).
   - **Filter chapter-level MAL results** with a chapter-number regex (`\b(?:ch(?:apter)?\.?\s*)?<chapterToken>\b`) so that when MAL drops 1–3 digit chapter numbers (`ft_min_word_len = 4`), AkaRead does **not** display future-chapter discussion threads (spoilers) for the wrong chapter.
   - In `fetchSeriesDiscussions`, emit `https://myanimelist.net/forum/?mangaid=$resolvedMalId` whenever `malId` is known (tracked or resolved).

### Priority 5 — Sanitize `chapterLabel` Extraction
- In `ChapterDiscussionService.formatChapterToken` (or `ReaderActivity.openChapterDiscussions`), if `chapterNumber` is `null` (`< 0f`), extract a numeric chapter token from `chapterLabel` via regex (e.g. `(?:ch(?:apter)?\.?\s*)(\d+(?:\.\d+)?)`) rather than passing an arbitrary full chapter title string into API/search queries.
