package app.akaread.source.selfhosted

import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

class KavitaBuiltInSource(
    config: SelfHostedServerConfig,
    customClient: OkHttpClient? = null,
    json: Json = DEFAULT_JSON,
) : BaseSelfHostedHttpSource(config, customClient, json) {
    override fun popularMangaRequest(page: Int): Request =
        GET("$baseUrl/api/Series/all?pageNumber=$page&pageSize=$PAGE_SIZE", headers)

    override fun popularMangaParse(response: Response): MangasPage =
        parseSeriesList(response.body.string(), config, json)

    override fun latestUpdatesRequest(page: Int): Request =
        GET("$baseUrl/api/Series/recently-updated-series", headers)

    override fun latestUpdatesParse(response: Response): MangasPage =
        parseSeriesList(response.body.string(), config, json)

    override fun searchMangaRequest(
        page: Int,
        query: String,
        filters: FilterList,
    ): Request {
        val url =
            "$baseUrl/api/Search/search"
                .toHttpUrl()
                .newBuilder()
                .addQueryParameter("queryString", query)
                .build()
        return GET(url, headers)
    }

    override fun searchMangaParse(response: Response): MangasPage =
        parseSearchResults(response.body.string(), config, json)

    override fun mangaDetailsRequest(manga: SManga): Request =
        GET(remapUrl(manga.url), headers)

    override fun mangaDetailsParse(response: Response): SManga =
        parseSeriesDetails(response.body.string(), config, json)

    override fun chapterListRequest(manga: SManga): Request {
        val seriesId = manga.url.substringAfterLast('/')
        return GET("$baseUrl/api/Series/volumes?seriesId=$seriesId", headers)
    }

    override fun chapterListParse(response: Response): List<SChapter> =
        parseVolumesToChapters(response.body.string(), json)

    override fun pageListRequest(chapter: SChapter): Request =
        GET(remapUrl(chapter.url), headers)

    override fun pageListParse(response: Response): List<Page> =
        parseChapterInfoPages(response.body.string(), config, json)

    override fun imageUrlParse(response: Response): String = ""

    companion object {
        private const val PAGE_SIZE = 20
        private val DEFAULT_JSON =
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }

        fun parseSeriesList(
            body: String,
            config: SelfHostedServerConfig,
            json: Json = DEFAULT_JSON,
        ): MangasPage {
            val series = json.decodeFromString<List<KavitaSeriesDto>>(body)
            return MangasPage(
                mangas = series.map { it.toSManga(config) },
                hasNextPage = series.size >= PAGE_SIZE,
            )
        }

        fun parseSearchResults(
            body: String,
            config: SelfHostedServerConfig,
            json: Json = DEFAULT_JSON,
        ): MangasPage {
            val result = json.decodeFromString<KavitaSearchResultDto>(body)
            return MangasPage(
                mangas = result.series.map { it.toSManga(config) },
                hasNextPage = false,
            )
        }

        fun parseSeriesDetails(
            body: String,
            config: SelfHostedServerConfig,
            json: Json = DEFAULT_JSON,
        ): SManga = json.decodeFromString<KavitaSeriesDto>(body).toSManga(config)

        fun parseVolumesToChapters(
            body: String,
            json: Json = DEFAULT_JSON,
        ): List<SChapter> {
            val volumes = json.decodeFromString<List<KavitaVolumeDto>>(body)
            return volumes.flatMap { volume ->
                volume.chapters.map { chapter ->
                    SChapter.create().apply {
                        url = "/api/Reader/chapter-info?chapterId=${chapter.id}"
                        name = chapter.titleName?.takeIf { it.isNotBlank() } ?: chapter.title.ifBlank { "Chapter ${chapter.number}" }
                        chapter_number = chapter.number.toFloatOrNull() ?: chapter.minNumber ?: -1f
                    }
                }
            }
        }

        fun parseChapterInfoPages(
            body: String,
            config: SelfHostedServerConfig,
            json: Json = DEFAULT_JSON,
        ): List<Page> {
            val info = json.decodeFromString<KavitaChapterInfoDto>(body)
            val apiKeyParam = if (config.authToken.isNotBlank()) "&apiKey=${config.authToken}" else ""
            return (0 until info.pages).map { index ->
                val pageUrl = config.remapUrl("/api/Reader/image?chapterId=${info.chapterId}&page=$index$apiKeyParam")
                Page(index, imageUrl = pageUrl)
            }
        }

        private fun KavitaSeriesDto.toSManga(config: SelfHostedServerConfig): SManga =
            SManga.create().apply {
                url = "/api/Series/$id"
                title = name
                description = summary
                val apiKeyParam = if (config.authToken.isNotBlank()) "&apiKey=${config.authToken}" else ""
                thumbnail_url = config.remapUrl("/api/Image/series-cover?seriesId=$id$apiKeyParam")
            }
    }

    @Serializable
    private data class KavitaSeriesDto(
        val id: Int,
        val name: String = "",
        val summary: String? = null,
    )

    @Serializable
    private data class KavitaSearchResultDto(
        val series: List<KavitaSeriesDto> = emptyList(),
    )

    @Serializable
    private data class KavitaVolumeDto(
        val id: Int,
        val number: Int = 0,
        val chapters: List<KavitaChapterDto> = emptyList(),
    )

    @Serializable
    private data class KavitaChapterDto(
        val id: Int,
        val number: String = "",
        val minNumber: Float? = null,
        val title: String = "",
        val titleName: String? = null,
    )

    @Serializable
    private data class KavitaChapterInfoDto(
        val chapterId: Int,
        val pages: Int = 0,
    )
}
