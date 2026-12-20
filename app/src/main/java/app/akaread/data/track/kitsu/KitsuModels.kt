package app.akaread.data.track.kitsu

import androidx.annotation.CallSuper
import app.akaread.data.database.models.Track
import app.akaread.data.track.TrackManager
import app.akaread.data.track.model.TrackSearch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class KitsuSearchManga(
    obj: JsonObject,
) {
    val id = obj["id"]!!.jsonPrimitive.long
    private val canonicalTitle = obj["canonicalTitle"]?.jsonPrimitive?.contentOrNull.orEmpty()
    private val chapterCount = obj["chapterCount"]?.jsonPrimitive?.intOrNull
    val subType = obj["subtype"]?.jsonPrimitive?.contentOrNull
    val original =
        (obj["posterImage"] as? JsonObject)
            ?.get("original")
            ?.jsonPrimitive
            ?.contentOrNull
    private val synopsis = obj["synopsis"]?.jsonPrimitive?.contentOrNull
    private var startDate =
        obj["startDate"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()?.let {
            val outputDf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            outputDf.format(Date(it * 1000))
        }
    private val endDate = obj["endDate"]?.jsonPrimitive?.contentOrNull

    @CallSuper
    fun toTrack() =
        TrackSearch.create(TrackManager.KITSU).apply {
            media_id = this@KitsuSearchManga.id
            title = canonicalTitle
            total_chapters = chapterCount ?: 0
            cover_url = original ?: ""
            summary = synopsis ?: ""
            tracking_url = KitsuApi.mangaUrl(media_id)
            publishing_status =
                if (endDate == null) {
                    "Publishing"
                } else {
                    "Finished"
                }
            publishing_type = subType ?: ""
            start_date = startDate ?: ""
        }
}

class KitsuLibManga(
    obj: JsonObject,
    manga: JsonObject,
) {
    private val mangaAttrs = manga["attributes"] as? JsonObject
    private val entryAttrs = obj["attributes"] as? JsonObject

    val id = manga["id"]!!.jsonPrimitive.int
    private val canonicalTitle = mangaAttrs?.get("canonicalTitle")?.jsonPrimitive?.contentOrNull.orEmpty()
    private val chapterCount = mangaAttrs?.get("chapterCount")?.jsonPrimitive?.intOrNull
    val type = mangaAttrs?.get("mangaType")?.jsonPrimitive?.contentOrNull.orEmpty()
    val original =
        (mangaAttrs?.get("posterImage") as? JsonObject)
            ?.get("original")
            ?.jsonPrimitive
            ?.contentOrNull
            .orEmpty()
    private val synopsis = mangaAttrs?.get("synopsis")?.jsonPrimitive?.contentOrNull.orEmpty()
    private val startDate = mangaAttrs?.get("startDate")?.jsonPrimitive?.contentOrNull.orEmpty()
    private val startedAt = entryAttrs?.get("startedAt")?.jsonPrimitive?.contentOrNull
    private val finishedAt = entryAttrs?.get("finishedAt")?.jsonPrimitive?.contentOrNull
    private val libraryId = obj["id"]!!.jsonPrimitive.long
    val status = entryAttrs?.get("status")?.jsonPrimitive?.contentOrNull.orEmpty()
    private val ratingTwenty = entryAttrs?.get("ratingTwenty")?.jsonPrimitive?.contentOrNull
    val progress = entryAttrs?.get("progress")?.jsonPrimitive?.intOrNull ?: 0
    private val isPrivate = entryAttrs?.get("private")?.jsonPrimitive?.booleanOrNull ?: false

    fun toTrack() =
        TrackSearch.create(TrackManager.KITSU).apply {
            media_id = libraryId
            title = canonicalTitle
            total_chapters = chapterCount ?: 0
            cover_url = original
            summary = synopsis
            tracking_url = KitsuApi.mangaUrl(media_id)
            publishing_status = this@KitsuLibManga.status
            publishing_type = type
            start_date = startDate
            started_reading_date = KitsuDateHelper.parse(startedAt)
            finished_reading_date = KitsuDateHelper.parse(finishedAt)
            status = toTrackStatus()
            score = ratingTwenty?.toIntOrNull()?.let { it / 2f } ?: 0f
            last_chapter_read = progress.toFloat()
            private = isPrivate
        }

    private fun toTrackStatus() =
        when (status) {
            "current" -> Kitsu.READING
            "completed" -> Kitsu.COMPLETED
            "on_hold" -> Kitsu.ON_HOLD
            "dropped" -> Kitsu.DROPPED
            "planned" -> Kitsu.PLAN_TO_READ
            else -> throw Exception("Unknown status")
        }
}

fun Track.toKitsuStatus() =
    when (status) {
        Kitsu.READING -> "current"
        Kitsu.COMPLETED -> "completed"
        Kitsu.ON_HOLD -> "on_hold"
        Kitsu.DROPPED -> "dropped"
        Kitsu.PLAN_TO_READ -> "planned"
        else -> throw Exception("Unknown status")
    }

fun Track.toKitsuScore(): String? = if (score > 0) (score * 2).toInt().toString() else null
