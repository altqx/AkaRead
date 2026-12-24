package app.akaread.data.ocr

import app.akaread.core.common.Clock
import app.akaread.core.common.SystemClock
import app.akaread.data.preference.PreferenceStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

enum class SrsRating {
    AGAIN,
    HARD,
    GOOD,
    EASY,
}

@Serializable
data class SrsCard(
    val id: String,
    val term: String,
    val reading: String = "",
    val meaning: String,
    val sentence: String = "",
    val seriesTitle: String = "",
    val chapterName: String = "",
    val intervalDays: Int = 0,
    val easeFactor: Double = DEFAULT_EASE_FACTOR,
    val repetitions: Int = 0,
    val nextReviewAtMs: Long = 0L,
    val createdAtMs: Long = 0L,
) {
    companion object {
        const val DEFAULT_EASE_FACTOR = 2.5
        const val MIN_EASE_FACTOR = 1.3
    }
}

class SrsVocabBuilder(
    private val preferenceStore: PreferenceStore? = null,
    private val json: Json = defaultJson,
    private val clock: Clock = SystemClock,
) {
    private val cardsPref = preferenceStore?.getString(PREF_KEY_SRS_CARDS, "[]")

    fun getCards(): List<SrsCard> {
        val raw = cardsPref?.get().orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching { json.decodeFromString(ListSerializer(SrsCard.serializer()), raw) }
            .getOrDefault(emptyList())
    }

    fun getDueCards(nowMs: Long = clock.nowMillis()): List<SrsCard> =
        getCards().filter { it.nextReviewAtMs <= nowMs }.sortedBy { it.nextReviewAtMs }

    fun addCard(
        term: String,
        meaning: String,
        reading: String = "",
        sentence: String = "",
        seriesTitle: String = "",
        chapterName: String = "",
        nowMs: Long = clock.nowMillis(),
    ): SrsCard {
        val card =
            SrsCard(
                id = UUID.randomUUID().toString(),
                term = term.trim(),
                reading = reading.trim(),
                meaning = meaning.trim(),
                sentence = sentence.trim(),
                seriesTitle = seriesTitle.trim(),
                chapterName = chapterName.trim(),
                nextReviewAtMs = nowMs,
                createdAtMs = nowMs,
            )
        saveCards(getCards() + card)
        return card
    }

    fun review(
        cardId: String,
        rating: SrsRating,
        nowMs: Long = clock.nowMillis(),
    ): SrsCard? {
        val current = getCards()
        val index = current.indexOfFirst { it.id == cardId }
        if (index < 0) return null
        val updated = scheduleReview(current[index], rating, nowMs)
        val mutable = current.toMutableList()
        mutable[index] = updated
        saveCards(mutable)
        return updated
    }

    fun deleteCard(cardId: String): Boolean {
        val current = getCards()
        val filtered = current.filterNot { it.id == cardId }
        if (filtered.size == current.size) return false
        saveCards(filtered)
        return true
    }

    private fun saveCards(cards: List<SrsCard>) {
        cardsPref?.set(json.encodeToString(ListSerializer(SrsCard.serializer()), cards))
    }

    companion object {
        private const val PREF_KEY_SRS_CARDS = "srs_vocab_cards_v1"
        const val MILLIS_PER_DAY = 86_400_000L
        private val defaultJson = Json { ignoreUnknownKeys = true }

        fun scheduleReview(
            card: SrsCard,
            rating: SrsRating,
            nowMs: Long,
        ): SrsCard {
            val ef = card.easeFactor.coerceAtLeast(SrsCard.MIN_EASE_FACTOR)
            val newRepetitions: Int
            val newIntervalDays: Int
            val newEaseFactor: Double

            when (rating) {
                SrsRating.AGAIN -> {
                    newRepetitions = 0
                    newIntervalDays = 1
                    newEaseFactor = max(SrsCard.MIN_EASE_FACTOR, ef - 0.20)
                }
                SrsRating.HARD -> {
                    newRepetitions = card.repetitions + 1
                    newIntervalDays =
                        when (card.repetitions) {
                            0 -> 1
                            1 -> 4
                            else -> max(1, (card.intervalDays * 1.2).roundToInt())
                        }
                    newEaseFactor = max(SrsCard.MIN_EASE_FACTOR, ef - 0.15)
                }
                SrsRating.GOOD -> {
                    newRepetitions = card.repetitions + 1
                    newIntervalDays =
                        when (card.repetitions) {
                            0 -> 1
                            1 -> 6
                            else -> max(1, (card.intervalDays * ef).roundToInt())
                        }
                    newEaseFactor = ef
                }
                SrsRating.EASY -> {
                    newRepetitions = card.repetitions + 1
                    newIntervalDays =
                        when (card.repetitions) {
                            0 -> 4
                            1 -> 10
                            else -> max(1, (card.intervalDays * ef * 1.3).roundToInt())
                        }
                    newEaseFactor = ef + 0.15
                }
            }

            return card.copy(
                intervalDays = newIntervalDays,
                easeFactor = newEaseFactor,
                repetitions = newRepetitions,
                nextReviewAtMs = nowMs + newIntervalDays.toLong() * MILLIS_PER_DAY,
            )
        }

        fun exportAnkiTsv(cards: List<SrsCard>): String {
            if (cards.isEmpty()) return ""
            return cards.joinToString("\n") { card ->
                val tag =
                    card.seriesTitle
                        .trim()
                        .replace(Regex("""\s+"""), "_")
                        .let { if (it.isNotEmpty()) "akaread $it" else "akaread" }
                listOf(
                    sanitizeTsvField(card.term),
                    sanitizeTsvField(card.reading),
                    sanitizeTsvField(card.meaning),
                    sanitizeTsvField(card.sentence),
                    sanitizeTsvField(card.seriesTitle),
                    sanitizeTsvField(card.chapterName),
                    sanitizeTsvField(tag),
                ).joinToString("\t")
            }
        }

        fun exportCsv(cards: List<SrsCard>): String {
            val header = "term,reading,meaning,sentence,series,chapter,interval_days,ease_factor,repetitions,next_review_ms"
            if (cards.isEmpty()) return header
            val rows =
                cards.map { card ->
                    listOf(
                        escapeCsvField(card.term),
                        escapeCsvField(card.reading),
                        escapeCsvField(card.meaning),
                        escapeCsvField(card.sentence),
                        escapeCsvField(card.seriesTitle),
                        escapeCsvField(card.chapterName),
                        card.intervalDays.toString(),
                        card.easeFactor.toString(),
                        card.repetitions.toString(),
                        card.nextReviewAtMs.toString(),
                    ).joinToString(",")
                }
            return (listOf(header) + rows).joinToString("\n")
        }

        private fun sanitizeTsvField(value: String): String =
            value.replace('\t', ' ').replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ').trim()

        private fun escapeCsvField(value: String): String {
            val needsQuoting = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
            if (!needsQuoting) return value
            return "\"${value.replace("\"", "\"\"")}\""
        }
    }
}
