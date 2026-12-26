package app.akaread.extension.model

import eu.kanade.tachiyomi.source.model.SManga

enum class ContentRating(
    val code: Int,
) {
    Everyone(0),
    Teen(1),
    Mature(2),
    Adults(3),
    ;

    fun toSourceRating(): SManga.ContentRating =
        when (this) {
            Everyone -> SManga.ContentRating.Everyone
            Teen -> SManga.ContentRating.Teen
            Mature -> SManga.ContentRating.Mature
            Adults -> SManga.ContentRating.Adults
        }

    companion object {
        fun fromCode(code: Int): ContentRating? = entries.find { it.code == code }
    }
}

enum class ContentWarning {
    SAFE,
    MIXED,
    NSFW,
    ;

    val minContentRating: ContentRating
        get() =
            when (this) {
                SAFE -> ContentRating.Everyone
                MIXED -> ContentRating.Mature
                NSFW -> ContentRating.Adults
            }

    companion object {
        val ALL: Set<ContentWarning> = entries.toSet()
        val ALL_NAMES: Set<String> = entries.mapTo(linkedSetOf()) { it.name }

        fun fromNames(names: Set<String>): Set<ContentWarning> =
            names.mapNotNullTo(linkedSetOf()) { name -> entries.find { it.name == name } }

        fun fromLegacyNsfwFlag(nsfw: Int): ContentWarning = if (nsfw == 1) NSFW else SAFE

        fun fromIndexProtoCode(code: Int): ContentWarning =
            when (code) {
                2 -> MIXED
                3 -> NSFW
                else -> SAFE
            }

        fun fromMetadata(
            contentWarningCode: Int?,
            legacyNsfwFlag: Int?,
        ): ContentWarning =
            when (contentWarningCode) {
                0 -> SAFE
                1 -> MIXED
                2 -> NSFW
                else -> fromLegacyNsfwFlag(legacyNsfwFlag ?: 0)
            }
    }
}

internal data class ContentFilterState(
    val maxContentRating: ContentRating,
    val enabledContentWarnings: Set<ContentWarning>,
)

internal fun isContentWarningAllowed(
    contentWarning: ContentWarning,
    maxContentRating: ContentRating,
    enabledContentWarnings: Set<ContentWarning>,
): Boolean =
    contentWarning in enabledContentWarnings &&
        contentWarning.minContentRating.code <= maxContentRating.code

internal fun isExtensionAllowed(
    extension: Extension,
    maxContentRating: ContentRating,
    enabledContentWarnings: Set<ContentWarning>,
): Boolean =
    isContentWarningAllowed(
        contentWarning = extension.contentWarning,
        maxContentRating = maxContentRating,
        enabledContentWarnings = enabledContentWarnings,
    )

internal fun migrateLegacyShowNsfwSource(showNsfwSource: Boolean): ContentFilterState =
    if (showNsfwSource) {
        ContentFilterState(
            maxContentRating = ContentRating.Adults,
            enabledContentWarnings = ContentWarning.ALL,
        )
    } else {
        ContentFilterState(
            maxContentRating = ContentRating.Everyone,
            enabledContentWarnings = setOf(ContentWarning.SAFE),
        )
    }

internal fun ContentFilterState.allowsNsfw(): Boolean =
    isContentWarningAllowed(
        contentWarning = ContentWarning.NSFW,
        maxContentRating = maxContentRating,
        enabledContentWarnings = enabledContentWarnings,
    )
