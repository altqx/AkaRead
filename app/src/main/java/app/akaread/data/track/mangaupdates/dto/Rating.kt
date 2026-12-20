package app.akaread.data.track.mangaupdates.dto

import app.akaread.data.database.models.Track
import kotlinx.serialization.Serializable

@Serializable
data class Rating(
    val rating: Float? = null,
)

fun Rating.copyTo(track: Track): Track =
    track.apply {
        this.score = rating ?: 0f
    }
