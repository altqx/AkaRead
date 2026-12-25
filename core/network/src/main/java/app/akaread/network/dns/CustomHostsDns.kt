package app.akaread.network.dns

import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.InetAddress
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

data class CustomHostParseError(
    val lineNumber: Int,
    val message: String,
)

data class CustomHostParseResult(
    val table: CustomHostsTable,
    val errors: List<CustomHostParseError>,
)

data class CustomHostsTable(
    val exact: Map<String, List<InetAddress>> = emptyMap(),
    val wildcards: Map<String, List<InetAddress>> = emptyMap(),
) {
    fun isEmpty(): Boolean = exact.isEmpty() && wildcards.isEmpty()

    fun resolve(hostname: String): List<InetAddress>? {
        if (isEmpty()) return null
        val normalized = normalizeHost(hostname) ?: return null
        exact[normalized]?.let { return it }
        if (wildcards.isEmpty()) return null
        var dot = normalized.indexOf('.')
        while (dot != -1 && dot + 1 < normalized.length) {
            val suffix = normalized.substring(dot + 1)
            wildcards[suffix]?.let { return it }
            dot = normalized.indexOf('.', dot + 1)
        }
        return null
    }

    companion object {
        val EMPTY = CustomHostsTable()
    }
}

object CustomHostsParser {
    fun parse(input: String): CustomHostParseResult {
        val exact = LinkedHashMap<String, MutableList<InetAddress>>()
        val wildcards = LinkedHashMap<String, MutableList<InetAddress>>()
        val errors = mutableListOf<CustomHostParseError>()

        input.lineSequence().forEachIndexed { index, rawLine ->
            val lineNumber = index + 1
            val line = rawLine.substringBefore('#').trim()
            if (line.isEmpty()) return@forEachIndexed

            val eqIndex = line.indexOf('=')
            if (eqIndex > 0) {
                val hostToken = line.substring(0, eqIndex).trim()
                val ipTokens =
                    line
                        .substring(eqIndex + 1)
                        .split(',', ' ', '\t')
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                if (ipTokens.isEmpty()) {
                    errors += CustomHostParseError(lineNumber, "Missing IP address")
                    return@forEachIndexed
                }
                val addresses = ipTokens.mapNotNull(::parseNumericIpLiteral)
                if (addresses.size != ipTokens.size) {
                    errors += CustomHostParseError(lineNumber, "Invalid IP literal")
                    return@forEachIndexed
                }
                if (!addHostMapping(hostToken, addresses, exact, wildcards)) {
                    errors += CustomHostParseError(lineNumber, "Invalid hostname: $hostToken")
                }
            } else {
                val parts = line.split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
                if (parts.size < 2) {
                    errors += CustomHostParseError(lineNumber, "Expected '<ip> <host>' or '<host>=<ip>'")
                    return@forEachIndexed
                }
                val address = parseNumericIpLiteral(parts[0])
                if (address == null) {
                    errors += CustomHostParseError(lineNumber, "Invalid IP literal: ${parts[0]}")
                    return@forEachIndexed
                }
                for (hostToken in parts.drop(1)) {
                    if (!addHostMapping(hostToken, listOf(address), exact, wildcards)) {
                        errors += CustomHostParseError(lineNumber, "Invalid hostname: $hostToken")
                    }
                }
            }
        }

        return CustomHostParseResult(
            table =
                CustomHostsTable(
                    exact = exact.mapValues { it.value.distinct() },
                    wildcards = wildcards.mapValues { it.value.distinct() },
                ),
            errors = errors,
        )
    }

    private fun addHostMapping(
        rawHost: String,
        addresses: List<InetAddress>,
        exact: MutableMap<String, MutableList<InetAddress>>,
        wildcards: MutableMap<String, MutableList<InetAddress>>,
    ): Boolean {
        val trimmed = rawHost.trim().lowercase(Locale.ROOT)
        if (trimmed.startsWith("*.")) {
            val suffix = normalizeHost(trimmed.removePrefix("*.")) ?: return false
            if ('.' !in suffix) return false
            wildcards.getOrPut(suffix) { mutableListOf() }.addAll(addresses)
            return true
        }
        val normalized = normalizeHost(trimmed) ?: return false
        exact.getOrPut(normalized) { mutableListOf() }.addAll(addresses)
        return true
    }
}

