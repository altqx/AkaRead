package app.akaread.network.cookie

import app.akaread.network.dns.parseNumericIpLiteral
import app.akaread.network.safeTopPrivateDomain
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class CookieSameSite(
    val headerValue: String?,
    val jsonValue: String,
) {
    UNSPECIFIED(null, "unspecified"),
    NONE("None", "no_restriction"),
    LAX("Lax", "lax"),
    STRICT("Strict", "strict"),
    ;

    companion object {
        fun parse(raw: String?): CookieSameSite =
            when (raw?.trim()?.lowercase(Locale.ROOT)) {
                "none", "no_restriction" -> NONE
                "lax" -> LAX
                "strict" -> STRICT
                else -> UNSPECIFIED
            }
    }
}

data class ManagedCookie(
    val domain: String,
    val name: String,
    val value: String,
    val path: String = "/",
    val hostOnly: Boolean = true,
    val expiresAtEpochSeconds: Long? = null,
    val secure: Boolean = false,
    val httpOnly: Boolean = false,
    val sameSite: CookieSameSite = CookieSameSite.UNSPECIFIED,
) {
    fun normalizedDomain(): String = domain.trim().removePrefix(".").lowercase(Locale.ROOT)

    fun targetUrl(): String {
        val host = normalizedDomain()
        val formattedHost = if (':' in host) "[$host]" else host
        val cleanPath = if (path.startsWith("/")) path else "/$path"
        return "https://$formattedHost$cleanPath"
    }

    fun toSetCookieHeader(): String =
        buildString {
            append(name).append('=').append(value)
            append("; Path=").append(if (path.startsWith("/")) path else "/$path")
            if (!hostOnly) {
                append("; Domain=").append(normalizedDomain())
            }
            expiresAtEpochSeconds?.let { exp ->
                val clamped = exp.coerceIn(0L, MAX_EXPIRY_SECONDS)
                val formatted = DateTimeFormatter.RFC_1123_DATE_TIME.format(Instant.ofEpochSecond(clamped).atOffset(ZoneOffset.UTC))
                append("; Expires=").append(formatted)
            }
            if (secure) append("; Secure")
            if (httpOnly) append("; HttpOnly")
            sameSite.headerValue?.let { append("; SameSite=").append(it) }
        }

    fun toDeleteCookieHeader(): String =
        buildString {
            append(name).append("=; Max-Age=0; Path=").append(if (path.startsWith("/")) path else "/$path")
            if (!hostOnly) {
                append("; Domain=").append(normalizedDomain())
            }
            if (secure) append("; Secure")
        }

    companion object {
        // 9999-12-31T23:59:59Z, maximum 4-digit year for RFC 1123 formatting.
        const val MAX_EXPIRY_SECONDS = 253_402_300_799L
    }
}

enum class CookieRejectionReason {
    INVALID_NAME,
    INVALID_VALUE,
    INVALID_PATH,
    INVALID_DOMAIN,
    PUBLIC_SUFFIX_DOMAIN,
    DOMAIN_MISMATCH,
    PREFIX_INVARIANT,
    SAMESITE_NONE_REQUIRES_SECURE,
    EXPIRED,
}

data class CookieImportReport(
    val accepted: List<ManagedCookie>,
    val rejected: Map<CookieRejectionReason, Int>,
) {
    val skippedCount: Int
        get() = rejected.values.sum()
}

object CookieDomainValidator {
    private val TOKEN_DISALLOWED = setOf('(', ')', '<', '>', '@', ',', ';', ':', '\\', '"', '/', '[', ']', '?', '=', '{', '}')

