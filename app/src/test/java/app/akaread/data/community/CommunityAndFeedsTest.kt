package app.akaread.data.community

import app.akaread.core.common.Clock
import app.akaread.data.library.UpdateErrorAction
import app.akaread.data.library.UpdateErrorCategory
import app.akaread.data.library.UpdateErrorClassifier
import app.akaread.data.library.UpdateErrorTriageStore
import app.akaread.data.preference.InMemoryPreferenceStore
import app.akaread.data.track.TrackManager
import app.akaread.network.interceptor.WebViewChallengeException
import app.akaread.ui.source.feeds.BrowseBlacklistConfig
import app.akaread.ui.source.feeds.SavedSearchFeedManager
import app.akaread.ui.source.searchhistory.SavedFilter
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class CommunityAndFeedsTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun redditDiscussionUrlEncodesSafelyAndNeverCallsJsonOrBackgroundRequests() {
        val url =
            ChapterDiscussionService.buildRedditSearchUrl(
                seriesTitle = "Kaguya-sama: Love & War \"Ultra\"",
                chapterNumber = 12.5f,
            )

        assertTrue(url.startsWith("https://www.reddit.com/r/manga/search/?q=DISC+"))
        assertTrue(url.endsWith("&restrict_sr=1&sort=relevance"))
        assertFalse(url.contains("flair%3A", ignoreCase = true))
        assertFalse(url.contains("%22", ignoreCase = true))
        assertFalse(url.contains(".json", ignoreCase = true))
        assertTrue(url.contains("Kaguya-sama"))
        assertTrue(url.contains("+12.5"))

        val frierenUrl =
            ChapterDiscussionService.buildRedditSearchUrl(
                seriesTitle = "Frieren: Beyond Journey's End",
                chapterNumber = 130f,
            )
        assertEquals(
            "https://www.reddit.com/r/manga/search/?q=DISC+Frieren+130&restrict_sr=1&sort=relevance",
            frierenUrl,
        )

        val seriesUrl =
            ChapterDiscussionService.buildRedditSearchUrl(
                seriesTitle = "[Oshi no Ko]",
                chapterNumber = null,
            )
        assertEquals(
            "https://www.reddit.com/r/manga/search/?q=DISC+Oshi+no+Ko&restrict_sr=1&sort=new",
            seriesUrl,
        )

        assertEquals("130", ChapterDiscussionService.formatChapterToken(null, "Vol. 12 Ch. 130 - Beneath the Surface"))
        assertNull(ChapterDiscussionService.formatChapterToken(null, "Special Extra Oneshot"))

        val requestedUrls = java.util.Collections.synchronizedList(mutableListOf<String>())
        val mangaDexUserAgents = java.util.Collections.synchronizedList(mutableListOf<String?>())
        val malClientIdHeader = java.util.concurrent.atomic.AtomicReference<String?>()
        val malAuthHeader = java.util.concurrent.atomic.AtomicReference<String?>()
        val malSubboardParam = java.util.concurrent.atomic.AtomicReference<String?>()
        val client =
            OkHttpClient
                .Builder()
                .addInterceptor { chain ->
                    val req = chain.request()
                    requestedUrls += req.url.toString()
                    if (req.url.host.endsWith("mangadex.org")) {
                        mangaDexUserAgents += req.header("User-Agent")
                    }
                    if (req.url.host == "api.myanimelist.net") {
                        malClientIdHeader.set(req.header(ChapterDiscussionService.MAL_CLIENT_ID_HEADER))
                        malAuthHeader.set(req.header("Authorization"))
                        if (req.url.encodedPath.contains("/forum/topics")) {
                            malSubboardParam.set(req.url.queryParameter("subboard_id"))
                        }
                    }
                    jsonResponse(req, "{}")
                }.build()

        val service = ChapterDiscussionService(client = client, malClientId = "test-mal-client")
        val request =
            ChapterDiscussionRequest(
                seriesTitle = "Frieren",
                chapterNumber = 130f,
                anilistMediaId = 118586L,
                mangaDexChapterUuid = "123e4567-e89b-12d3-a456-426614174000",
            )

        val disabledLinks = runBlocking { service.fetchDiscussions(request, enabled = false) }
        assertTrue(disabledLinks.isEmpty())
        assertTrue(requestedUrls.isEmpty())

        val enabledLinks = runBlocking { service.fetchDiscussions(request, enabled = true) }
        assertTrue(enabledLinks.any { it.provider == DiscussionProvider.MANGADEX && it.url.startsWith("https://forums.mangadex.org/") })
        assertTrue(enabledLinks.none { "mangadex.org/title/" in it.url })
        assertTrue(enabledLinks.any { it.provider == DiscussionProvider.REDDIT && it.isExternalSearch })
        assertTrue(requestedUrls.none { "reddit.com" in it || ".json" in it })
        assertTrue(mangaDexUserAgents.isNotEmpty())
        assertTrue(
            "MangaDex requests must send non-browser AkaRead UA to avoid POWBlock",
            mangaDexUserAgents.all { it != null && it.startsWith("AkaRead/") && !it.contains("Chrome") },
        )
        assertEquals("test-mal-client", malClientIdHeader.get())
        assertNull(malAuthHeader.get())
        assertEquals("4", malSubboardParam.get())
    }

    @Test
    fun resolvesCrossSourceMangaDexChapterAndSeriesThreadsByUuidAndTitle() {
        val mangaUuid = "a1b2c3d4-e5f6-4789-abcd-1234567890ab"
        val chUuidLow = "11111111-2222-3333-4444-555555555555"
        val chUuidHigh = "66666666-7777-8888-9999-aaaaaaaaaaaa"

        assertEquals(
            mangaUuid,
            ChapterDiscussionService.extractMangaDexMangaUuid(
                mangaUrl = "/manga/other-source-slug",
                externalLinks = listOf("MangaDex" to "https://mangadex.org/title/$mangaUuid/frieren"),
            ),
        )

        val client =
            OkHttpClient
                .Builder()
                .addInterceptor { chain ->
                    val req = chain.request()
                    val url = req.url.toString()
                    when {
                        url.contains("/chapter?manga=$mangaUuid") ->
                            jsonResponse(
                                req,
                                """
                                {
                                  "data": [
                                    {"id": "$chUuidLow", "attributes": {"translatedLanguage": "fr", "title": "Sous la surface"}},
                                    {"id": "$chUuidHigh", "attributes": {"translatedLanguage": "en", "title": "Beneath the Surface"}}
                                  ]
                                }
                                """.trimIndent(),
                            )
                        url.contains("/statistics/chapter?") ->
                            jsonResponse(
                                req,
                                """
                                {
                                  "statistics": {
                                    "$chUuidLow": {"comments": {"threadId": 1001, "repliesCount": 5}},
                                    "$chUuidHigh": {"comments": {"threadId": 1002, "repliesCount": 64}}
                                  }
                                }
                                """.trimIndent(),
                            )
                        url.contains("/statistics/manga/$mangaUuid") ->
                            jsonResponse(
                                req,
                                """
                                {
                                  "statistics": {
                                    "$mangaUuid": {"comments": {"threadId": 9999, "repliesCount": 312}}
                                  }
                                }
                                """.trimIndent(),
                            )
                        else -> jsonResponse(req, "{}")
                    }
                }.build()

        val service = ChapterDiscussionService(client = client, malClientId = "")
        val chapterLinks =
            runBlocking {
                service.fetchDiscussions(
                    ChapterDiscussionRequest(
                        seriesTitle = "Frieren",
                        chapterNumber = 130f,
                        mangaDexMangaUuid = mangaUuid,
                    ),
                    enabled = true,
                )
            }
        assertEquals(DiscussionProvider.MANGADEX, chapterLinks.first().provider)
        assertEquals("https://forums.mangadex.org/threads/1002", chapterLinks.first().url)
        assertEquals(64, chapterLinks.first().replyCount)

        val seriesLinks =
            runBlocking {
                service.fetchSeriesDiscussions(
                    SeriesDiscussionRequest(
                        seriesTitle = "Frieren",
                        malMediaId = 126287L,
                        mangaDexMangaUuid = mangaUuid,
                    ),
                    enabled = true,
                )
            }
        assertEquals(DiscussionProvider.MANGADEX, seriesLinks[0].provider)
        assertEquals("https://forums.mangadex.org/threads/9999", seriesLinks[0].url)
        assertEquals(312, seriesLinks[0].replyCount)
        assertTrue(seriesLinks.any { it.url == "https://myanimelist.net/forum/?mangaid=126287" })
        assertTrue(seriesLinks.any { it.provider == DiscussionProvider.REDDIT && it.isExternalSearch })

        val disabledSeriesLinks =
            runBlocking {
                service.fetchSeriesDiscussions(
                    SeriesDiscussionRequest(seriesTitle = "Frieren", mangaDexMangaUuid = mangaUuid),
                    enabled = false,
                )
            }
        assertTrue(disabledSeriesLinks.isEmpty())

        val emptyStatsClient =
            OkHttpClient
                .Builder()
                .addInterceptor { chain -> jsonResponse(chain.request(), """{"statistics":{}}""") }
                .build()
        val fallbackService = ChapterDiscussionService(client = emptyStatsClient, malClientId = "")
        val fallbackSeriesLinks =
            runBlocking {
                fallbackService.fetchSeriesDiscussions(
                    SeriesDiscussionRequest(seriesTitle = "Frieren", mangaDexMangaUuid = mangaUuid),
                    enabled = true,
                )
            }
        assertTrue(fallbackSeriesLinks.none { "mangadex.org/title/" in it.url })
        assertTrue(
            fallbackSeriesLinks.any {
                it.provider == DiscussionProvider.MANGADEX &&
                    it.url.startsWith(ChapterDiscussionService.MANGADEX_FORUM_SEARCH_BASE_URL) &&
                    it.isExternalSearch
            },
        )
        assertTrue(fallbackSeriesLinks.any { it.provider == DiscussionProvider.REDDIT && it.isExternalSearch })

        val feedReqUrl = ChapterDiscussionService.buildMangaDexChapterFeedRequest(mangaUuid, "130").url.toString()
        assertTrue(feedReqUrl.startsWith("https://api.mangadex.org/chapter?manga=$mangaUuid"))
        assertTrue(feedReqUrl.contains("includeUnavailable=1"))
        assertTrue(feedReqUrl.contains("limit=50"))
        assertTrue(feedReqUrl.contains("contentRating%5B%5D=pornographic"))

        val searchReqUrl = ChapterDiscussionService.buildMangaDexMangaSearchRequest("Frieren").url.toString()
        assertTrue(searchReqUrl.contains("order%5BfollowedCount%5D=desc"))

        val forumHtml =
            """
            <html><body><ol>
              <li class="block-row">
                <div class="contentRow">
                  <div class="contentRow-main">
                    <h3 class="contentRow-title">
                      <a href="/threads/sousou-no-frieren-ch-130-sous-la-surface.1754642/">Sousou no Frieren - Ch. 130 - Sous la surface</a>
                    </h3>
                    <div class="contentRow-minor">
                      <ul>
                        <li><time data-time="1715415477">May 11, 2024</time></li>
                        <li>Replies: 4</li>
                        <li>Forum: <a href="/forums/chapter-discussions.60/">Chapter Discussions</a></li>
                      </ul>
                    </div>
                  </div>
                </div>
              </li>
              <li class="block-row">
                <div class="contentRow">
                  <div class="contentRow-main">
                    <h3 class="contentRow-title">
                      <a href="/threads/sousou-no-frieren-ch-130-beneath-the-surface.1730186/">Sousou no Frieren - Ch. 130 - Beneath the Surface</a>
                    </h3>
                    <div class="contentRow-minor">
                      <ul>
                        <li><time data-time="1715416000">May 11, 2024</time></li>
                        <li>Replies: 156</li>
                        <li>Forum: <a href="/forums/chapter-discussions.60/">Chapter Discussions</a></li>
                      </ul>
                    </div>
                  </div>
                </div>
              </li>
              <li class="block-row">
                <div class="contentRow">
                  <div class="contentRow-main">
                    <h3 class="contentRow-title">
                      <a href="/threads/sousou-no-frieren.511107/">Sousou no Frieren</a>
                    </h3>
                    <div class="contentRow-minor">
                      <ul>
                        <li>Replies: 1,350</li>
                        <li>Forum: <a href="/forums/series-discussions.57/">Series Discussions</a></li>
                      </ul>
                    </div>
                  </div>
                </div>
              </li>
            </ol></body></html>
            """.trimIndent()

        val scrapedChapter = ChapterDiscussionService.parseMangaDexForumSearchHtml(forumHtml, chapterNumber = 130f, forSeries = false)
        assertEquals(2, scrapedChapter.size)
        assertEquals("https://forums.mangadex.org/threads/sousou-no-frieren-ch-130-beneath-the-surface.1730186/", scrapedChapter[0].url)
        assertEquals(156, scrapedChapter[0].replyCount)
        assertEquals(1715416000L, scrapedChapter[0].createdAtEpochSec)

        val scrapedSeries = ChapterDiscussionService.parseMangaDexForumSearchHtml(forumHtml, chapterNumber = null, forSeries = true)
        assertEquals(1, scrapedSeries.size)
        assertEquals("https://forums.mangadex.org/threads/sousou-no-frieren.511107/", scrapedSeries[0].url)
        assertEquals(1350, scrapedSeries[0].replyCount)

        // Verify strict chapter filtering drops future-chapter MAL spoilers when MAL ignores 1-3 digit numbers
        val spoilerMalPayload =
            """
            {
              "data": [
                {"id": 1, "title": "Sousou no Frieren Chapter 147 Discussion", "number_of_posts": 90},
                {"id": 2, "title": "Sousou no Frieren Chapter 130 Discussion", "number_of_posts": 45}
              ]
            }
            """.trimIndent()
        val filteredMal =
            ChapterDiscussionService.parseMalForumTopics(
                payload = spoilerMalPayload,
                chapterNumber = 130f,
                strictChapterMatch = true,
            )
        assertEquals(1, filteredMal.size)
        assertEquals("Sousou no Frieren Chapter 130 Discussion", filteredMal.first().title)

        // Verify non-MangaDex series doesn't blindly match unrelated data[0]
        val unrelatedPayload =
            """
            {"data":[{"id":"$mangaUuid","attributes":{"title":{"en":"Completely Unrelated Fantasy"},"altTitles":[]}}]}
            """.trimIndent()
        assertNull(ChapterDiscussionService.parseMangaDexMangaSearchMatchDetails(unrelatedPayload, "Totally Different Comic"))
    }

    @Test
    fun parsesAniListMalAndMangaDexDiscussionPayloads() {
        val anilistPayload =
            """
            {
              "data": {
                "Page": {
                  "threads": [
                    {
                      "id": 401,
                      "title": "Frieren General Discussion",
                      "siteUrl": "https://anilist.co/forum/thread/401",
                      "replyCount": 42,
                      "createdAt": 1700000100
                    },
                    {
                      "id": 402,
                      "title": "Frieren Chapter 130 Discussion",
                      "siteUrl": null,
                      "replyCount": 89,
                      "createdAt": 1700000200
                    }
                  ]
                }
              }
            }
            """.trimIndent()
        val anilistThreads = ChapterDiscussionService.parseAniListThreads(anilistPayload, chapterNumber = 130f)
        assertEquals(2, anilistThreads.size)
        assertEquals(DiscussionProvider.ANILIST, anilistThreads[0].provider)
        assertEquals("Frieren Chapter 130 Discussion", anilistThreads[0].title)
        assertEquals("https://anilist.co/forum/thread/402", anilistThreads[0].url)
        assertEquals(89, anilistThreads[0].replyCount)

        val malPayload =
            """
            {
              "data": [
                {
                  "id": 2154321,
                  "title": "Frieren Chapter 130 Discussion",
                  "created_at": "2024-06-15T10:30:00+00:00",
                  "number_of_posts": 64
                }
              ]
            }
            """.trimIndent()
        val malTopics = ChapterDiscussionService.parseMalForumTopics(malPayload)
        assertEquals(1, malTopics.size)
        assertEquals(DiscussionProvider.MYANIMELIST, malTopics[0].provider)
        assertEquals("https://myanimelist.net/forum/?topicid=2154321", malTopics[0].url)
        assertEquals(64, malTopics[0].replyCount)
        assertEquals(1718447400L, malTopics[0].createdAtEpochSec)

        val uuid = "123e4567-e89b-12d3-a456-426614174000"
        assertEquals(uuid, ChapterDiscussionService.extractMangaDexChapterUuid("/chapter/$uuid"))
        assertEquals(uuid, ChapterDiscussionService.extractMangaDexChapterUuid("https://mangadex.org/chapter/$uuid/1"))
        assertNull(ChapterDiscussionService.extractMangaDexChapterUuid("/manga/not-a-uuid"))

        val mangaDexPayload =
            """
            {
              "result": "ok",
              "statistics": {
                "$uuid": {
                  "comments": {
                    "threadId": 198432,
                    "repliesCount": 17
                  }
                }
              }
            }
            """.trimIndent()
        val mdLink =
            ChapterDiscussionService.parseMangaDexChapterStatistics(
                payload = mangaDexPayload,
                chapterUuid = uuid,
                seriesTitle = "Frieren",
                chapterLabel = "130",
            )
        assertNotNull(mdLink)
        assertEquals(DiscussionProvider.MANGADEX, mdLink!!.provider)
        assertEquals("https://forums.mangadex.org/threads/198432", mdLink.url)
        assertEquals(17, mdLink.replyCount)

        val mdNoComments =
            """
            {
              "result": "ok",
              "statistics": {
                "$uuid": { "comments": null }
              }
            }
            """.trimIndent()
        assertNull(ChapterDiscussionService.parseMangaDexChapterStatistics(mdNoComments, uuid))
    }

    @Test
    fun fetchesDiscussionProvidersConcurrentlyAbortsForumFallbacksOnTimeoutAndIsolatesStalledProvider() {
        val providerBarrier = java.util.concurrent.CountDownLatch(3)
        val forumAttempts = java.util.concurrent.atomic.AtomicInteger(0)
        val client =
            OkHttpClient
                .Builder()
                .addInterceptor { chain ->
                    val req = chain.request()
                    val url = req.url.toString()
                    when (req.url.host) {
                        "api.mangadex.org" -> {
                            providerBarrier.countDown()
                            assertTrue(providerBarrier.await(3, java.util.concurrent.TimeUnit.SECONDS))
                            if (url.contains("/manga?")) {
                                jsonResponse(
                                    req,
                                    """{"data":[{"id":"a1b2c3d4-e5f6-4789-abcd-1234567890ab","attributes":{"title":{"en":"Frieren: Beyond Journey's End"},"altTitles":[]}}]}""",
                                )
                            } else {
                                jsonResponse(req, """{"data":[]}""")
                            }
                        }
                        "forums.mangadex.org" -> {
                            forumAttempts.incrementAndGet()
                            throw java.net.SocketTimeoutException("forum timed out")
                        }
                        "graphql.anilist.co" -> {
                            providerBarrier.countDown()
                            assertTrue(providerBarrier.await(3, java.util.concurrent.TimeUnit.SECONDS))
                            jsonResponse(
                                req,
                                """{"data":{"Page":{"threads":[{"id":402,"title":"Frieren Chapter 130 Discussion","siteUrl":"https://anilist.co/forum/thread/402","replyCount":89}]}}}""",
                            )
                        }
                        "api.myanimelist.net" -> {
                            providerBarrier.countDown()
                            assertTrue(providerBarrier.await(3, java.util.concurrent.TimeUnit.SECONDS))
                            if (url.contains("/v2/manga")) {
                                jsonResponse(req, """{"data":[{"node":{"id":126287,"title":"Sousou no Frieren","num_list_users":300000}}]}""")
                            } else {
                                jsonResponse(
                                    req,
                                    """{"data":[{"id":2154321,"title":"Sousou no Frieren Chapter 130 Discussion","number_of_posts":64}]}""",
                                )
                            }
                        }
                        else -> jsonResponse(req, "{}")
                    }
                }.build()

        val service = ChapterDiscussionService(client = client, malClientId = "test-mal-client")
        val links =
            runBlocking {
                service.fetchDiscussions(
                    ChapterDiscussionRequest(
                        seriesTitle = "Sousou no Frieren (Manga): Extra",
                        chapterNumber = 130f,
                        anilistMediaId = 118586L,
                    ),
                    enabled = true,
                )
            }
        assertEquals(1, forumAttempts.get())
        assertTrue(links.any { it.provider == DiscussionProvider.ANILIST && it.url == "https://anilist.co/forum/thread/402" })
        assertTrue(links.any { it.provider == DiscussionProvider.MYANIMELIST && it.url == "https://myanimelist.net/forum/?topicid=2154321" })
        assertTrue(links.any { it.provider == DiscussionProvider.MANGADEX && it.isExternalSearch })

        val stalledClient =
            OkHttpClient
                .Builder()
                .addInterceptor { chain ->
                    val req = chain.request()
                    when (req.url.host) {
                        "api.mangadex.org" -> {
                            try {
                                Thread.sleep(5_000)
                            } catch (_: InterruptedException) {
                            }
                            throw java.net.SocketTimeoutException("stalled")
                        }
                        "graphql.anilist.co" ->
                            jsonResponse(
                                req,
                                """{"data":{"Page":{"threads":[{"id":777,"title":"Frieren Chapter 130 Discussion","siteUrl":"https://anilist.co/forum/thread/777","replyCount":12}]}}}""",
                            )
                        else -> jsonResponse(req, "{}")
                    }
                }.build()
        val boundedService = ChapterDiscussionService(client = stalledClient, malClientId = "", providerTimeoutMillis = 150L)
        val boundedLinks =
            runBlocking {
                boundedService.fetchDiscussions(
                    ChapterDiscussionRequest(seriesTitle = "Frieren", chapterNumber = 130f, anilistMediaId = 118586L),
                    enabled = true,
                )
            }
        assertTrue(boundedLinks.any { it.provider == DiscussionProvider.ANILIST && it.url == "https://anilist.co/forum/thread/777" })
        client.dispatcher.executorService.shutdownNow()
        stalledClient.dispatcher.executorService.shutdownNow()
    }

    @Test
    fun parsesFranchiseRelationsAcrossAllFiveTrackers() {
        val anilistPayload =
            """
            {
              "data": {
                "Media": {
                  "relations": {
                    "edges": [
                      {
                        "relationType": "PREQUEL",
                        "node": {
                          "id": 1001,
                          "type": "MANGA",
                          "format": "MANGA",
                          "title": { "userPreferred": "Origin Arc", "english": "Origin Arc", "romaji": "Gentan" },
                          "coverImage": { "large": "https://img.example/1001.jpg" },
                          "siteUrl": "https://anilist.co/manga/1001"
                        }
                      },
                      {
                        "relationType": "ADAPTATION",
                        "node": {
                          "id": 2002,
                          "type": "ANIME",
                          "format": "TV",
                          "title": { "userPreferred": "Origin Anime" },
                          "coverImage": null
                        }
                      }
                    ]
                  }
                }
              }
            }
            """.trimIndent()
        val anilistRelations = FranchiseRelationGraph.parseAniListRelations(anilistPayload)
        assertEquals(2, anilistRelations.size)
        assertEquals(RelationType.PREQUEL, anilistRelations[0].relationType)
        assertEquals(RelatedMediaKind.MANGA, anilistRelations[0].mediaKind)
        assertEquals(listOf("Gentan"), anilistRelations[0].altTitles)
        assertEquals(RelationType.ADAPTATION, anilistRelations[1].relationType)
        assertEquals(RelatedMediaKind.ANIME, anilistRelations[1].mediaKind)
        assertEquals("https://anilist.co/anime/2002", anilistRelations[1].externalUrl)

        val malPayload =
            """
            {
              "related_manga": [
                {
                  "relation_type": "sequel",
                  "node": { "id": 55, "title": "Next Saga", "main_picture": { "large": "https://mal.example/55.jpg" } }
                }
              ],
              "related_anime": [
                {
                  "relation_type": "adaptation",
                  "node": { "id": 77, "title": "Next Saga TV" }
                }
              ]
            }
            """.trimIndent()
        val malRelations = FranchiseRelationGraph.parseMalRelations(malPayload)
        assertEquals(2, malRelations.size)
        assertEquals(RelationType.SEQUEL, malRelations[0].relationType)
        assertEquals("https://myanimelist.net/manga/55", malRelations[0].externalUrl)
        assertEquals(RelatedMediaKind.ANIME, malRelations[1].mediaKind)
        assertEquals("https://myanimelist.net/anime/77", malRelations[1].externalUrl)

        val mangaBakaPayload =
            """
            {
              "data": {
                "relationships": {
                  "spin_off": [
                    {
                      "id": 901,
                      "type": "manga",
                      "titles": [
                        { "language": "ja", "title": "スピンオフ", "is_primary": false },
                        { "language": "en", "title": "Side Chronicle", "is_primary": true }
                      ],
                      "cover": { "x250": { "x1": "https://mb.example/901.webp" } }
                    }
                  ],
                  "parent_story": [
                    {
                      "id": 902,
                      "type": "novel",
                      "title": "Main Light Novel"
                    }
                  ]
                }
              }
            }
            """.trimIndent()
        val mbRelations = FranchiseRelationGraph.parseMangaBakaRelations(mangaBakaPayload)
        assertEquals(2, mbRelations.size)
        assertEquals(RelationType.SPIN_OFF, mbRelations[0].relationType)
        assertEquals("Side Chronicle", mbRelations[0].title)
        assertEquals(listOf("スピンオフ"), mbRelations[0].altTitles)
        assertEquals(RelationType.PARENT, mbRelations[1].relationType)
        assertEquals(RelatedMediaKind.NOVEL, mbRelations[1].mediaKind)

        val shikimoriPayload =
            """
            [
              {
                "relation": "Side story",
                "manga": {
                  "id": 310,
                  "name": "Gaiden Story",
                  "russian": "Побочная история",
                  "kind": "manga",
                  "image": { "original": "/system/mangas/original/310.jpg" },
                  "url": "/mangas/310-gaiden"
                },
                "anime": null
              },
              {
                "relation": "Alternative version",
                "manga": null,
                "anime": {
                  "id": 311,
                  "name": "Gaiden OVA",
                  "url": "/animes/311-gaiden-ova"
                }
              }
            ]
            """.trimIndent()
        val shikiRelations = FranchiseRelationGraph.parseShikimoriRelations(shikimoriPayload)
        assertEquals(2, shikiRelations.size)
        assertEquals(RelationType.SIDE_STORY, shikiRelations[0].relationType)
        assertEquals("https://shikimori.one/mangas/310-gaiden", shikiRelations[0].externalUrl)
        assertEquals("https://shikimori.one/system/mangas/original/310.jpg", shikiRelations[0].coverUrl)
        assertEquals(RelationType.ALTERNATIVE, shikiRelations[1].relationType)
        assertEquals(RelatedMediaKind.ANIME, shikiRelations[1].mediaKind)

        val kitsuPayload =
            """
            {
              "data": { "id": "10", "type": "manga" },
              "included": [
                {
                  "id": "500",
                  "type": "mediaRelationships",
                  "attributes": { "role": "spinoff" },
                  "relationships": {
                    "destination": { "data": { "id": "88", "type": "manga" } }
                  }
                },
                {
                  "id": "88",
                  "type": "manga",
                  "attributes": {
                    "canonicalTitle": "Kitsu Spin",
                    "slug": "kitsu-spin",
                    "subtype": "manga",
                    "titles": { "en": "Kitsu Spin", "en_jp": "Kitsu Gaiden" },
                    "posterImage": { "large": "https://kitsu.example/88.jpg" }
                  }
                }
              ]
            }
            """.trimIndent()
        val kitsuRelations = FranchiseRelationGraph.parseKitsuRelations(kitsuPayload)
        assertEquals(1, kitsuRelations.size)
        assertEquals(RelationType.SPIN_OFF, kitsuRelations[0].relationType)
        assertEquals(88L, kitsuRelations[0].remoteId)
        assertEquals("Kitsu Spin", kitsuRelations[0].title)
        assertEquals("https://kitsu.app/manga/kitsu-spin", kitsuRelations[0].externalUrl)
    }

    @Test
    fun matchesFranchiseRelationsAgainstLibraryAndExpiresCacheAfterTtl() {
        val relations =
            listOf(
                FranchiseRelation(
                    relationType = RelationType.PREQUEL,
                    title = "Tracked Prequel",
                    trackerServiceId = TrackManager.ANILIST,
                    remoteId = 1001L,
                ),
                FranchiseRelation(
                    relationType = RelationType.SEQUEL,
                    title = "Steel Ball Run!",
                    altTitles = listOf("JoJo Part 7"),
                    trackerServiceId = TrackManager.ANILIST,
                    remoteId = 1002L,
                ),
                FranchiseRelation(
                    relationType = RelationType.SPIN_OFF,
                    title = "Missing Spin-Off",
                    trackerServiceId = TrackManager.ANILIST,
                    remoteId = 1003L,
                ),
                FranchiseRelation(
                    relationType = RelationType.ADAPTATION,
                    title = "Steel Ball Run!",
                    mediaKind = RelatedMediaKind.ANIME,
                    trackerServiceId = TrackManager.ANILIST,
                    remoteId = 2002L,
                    externalUrl = "https://anilist.co/anime/2002",
                ),
            )

        val library =
            listOf(
                LibrarySeriesRef(
                    mangaId = 41L,
                    title = "Different Local Title",
                    tracks = listOf(TrackerLinkRef(TrackManager.ANILIST, 1001L)),
                ),
                LibrarySeriesRef(
                    mangaId = 42L,
                    title = "steel ball run",
                ),
            )

        val matched = FranchiseLibraryMatcher.attachLibraryMatches(relations, library)
        assertEquals(41L, matched[0].inLibraryMangaId)
        assertEquals(42L, matched[1].inLibraryMangaId)
        assertNull(matched[2].inLibraryMangaId)
        assertNull(matched[3].inLibraryMangaId)

        assertEquals(FranchiseRelationAction.OpenLibrarySeries(41L), FranchiseLibraryMatcher.resolveAction(matched[0]))
        assertEquals(FranchiseRelationAction.GlobalSearch("Missing Spin-Off"), FranchiseLibraryMatcher.resolveAction(matched[2]))
        assertEquals(FranchiseRelationAction.OpenExternalUrl("https://anilist.co/anime/2002"), FranchiseLibraryMatcher.resolveAction(matched[3]))

        var now = 1_000_000L
        val clock = Clock { now }
        val cacheDir = tempFolder.newFolder("franchise_cache")
        val cache = FranchiseRelationCache(clock = clock, cacheDir = cacheDir)
        val graph = FranchiseRelationGraph(cache)

        var loadCount = 0
        val first =
            graph.getOrCompute(TrackManager.ANILIST, 999L, library) {
                loadCount++
                relations
            }
        assertEquals(1, loadCount)
        assertEquals(41L, first.first { it.remoteId == 1001L }.inLibraryMangaId)

        now += FranchiseRelationCache.DEFAULT_TTL_MILLIS - 1_000L
        graph.getOrCompute(TrackManager.ANILIST, 999L, library) {
            loadCount++
            relations
        }
        assertEquals(1, loadCount)

        val coldCache = FranchiseRelationCache(clock = clock, cacheDir = cacheDir)
        assertNotNull(coldCache.get(FranchiseRelationCache.keyFor(TrackManager.ANILIST, 999L)))

        now += 2_000L
        assertNull(coldCache.get(FranchiseRelationCache.keyFor(TrackManager.ANILIST, 999L)))
        graph.getOrCompute(TrackManager.ANILIST, 999L, library) {
            loadCount++
            relations
        }
        assertEquals(2, loadCount)
    }

    @Test
    fun persistsSavedSearchFeedsAndAppliesGlobalTagKeywordBlacklist() {
        var now = 1_000L
        val store = InMemoryPreferenceStore()
        val manager = SavedSearchFeedManager(store, clock = Clock { now++ })

        val feedA =
            manager.pinFeed(
                sourceId = 10L,
                name = "Sci-Fi Weekly",
                query = "cyber",
                filters = listOf(SavedFilter.CheckBox("Sci-Fi", true)),
                autoRefresh = true,
            )
        val feedB =
            manager.pinFeed(
                sourceId = 20L,
                name = "Manual Only",
                query = "mecha",
                autoRefresh = false,
            )

        assertEquals(listOf(feedA.id, feedB.id), manager.getPinnedFeeds().map { it.id })
        assertEquals(listOf(feedA.id), manager.getAutoRefreshFeeds().map { it.id })

        manager.setGlobalAutoRefreshEnabled(false)
        assertTrue(manager.getAutoRefreshFeeds().isEmpty())
        manager.setGlobalAutoRefreshEnabled(true)

        manager.reorderFeeds(listOf(feedB.id, feedA.id))
        assertEquals(listOf(feedB.id, feedA.id), manager.getPinnedFeeds().map { it.id })

        manager.setBlockedTags(listOf("Harem", " Isekai "))
        manager.setBlockedKeywords(listOf("Promo", "Oneshot"))

        val reloaded = SavedSearchFeedManager(store)
        assertEquals(listOf(feedB.id, feedA.id), reloaded.getPinnedFeeds().map { it.id })
        assertEquals(
            BrowseBlacklistConfig(
                blockedTags = setOf("harem", "isekai"),
                blockedKeywords = setOf("promo", "oneshot"),
            ),
            reloaded.getBlacklist(),
        )

        val candidates =
            listOf(
                fakeManga(title = "Clean Adventure", genre = "Action, Fantasy"),
                fakeManga(title = "Another World Quest", genre = "Fantasy, Isekai"),
                fakeManga(title = "Special Promo Chapter", genre = "Slice of Life"),
                fakeManga(title = "Quiet Tale", genre = "Drama", description = "An anthology oneshot collection"),
            )
        val filtered = reloaded.filterResults(candidates)
        assertEquals(listOf("Clean Adventure"), filtered.map { it.title })
    }

    @Test
    fun classifiesUpdateErrorsAndTracksTriageLifecycle() {
        assertEquals(
            UpdateErrorCategory.RATE_LIMITED,
            UpdateErrorClassifier.classify(throwable = HttpException(429)),
        )
        assertEquals(
            UpdateErrorCategory.CLOUDFLARE,
            UpdateErrorClassifier.classify(
                throwable = WebViewChallengeException("Challenge failed", WebViewChallengeException.Code.OTHER),
            ),
        )
        assertEquals(
            UpdateErrorCategory.CLOUDFLARE,
            UpdateErrorClassifier.classify(message = "HTTP 403 Cloudflare challenge required", httpCode = 403),
        )
        assertEquals(
            UpdateErrorCategory.AUTH_REQUIRED,
            UpdateErrorClassifier.classify(throwable = HttpException(401)),
        )
        assertEquals(
            UpdateErrorCategory.REMOVED_OR_404,
            UpdateErrorClassifier.classify(throwable = HttpException(404)),
        )
        assertEquals(
            UpdateErrorCategory.NETWORK,
            UpdateErrorClassifier.classify(throwable = SocketTimeoutException("Read timed out")),
        )
        assertEquals(
            UpdateErrorCategory.NETWORK,
            UpdateErrorClassifier.classify(throwable = UnknownHostException("Unable to resolve host")),
        )
        assertEquals(
            UpdateErrorCategory.UNKNOWN,
            UpdateErrorClassifier.classify(message = "Unexpected parser token"),
        )

        var now = 5_000L
        val store = InMemoryPreferenceStore()
        val triage = UpdateErrorTriageStore(preferenceStore = store, clock = Clock { now += 100L; now })

        val cfEntry =
            triage.recordFailure(
                mangaId = 1L,
                mangaTitle = "Series Alpha",
                sourceId = 100L,
                sourceName = "Source A",
                message = "Failed to bypass Cloudflare",
            )
        val goneEntry =
            triage.recordFailure(
                mangaId = 2L,
                mangaTitle = "Series Beta",
                sourceId = 100L,
                sourceName = "Source A",
                throwable = HttpException(404),
            )
        val rateEntry =
            triage.recordFailure(
                mangaId = 3L,
                mangaTitle = "Series Gamma",
                sourceId = 200L,
                sourceName = "Source B",
                throwable = HttpException(429),
            )

        assertEquals(UpdateErrorAction.OPEN_WEBVIEW, cfEntry.primaryAction)
        assertEquals(UpdateErrorAction.MIGRATE, goneEntry.primaryAction)
        assertEquals(UpdateErrorAction.RETRY, rateEntry.primaryAction)
        assertEquals(
            mapOf(
                UpdateErrorCategory.CLOUDFLARE to 1,
                UpdateErrorCategory.REMOVED_OR_404 to 1,
                UpdateErrorCategory.RATE_LIMITED to 1,
            ),
            triage.countsByCategory(),
        )

        triage.markSkipped(2L)
        assertTrue(triage.getByCategory(UpdateErrorCategory.REMOVED_OR_404).isEmpty())

        triage.markResolved(1L)
        val reloaded = UpdateErrorTriageStore(preferenceStore = store)
        assertEquals(listOf(3L), reloaded.activeErrors().map { it.mangaId })
    }

    private fun fakeManga(
        title: String,
        genre: String? = null,
        description: String? = null,
    ): SManga =
        SManga.create().apply {
            this.url = "/manga/${title.lowercase().replace(' ', '-')}"
            this.title = title
            this.genre = genre
            this.description = description
        }

    private fun jsonResponse(
        request: Request,
        body: String,
    ): Response =
        Response
            .Builder()
            .request(request)
            .protocol(Protocol.HTTP_2)
            .code(200)
            .message("OK")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()
}
