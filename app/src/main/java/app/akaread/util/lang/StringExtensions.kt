package app.akaread.util.lang

import android.content.Context
import android.text.Spannable
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import androidx.annotation.ColorInt
import androidx.core.text.bold
import androidx.core.text.buildSpannedString
import androidx.core.text.color
import androidx.core.text.parseAsHtml
import androidx.core.text.scale
import androidx.core.text.superscript
import app.akaread.R
import app.akaread.util.system.getResourceColor
import net.greypanther.natsort.CaseInsensitiveSimpleNaturalComparator
import java.util.Locale

/**
 * Replaces the given string to have at most [count] characters using [replacement] at its end.
 * If [replacement] is longer than [count] an exception will be thrown when `length > count`.
 */
fun String.chop(
    count: Int,
    replacement: String = "…",
): String =
    if (length > count) {
        take(count - replacement.length) + replacement
    } else {
        this
    }

fun String.chopByWords(count: Int): String {
    return if (length > count) {
        val splitWords = split(" ")
        val iterator = splitWords.iterator()
        var newString = iterator.next()
        return if (newString.length > count) {
            chop(count)
        } else {
            var next = iterator.next()
            while ("$newString $next".length <= count) {
                newString = "$newString $next"
                next = iterator.next()
            }
            newString
        }
    } else {
        this
    }
}

fun String.removeArticles(): String =
    when {
        startsWith("a ", true) -> substring(2)
        startsWith("an ", true) -> substring(3)
        startsWith("the ", true) -> substring(4)
        else -> this
    }

val String.sqLite: String
    get() = replace("'", "''")

fun String.trimOrNull(): String? {
    val trimmed = trim()
    return if (trimmed.isBlank()) null else trimmed
}

fun String.capitalizeWords(): String {
    val firstReplace =
        split(" ").joinToString(" ") {
            it.replaceFirstChar { text ->
                text.titlecase(Locale.getDefault())
            }
        }
    return firstReplace.split("-").joinToString("-") {
        it.replaceFirstChar { text ->
            text.titlecase(Locale.getDefault())
        }
    }
}

/**
 * Case-insensitive natural comparator for strings.
 */
fun String.compareToCaseInsensitiveNaturalOrder(other: String): Int {
    val comparator = CaseInsensitiveSimpleNaturalComparator.getInstance<String>()
    return comparator.compare(this, other)
}

fun CharSequence.tintText(
    @ColorInt color: Int,
): Spanned {
    val s = SpannableString(this)
    s.setSpan(ForegroundColorSpan(color), 0, this.length, 0)
    return s
}

fun String.highlightText(
    highlight: String,
    @ColorInt color: Int,
): Spanned {
    val wordToSpan: Spannable = SpannableString(this)
    if (highlight.isBlank()) return wordToSpan
    indexesOf(highlight).forEach {
        wordToSpan.setSpan(BackgroundColorSpan(color), it, it + highlight.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return wordToSpan
}

fun String.indexesOf(
    substr: String,
    ignoreCase: Boolean = true,
): List<Int> {
    val list = mutableListOf<Int>()
    if (substr.isBlank()) return list

    var i = -1
    while (true) {
        i = indexOf(substr, i + 1, ignoreCase)
        when (i) {
            -1 -> return list
            else -> list.add(i)
        }
    }
}

fun String.withColor(
    @ColorInt colorInt: Int,
) = buildSpannedString { color(colorInt) { append(this@withColor) } }

fun String.addBetaTag(
    context: Context,
    useSuperScript: Boolean = true,
): Spanned {
    val betaText = context.getString(R.string.beta)
    val colorS = context.getResourceColor(R.attr.colorPrimary)
    return buildSpannedString {
        append(this@addBetaTag)
        val buttonSpan: SpannableStringBuilder.() -> Unit = {
            bold { scale(0.75f) { color(colorS) { append(betaText) } } }
        }
        if (useSuperScript) superscript(buttonSpan) else buttonSpan()
    }
}

fun String.toNormalized(): String = replace('’', '\'').replace('`', '\'')

/**
 * HTML-decode the string
 */
fun String.htmlDecode(): String = this.parseAsHtml().toString()