    fun validate(
        cookie: ManagedCookie,
        requiredSourceUrl: HttpUrl? = null,
        nowEpochSeconds: Long = Instant.now().epochSecond,
    ): CookieRejectionReason? {
        if (cookie.name.isEmpty() || cookie.name.any { it.code !in 0x21..0x7E || it in TOKEN_DISALLOWED }) {
            return CookieRejectionReason.INVALID_NAME
        }
        if (cookie.value.any { it == '\r' || it == '\n' || it == '\u0000' || it == ';' || it.code < 0x20 || it.code == 0x7F }) {
            return CookieRejectionReason.INVALID_VALUE
        }
        val path = cookie.path
        if (!path.startsWith("/") || path.any { it == '\r' || it == '\n' || it == '\u0000' || it == ';' || it.code < 0x20 }) {
            return CookieRejectionReason.INVALID_PATH
        }
        val expires = cookie.expiresAtEpochSeconds
        if (expires != null && expires <= nowEpochSeconds) {
            return CookieRejectionReason.EXPIRED
        }

        val host = cookie.normalizedDomain()
        if (host.isEmpty() || host.any { it.isWhitespace() || it == '/' || it == '@' || it == '\\' || it == ';' }) {
            return CookieRejectionReason.INVALID_DOMAIN
        }

        val isIp = parseNumericIpLiteral(host) != null
        val cookieUrl = "https://${if (':' in host) "[$host]" else host}/".toHttpUrlOrNull()
            ?: return CookieRejectionReason.INVALID_DOMAIN

        if (isIp) {
            if (!cookie.hostOnly) return CookieRejectionReason.INVALID_DOMAIN
        } else {
            // Reject public suffixes (e.g. .com, .co.uk) to prevent supercookie injection.
            val topPrivate = cookieUrl.safeTopPrivateDomain() ?: return CookieRejectionReason.PUBLIC_SUFFIX_DOMAIN
            if (host.length < topPrivate.length) return CookieRejectionReason.PUBLIC_SUFFIX_DOMAIN
        }

        if (requiredSourceUrl != null) {
            val sourceHost = requiredSourceUrl.host.lowercase(Locale.ROOT)
            val sourceIsIp = parseNumericIpLiteral(sourceHost) != null
            if (isIp || sourceIsIp) {
                if (host != sourceHost) return CookieRejectionReason.DOMAIN_MISMATCH
            } else {
                val cookieTop = cookieUrl.safeTopPrivateDomain()
                val sourceTop = requiredSourceUrl.safeTopPrivateDomain()
                if (cookieTop == null || sourceTop == null || cookieTop != sourceTop) {
                    return CookieRejectionReason.DOMAIN_MISMATCH
                }
            }
        }

        if (cookie.sameSite == CookieSameSite.NONE && !cookie.secure) {
            return CookieRejectionReason.SAMESITE_NONE_REQUIRES_SECURE
        }
        // RFC 6265bis cookie name prefix invariants.
        if (cookie.name.startsWith("__Secure-") && !cookie.secure) {
            return CookieRejectionReason.PREFIX_INVARIANT
        }
        if (cookie.name.startsWith("__Host-") && (!cookie.secure || !cookie.hostOnly || cookie.path != "/")) {
            return CookieRejectionReason.PREFIX_INVARIANT
        }
        return null
    }

    fun filterForImport(
        cookies: List<ManagedCookie>,
        requiredSourceUrl: HttpUrl? = null,
        nowEpochSeconds: Long = Instant.now().epochSecond,
    ): CookieImportReport {
        val accepted = mutableListOf<ManagedCookie>()
        val rejected = LinkedHashMap<CookieRejectionReason, Int>()
        for (cookie in cookies) {
            val reason = validate(cookie, requiredSourceUrl, nowEpochSeconds)
            if (reason == null) {
                accepted += cookie.copy(domain = cookie.normalizedDomain())
            } else {
                rejected[reason] = (rejected[reason] ?: 0) + 1
            }
        }
        return CookieImportReport(accepted, rejected)
    }
}

object NetscapeCookieCodec {
    private const val HTTP_ONLY_PREFIX = "#HttpOnly_"
    private const val FIELD_COUNT = 7
    private const val HEADER = "# Netscape HTTP Cookie File"

