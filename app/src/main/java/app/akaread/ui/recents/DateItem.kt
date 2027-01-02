package app.akaread.ui.recents

import java.util.Date

class DateItem(
    val date: Date,
    val addedString: Boolean = false,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other is DateItem) {
            return date == other.date
        }
        return false
    }

    override fun hashCode(): Int = date.hashCode()
}
