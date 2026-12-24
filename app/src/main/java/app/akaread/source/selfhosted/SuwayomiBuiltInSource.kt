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

class SuwayomiBuiltInSource(
    config: SelfHostedServerConfig,
    customClient: OkHttpClient? = null,
    json: Json = DEFAULT_JSON,
) : BaseSelfHostedHttpSource(config, customClient, json) {
    override fun popularMangaRequest(page: Int): Request =
        GET("$baseUrl/api/v1/category/0", headers)

    override fun popularMangaParse(response: Response): MangasPage =
        parseMangaList(response.body.string(), config, json)

    override fun latestUpdatesRequest(page: Int): Request =
        GET("$baseUrl/api/v1/update/recentChapters/$page", headers)

    override fun latestUpdatesParse(response: Response): MangasPage =
        parseMangaList(response.body.string(), config, json)

    override fun searchMangaRequest(
        page: Int,
        query: String,
        filters: FilterList,
    ): Request {
        val url =
            "$baseUrl/api/v1/manga"
                .toHttpUrl()
                .newBuilder()
                .addQueryParameter("query", query)
                .build()
        return GET(url, headers)
    }

    override fun searchMangaParse(response: Response): MangasPage =
        parseMangaList(response.body.string(), config, json)

    override fun mangaDetailsRequest(manga: SManga): Request =
        GET(remapUrl(manga.url), headers)

    override fun mangaDetailsParse(response: Response): SManga =
        parseMangaDetails(response.body.string(), config, json)

    override fun chapterListRequest(manga: SManga): Request =
        GET("${remapUrl(manga.url)}/chapters", headers)

    override fun chapterListParse(response: Response): List<SChapter> =
        parseChapterList(response.body.string(), json)

    override fun pageListRequest(chapter: SChapter): Request =
        GET(remapUrl(chapter.url), headers)

    override fun pageListParse(response: Response): List<Page> =
        parsePageList(response.body.string(), config, json)

    override fun imageUrlParse(response: Response): String = ""

    companion object {
        private val DEFAULT_JSON =
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }

        fun parseMangaList(
            body: String,
            config: SelfHostedServerConfig,
            json: Json = DEFAULT_JSON,
        ): MangasPage {
            val items = json.decodeFromString<List<SuwayomiMangaDto>>(body)
            return MangasPage(
                mangas = items.map { it.toSManga(config) },
                hasNextPage = false,
            )
        }

        fun parseMangaDetails(
            body: String,
            config: SelfHostedServerConfig,
            json: Json = DEFAULT_JSON,
        ): SManga = json.decodeFromString<SuwayomiMangaDto>(body).toSManga(config)

        fun parseChapterList(
            body: String,
            json: Json = DEFAULT_JSON,
        ): List<SChapter> {
            val chapters = json.decodeFromString<List<SuwayomiChapterDto>>(body)
            return chapters.map { chapter ->
                SChapter.create().apply {
                    url = "/api/v1/manga/${chapter.mangaId}/chapter/${chapter.index}"
                    name = chapter.name
                    chapter_number = chapter.chapterNumber
                    date_upload = chapter.uploadDate
                    scanlator = chapter.scanlator
                }
            }
        }

        fun parsePageList(
            body: String,
            config: SelfHostedServerConfig,
            json: Json = DEFAULT_JSON,
        ): List<Page> {
            val chapter = json.decodeFromString<SuwayomiChapterDto>(body)
            return (0 until chapter.pageCount).map { pageIndex ->
                val pageUrl =
                    config.remapUrl("/api/v1/manga/${chapter.mangaId}/chapter/${chapter.index}/page/$pageIndex")
                Page(pageIndex, imageUrl = pageUrl)
            }
        }

        private fun SuwayomiMangaDto.toSManga(config: SelfHostedServerConfig): SManga =
            SManga.create().apply {
                url = "/api/v1/manga/$id"
                title = this@toSManga.title
                author = this@toSManga.author
                artist = this@toSManga.artist
                description = this@toSManga.description
                genre = this@toSManga.genre.joinToString(", ")
                thumbnail_url = thumbnailUrl?.let { config.remapUrl(it) }
                status =
                    when (this@toSManga.status?.uppercase()) {
                        "ONGOING" -> SManga.ONGOING
                        "COMPLETED" -> SManga.COMPLETED
                        "LICENSED" -> SManga.LICENSED
                        "CANCELLED" -> SManga.CANCELLED
                        "ON_HIATUS" -> SManga.ON_HIATUS
                        else -> SManga.UNKNOWN
                    }
            }
    }

    @Serializable
    private data class SuwayomiMangaDto(
        val id: Int,
        val title: String = "",
        val author: String? = null,
        val artist: String? = null,
        val description: String? = null,
        val genre: List<String> = emptyList(),
        val status: String? = null,
        val thumbnailUrl: String? = null,
    )

    @Serializable
    private data class SuwayomiChapterDto(
        val mangaId: Int = 0,
        val index: Int = 0,
        val name: String = "",
        val chapterNumber: Float = -1f,
        val uploadDate: Long = 0L,
        val scanlator: String? = null,
        val pageCount: Int = 0,
    )
}
