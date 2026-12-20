package app.akaread.data.track.comick.dto

import app.akaread.data.database.models.Track
import app.akaread.data.track.comick.asHidToLong
import app.akaread.data.track.comick.fromApiListStatus
import kotlinx.serialization.Serializable

@Serializable
data class ComickLibraryEntry(
    val data: ComickLibraryEntryItem,
) {
    fun toTrack(trackerId: Int): Track =
        Track.create(trackerId).apply {
            media_id = data.hid.asHidToLong()
            title = data.title
            status = data.status.fromApiListStatus()
            last_chapter_read = data.progress?.number?.toFloatOrNull() ?: 0f
            score = data.rating?.toFloat() ?: 0f
        }
}

@Serializable
data class ComickLibraryEntryItem(
    val hid: String,
    val title: String,
    val status: Int,
    val progress: ComickLibraryEntryProgress? = null,
    val rating: Double? = null,
)

@Serializable
data class ComickLibraryEntryProgress(
    val number: String? = null,
)
