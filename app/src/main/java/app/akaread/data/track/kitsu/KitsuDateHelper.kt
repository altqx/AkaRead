package app.akaread.data.track.kitsu

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

object KitsuDateHelper {
    private val formatter =
        DateTimeFormatter
            .ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ENGLISH)
            .withZone(ZoneOffset.UTC)

    fun convert(dateValue: Long): String? {
        if (dateValue <= 0L) return null

        return formatter.format(Instant.ofEpochMilli(dateValue))
    }

    fun parse(dateString: String?): Long {
        if (dateString.isNullOrBlank()) return 0L

        return try {
            OffsetDateTime
                .parse(dateString, DateTimeFormatter.ISO_OFFSET_DATE_TIME)
                .toInstant()
                .toEpochMilli()
        } catch (_: DateTimeParseException) {
            0L
        }
    }
}
