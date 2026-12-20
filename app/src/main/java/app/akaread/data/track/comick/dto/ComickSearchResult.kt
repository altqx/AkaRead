package app.akaread.data.track.comick.dto

import app.akaread.data.track.comick.asHidToLong
import app.akaread.data.track.model.TrackSearch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ComickSearchResult(
    val data: List<ComickSearchItem>,
)

@Serializable
data class ComickTitleLookupResult(
    val data: ComickSearchItem,
)

@Serializable
data class ComickSearchItem(
    val hid: String,
    val title: String,
    val year: Int? = null,
    val description: String? = null,
    val status: Int? = null,
    @SerialName("bayesian_rating")
    val bayesianRating: Double? = null,
    @SerialName("cover_url")
    val coverUrl: String? = null,
    val country: String? = null,
    val url: String,
) {
    fun toTrackSearch(trackerId: Int): TrackSearch =
        TrackSearch.create(trackerId).apply {
            media_id = hid.asHidToLong()
            title = this@ComickSearchItem.title
            tracking_url = url
            summary = description.orEmpty()
            start_date = year?.toString().orEmpty()
            score = bayesianRating?.toFloat() ?: -1f
            cover_url = coverUrl.orEmpty()
            publishing_status =
                when (this@ComickSearchItem.status) {
                    null -> ""
                    1 -> "Ongoing"
                    2 -> "Completed"
                    3 -> "Cancelled"
                    4 -> "Hiatus"
                    else -> ""
                }
            publishing_type =
                when (country) {
                    "kr" -> "Manhwa"
                    "cn" -> "Manhua"
                    "fr" -> "Manfra"
                    else -> "Manga"
                }
        }
}
