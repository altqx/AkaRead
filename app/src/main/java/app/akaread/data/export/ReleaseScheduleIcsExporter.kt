package app.akaread.data.export

import android.content.Context
import android.content.Intent
import app.akaread.presentation.recents.UpcomingDateGroupUiState
import app.akaread.util.storage.getUriCompat
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

data class ReleaseScheduleCalendarEvent(
    val seriesId: Long,
    val title: String,
    val releaseDate: LocalDate,
    val sourceName: String? = null,
    val scheduleLabel: String? = null,
)

object ReleaseScheduleIcsExporter {
    const val MIME_TYPE_ICS = "text/calendar"
    const val DEFAULT_FILE_NAME = "akaread_release_schedule.ics"
    internal const val CRLF = "\r\n"
    internal const val MAX_LINE_OCTETS = 75

    private val UTC_TIMESTAMP_FORMATTER =
        DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)
    private val DATE_FORMATTER = DateTimeFormatter.BASIC_ISO_DATE

    fun buildCalendar(
        events: List<ReleaseScheduleCalendarEvent>,
        now: Instant = Instant.now(),
    ): String {
        val dtStamp = UTC_TIMESTAMP_FORMATTER.format(now)
        val lines =
            mutableListOf(
                "BEGIN:VCALENDAR",
                "VERSION:2.0",
                "PRODID:-//AkaRead//Release Schedule//EN",
                "CALSCALE:GREGORIAN",
                "METHOD:PUBLISH",
            )
        val sortedEvents =
            events.sortedWith(
                compareBy<ReleaseScheduleCalendarEvent>({ it.releaseDate }, { it.seriesId }, { it.title }),
            )
        for (event in sortedEvents) {
            val startDate = DATE_FORMATTER.format(event.releaseDate)
            val endDate = DATE_FORMATTER.format(event.releaseDate.plusDays(1))
            val description = buildDescription(event)
            lines += "BEGIN:VEVENT"
            lines += "UID:${buildUid(event.seriesId, event.releaseDate)}"
            lines += "DTSTAMP:$dtStamp"
            lines += "DTSTART;VALUE=DATE:$startDate"
            lines += "DTEND;VALUE=DATE:$endDate"
            lines += "SUMMARY:${escapeText(event.title)}"
            if (description.isNotEmpty()) {
                lines += "DESCRIPTION:${escapeText(description)}"
            }
            lines += "END:VEVENT"
        }
        lines += "END:VCALENDAR"
        return lines.joinToString(separator = CRLF, postfix = CRLF) { foldLine(it) }
    }

    fun buildUid(
        seriesId: Long,
        releaseDate: LocalDate,
    ): String = "akaread-release-$seriesId-${DATE_FORMATTER.format(releaseDate)}@akaread.app"

    fun escapeText(value: String): String =
        value
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace("\\", "\\\\")
            .replace(";", "\\;")
            .replace(",", "\\,")
            .replace("\n", "\\n")

    // RFC 5545 §3.1: fold lines exceeding 75 UTF-8 octets without splitting multi-byte code points.
    fun foldLine(
        line: String,
        maxOctets: Int = MAX_LINE_OCTETS,
    ): String {
        if (line.toByteArray(Charsets.UTF_8).size <= maxOctets) return line
        val out = StringBuilder(line.length + 16)
        var currentOctets = 0
        var index = 0
        while (index < line.length) {
            val codePoint = line.codePointAt(index)
            val charCount = Character.charCount(codePoint)
            val chunk = line.substring(index, index + charCount)
            val byteLen = chunk.toByteArray(Charsets.UTF_8).size
            if (currentOctets > 0 && currentOctets + byteLen > maxOctets) {
                out.append(CRLF).append(' ')
                currentOctets = 1
            }
            out.append(chunk)
            currentOctets += byteLen
            index += charCount
        }
        return out.toString()
    }

    fun fromUpcomingGroups(
        groups: List<UpcomingDateGroupUiState>,
        fallbackDate: LocalDate = LocalDate.now(),
    ): List<ReleaseScheduleCalendarEvent> =
        groups.flatMap { group ->
            val groupDate = runCatching { LocalDate.parse(group.dateKey) }.getOrNull()
            group.items.map { item ->
                val parts = item.subtitleText.split(" • ", limit = 2)
                ReleaseScheduleCalendarEvent(
                    seriesId = item.mangaId,
                    title = item.title,
                    releaseDate = item.expectedDate ?: groupDate ?: fallbackDate,
                    sourceName = parts.getOrNull(0)?.takeIf(String::isNotBlank),
                    scheduleLabel = parts.getOrNull(1)?.takeIf(String::isNotBlank),
                )
            }
        }

    fun writeToCacheFile(
        context: Context,
        events: List<ReleaseScheduleCalendarEvent>,
        now: Instant = Instant.now(),
        fileName: String = DEFAULT_FILE_NAME,
    ): File {
        val file = File(context.cacheDir, fileName)
        file.writeText(buildCalendar(events, now), Charsets.UTF_8)
        return file
    }

    fun createViewIntent(
        context: Context,
        file: File,
    ): Intent {
        val uri = file.getUriCompat(context)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, MIME_TYPE_ICS)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun buildDescription(event: ReleaseScheduleCalendarEvent): String =
        buildList {
            add("Expected release for ${event.title}")
            event.sourceName?.takeIf(String::isNotBlank)?.let { add("Source: $it") }
            event.scheduleLabel?.takeIf(String::isNotBlank)?.let { add("Release Schedule: $it") }
        }.joinToString("\n")
}
