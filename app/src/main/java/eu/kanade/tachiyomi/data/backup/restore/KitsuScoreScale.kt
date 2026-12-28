package eu.kanade.tachiyomi.data.backup.restore

import eu.kanade.tachiyomi.data.backup.models.BackupTracking

/**
 * Tells whether the Kitsu scores in a backup go up to 10, as they did before they were kept in Kitsu's own scale of 2 to
 * 20. Backups don't say which one they use, so this looks at all of their scores together.
 */
internal class KitsuScoreScale {

    private var highest = 0F
    private var hasHalves = false
    private var hasTrackDates = false

    fun add(tracking: List<BackupTracking>) {
        tracking.forEach { track ->
            // They were added after the scale changed
            if (track.startDate != null || track.finishDate != null) hasTrackDates = true
            if (track.syncId != KITSU) return@forEach
            highest = maxOf(highest, track.score)
            // Kitsu's own scale only has whole numbers
            if (track.score % 1 != 0F) hasHalves = true
        }
    }

    val isOutOf10: Boolean
        get() = highest <= 10 && (hasHalves || !hasTrackDates)

    /** The [tracking] with its Kitsu scores in Kitsu's own scale. */
    fun convert(tracking: List<BackupTracking>): List<BackupTracking> {
        if (!isOutOf10) return tracking
        return tracking.map { if (it.syncId == KITSU) it.copy(score = it.score * 2) else it }
    }

    companion object {
        private const val KITSU = 3
    }
}
