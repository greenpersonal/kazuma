package mihon.domain.discover.service

import mihon.domain.discover.model.DiscoverFeedback
import mihon.domain.discover.model.ReadingSignals
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/**
 * Says how much the reader liked series from what they did with them.
 *
 * @param scores all the scores they gave, as a 7 means something else to a reader who mostly gives 9s
 */
class TasteWeigher(
    scores: List<Double>,
    private val now: Instant,
) {
    // A few scores don't tell yet what's usual for the reader, so they're mixed with some that are for most readers
    private val average = (scores.sum() + USUAL_AVERAGE * USUAL_COUNT) / (scores.size + USUAL_COUNT)
    private val deviation = sqrt(
        (scores.sumOf { (it - average).pow(2) } + USUAL_DEVIATION.pow(2) * USUAL_COUNT) / (scores.size + USUAL_COUNT),
    )

    /**
     * @return below zero for a dislike, or null when it says nothing about their taste
     */
    fun weigh(signals: ReadingSignals): Double? {
        val age = signals.lastRead?.let { (now - it).coerceAtLeast(Duration.ZERO) }
        val weight = when {
            // It counts even when the series was dropped, and stays the same however long ago that was
            signals.score != null -> weigh(signals.score)
            // It keeps this one from being picked, while a score says more about the taste
            signals.feedback == DiscoverFeedback.NotForMe -> DISLIKED_WEIGHT
            signals.isDropped -> DISLIKED_WEIGHT
            signals.isReread -> REREAD_WEIGHT
            signals.readCount >= MIN_READ_CHAPTERS -> {
                READ_WEIGHT * (if (age == null) UNDATED_SHARE else OLD_SHARE + (1 - OLD_SHARE) * fade(age, 365.days))
            }
            else -> return null
        }
        // What the reader is into these days counts a little more for a while
        val boost = if (weight > 0 && age != null) RECENT_BOOST * fade(age, 30.days) else 0.0
        return weight + boost
    }

    private fun weigh(score: Double): Double {
        val weight = (score - average) / deviation
        return when {
            // Someone who only scores what they love still likes the lowest of those
            score >= GOOD_SCORE -> weight.coerceAtLeast(GOOD_WEIGHT)
            score <= BAD_SCORE -> weight.coerceAtMost(0.0)
            else -> weight
        }
    }

    private fun fade(age: Duration, halfLife: Duration): Double = 0.5.pow(age / halfLife)

    companion object {
        /** Reading fewer chapters than this says nothing. */
        const val MIN_READ_CHAPTERS = 5

        private const val USUAL_AVERAGE = 7.0
        private const val USUAL_DEVIATION = 1.5
        private const val USUAL_COUNT = 3

        private const val GOOD_SCORE = 8.0
        private const val GOOD_WEIGHT = 0.3
        private const val BAD_SCORE = 3.0

        private const val DISLIKED_WEIGHT = -0.5
        private const val REREAD_WEIGHT = 0.8
        private const val READ_WEIGHT = 0.3
        private const val OLD_SHARE = 0.4
        private const val UNDATED_SHARE = 0.7
        private const val RECENT_BOOST = 0.25
    }
}
