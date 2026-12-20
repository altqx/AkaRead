package app.akaread.data.track.suwayomi

import android.content.Context
import android.graphics.Color
import androidx.annotation.StringRes
import app.akaread.R
import app.akaread.data.database.models.Track
import app.akaread.data.track.SelfHostedTrackService
import app.akaread.data.track.model.TrackSearch

class Suwayomi(
    context: Context,
    id: Int,
) : SelfHostedTrackService(context, id) {
    companion object {
        const val UNREAD = SelfHostedTrackService.UNREAD
        const val READING = SelfHostedTrackService.READING
        const val COMPLETED = SelfHostedTrackService.COMPLETED
    }

    val api by lazy { TachideskApi() }

    @StringRes
    override fun nameRes() = R.string.suwayomi

    override fun getLogo() = R.drawable.ic_tracker_suwayomi

    override fun getTrackerColor() = Color.rgb(255, 214, 0)

    override fun getLogoColor() = Color.TRANSPARENT

    override suspend fun fetchTrackSearch(url: String): TrackSearch = api.getTrackSearch(url)

    override suspend fun pushProgress(track: Track): Track = api.updateProgress(track)

    override fun getAcceptedSources(): List<String> = listOf("eu.kanade.tachiyomi.extension.all.tachidesk.Tachidesk")
}
