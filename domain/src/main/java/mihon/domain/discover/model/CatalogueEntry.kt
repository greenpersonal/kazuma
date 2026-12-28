package mihon.domain.discover.model

/**
 * A [series] with everything the ranking needs to know about it.
 */
data class CatalogueEntry(
    val series: CatalogueSeries,
    val tags: List<WeightedTag>,
    val rating: Double?,
    val popularityRank: Int?,
    val relatedIds: Set<Long>,
    val isFollowUp: Boolean,
    val isRecommendable: Boolean,
    val aniListId: Long?,
) {
    val id: Long
        get() = series.id
}

data class CatalogueTag(
    val id: Long,
    val name: String,
    val seriesCount: Int,
)

data class WeightedTag(
    val tag: CatalogueTag,
    val weight: Double,
    val isSpoiler: Boolean,
)

/**
 * A series the catalogue suggests for another one, with how strongly it does.
 */
data class RelatedEntry(
    val entry: CatalogueEntry,
    val score: Double,
)
