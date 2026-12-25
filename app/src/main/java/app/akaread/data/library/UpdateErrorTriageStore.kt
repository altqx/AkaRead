package app.akaread.data.library

import app.akaread.core.common.Clock
import app.akaread.core.common.SystemClock
import app.akaread.data.database.models.Manga
import app.akaread.data.preference.Preference
import app.akaread.data.preference.PreferenceStore
import app.akaread.network.interceptor.WebViewChallengeException
import eu.kanade.tachiyomi.network.HttpException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import javax.net.ssl.SSLException

@Serializable
enum class UpdateErrorCategory {
    RATE_LIMITED,
    CLOUDFLARE,
    AUTH_REQUIRED,
    REMOVED_OR_404,
    NETWORK,
    UNKNOWN,
}

@Serializable
enum class UpdateErrorAction {
    RETRY,
    OPEN_WEBVIEW,
    MIGRATE,
    SKIP,
}

@Serializable
data class UpdateErrorEntry(
    val mangaId: Long,
    val mangaTitle: String,
    val sourceId: Long,
    val sourceName: String,
    val category: UpdateErrorCategory,
    val errorMessage: String,
    val suggestedActions: List<UpdateErrorAction>,
    val occurredAtMillis: Long,
    val skipped: Boolean = false,
) {
    val primaryAction: UpdateErrorAction
        get() = suggestedActions.firstOrNull() ?: UpdateErrorAction.RETRY
}

object UpdateErrorClassifier {
    private val HTTP_CODE_429_REGEX = Regex("""\b429\b""")
    private val HTTP_CODE_401_403_REGEX = Regex("""\b(?:401|403)\b""")
    private val HTTP_CODE_404_410_REGEX = Regex("""\b(?:404|410)\b""")
    private val HTTP_CODE_5XX_REGEX = Regex("""\b50[0234]\b""")

    fun suggestedActionsFor(category: UpdateErrorCategory): List<UpdateErrorAction> =
        when (category) {
            UpdateErrorCategory.RATE_LIMITED ->
                listOf(UpdateErrorAction.RETRY, UpdateErrorAction.SKIP)
            UpdateErrorCategory.CLOUDFLARE ->
                listOf(UpdateErrorAction.OPEN_WEBVIEW, UpdateErrorAction.RETRY, UpdateErrorAction.SKIP)
            UpdateErrorCategory.AUTH_REQUIRED ->
                listOf(UpdateErrorAction.OPEN_WEBVIEW, UpdateErrorAction.RETRY, UpdateErrorAction.SKIP)
            UpdateErrorCategory.REMOVED_OR_404 ->
                listOf(UpdateErrorAction.MIGRATE, UpdateErrorAction.SKIP, UpdateErrorAction.RETRY)
            UpdateErrorCategory.NETWORK ->
                listOf(UpdateErrorAction.RETRY, UpdateErrorAction.OPEN_WEBVIEW, UpdateErrorAction.SKIP)
            UpdateErrorCategory.UNKNOWN ->
                listOf(UpdateErrorAction.RETRY, UpdateErrorAction.OPEN_WEBVIEW, UpdateErrorAction.MIGRATE, UpdateErrorAction.SKIP)
        }

    fun classify(
        throwable: Throwable? = null,
        message: String? = null,
        httpCode: Int? = null,
    ): UpdateErrorCategory {
        val causeChain = collectCauses(throwable)
        val combinedMessage =
            buildString {
                if (!message.isNullOrBlank()) append(message).append(' ')
                causeChain.forEach { t ->
                    t.message?.takeIf { it.isNotBlank() }?.let { append(it).append(' ') }
                }
            }.lowercase(Locale.ROOT)

        val resolvedCode =
            httpCode ?: causeChain.firstNotNullOfOrNull { (it as? HttpException)?.code }

        if (causeChain.any { it is WebViewChallengeException } || isCloudflareMessage(combinedMessage)) {
            return UpdateErrorCategory.CLOUDFLARE
        }

        if (resolvedCode == 429 || HTTP_CODE_429_REGEX.containsMatchIn(combinedMessage) || isRateLimitMessage(combinedMessage)) {
            return UpdateErrorCategory.RATE_LIMITED
        }

        if (resolvedCode == 401 || resolvedCode == 403 || HTTP_CODE_401_403_REGEX.containsMatchIn(combinedMessage) || isAuthMessage(combinedMessage)) {
            return UpdateErrorCategory.AUTH_REQUIRED
        }

        if (resolvedCode == 404 || resolvedCode == 410 || HTTP_CODE_404_410_REGEX.containsMatchIn(combinedMessage) || isRemovedMessage(combinedMessage)) {
            return UpdateErrorCategory.REMOVED_OR_404
        }

        if (resolvedCode in 500..599 ||
            HTTP_CODE_5XX_REGEX.containsMatchIn(combinedMessage) ||
            causeChain.any { it.isNetworkException() } ||
            isNetworkMessage(combinedMessage)
        ) {
            return UpdateErrorCategory.NETWORK
        }

        return UpdateErrorCategory.UNKNOWN
    }

    private fun collectCauses(throwable: Throwable?): List<Throwable> {
        val causes = mutableListOf<Throwable>()
        var current = throwable
        var depth = 0
        while (current != null && depth < 10) {
            causes += current
            current = current.cause
            depth++
        }
        return causes
    }

    private fun Throwable.isNetworkException(): Boolean =
        this is UnknownHostException ||
            this is SocketTimeoutException ||
            this is ConnectException ||
            this is NoRouteToHostException ||
            this is SocketException ||
            this is SSLException ||
            this is EOFException ||
            (this is IOException && this !is WebViewChallengeException)

