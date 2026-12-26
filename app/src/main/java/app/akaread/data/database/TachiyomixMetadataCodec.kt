package app.akaread.data.database

import app.akaread.data.database.models.Chapter
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Instant

private val richMetadataJson =
    Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

@Serializable
private data class RichMetadataDto(
    val altTitles: List<String> = emptyList(),
    val banner: String? = null,
    val language: String? = null,
    val originalLanguage: String? = null,
    val contentRating: String? = null,
    val rating: RatingDto? = null,
    val externalLinks: List<ExternalLinkDto> = emptyList(),
    val extraInfo: List<ExtraInfoDto> = emptyList(),
    val trackers: Map<String, String> = emptyMap(),
    val stats: StatsDto? = null,
    val readingMode: String? = null,
)

@Serializable
private data class RatingDto(
    val score: Int? = null,
    val votes: Int? = null,
)

@Serializable
private data class ExternalLinkDto(
    @SerialName("name") val label: String,
    val url: String,
    val language: String? = null,
)

@Serializable
private data class ExtraInfoDto(
    @SerialName("key") val label: String,
    val value: String,
)

@Serializable
private data class StatsDto(
    val followers: Long? = null,
    val views: Long? = null,
    val likes: Long? = null,
)

@Serializable
private data class ChapterRichMetadataDto(
    val thumbnailAspectRatio: Double? = null,
    val volume: String? = null,
    val number: String? = null,
    val language: String? = null,
    val note: String? = null,
    val stats: ChapterStatsDto? = null,
    @SerialName("sf") val lastPageScrollFraction: Float? = null,
)

@Serializable
private data class ChapterStatsDto(
    val views: Long? = null,
    val likes: Long? = null,
)

fun encodeChapterRichMetadata(chapter: SChapter): String {
    val aspectRatio =
        chapter.thumbnail
            ?.takeIf { chapter.thumbnail_url != null }
            ?.aspectRatio
            ?.takeIf { it.isFinite() && it > 0.0 && it != 1.0 }
    val stats = chapter.stats
    val hasStats = stats.views != null || stats.likes != null
    val volume = chapter.volume
    val number = chapter.number
    val language = chapter.language
    val note = chapter.note
    val scrollFraction =
        (chapter as? Chapter)
            ?.last_page_scroll_fraction
            ?.takeIf { it.isFinite() && it > 0.001f }
            ?.coerceIn(0f, 1f)

    if (aspectRatio == null &&
        volume == null &&
        number == null &&
        language == null &&
        note == null &&
        !hasStats &&
        scrollFraction == null
    ) {
        return "{}"
    }

    val dto =
        ChapterRichMetadataDto(
            thumbnailAspectRatio = aspectRatio,
            volume = volume,
            number = number,
            language = language,
            note = note,
            stats = if (hasStats) ChapterStatsDto(views = stats.views, likes = stats.likes) else null,
            lastPageScrollFraction = scrollFraction,
        )
    return richMetadataJson.encodeToString(ChapterRichMetadataDto.serializer(), dto)
}

fun decodeChapterRichMetadata(
    raw: String?,
    target: SChapter,
) {
    if (raw.isNullOrBlank() || raw == "{}") {
        if (target is Chapter) {
            target.last_page_scroll_fraction = 0f
        }
        return
    }

    val dto =
        runCatching {
            richMetadataJson.decodeFromString(ChapterRichMetadataDto.serializer(), raw)
        }.getOrNull() ?: return

    dto.thumbnailAspectRatio
        ?.takeIf { it.isFinite() && it > 0.0 }
        ?.let { aspectRatio ->
            val url = target.thumbnail_url
            if (url != null) {
                target.thumbnail = SChapter.Thumbnail(url = url, aspectRatio = aspectRatio)
            }
        }
    target.volume = dto.volume
    dto.number?.let { target.number = it }
    target.language = dto.language
    target.note = dto.note
    target.stats =
        dto.stats?.let { SChapter.Stats(views = it.views, likes = it.likes) }
            ?: SChapter.Stats()
    if (target is Chapter) {
        target.last_page_scroll_fraction =
            dto.lastPageScrollFraction
                ?.takeIf { it.isFinite() }
                ?.coerceIn(0f, 1f)
                ?: 0f
    }
}

