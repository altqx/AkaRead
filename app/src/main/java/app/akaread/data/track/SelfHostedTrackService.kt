package app.akaread.data.track

import android.content.Context
import androidx.annotation.StringRes
import app.akaread.R
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.Track
import app.akaread.data.track.model.TrackSearch
import app.akaread.source.SourceManager
import app.akaread.di.fromAppGraph
import eu.kanade.tachiyomi.source.CatalogueSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

abstract class SelfHostedTrackService(
    protected val context: Context,
    id: Int,
) : TrackService(id),
    EnhancedTrackService {
    private val sourceManager: SourceManager by fromAppGraph { it.sourceManager }

    @StringRes
    protected open fun readingStatusRes(): Int = R.string.reading

    protected open fun acceptedCatalogueSources(): List<CatalogueSource> =
        sourceManager.getCatalogueSources().filter(::accept)

    protected abstract suspend fun fetchTrackSearch(url: String): TrackSearch

    protected abstract suspend fun pushProgress(track: Track): Track

    override fun getStatusList() = listOf(UNREAD, READING, COMPLETED)

    override fun isCompletedStatus(index: Int): Boolean = getStatusList()[index] == COMPLETED

    override fun getStatus(status: Int): String =
        with(context) {
            when (status) {
                UNREAD -> getString(R.string.unread)
                READING -> getString(readingStatusRes())
                COMPLETED -> getString(R.string.completed)
                else -> ""
            }
        }

    override fun getGlobalStatus(status: Int): String =
        with(context) {
            when (status) {
                UNREAD -> getString(R.string.plan_to_read)
                READING -> getString(R.string.reading)
                COMPLETED -> getString(R.string.completed)
                else -> ""
            }
        }

    override fun completedStatus(): Int = COMPLETED

    override fun readingStatus(): Int = READING

    override fun planningStatus(): Int = UNREAD

    override fun getScoreList(): List<String> = emptyList()

    override fun displayScore(track: Track): String = ""

    override suspend fun add(track: Track): Track {
        track.status = READING
        updateNewTrackInfo(track)
        return pushProgress(track)
    }

    override suspend fun update(
        track: Track,
        setToRead: Boolean,
    ): Track {
        updateTrackStatus(track, setToRead)
        return pushProgress(track)
    }

    override suspend fun bind(track: Track): Track = track

    override suspend fun search(query: String): List<TrackSearch> =
        searchAcceptedSources(
            query = query,
            acceptedSources = acceptedCatalogueSources(),
            fetchTrack = ::fetchTrackSearch,
        )

    override suspend fun refresh(track: Track): Track {
        val remoteTrack = fetchTrackSearch(track.tracking_url)
        track.copyPersonalFrom(remoteTrack)
        track.total_chapters = remoteTrack.total_chapters
        return track
    }

    override suspend fun login(
        username: String,
        password: String,
    ) {
        loginNoop()
    }

    override fun loginNoop() {
        saveCredentials(NOOP_USER, NOOP_PASS)
    }

    override suspend fun match(manga: Manga): TrackSearch? =
        try {
            fetchTrackSearch(manga.url)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    companion object {
        const val UNREAD = 1
        const val READING = 2
        const val COMPLETED = 3

        private const val NOOP_USER = "user"
        private const val NOOP_PASS = "pass"
    }
}

private const val MAX_SELF_HOSTED_SEARCH_RESULTS = 20
private const val MAX_SELF_HOSTED_FETCH_CONCURRENCY = 8

internal suspend fun searchAcceptedSources(
    query: String,
    acceptedSources: List<CatalogueSource>,
    fetchTrack: suspend (String) -> TrackSearch,
): List<TrackSearch> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return emptyList()

    if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
        try {
            return listOf(fetchTrack(trimmed))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    val seenCandidateUrls = mutableSetOf<String>()
    val candidateUrls = mutableListOf<String>()
    for (source in acceptedSources) {
        if (candidateUrls.size >= MAX_SELF_HOSTED_SEARCH_RESULTS) break
        val page =
            try {
                source.getSearchManga(1, trimmed, source.getFilterList())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                continue
            }
        for (manga in page.mangas) {
            if (candidateUrls.size >= MAX_SELF_HOSTED_SEARCH_RESULTS) break
            if (seenCandidateUrls.add(manga.url)) {
                candidateUrls.add(manga.url)
            }
        }
    }
    if (candidateUrls.isEmpty()) return emptyList()

    val resolvedInOrder =
        coroutineScope {
            val rootJob = coroutineContext[Job]
            val semaphore = Semaphore(MAX_SELF_HOSTED_FETCH_CONCURRENCY)
            candidateUrls
                .map { candidateUrl ->
                    async {
                        semaphore.withPermit {
                            try {
                                candidateUrl to fetchTrack(candidateUrl)
                            } catch (e: CancellationException) {
                                rootJob?.cancel(e)
                                throw e
                            } catch (_: Exception) {
                                null
                            }
                        }
                    }
                }.awaitAll()
        }

    val seenTrackUrls = mutableSetOf<String>()
    val results = mutableListOf<TrackSearch>()
    for (pair in resolvedInOrder) {
        val (candidateUrl, resolved) = pair ?: continue
        val key = resolved.tracking_url.ifEmpty { candidateUrl }
        if (seenTrackUrls.add(key)) {
            results.add(resolved)
        }
    }
    return results
}
