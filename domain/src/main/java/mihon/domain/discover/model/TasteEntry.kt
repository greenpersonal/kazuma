package mihon.domain.discover.model

import kotlin.time.Instant

/**
 * A series the reader knows. It's left out of the picks, and a [weight] says how much they liked it, below zero for a
 * dislike. Without one it says nothing about their taste, such as when it's only planned.
 */
data class TasteEntry(
    val entry: CatalogueEntry,
    val title: String,
    val weight: Double?,
    val lastRead: Instant?,
)