    fun parse(text: String): List<ManagedCookie> {
        val out = mutableListOf<ManagedCookie>()
        for (rawLine in text.lineSequence()) {
            var line = rawLine.removeSuffix("\r")
            var httpOnly = false
            if (line.startsWith(HTTP_ONLY_PREFIX)) {
                httpOnly = true
                line = line.removePrefix(HTTP_ONLY_PREFIX)
            } else if (line.isBlank() || line.trimStart().startsWith("#")) {
                continue
            }

            val fields = line.split('\t')
            if (fields.size != FIELD_COUNT) continue

            val rawDomain = fields[0].trim()
            val includeSubdomains = fields[1].trim().equals("TRUE", ignoreCase = true)
            val path = fields[2].trim().let { if (it.startsWith("/")) it else "/$it" }
            val secure = fields[3].trim().equals("TRUE", ignoreCase = true)
            val expiryRaw = fields[4].trim().toLongOrNull() ?: continue
            val expiresAt =
                if (expiryRaw > 0L) {
                    expiryRaw.coerceAtMost(ManagedCookie.MAX_EXPIRY_SECONDS)
                } else {
                    null
                }
            val name = fields[5]
            val value = fields[6]

            out +=
                ManagedCookie(
                    domain = rawDomain.removePrefix(".").lowercase(Locale.ROOT),
                    name = name,
                    value = value,
                    path = path,
                    hostOnly = !includeSubdomains,
                    expiresAtEpochSeconds = expiresAt,
                    secure = secure,
                    httpOnly = httpOnly,
                    sameSite = CookieSameSite.UNSPECIFIED,
                )
        }
        return out
    }

    fun format(cookies: List<ManagedCookie>): String =
        buildString {
            appendLine(HEADER)
            for (cookie in cookies) {
                if (cookie.httpOnly) append(HTTP_ONLY_PREFIX)
                val domainField = if (cookie.hostOnly) cookie.normalizedDomain() else ".${cookie.normalizedDomain()}"
                val includeSub = if (cookie.hostOnly) "FALSE" else "TRUE"
                val secureField = if (cookie.secure) "TRUE" else "FALSE"
                val expiryField = cookie.expiresAtEpochSeconds?.coerceIn(0L, ManagedCookie.MAX_EXPIRY_SECONDS) ?: 0L
                append(domainField).append('\t')
                append(includeSub).append('\t')
                append(cookie.path).append('\t')
                append(secureField).append('\t')
                append(expiryField).append('\t')
                append(cookie.name).append('\t')
                append(cookie.value).append('\n')
            }
        }
}

object JsonCookieCodec {
    private val json =
        Json {
            ignoreUnknownKeys = true
            prettyPrint = true
            encodeDefaults = true
        }

    @Serializable
    private data class JsonCookieDto(
        val domain: String,
        val name: String,
        val value: String,
        val path: String = "/",
        val hostOnly: Boolean? = null,
        val expirationDate: Double? = null,
        val secure: Boolean = false,
        val httpOnly: Boolean = false,
        val sameSite: String? = null,
    )

    fun parse(text: String): List<ManagedCookie> {
        val dtos =
            runCatching { json.decodeFromString<List<JsonCookieDto>>(text) }
                .getOrElse { return emptyList() }
        return dtos.map { dto ->
            val hostOnly = dto.hostOnly ?: !dto.domain.trim().startsWith(".")
            val expiry =
                dto.expirationDate
                    ?.toLong()
                    ?.takeIf { it > 0L }
                    ?.coerceAtMost(ManagedCookie.MAX_EXPIRY_SECONDS)
            ManagedCookie(
                domain = dto.domain.trim().removePrefix(".").lowercase(Locale.ROOT),
                name = dto.name,
                value = dto.value,
                path = dto.path.ifEmpty { "/" }.let { if (it.startsWith("/")) it else "/$it" },
                hostOnly = hostOnly,
                expiresAtEpochSeconds = expiry,
                secure = dto.secure,
                httpOnly = dto.httpOnly,
                sameSite = CookieSameSite.parse(dto.sameSite),
            )
        }
    }

    fun format(cookies: List<ManagedCookie>): String {
        val dtos =
            cookies.map { cookie ->
                JsonCookieDto(
                    domain = if (cookie.hostOnly) cookie.normalizedDomain() else ".${cookie.normalizedDomain()}",
                    name = cookie.name,
                    value = cookie.value,
                    path = cookie.path,
                    hostOnly = cookie.hostOnly,
                    expirationDate = cookie.expiresAtEpochSeconds?.toDouble(),
                    secure = cookie.secure,
                    httpOnly = cookie.httpOnly,
                    sameSite = cookie.sameSite.jsonValue,
                )
            }
        return json.encodeToString(dtos)
    }
}

object CookieImportCodec {
    fun parseAuto(text: String): List<ManagedCookie> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()
        return if (trimmed.startsWith("[")) {
            JsonCookieCodec.parse(trimmed)
        } else {
            NetscapeCookieCodec.parse(text)
        }
    }
}
