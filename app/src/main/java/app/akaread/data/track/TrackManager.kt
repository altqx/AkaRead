package app.akaread.data.track

import android.content.Context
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
    }

    val myAnimeList = MyAnimeList(context, MYANIMELIST)
    val aniList = Anilist(context, ANILIST)
    val kitsu = Kitsu(context, KITSU)
    val shikimori = Shikimori(context, SHIKIMORI)
    val bangumi = Bangumi(context, BANGUMI)
    val komga = Komga(context, KOMGA)
    val mangaUpdates = MangaUpdates(context, MANGA_UPDATES)
    val kavita = Kavita(context, KAVITA)
    val suwayomi = Suwayomi(context, SUWAYOMI)
    val hikka = Hikka(context, HIKKA)
    val mangaBaka = MangaBaka(context, MANGABAKA)
    val comick = Comick(context, COMICK)

    val services =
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
        )

    fun getService(id: Int) = services.find { it.id == id }

    fun hasLoggedServices() = services.any { it.isLogged }
}
