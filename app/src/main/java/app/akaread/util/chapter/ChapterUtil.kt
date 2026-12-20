package app.akaread.util.chapter

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Paint
import android.widget.TextView
import androidx.vectordrawable.graphics.drawable.VectorDrawableCompat
import app.akaread.R
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Manga
import app.akaread.data.preference.PreferencesHelper
import app.akaread.ui.manga.chapter.ChapterItem
import app.akaread.util.system.contextCompatColor
import app.akaread.util.system.dpToPx
import app.akaread.util.system.dpToPxEnd
import app.akaread.util.system.getResourceColor
import app.akaread.util.system.hueShiftedTo
import app.akaread.util.system.isHighTextContrastEnabled
import app.akaread.util.system.relativeDayFromNow
import eu.kanade.tachiyomi.source.model.SChapter
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols

class ChapterUtil {
    companion object {
        private val decimalFormat =
            DecimalFormat(
                "#.###",
                DecimalFormatSymbols()
                    .apply { decimalSeparator = '.' },
            )

        fun relativeDate(
            chapter: Chapter,
            context: Context,
            preferences: PreferencesHelper,
        ): String? =
            when (chapter.date_upload > 0) {
                true -> chapter.date_upload.relativeDayFromNow(context, preferences)
                false -> null
            }

        fun setTextViewForChapter(
            textView: TextView,
            chapter: Chapter,
            showBookmark: Boolean = true,
            hideStatus: Boolean = false,
            accent: Int? = null,
        ) {
            val context = textView.context
            textView.setTextColor(chapterColor(context, chapter, hideStatus).hueShiftedTo(accent))
            val showReadIndicator = !hideStatus && chapter.read && context.isHighTextContrastEnabled()
            textView.paintFlags =
                if (showReadIndicator) {
                    textView.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                } else {
                    textView.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
                }
            if (!hideStatus && showBookmark) {
                setBookmark(textView, chapter, showReadIndicator)
            }
        }

        private fun setBookmark(
            textView: TextView,
            chapter: Chapter,
            showReadIndicator: Boolean,
        ) {
            val context = textView.context
            val bookmarkDrawable =
                if (chapter.bookmark) {
                    VectorDrawableCompat
                        .create(textView.resources, R.drawable.ic_bookmark_24dp, context.theme)
                        ?.also {
                            it.setBounds(0, 0, textView.textSize.toInt(), textView.textSize.toInt())
                            it.setTintList(ColorStateList.valueOf(bookmarkedColor(context)))
                        }
                } else {
                    null
                }
            val readDrawable =
                if (showReadIndicator) {
                    VectorDrawableCompat
                        .create(textView.resources, R.drawable.ic_eye_24dp, context.theme)
                        ?.also {
                            it.setBounds(0, 0, textView.textSize.toInt(), textView.textSize.toInt())
                            it.setTintList(ColorStateList.valueOf(readColor(context)))
                        }
                } else {
                    null
                }

            textView.setCompoundDrawablesRelative(bookmarkDrawable, null, readDrawable, null)

            if (bookmarkDrawable != null || readDrawable != null) {
                textView.compoundDrawablePadding = 3.dpToPx
            }
            textView.translationX =
                if (bookmarkDrawable != null) (-2f).dpToPxEnd(textView.resources) else 0f
        }

        /** Re-tints just the bookmark compound drawable set by [setBookmark], leaving any other compound drawable (e.g. the read indicator) untouched. */
        fun tintBookmarkDrawable(
            textView: TextView,
            tint: Int,
        ) {
            // The bookmark is always the start drawable; the read indicator (if any) is the end one.
            textView.compoundDrawablesRelative[0]?.setTintList(ColorStateList.valueOf(tint))
        }

        fun chapterColor(
            context: Context,
            chapter: Chapter,
            hideStatus: Boolean = false,
        ): Int =
            when {
                hideStatus -> unreadColor(context)
                chapter.read -> readColor(context)
                else -> unreadColor(context)
            }

        fun readColor(
            context: Context,
            chapter: Chapter,
        ): Int =
            when {
                chapter.read -> readColor(context)
                else -> unreadColor(context)
            }

        fun bookmarkColor(
            context: Context,
            chapter: Chapter,
        ): Int =
            when {
                chapter.bookmark -> bookmarkedColor(context)
                else -> readColor(context)
            }

        private fun readColor(context: Context): Int = context.contextCompatColor(R.color.read_chapter)

        private fun unreadColor(context: Context): Int = context.getResourceColor(R.attr.colorOnBackground)

        private fun bookmarkedColor(context: Context): Int = context.getResourceColor(R.attr.colorPrimary)

        private val volumeRegex = Regex("""(vol|volume)\.? *([0-9]+)?""", RegexOption.IGNORE_CASE)
        private val seasonRegex = Regex("""(Season |S)([0-9]+)?""")
        private val leadingIntRegex = Regex("""[0-9]+""")

        fun getVolumeLabel(chapter: SChapter): String? {
            val structured = chapter.volume?.trim()?.takeIf(String::isNotEmpty)
            if (structured != null) return structured
            return volumeRegex.find(chapter.name)?.groups?.get(2)?.value?.takeIf(String::isNotBlank)
        }

        fun getGroupNumber(chapter: Chapter): Int? {
            val volNum = getVolumeNumber(chapter)
            if (volNum != null) return volNum
            val seasonGroups = seasonRegex.find(chapter.name)?.groups
            if (seasonGroups != null) return seasonGroups[2]?.value?.toIntOrNull()
            return null
        }

        fun getVolumeNumber(chapter: SChapter): Int? {
            val structured = chapter.volume?.trim()?.takeIf(String::isNotEmpty)
            if (structured != null) {
                val parsed =
                    structured.toIntOrNull()
                        ?: structured.toDoubleOrNull()?.toInt()
                        ?: leadingIntRegex.find(structured)?.value?.toIntOrNull()
                if (parsed != null) return parsed
            }
            val groups = volumeRegex.find(chapter.name)?.groups
            if (groups != null) return groups[2]?.value?.toIntOrNull()
            return null
        }

        private fun getSeasonNumber(chapter: Chapter): Int? {
            val groups = seasonRegex.find(chapter.name)?.groups
            if (groups != null) return groups[2]?.value?.toIntOrNull()
            return null
        }

        fun hasMultipleVolumes(chapters: List<Chapter>): Boolean {
            val volumeSet = mutableSetOf<String>()
            chapters.forEach {
                val volKey = getVolumeNumber(it)?.toString() ?: getVolumeLabel(it)?.lowercase()
                if (volKey != null) {
                    volumeSet.add(volKey)
                    if (volumeSet.size >= 2) return true
                }
            }
            return false
        }

        fun hasMultipleSeasons(chapters: List<Chapter>): Boolean {
            val volumeSet = mutableSetOf<Int>()
            chapters.forEach {
                val volNum = getSeasonNumber(it)
                if (volNum != null) {
                    volumeSet.add(volNum)
                    if (volumeSet.size >= 2) return true
                }
            }
            return false
        }

        fun hasTensOfChapters(chapters: List<ChapterItem>): Boolean = chapters.size > 20

        const val scanlatorSeparator = " & "
        private const val legacyScanlatorSeparator = ", "

        fun getScanlators(scanlators: String?): List<String> {
            if (scanlators.isNullOrBlank()) return emptyList()
            return scanlators
                .split(scanlatorSeparator, legacyScanlatorSeparator)
                .map(String::trim)
                .filter(String::isNotEmpty)
                .distinct()
        }

        fun scanlatorsOrUnknown(scanlators: String?): List<String> = getScanlators(scanlators).ifEmpty { listOf("") }

        fun getExcludedScanlators(filteredScanlators: String?): Set<String> {
            if (filteredScanlators == null) return emptySet()
            if (filteredScanlators.isBlank()) return setOf("")
            return filteredScanlators
                .split(scanlatorSeparator)
                .map { if (it.isBlank()) "" else it }
                .toSet()
        }

        fun isChapterExcluded(
            chapterScanlator: String?,
            excludedScanlators: Set<String>,
        ): Boolean {
            if (excludedScanlators.isEmpty()) return false
            val scanlators = getScanlators(chapterScanlator)
            return if (scanlators.isEmpty()) {
                "" in excludedScanlators
            } else {
                scanlators.all { it in excludedScanlators }
            }
        }

        fun getScanlatorString(scanlators: Set<String>): String = scanlators.toList().sorted().joinToString(scanlatorSeparator)

        fun preferredChapterNumberLabel(chapter: SChapter): String? {
            val rawNumber = chapter.number?.trim()?.takeIf(String::isNotEmpty)
            if (rawNumber != null) {
                val defaultFloatFormatted =
                    chapter.chapter_number.takeIf { it >= 0f }?.let { value ->
                        if (value == value.toLong().toFloat()) value.toLong().toString() else value.toString()
                    }
                if (chapter.chapter_number < 0f || rawNumber != defaultFloatFormatted) {
                    return rawNumber
                }
            }
            return chapter.chapter_number.takeIf { it >= 0f }?.let { decimalFormat.format(it.toDouble()) }
        }

        fun Chapter.preferredChapterName(
            context: Context,
            manga: Manga,
            preferences: PreferencesHelper,
        ): String {
            if (manga.hideChapterTitle(preferences)) {
                val displayNumber = preferredChapterNumberLabel(this)
                if (displayNumber != null) {
                    return context.getString(R.string.chapter_, displayNumber)
                }
            }
            return name
        }
    }
}