    private fun isCloudflareMessage(msg: String): Boolean =
        "cloudflare" in msg ||
            "ddos-guard" in msg ||
            "turnstile" in msg ||
            "cf-mitigated" in msg ||
            "bypass challenge" in msg ||
            "captcha" in msg

    private fun isRateLimitMessage(msg: String): Boolean =
        "too many requests" in msg ||
            "rate limit" in msg ||
            "rate-limit" in msg ||
            "ratelimit" in msg ||
            "retry-after" in msg

    private fun isAuthMessage(msg: String): Boolean =
        "unauthorized" in msg ||
            "forbidden" in msg ||
            "login required" in msg ||
            "log in" in msg ||
            "sign in" in msg ||
            "authentication" in msg ||
            "session expired" in msg ||
            "not logged in" in msg

    private fun isRemovedMessage(msg: String): Boolean =
        "not found" in msg ||
            "410 gone" in msg ||
            "no longer available" in msg ||
            "removed" in msg ||
            "deleted" in msg ||
            "source not installed" in msg

    private fun isNetworkMessage(msg: String): Boolean =
        "timed out" in msg ||
            "timeout" in msg ||
            "unable to resolve host" in msg ||
            "failed to connect" in msg ||
            "connection reset" in msg ||
            "connection refused" in msg ||
            "network is unreachable" in msg ||
            "sslhandshake" in msg
}

class UpdateErrorTriageStore(
    preferenceStore: PreferenceStore? = null,
    private val clock: Clock = SystemClock,
    private val json: Json = DEFAULT_JSON,
) {
    private val lock = Any()

    private val persistedPref: Preference<List<UpdateErrorEntry>>? =
        preferenceStore?.getObject(
            key = KEY_UPDATE_ERROR_TRIAGE,
            defaultValue = emptyList(),
            serializer = { entries -> json.encodeToString(entries) },
            deserializer = { raw ->
                runCatching { json.decodeFromString<List<UpdateErrorEntry>>(raw) }.getOrDefault(emptyList())
            },
        )

    private val _errors = MutableStateFlow(persistedPref?.get().orEmpty())
    val errors: StateFlow<List<UpdateErrorEntry>> = _errors.asStateFlow()

    @Volatile
    private var trackedMangaIds: Set<Long> = _errors.value.mapTo(HashSet()) { it.mangaId }

    fun recordFailure(
        mangaId: Long,
        mangaTitle: String,
        sourceId: Long,
        sourceName: String,
        throwable: Throwable? = null,
        message: String? = null,
        httpCode: Int? = null,
    ): UpdateErrorEntry {
        val category = UpdateErrorClassifier.classify(throwable = throwable, message = message, httpCode = httpCode)
        val errorMessage =
            message?.takeIf { it.isNotBlank() }
                ?: throwable?.message?.takeIf { it.isNotBlank() }
                ?: throwable?.javaClass?.simpleName
                ?: category.name
        val entry =
            UpdateErrorEntry(
                mangaId = mangaId,
                mangaTitle = mangaTitle,
                sourceId = sourceId,
                sourceName = sourceName,
                category = category,
                errorMessage = errorMessage,
                suggestedActions = UpdateErrorClassifier.suggestedActionsFor(category),
                occurredAtMillis = clock.nowMillis(),
                skipped = false,
            )
        updateEntries { current ->
            (current.filterNot { it.mangaId == mangaId } + entry)
                .sortedByDescending { it.occurredAtMillis }
                .take(MAX_STORED_ERRORS)
        }
        return entry
    }

    fun recordFailure(
        manga: Manga,
        sourceName: String,
        throwable: Throwable? = null,
        fallbackMessage: String? = null,
    ): UpdateErrorEntry? {
        val id = manga.id ?: return null
        return recordFailure(
            mangaId = id,
            mangaTitle = manga.title,
            sourceId = manga.source,
            sourceName = sourceName,
            throwable = throwable,
            message = fallbackMessage,
        )
    }

    fun markResolved(mangaId: Long) {
        if (mangaId !in trackedMangaIds) return
        updateEntries { current ->
            if (current.none { it.mangaId == mangaId }) {
                current
            } else {
                current.filterNot { it.mangaId == mangaId }
            }
        }
    }

    fun markSkipped(mangaId: Long) {
        if (mangaId !in trackedMangaIds) return
        updateEntries { current ->
            if (current.none { it.mangaId == mangaId && !it.skipped }) {
                current
            } else {
                current.map { if (it.mangaId == mangaId) it.copy(skipped = true) else it }
            }
        }
    }

    fun dismiss(mangaId: Long) {
        markResolved(mangaId)
    }

    fun clear() {
        if (trackedMangaIds.isEmpty()) return
        updateEntries { emptyList() }
    }

    fun activeErrors(): List<UpdateErrorEntry> = _errors.value.filterNot { it.skipped }

    fun getByCategory(category: UpdateErrorCategory): List<UpdateErrorEntry> =
        activeErrors().filter { it.category == category }

    fun countsByCategory(): Map<UpdateErrorCategory, Int> =
        activeErrors().groupingBy { it.category }.eachCount()

    private fun updateEntries(transform: (List<UpdateErrorEntry>) -> List<UpdateErrorEntry>) {
        synchronized(lock) {
            val current = _errors.value
            val next = transform(current)
            if (next === current || next == current) return
            trackedMangaIds = next.mapTo(HashSet(next.size * 2)) { it.mangaId }
            _errors.value = next
            persistedPref?.set(next)
        }
    }

    companion object {
        const val KEY_UPDATE_ERROR_TRIAGE = "update_error_triage_entries"
        private const val MAX_STORED_ERRORS = 500
        private val DEFAULT_JSON = Json { ignoreUnknownKeys = true }
    }
}