class CustomHostsDns(
    private val delegate: Dns,
    private val tableProvider: () -> CustomHostsTable,
) : Dns {
    override fun lookup(hostname: String): List<InetAddress> =
        tableProvider().resolve(hostname) ?: delegate.lookup(hostname)

    // Override newCall so OkHttp 5.5+ preserves Dns.Record.ServiceMetadata (ECH) for non-overridden hosts.
    override fun newCall(request: Dns.Request): Dns.Call {
        val overridden = tableProvider().resolve(request.hostname) ?: return delegate.newCall(request)
        return ImmediateIpDnsCall(request, overridden)
    }
}

private class ImmediateIpDnsCall(
    override val request: Dns.Request,
    private val addresses: List<InetAddress>,
) : Dns.Call {
    private val canceled = AtomicBoolean(false)

    override fun enqueue(callback: Dns.Callback) {
        if (canceled.get()) return
        val records = addresses.map { Dns.Record.IpAddress(request.hostname, it) }
        callback.onRecords(this, true, records)
    }

    override fun cancel() {
        canceled.set(true)
    }

    override fun isCanceled(): Boolean = canceled.get()
}

internal fun normalizeHost(raw: String): String? {
    val trimmed = raw.trim().trimEnd('.')
    if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() || it == '/' || it == '@' || it == ':' }) {
        return null
    }
    val parsed = "https://$trimmed/".toHttpUrlOrNull() ?: return null
    val host = parsed.host.lowercase(Locale.ROOT)
    if (parseNumericIpLiteral(host) != null) return null
    return host
}

fun parseNumericIpLiteral(raw: String): InetAddress? {
    val trimmed = raw.trim().removePrefix("[").removeSuffix("]")
    if (trimmed.isEmpty()) return null
    parseIpv4Bytes(trimmed)?.let { return InetAddress.getByAddress(it) }
    parseIpv6Bytes(trimmed)?.let { return InetAddress.getByAddress(it) }
    return null
}

private fun parseIpv4Bytes(input: String): ByteArray? {
    val parts = input.split('.')
    if (parts.size != 4) return null
    val out = ByteArray(4)
    for (i in 0 until 4) {
        val segment = parts[i]
        if (segment.isEmpty() || (segment.length > 1 && segment[0] == '0')) return null
        if (!segment.all { it in '0'..'9' }) return null
        val value = segment.toIntOrNull() ?: return null
        if (value !in 0..255) return null
        out[i] = value.toByte()
    }
    return out
}

private fun parseIpv6Bytes(input: String): ByteArray? {
    if (':' !in input || input.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' && it != ':' && it != '.' }) {
        return null
    }
    val doubleColonIndex = input.indexOf("::")
    if (doubleColonIndex != -1 && input.indexOf("::", doubleColonIndex + 2) != -1) return null

    val leftPart: String
    val rightPart: String
    if (doubleColonIndex != -1) {
        leftPart = input.substring(0, doubleColonIndex)
        rightPart = input.substring(doubleColonIndex + 2)
    } else {
        leftPart = input
        rightPart = ""
    }

    val leftGroups = parseIpv6Groups(leftPart, allowIpv4Tail = doubleColonIndex == -1) ?: return null
    val rightGroups = parseIpv6Groups(rightPart, allowIpv4Tail = true) ?: return null

    val totalGroups = leftGroups.size + rightGroups.size
    if (doubleColonIndex == -1) {
        if (totalGroups != 8) return null
    } else {
        if (totalGroups >= 8) return null
    }

    val out = ByteArray(16)
    var pos = 0
    for (group in leftGroups) {
        out[pos++] = (group ushr 8).toByte()
        out[pos++] = (group and 0xFF).toByte()
    }
    val zeroGroups = 8 - totalGroups
    pos += zeroGroups * 2
    for (group in rightGroups) {
        out[pos++] = (group ushr 8).toByte()
        out[pos++] = (group and 0xFF).toByte()
    }
    return out
}

private fun parseIpv6Groups(
    part: String,
    allowIpv4Tail: Boolean,
): List<Int>? {
    if (part.isEmpty()) return emptyList()
    val tokens = part.split(':')
    val groups = mutableListOf<Int>()
    for ((index, token) in tokens.withIndex()) {
        if (token.isEmpty()) return null
        if ('.' in token) {
            if (!allowIpv4Tail || index != tokens.lastIndex) return null
            val v4 = parseIpv4Bytes(token) ?: return null
            groups += ((v4[0].toInt() and 0xFF) shl 8) or (v4[1].toInt() and 0xFF)
            groups += ((v4[2].toInt() and 0xFF) shl 8) or (v4[3].toInt() and 0xFF)
        } else {
            if (token.length > 4) return null
            val value = token.toIntOrNull(16) ?: return null
            groups += value
        }
    }
    return groups
}

private val WHITESPACE_REGEX = "\\s+".toRegex()
