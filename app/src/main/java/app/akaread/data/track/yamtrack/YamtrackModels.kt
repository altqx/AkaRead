package app.akaread.data.track.yamtrack

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class YamtrackSearchResponse(
    val results: List<YamtrackSearchMedia> = emptyList(),
)

@Serializable
data class YamtrackSearchMedia(
    @SerialName("media_id")
    val mediaId: String,
    val source: String,
    @SerialName("media_type")
    val mediaType: String = "manga",
    val title: String = "",
    val image: String? = null,
)

@Serializable
data class YamtrackConsumption(
    @SerialName("consumption_id")
    val consumptionId: Long? = null,
    val status: Int? = null,
    val progress: Int? = null,
    val score: Float? = null,
    @SerialName("start_date")
    val startDate: String? = null,
    @SerialName("end_date")
    val endDate: String? = null,
    @SerialName("progressed_at")
    val progressedAt: String? = null,
)

@Serializable
data class YamtrackCompleteMedia(
    val id: Long? = null,
    @SerialName("media_id")
    val mediaId: String = "",
    val source: String = "",
    @SerialName("source_url")
    val sourceUrl: String? = null,
    @SerialName("media_type")
    val mediaType: String = "manga",
    val title: String = "",
    @SerialName("max_progress")
    val maxProgress: Int? = null,
    val image: String? = null,
    val synopsis: String? = null,
    val tracked: Boolean = false,
    val consumptions: List<YamtrackConsumption> = emptyList(),
)

@Serializable
data class YamtrackMediaItem(
    @SerialName("media_id")
    val mediaId: String = "",
    val source: String = "",
    val title: String = "",
    val image: String? = null,
)

@Serializable
data class YamtrackMediaResponse(
    val id: Long? = null,
    @SerialName("consumption_id")
    val consumptionId: Long? = null,
    val item: YamtrackMediaItem? = null,
    val tracked: Boolean = false,
    val status: Int? = null,
    val progress: Int? = null,
    val score: Float? = null,
    @SerialName("start_date")
    val startDate: String? = null,
    @SerialName("end_date")
    val endDate: String? = null,
)

@Serializable
data class YamtrackTrackMediaRequest(
    val source: String,
    @SerialName("media_id")
    val mediaId: String? = null,
    val title: String? = null,
    val status: Int? = null,
    val progress: Int? = null,
    val score: Float? = null,
    @SerialName("start_date")
    val startDate: String? = null,
    @SerialName("end_date")
    val endDate: String? = null,
)

@Serializable
data class YamtrackPatchMangaRequest(
    val status: Int? = null,
    val progress: Int? = null,
    val score: Float? = null,
    @SerialName("start_date")
    val startDate: String? = null,
    @SerialName("end_date")
    val endDate: String? = null,
)
