package tachiyomi.domain.chapter.service

import tachiyomi.domain.chapter.model.Chapter

/** The selected chapter is the next unread chapter. */
data class MoveProgressPlan(
    val read: List<Chapter>,
    val unread: List<Chapter>,
    val trackerProgress: Double?,
    val trackerVolume: Double?,
) {
    companion object {
        fun create(chapters: List<Chapter>, selectedId: Long): MoveProgressPlan? {
            val selected = chapters.find { it.id == selectedId } ?: return null
            val earlier = if (chapters.all { it.number?.isKnown == true }) {
                chapters.partition { Chapter.naturalSort.compare(it, selected) < 0 }
            } else {
                // Source order increases towards older chapters.
                chapters.partition { it.sourceOrder > selected.sourceOrder }
            }
            val (before, remaining) = earlier
            val progress = when {
                before.isEmpty() -> 0.0
                before.all { it.number?.isKnown == true } -> before.maxWith(Chapter.naturalSort).number?.value
                else -> null
            }
            val volume = when {
                before.isEmpty() -> 0.0
                before.all { it.volume?.isKnown == true } -> before.maxWith(Chapter.naturalSort).volume?.value
                else -> null
            }
            return MoveProgressPlan(before, remaining, progress, volume)
        }
    }
}
