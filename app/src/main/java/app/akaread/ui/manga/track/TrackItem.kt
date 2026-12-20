package app.akaread.ui.manga.track

import app.akaread.data.database.models.Track
import app.akaread.data.track.TrackService

data class TrackItem(
    val track: Track?,
    val service: TrackService,
)
