package app.akaread.source.online

import eu.kanade.tachiyomi.source.online.HttpSource

import android.net.Uri
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.MangaImpl
import app.akaread.di.fromAppGraph
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.source.model.SChapter

abstract class DelegatedHttpSource {
    var delegate: HttpSource? = null
    abstract val domainName: String

    protected val db: DatabaseHelper by fromAppGraph { it.databaseHelper }

    protected val network: NetworkHelper by fromAppGraph { it.networkHelper }

    abstract fun canOpenUrl(uri: Uri): Boolean

    abstract fun chapterUrl(uri: Uri): String?

    open fun pageNumber(uri: Uri): Int? = uri.pathSegments.lastOrNull()?.toIntOrNull()

    abstract suspend fun fetchMangaFromChapterUrl(uri: Uri): Triple<Chapter, Manga, List<SChapter>>?

    protected open suspend fun getMangaInfo(url: String): Manga? {
        val id = delegate?.id ?: return null
        val manga = Manga.create(url, "", id)
        val networkManga =
            delegate
                ?.getMangaUpdate(manga.copy(), emptyList(), fetchDetails = true, fetchChapters = false)
                ?.getManga() ?: return null
        val newManga =
            MangaImpl().apply {
                this.url = url
                title =
                    try {
                        networkManga.title
                    } catch (e: Exception) {
                        ""
                    }
                source = id
            }
        newManga.copyFrom(networkManga)
        return newManga
    }

    suspend fun getChapters(url: String): List<SChapter>? {
        val id = delegate?.id ?: return null
        val manga = Manga.create(url, "", id)
        return delegate?.getMangaUpdate(manga, emptyList(), fetchDetails = false, fetchChapters = true)?.getChapters()
    }
}