fun encodeMangaRichMetadata(manga: SManga): String {
    val stats = manga.stats
    val hasStats = stats.followers != null || stats.views != null || stats.likes != null
    if (manga.altTitles.isEmpty() &&
        manga.banner == null &&
        manga.language == null &&
        manga.originalLanguage == null &&
        manga.contentRating == null &&
        manga.rating == null &&
        manga.externalLinks.isEmpty() &&
        manga.extraInfo.isEmpty() &&
        manga.trackers.isEmpty() &&
        !hasStats &&
        manga.readingMode == null
    ) {
        return "{}"
    }

    val dto =
        RichMetadataDto(
            altTitles = manga.altTitles,
            banner = manga.banner,
            language = manga.language,
            originalLanguage = manga.originalLanguage,
            contentRating = manga.contentRating?.name,
            rating = manga.rating?.let { RatingDto(score = it.score, votes = it.votes) },
            externalLinks = manga.externalLinks.map { ExternalLinkDto(label = it.label, url = it.url, language = it.language) },
            extraInfo = manga.extraInfo.map { ExtraInfoDto(label = it.label, value = it.value) },
            trackers = manga.trackers.entries.associate { (tracker, id) -> tracker.name to id },
            stats =
                if (hasStats) {
                    StatsDto(followers = stats.followers, views = stats.views, likes = stats.likes)
                } else {
                    null
                },
            readingMode = manga.readingMode?.name,
        )
    return richMetadataJson.encodeToString(RichMetadataDto.serializer(), dto)
}

fun decodeMangaRichMetadata(
    raw: String?,
    target: SManga,
) {
    if (raw.isNullOrBlank() || raw == "{}") return

    val dto =
        runCatching {
            richMetadataJson.decodeFromString(RichMetadataDto.serializer(), raw)
        }.getOrNull() ?: return

    target.altTitles = dto.altTitles
    target.banner = dto.banner
    target.language = dto.language
    target.originalLanguage = dto.originalLanguage
    target.contentRating =
        dto.contentRating?.let { name ->
            SManga.ContentRating.entries.firstOrNull { it.name == name }
        }
    target.rating = dto.rating?.let { rating -> rating.score?.let { SManga.Rating(score = it, votes = rating.votes) } }
    target.externalLinks = dto.externalLinks.map { SManga.ExternalLink(label = it.label, url = it.url, language = it.language) }
    target.extraInfo = dto.extraInfo.map { SManga.ExtraInfo(label = it.label, value = it.value) }
    target.trackers =
        dto.trackers.entries
            .mapNotNull { (name, id) ->
                SManga.Tracker.entries.firstOrNull { it.name == name }?.let { it to id }
            }.toMap()
    target.stats =
        dto.stats?.let { SManga.Stats(followers = it.followers, views = it.views, likes = it.likes) }
            ?: SManga.Stats()
    target.readingMode =
        dto.readingMode?.let { name ->
            SManga.ReadingMode.entries.firstOrNull { it.name == name }
        }
}

private const val CONTENT_ACCESS_OPEN = "open"
private const val CONTENT_ACCESS_UNLOCKED = "unlocked"
private const val CONTENT_ACCESS_LOCKED = "locked"
private const val CONTENT_ACCESS_SCHEDULED_PREFIX = "scheduled:"

fun encodeContentAccess(access: SChapter.ContentAccess): String =
    when (access) {
        SChapter.ContentAccess.Open -> CONTENT_ACCESS_OPEN
        SChapter.ContentAccess.Unlocked -> CONTENT_ACCESS_UNLOCKED
        SChapter.ContentAccess.Locked -> CONTENT_ACCESS_LOCKED
        is SChapter.ContentAccess.Scheduled -> "$CONTENT_ACCESS_SCHEDULED_PREFIX${access.unlockAt.toEpochMilliseconds()}"
    }

fun decodeContentAccess(raw: String?): SChapter.ContentAccess {
    if (raw.isNullOrBlank() || raw == CONTENT_ACCESS_OPEN) return SChapter.ContentAccess.Open
    return when {
        raw == CONTENT_ACCESS_UNLOCKED -> SChapter.ContentAccess.Unlocked
        raw == CONTENT_ACCESS_LOCKED -> SChapter.ContentAccess.Locked
        raw.startsWith(CONTENT_ACCESS_SCHEDULED_PREFIX) ->
            raw
                .removePrefix(CONTENT_ACCESS_SCHEDULED_PREFIX)
                .toLongOrNull()
                ?.let { millis ->
                    runCatching { SChapter.ContentAccess.Scheduled(Instant.fromEpochMilliseconds(millis)) }
                        .getOrNull()
                }
                ?: SChapter.ContentAccess.Open
        else -> SChapter.ContentAccess.Open
    }
}
