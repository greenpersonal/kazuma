package mihon.domain.discover.service

import mihon.domain.discover.model.DiscoverFeedback

/** Says how much the reader liked a series from what they did with it. */
object TasteWeigher {

    /** Reading fewer chapters than this says nothing. */
    const val MIN_READ_CHAPTERS = 5

    private const val DISLIKED_WEIGHT = -0.5
    private const val REREAD_WEIGHT = 0.8
    private const val READ_WEIGHT = 0.3

    /**
     * @param score how far it's from the reader's average score, in standard deviations
     * @return null when it says nothing about their taste
     */
    fun weigh(
        score: Double? = null,
        isReread: Boolean = false,
        isDropped: Boolean = false,
        readCount: Long = 0,
        feedback: DiscoverFeedback? = null,
    ): Double? {
        val weight = when {
            score != null -> score
            // Said about a pick before reading it, so a score given since then counts instead
            feedback == DiscoverFeedback.NotForMe -> DISLIKED_WEIGHT
            isReread -> REREAD_WEIGHT
            readCount >= MIN_READ_CHAPTERS -> READ_WEIGHT
            else -> null
        }
        return if (isDropped) minOf(weight ?: 0.0, DISLIKED_WEIGHT) else weight
    }
}
