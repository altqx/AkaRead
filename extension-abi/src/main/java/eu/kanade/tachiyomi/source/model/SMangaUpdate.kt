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
    ) : this(
        fetchManga = { manga },
        fetchChapters = { chapters },
        related = null,
    ) {
        this.manga = manga
        this.chapters = chapters
    }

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
}
