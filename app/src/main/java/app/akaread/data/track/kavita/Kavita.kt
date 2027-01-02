package app.akaread.data.track.kavita

import android.content.Context
import android.graphics.Color
import androidx.annotation.StringRes
import app.akaread.R
import app.akaread.data.database.models.Track
import app.akaread.data.track.SelfHostedTrackService
import app.akaread.data.track.model.TrackSearch
import app.akaread.di.fromAppGraph
import app.akaread.source.SourceManager
import eu.kanade.tachiyomi.source.ConfigurableSource
import eu.kanade.tachiyomi.source.sourcePreferences
import java.security.MessageDigest

class Kavita(
    context: Context,
    id: Int,
) : SelfHostedTrackService(context, id) {
    companion object {
        const val UNREAD = SelfHostedTrackService.UNREAD
        const val READING = SelfHostedTrackService.READING
        const val COMPLETED = SelfHostedTrackService.COMPLETED
    }

    var authentications: OAuth? = null

    private val interceptor by lazy { KavitaInterceptor(this) }
    val api by lazy { KavitaApi(client, interceptor) }

    private val sourceManager: SourceManager by fromAppGraph { it.sourceManager }

    @StringRes
    override fun nameRes() = R.string.kavita

    override fun getLogo(): Int = R.drawable.ic_tracker_kavita

    override fun getTrackerColor() = Color.rgb(85, 199, 148)

    override fun getLogoColor() = Color.argb(0, 85, 199, 148)

    override suspend fun fetchTrackSearch(url: String): TrackSearch = api.getTrackSearch(url)

    override suspend fun pushProgress(track: Track): Track = api.updateProgress(track)

    override fun getAcceptedSources() = listOf("eu.kanade.tachiyomi.extension.all.kavita.Kavita")

    fun loadOAuth() {
        val oauth = OAuth()
        for (id in 1..3) {
            val authentication = oauth.authentications[id - 1]
            val key = "kavita_$id/all/1"
            val bytes = MessageDigest.getInstance("MD5").digest(key.toByteArray())
            val sourceId =
                (0..7)
                    .map { bytes[it].toLong() and 0xff shl 8 * (7 - it) }
                    .reduce(Long::or) and Long.MAX_VALUE
            val preferences = (sourceManager.get(sourceId) as? ConfigurableSource)?.sourcePreferences() ?: continue

            val prefApiUrl = preferences.getString("APIURL", "")
            val prefApiKey = preferences.getString("APIKEY", "")
            if (prefApiUrl.isNullOrEmpty() || prefApiKey.isNullOrEmpty()) {
                continue
            }

            val token = api.getNewToken(apiUrl = prefApiUrl, apiKey = prefApiKey)
            if (token.isNullOrEmpty()) {
                continue
            }

            authentication.apiUrl = prefApiUrl
            authentication.jwtToken = token
        }
        authentications = oauth
    }
}
