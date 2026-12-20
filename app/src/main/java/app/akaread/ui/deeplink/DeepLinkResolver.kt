package app.akaread.ui.deeplink

import eu.kanade.tachiyomi.source.ResolvableSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.CancellationException
import java.net.URI
import java.net.URLDecoder

sealed interface DeepLinkResult {
    data class Manga(
        val mangaId: Long,
        val chapterId: Long? = null,
    ) : DeepLinkResult

    data class NoResults(
        val query: String,
    ) : DeepLinkResult

    data object Invalid : DeepLinkResult
}

class DeepLinkResolver(
    private val sourcesProvider: () -> List<Source>,
    private val networkToLocalManga: suspend (SManga, Long) -> Long?,
    private val findChapterIdByUrl: suspend (String, Long) -> Long?,
    private val syncChaptersForManga: suspend (Long, SManga, Source) -> Unit,
) {
    suspend fun resolve(rawText: String?): DeepLinkResult {
        val url = extractUrlFromIntentText(rawText) ?: return DeepLinkResult.Invalid

        val matchingSources =
            sourcesProvider().filter { source ->
                source is ResolvableSource &&
                    try {
                        source.isResolvable(url)
                    } catch (t: Throwable) {
                        if (t is VirtualMachineError && t !is StackOverflowError) throw t
                        false
                    }
            }
        if (matchingSources.isEmpty()) {
            return DeepLinkResult.NoResults(url)
        }

        for (source in matchingSources) {
            val resource =
                try {
                    (source as ResolvableSource).resolve(url)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    if (t is VirtualMachineError && t !is StackOverflowError) throw t
                    continue
                }

            if (resource !is ResolvableSource.Resource.Manga) continue

            val mangaId = networkToLocalManga(resource.manga, source.id) ?: continue
            val chapter = resource.chapter ?: return DeepLinkResult.Manga(mangaId)
            val chapterId = resolveChapterId(mangaId, resource.manga, chapter.url, source)
            return DeepLinkResult.Manga(mangaId, chapterId)
        }

        return DeepLinkResult.NoResults(url)
    }

    private suspend fun resolveChapterId(
        mangaId: Long,
        sManga: SManga,
        chapterUrl: String,
        source: Source,
    ): Long? {
        findChapterIdByUrl(chapterUrl, mangaId)?.let { return it }
        try {
            syncChaptersForManga(mangaId, sManga, source)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (t is VirtualMachineError && t !is StackOverflowError) throw t
            return null
        }
        return findChapterIdByUrl(chapterUrl, mangaId)
    }
}

private val HTTP_URL_REGEX = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
private val CUSTOM_SCHEME_URI_REGEX = Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*://\S+$""")
private val WRAPPER_SCHEMES = setOf("akaread", "tachiyomi", "mihon")
private val TRAILING_PUNCTUATION = charArrayOf('.', ',', ';', '!', '?', '>', '"', '\'')

fun extractUrlFromIntentText(rawText: String?): String? {
    val trimmed = rawText?.trim().orEmpty()
    if (trimmed.isEmpty()) return null

    if (CUSTOM_SCHEME_URI_REGEX.matches(trimmed)) {
        val wrapperTarget = unwrapDeepLinkUrl(trimmed)
        if (wrapperTarget != null) {
            return extractUrlFromIntentText(wrapperTarget)
        }
        if (trimmed.hasExplicitUrlQuery()) {
            return null
        }
    }

    val httpMatch = HTTP_URL_REGEX.find(trimmed)?.value?.trimTrailingUrlPunctuation()
    if (!httpMatch.isNullOrEmpty()) {
        return httpMatch
    }

    return trimmed.takeIf { CUSTOM_SCHEME_URI_REGEX.matches(it) }
}

private fun unwrapDeepLinkUrl(rawUri: String): String? {
    val uri = runCatching { URI(rawUri) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase() ?: return null
    val host = uri.host?.lowercase() ?: return null
    if (scheme !in WRAPPER_SCHEMES || host != "open") return null

    val query = uri.rawQuery ?: return null
    return query
        .split('&')
        .firstNotNullOfOrNull { param ->
            val separator = param.indexOf('=')
            if (separator <= 0) return@firstNotNullOfOrNull null
            val key = param.substring(0, separator)
            if (key != "url") return@firstNotNullOfOrNull null
            val value = param.substring(separator + 1)
            runCatching { URLDecoder.decode(value, Charsets.UTF_8.name()) }.getOrNull()
        }
}

private fun String.hasExplicitUrlQuery(): Boolean {
    val uri = runCatching { URI(this) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase() ?: return false
    val host = uri.host?.lowercase() ?: return false
    if (scheme !in WRAPPER_SCHEMES || host != "open") return false
    val query = uri.rawQuery ?: return false
    return query.split('&').any { it == "url" || it.startsWith("url=") }
}

private fun String.trimTrailingUrlPunctuation(): String {
    var end = length
    while (end > 0) {
        val last = this[end - 1]
        val shouldTrim =
            when {
                last in TRAILING_PUNCTUATION -> true
                last == ')' -> substring(0, end).let { it.count { c -> c == ')' } > it.count { c -> c == '(' } }
                last == ']' -> substring(0, end).let { it.count { c -> c == ']' } > it.count { c -> c == '[' } }
                else -> false
            }
        if (!shouldTrim) break
        end--
    }
    return substring(0, end)
}
