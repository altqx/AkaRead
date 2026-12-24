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

class KomgaBuiltInSource(
    config: SelfHostedServerConfig,
    customClient: OkHttpClient? = null,
    json: Json = DEFAULT_JSON,
) : BaseSelfHostedHttpSource(config, customClient, json) {
    fun buildBookDownloadUrl(bookId: String): String =
        remapUrl("$baseUrl/api/v1/books/$bookId/file")

    override fun popularMangaRequest(page: Int): Request =
        GET("$baseUrl/api/v1/series?page=${(page - 1).coerceAtLeast(0)}&size=$PAGE_SIZE", headers)

    override fun popularMangaParse(response: Response): MangasPage =
        parseSeriesPage(response.body.string(), config, json)

    override fun latestUpdatesRequest(page: Int): Request =
        GET("$baseUrl/api/v1/series/updated?page=${(page - 1).coerceAtLeast(0)}&size=$PAGE_SIZE", headers)

    override fun latestUpdatesParse(response: Response): MangasPage =
        parseSeriesPage(response.body.string(), config, json)

    override fun searchMangaRequest(
        page: Int,
        query: String,
        filters: FilterList,
    ): Request {
        val url =
            "$baseUrl/api/v1/series"
                .toHttpUrl()
                .newBuilder()
                .addQueryParameter("search", query)
                .addQueryParameter("page", (page - 1).coerceAtLeast(0).toString())
                .addQueryParameter("size", PAGE_SIZE.toString())
                .build()
        return GET(url, headers)
    }

    override fun searchMangaParse(response: Response): MangasPage =
        parseSeriesPage(response.body.string(), config, json)

    override fun mangaDetailsRequest(manga: SManga): Request =
        GET(remapUrl(manga.url), headers)

    override fun mangaDetailsParse(response: Response): SManga =
        parseSeriesDetails(response.body.string(), config, json)

    override fun chapterListRequest(manga: SManga): Request =
        GET("${remapUrl(manga.url)}/books?unpaged=true&sort=metadata.numberSort,desc", headers)

    override fun chapterListParse(response: Response): List<SChapter> =
        parseBookList(response.body.string(), config, json)

    override fun pageListRequest(chapter: SChapter): Request =
        GET("${remapUrl(chapter.url)}/pages", headers)

    override fun pageListParse(response: Response): List<Page> {
        val bookPath = response.request.url.encodedPath.removeSuffix("/pages")
        val bookId = bookPath.substringAfterLast('/')
        return parsePageList(response.body.string(), bookId, config, json)
    }

    override fun imageUrlParse(response: Response): String = ""

    companion object {
        private const val PAGE_SIZE = 20
        private val DEFAULT_JSON =
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }

        fun parseSeriesPage(
            body: String,
            config: SelfHostedServerConfig,
            json: Json = DEFAULT_JSON,
        ): MangasPage {
            val page = json.decodeFromString<KomgaPageResponse<KomgaSeriesDto>>(body)
            val mangas = page.content.map { it.toSManga(config) }
            return MangasPage(mangas, hasNextPage = !page.last)
        }

        fun parseSeriesDetails(
            body: String,
            config: SelfHostedServerConfig,
            json: Json = DEFAULT_JSON,
        ): SManga = json.decodeFromString<KomgaSeriesDto>(body).toSManga(config)

        fun parseBookList(
            body: String,
            config: SelfHostedServerConfig,
            json: Json = DEFAULT_JSON,
        ): List<SChapter> {
            val page = json.decodeFromString<KomgaPageResponse<KomgaBookDto>>(body)
            return page.content.map { book ->
                SChapter.create().apply {
                    url = "/api/v1/books/${book.id}"
                    name = book.metadata?.title?.takeIf { it.isNotBlank() } ?: book.name
                    chapter_number = book.metadata?.numberSort ?: book.number?.toFloat() ?: -1f
                    scanlator = book.metadata?.authors?.firstOrNull()?.name
                }
            }
        }

        fun parsePageList(
            body: String,
            bookId: String,
            config: SelfHostedServerConfig,
            json: Json = DEFAULT_JSON,
        ): List<Page> {
            val pages = json.decodeFromString<List<KomgaPageDto>>(body)
            return pages.mapIndexed { idx, dto ->
                val pageUrl = config.remapUrl("/api/v1/books/$bookId/pages/${dto.number}")
                Page(idx, imageUrl = pageUrl)
            }
        }

        private fun KomgaSeriesDto.toSManga(config: SelfHostedServerConfig): SManga =
            SManga.create().apply {
                url = "/api/v1/series/$id"
                title = metadata?.title?.takeIf { it.isNotBlank() } ?: name
                description = metadata?.summary
                genre = metadata?.genres?.joinToString(", ")
                thumbnail_url = config.remapUrl("/api/v1/series/$id/thumbnail")
                status =
                    when (metadata?.status?.uppercase()) {
                        "ONGOING" -> SManga.ONGOING
                        "ENDED" -> SManga.COMPLETED
                        "ABANDONED" -> SManga.CANCELLED
                        "HIATUS" -> SManga.ON_HIATUS
                        else -> SManga.UNKNOWN
                    }
            }
    }

    @Serializable
    private data class KomgaPageResponse<T>(
        val content: List<T> = emptyList(),
        val last: Boolean = true,
    )

    @Serializable
    private data class KomgaSeriesDto(
        val id: String,
        val name: String = "",
        val metadata: KomgaSeriesMetadataDto? = null,
    )

    @Serializable
    private data class KomgaSeriesMetadataDto(
        val title: String? = null,
        val summary: String? = null,
        val status: String? = null,
        val genres: List<String> = emptyList(),
    )

    @Serializable
    private data class KomgaBookDto(
        val id: String,
        val name: String = "",
        val number: Int? = null,
        val metadata: KomgaBookMetadataDto? = null,
    )

    @Serializable
    private data class KomgaBookMetadataDto(
        val title: String? = null,
        val numberSort: Float? = null,
        val authors: List<KomgaAuthorDto> = emptyList(),
    )

    @Serializable
    private data class KomgaAuthorDto(
        val name: String = "",
    )

    @Serializable
    private data class KomgaPageDto(
        val number: Int,
        val mediaType: String? = null,
    )
}
