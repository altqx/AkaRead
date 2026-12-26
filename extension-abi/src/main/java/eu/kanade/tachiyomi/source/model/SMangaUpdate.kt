package eu.kanade.tachiyomi.source.model

@Suppress("UNUSED")
class SMangaUpdate(
    private val fetchManga: suspend () -> SManga,
    private val fetchChapters: suspend () -> List<SChapter>,
    val related: (suspend () -> List<SManga>)? = null,
) {
    constructor(
        manga: SManga,
        chapters: List<SChapter>,
        related: List<SManga>? = null,
    ) : this(
        fetchManga = { manga },
        fetchChapters = { chapters },
        related = related?.let { list -> suspend { list } },
    ) {
        this.manga = manga
        this.chapters = chapters
    }

    constructor(
        manga: SManga,
        chapters: suspend () -> List<SChapter>,
        related: (suspend () -> List<SManga>)? = null,
    ) : this(
        fetchManga = { manga },
        fetchChapters = chapters,
        related = related,
    ) {
        this.manga = manga
    }

    constructor(manga: SManga, chapters: List<SChapter>) : this(manga, chapters, null)

    lateinit var manga: SManga
        private set

    lateinit var chapters: List<SChapter>
        private set

    suspend fun getManga(): SManga =
        if (::manga.isInitialized) {
            manga
        } else {
            fetchManga().also { manga = it }
        }

    suspend fun getChapters(): List<SChapter> =
        if (::chapters.isInitialized) {
            chapters
        } else {
            fetchChapters().also { chapters = it }
        }

    @JvmName("getManga")
    fun mangaProvider(): suspend () -> SManga = { getManga() }

    @JvmName("getChapters")
    fun chaptersProvider(): suspend () -> List<SChapter> = { getChapters() }
}
