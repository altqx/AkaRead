package app.akaread.data.track

import android.content.Context
import app.akaread.data.preference.PreferenceStore
import app.akaread.di.AppGraph
import app.akaread.data.track.anilist.Anilist
import app.akaread.data.track.bangumi.Bangumi
import app.akaread.data.track.comick.Comick
import app.akaread.data.track.hikka.Hikka
import app.akaread.data.track.kavita.Kavita
import app.akaread.data.track.kitsu.Kitsu
import app.akaread.data.track.komga.Komga
import app.akaread.data.track.mangabaka.MangaBaka
import app.akaread.data.track.mangaupdates.MangaUpdates
import app.akaread.data.track.myanimelist.MyAnimeList
import app.akaread.data.track.shikimori.Shikimori
import app.akaread.data.track.suwayomi.Suwayomi
import app.akaread.data.track.yamtrack.Yamtrack
import eu.kanade.tachiyomi.source.model.SManga

class TrackManager(
    context: Context,
) {
    companion object {
        const val MYANIMELIST = 1
        const val ANILIST = 2
        const val KITSU = 3
        const val SHIKIMORI = 4
        const val BANGUMI = 5
        const val KOMGA = 6
        const val MANGA_UPDATES = 7
        const val KAVITA = 8
        const val SUWAYOMI = 9
        const val HIKKA = 10
        const val MANGABAKA = 11
        const val COMICK = 12
        const val YAMTRACK = 13

        private val SERVICE_IDS =
            intArrayOf(
                MYANIMELIST,
                ANILIST,
                KITSU,
                SHIKIMORI,
                BANGUMI,
                KOMGA,
                MANGA_UPDATES,
                KAVITA,
                SUWAYOMI,
                HIKKA,
                MANGABAKA,
                COMICK,
                YAMTRACK,
            )

        fun loggedServiceIds(preferenceStore: PreferenceStore): Set<Int> =
            buildSet {
                for (id in SERVICE_IDS) {
                    if (isServiceLogged(preferenceStore, id)) {
                        add(id)
                    }
                }
            }

        fun hasLoggedServices(preferenceStore: PreferenceStore): Boolean =
            SERVICE_IDS.any { id -> isServiceLogged(preferenceStore, id) }

        private fun isServiceLogged(
            preferenceStore: PreferenceStore,
            id: Int,
        ): Boolean =
            preferenceStore.getString(TrackPreferences.trackUsername(id), "").get().isNotEmpty() &&
                preferenceStore.getString(TrackPreferences.trackPassword(id), "").get().isNotEmpty()
    }

    val myAnimeList by lazy { MyAnimeList(context, MYANIMELIST) }
    val aniList by lazy { Anilist(context, ANILIST) }
    val kitsu by lazy { Kitsu(context, KITSU) }
    val shikimori by lazy { Shikimori(context, SHIKIMORI) }
    val bangumi by lazy { Bangumi(context, BANGUMI) }
    val komga by lazy { Komga(context, KOMGA) }
    val mangaUpdates by lazy { MangaUpdates(context, MANGA_UPDATES) }
    val kavita by lazy { Kavita(context, KAVITA) }
    val suwayomi by lazy { Suwayomi(context, SUWAYOMI) }
    val hikka by lazy { Hikka(context, HIKKA) }
    val mangaBaka by lazy { MangaBaka(context, MANGABAKA) }
    val comick by lazy { Comick(context, COMICK) }
    val yamtrack by lazy { Yamtrack(context, YAMTRACK) }

    val services by lazy {
        listOf(
            myAnimeList,
            aniList,
            kitsu,
            shikimori,
            bangumi,
            komga,
            mangaUpdates,
            kavita,
            suwayomi,
            hikka,
            mangaBaka,
            comick,
            yamtrack,
        )
    }

    fun getService(id: Int): TrackService? =
        when (id) {
            MYANIMELIST -> myAnimeList
            ANILIST -> aniList
            KITSU -> kitsu
            SHIKIMORI -> shikimori
            BANGUMI -> bangumi
            KOMGA -> komga
            MANGA_UPDATES -> mangaUpdates
            KAVITA -> kavita
            SUWAYOMI -> suwayomi
            HIKKA -> hikka
            MANGABAKA -> mangaBaka
            COMICK -> comick
            YAMTRACK -> yamtrack
            else -> null
        }

    fun getService(tracker: SManga.Tracker): TrackService? = trackerIdFor(tracker)?.let(::getService)

    fun loggedServiceIds(): Set<Int> = loggedServiceIds(AppGraph.get().preferenceStore)

    fun hasLoggedServices(): Boolean = hasLoggedServices(AppGraph.get().preferenceStore)
}

fun trackerIdFor(tracker: SManga.Tracker): Int? =
    when (tracker) {
        SManga.Tracker.MyAnimeList -> TrackManager.MYANIMELIST
        SManga.Tracker.AniList -> TrackManager.ANILIST
        SManga.Tracker.Kitsu -> TrackManager.KITSU
        SManga.Tracker.Shikimori -> TrackManager.SHIKIMORI
        SManga.Tracker.Bangumi -> TrackManager.BANGUMI
        SManga.Tracker.MangaUpdates -> TrackManager.MANGA_UPDATES
        SManga.Tracker.Hikka -> TrackManager.HIKKA
        SManga.Tracker.MangaBaka -> TrackManager.MANGABAKA
        SManga.Tracker.Comick -> TrackManager.COMICK
        SManga.Tracker.AnimePlanet,
        SManga.Tracker.NovelUpdates,
        -> null
    }
