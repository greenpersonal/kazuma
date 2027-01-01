package mihon.domain.discover.model

import mihon.domain.discover.model.CatalogueQuery.Tag

/** Alternatives are ordered by specificity. Each inner list is an all-tag search. */
enum class Mood(
    val mix: Pair<String, String>,
    val anchors: List<List<String>>,
    val avoid: Set<String> = emptySet(),
) {
    Cozy(
        "Iyashikei" to "Slow Life",
        listOf(listOf("Iyashikei"), listOf("Slow Life"), listOf("Wholesome", "Slice of Life")),
        setOf("Tragedy", "Horror", "Gore", "Revenge"),
    ),
    Laugh(
        "Gag Humor" to "Comedy",
        listOf(listOf("Gag Humor"), listOf("Slapstick", "Comedy"), listOf("Parody", "Comedy")),
        setOf("Tragedy"),
    ),
    Butterflies(
        "First Love" to "Romance",
        listOf(
            listOf("Romantic Comedy", "Romance"),
            listOf("First Love", "Romance"),
            listOf("Secret Crush", "Romance"),
        ),
        setOf("Tragedy", "Horror", "Gore", "Psychological"),
    ),
    Guess(
        "Investigation" to "Mystery",
        listOf(listOf("Murder Mystery"), listOf("Investigation", "Mystery"), listOf("Detectives", "Mystery")),
    ),
    Hype(
        "Training" to "Action",
        listOf(listOf("Tournaments", "Action"), listOf("Training", "Action"), listOf("Rivalry", "Sports")),
    ),
    Escape(
        "Isekai" to "Fantasy",
        listOf(
            listOf("World Building", "Adventure", "Fantasy"),
            listOf("Isekai", "Adventure"),
            listOf("Transported to Another World", "Fantasy"),
        ),
    ),
    Cry(
        "Grief" to "Tragedy",
        listOf(listOf("Grief", "Drama"), listOf("Melancholy", "Drama"), listOf("Tragedy", "Drama")),
        setOf("Gore", "Action"),
    ),
    Think(
        "Philosophy" to "Psychological",
        listOf(
            listOf("Moral Dilemma", "Psychological"),
            listOf("Philosophy", "Psychological"),
            listOf("Mind Games", "Psychological"),
        ),
        setOf("Comedy"),
    ),
    Scare(
        "Horror" to "Ghosts",
        listOf(listOf("Horror", "Psychological"), listOf("Horror", "Ghosts"), listOf("Body Horror", "Horror")),
        setOf("Action", "Comedy", "Romance"),
    ),
    Inspire(
        "Character Growth" to "Overcoming Adversity",
        listOf(
            listOf("Overcoming Adversity"),
            listOf("Character Growth", "Sports"),
            listOf("Training", "Character Growth"),
        ),
        setOf("Tragedy", "Horror", "Gore"),
    ),
    Dark(
        "Anti-Hero" to "Revenge",
        listOf(listOf("Dark Fantasy"), listOf("Revenge", "Psychological"), listOf("Anti-Hero", "Thriller")),
    ),
    Warm(
        "Found Family" to "Heartwarming",
        listOf(listOf("Heartwarming"), listOf("Wholesome"), listOf("Found Family", "Slice of Life")),
        setOf("Tragedy", "Horror", "Gore", "Revenge"),
    ),
}

private val groups = mapOf(
    "Thriller" to "Tone",
    "Fantasy" to "Settings",
    "Isekai" to "Settings",
    "Ghosts" to "Species & Creatures",
    "Detectives" to "Occupations",
    "Anti-Hero" to "Character Archetype",
    "Transported to Another World" to "Settings",
    "Training" to "Activities",
    "Dark Fantasy" to "Settings",
    "Character Growth" to "Narrative Tropes",
    "Investigation" to "Activities",
    "Tournaments" to "Activities",
    "World Building" to "World Building",
    "Rivalry" to "Character Types",
    "Heartwarming" to "Tone",
    "Slow Life" to "Tone",
    "Melancholy" to "Tone",
    "Mind Games" to "Narrative Tropes",
    "Wholesome" to "Tone",
)

data class MoodSearch(
    val moods: Set<Mood>,
    val filter: PickFilter,
    /** Null for what fits the moods best. */
    val sort: CatalogueQuery.Sort? = null,
) {
    init {
        require(moods.size in 1..2)
    }

    fun queries(tags: List<BrowsableTag>): List<CatalogueQuery> {
        val available = tags.filter { it.seriesCount > 0 && it.group == (groups[it.name] ?: "Themes") }
            .groupBy { it.name }
            .mapValues { (_, matches) -> matches.singleOrNull()?.let { Tag(it.id, it.name) } }
        val ordered = moods.sorted()
        val first = ordered.first()
        val second = ordered.getOrNull(1)
        // Crossing two complete single-mood searches leaves many pairs with no matches.
        // Keep a specific signal from at least one side, never just two broad genres.
        val alternatives = if (second == null) {
            first.anchors
        } else if (first == Mood.Laugh && second == Mood.Butterflies) {
            listOf(
                listOf("Romantic Comedy", "Comedy", "Romance"),
                listOf("Gag Humor", "First Love", "Romance"),
                listOf("Comedy", "First Love", "Romance"),
            )
        } else {
            listOf(
                listOf(first.mix.first, second.mix.first),
                listOf(first.mix.first, second.mix.second),
                listOf(first.mix.second, second.mix.first),
            )
        }
        val avoid = ordered.flatMap { it.avoid }.toSet()
        val exclusions = avoid.mapNotNull { available[it] }

        return alternatives
            .mapNotNull { names ->
                val included = names.map { available[it] ?: return@mapNotNull null }
                CatalogueQuery(
                    includedTags = included,
                    excludedTags = exclusions.filterNot { it.name in names },
                    seriesTypes = filter.seriesTypes,
                    statuses = filter.statuses,
                    contentRatings = filter.contentRatings,
                    sort = sort,
                )
            }
            .distinct()
    }

    companion object {
        val SORTS = listOf(
            CatalogueQuery.Sort.By.Popularity,
            CatalogueQuery.Sort.By.Rating,
            CatalogueQuery.Sort.By.StartDate,
            CatalogueQuery.Sort.By.Chapters,
            CatalogueQuery.Sort.By.Title,
        )
    }
}

data class MoodMatch(
    val listing: CatalogueListing,
    val evidence: Set<String>,
    val strength: Int,
)

fun rankMoodMatches(matches: List<MoodMatch>, personalPicks: Set<Long>): List<MoodMatch> {
    val ranked = matches.groupBy { it.listing.series.id }.values.map { group ->
        group.first().copy(
            evidence = group.flatMapTo(linkedSetOf()) { it.evidence },
            strength = group.sumOf { it.strength },
        )
    }.sortedWith(
        compareByDescending<MoodMatch> { it.strength }
            .thenByDescending { it.listing.series.id in personalPicks }
            .thenByDescending { it.listing.rating }
            .thenBy { it.listing.series.id },
    )
    val authors = mutableSetOf<Pair<Int, String>>()
    val (different, repeated) = ranked.partition {
        val author = it.listing.series.authors.firstOrNull()
        author == null || authors.add(it.strength to author)
    }
    return (different + repeated).sortedByDescending { it.strength }
}
