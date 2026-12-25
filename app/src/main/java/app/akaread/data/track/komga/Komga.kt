package app.akaread.data.track.komga

import android.content.Context
import android.graphics.Color
import androidx.annotation.StringRes
import app.akaread.R
import app.akaread.data.database.models.Track
import app.akaread.data.track.SelfHostedTrackService
import app.akaread.data.track.model.TrackSearch
import okhttp3.Dns
import okhttp3.OkHttpClient

class Komga(
    context: Context,
    id: Int,
) : SelfHostedTrackService(context, id) {
    companion object {
        const val UNREAD = SelfHostedTrackService.UNREAD
        const val READING = SelfHostedTrackService.READING
        const val COMPLETED = SelfHostedTrackService.COMPLETED
    }

    override val client: OkHttpClient by lazy {
        networkService.client
            .newBuilder()
            .dns(Dns.SYSTEM)
            .build()
    }

    val api by lazy { KomgaApi(client) }

    @StringRes
    override fun nameRes() = R.string.komga

    override fun getLogo() = R.drawable.ic_tracker_komga

    override fun getTrackerColor() = Color.rgb(0, 94, 211)

    override fun getLogoColor() = Color.argb(0, 51, 37, 50)

    @StringRes
    override fun readingStatusRes(): Int = R.string.currently_reading

    override suspend fun fetchTrackSearch(url: String): TrackSearch = api.getTrackSearch(url)

    override suspend fun pushProgress(track: Track): Track = api.updateProgress(track)

    override fun getAcceptedSources() = listOf("eu.kanade.tachiyomi.extension.all.komga.Komga")
}
