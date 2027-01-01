package mihon.domain.discover.model

import mihon.domain.discover.model.CatalogueQuery.Tag

/** Alternatives are ordered by specificity. Each inner list is an all-tag search. */
enum class Mood(
    val mix: Pair<String, String>,
    val anchors: List<List<String>>,
    val avoid: Set<String> = emptySet(),
    /** Separate overlapping themes unless the reader deliberately mixes moods. */
    val avoidWhenAlone: Set<String> = emptySet(),
    /** Only for readers who let adult series show up. */
    val isMature: Boolean = false,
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
    Hungry(
        "Gourmet" to "Cooking",
        listOf(
            listOf("Gourmet", "Food and Beverage"),
            listOf("Cooking", "Food and Beverage"),
            listOf("Cooking", "Gourmet"),
        ),
        setOf("Tragedy", "Horror", "Gore"),
    ),
    Nostalgia(
        "Coming of Age" to "School Life",
        listOf(
            listOf("Coming of Age", "School Life"),
            listOf("Coming of Age", "Friendship"),
            listOf("Friendship", "School Life"),
        ),
        setOf("Horror", "Gore", "Adult", "Smut", "Erotica", "Mature", "Ecchi", "Lolicon", "Shotacon"),
    ),
    Edge(
        "Survival" to "Post-Apocalyptic",
        listOf(listOf("Survival", "Post-Apocalyptic"), listOf("Death Game"), listOf("Survival", "Monsters")),
        setOf("Comedy", "Slice of Life"),
    ),
    Era(
        "Samurai" to "Historical",
        listOf(
            listOf("Samurai", "Historical"),
            listOf("Historical Fiction"),
            listOf("Japanese Folklore", "Historical"),
        ),
        setOf("Isekai"),
    ),
    Heat(
        "Mature Romance" to "Smut",
        listOf(listOf("Mature Romance", "Smut"), listOf("Seduction", "Romance"), listOf("Cohabitation", "Smut")),
        avoidWhenAlone = setOf(
            "Infidelity",
            "Sex Friends",
            "One-Night Stand",
            "BDSM",
            "Obsessive Love",
            "Possessive Lovers",
        ),
        isMature = true,
    ),
    Hours(
        "Workplace Romance" to "Office Worker",
        listOf(listOf("Workplace Romance"), listOf("Office Romance"), listOf("Office Worker", "Romance")),
        isMature = true,
    ),
    Danger(
        "Obsessive Love" to "Possessive Lovers",
        listOf(listOf("Obsessive Love", "Romance"), listOf("Possessive Lovers"), listOf("Yandere", "Romance")),
        avoidWhenAlone = setOf("BDSM", "Sadomasochism", "Bondage"),
        isMature = true,
    ),
    Guilty(
        "Forbidden Love" to "Secret Relationship",
        listOf(listOf("Forbidden Love"), listOf("Secret Relationship"), listOf("Seduction")),
        avoidWhenAlone = setOf("Workplace Romance", "Office Romance", "Obsessive Love"),
        isMature = true,
    ),
    Messy(
        "Infidelity" to "Jealousy",
        listOf(listOf("Infidelity"), listOf("Jealousy", "Romance"), listOf("Love Triangle", "Romance")),
        isMature = true,
    ),
    Desires(
        "BDSM" to "Sadomasochism",
        listOf(listOf("BDSM"), listOf("Sadomasochism"), listOf("Bondage")),
        isMature = true,
    ),
    Casual(
        "Sex Friends" to "One-Night Stand",
        listOf(listOf("Sex Friends"), listOf("Sex Friends to Lovers"), listOf("One-Night Stand")),
        avoidWhenAlone = setOf("Workplace Romance", "Office Romance"),
        isMature = true,
    ),
    Brutal(
        "Gore" to "Violence",
        listOf(listOf("Gore", "Violence"), listOf("Gore", "Revenge"), listOf("Gore", "Thriller")),
        isMature = true,
    ),
    ;

    val requiresAdultRating: Boolean
        get() = isMature && this != Brutal

    /** Mature moods never go with stories about growing up or school. */
    fun canMix(other: Mood): Boolean {
        return !(isMature || other.isMature) || (mix.toList() + other.mix.toList()).none { it in YOUNG_CAST }
    }

    companion object {
        fun available(allowedRatings: Set<SeriesContentRating>): List<Mood> {
            return entries.filter { !it.isMature || allowedRatings.any { rating -> rating.isAdult } }
        }
    }
}

/** What every series for a mature mood has to have. */
private const val ADULT_CAST = "Primarily Adult Cast"

/** What no series for a mature mood may have. */
private val YOUNG_CAST = setOf(
    "Lolicon",
    "Shotacon",
    "Loli",
    "Shota",
    "Coming of Age",
    "School",
    "School Life",
    "High School",
    "Middle School",
    "Elementary School",
    "School Boy",
    "School Girl",
    "High School Student Female Lead",
    "High School Student Male Lead",
    "Middle School Student",
    "Elementary School Student",
    "School Intercourse",
    "Student-Student Relationship",
    "Student-Teacher Relationship",
    "Student-Tutor Relationship",
    "Student-Adult Relationship",
    "Adult-Teenager Relationship",
    "Sexual Violence",
)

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
    "Cooking" to "Activities",
    "Friendship" to "Relationship",
    "Survival" to "Narrative Tropes",
    "Post-Apocalyptic" to "Settings",
    "Death Game" to "Narrative Tropes",
    "Monsters" to "Species & Creatures",
    "Samurai" to "Occupations",
    "Historical" to "Time Period",
    "Smut" to "Sexual Content",
    "Seduction" to "Sexual Content",
    "Workplace Romance" to "Narrative Tropes",
    "Office Worker" to "Occupations",
    "Yandere" to "Character Archetype",
    "Secret Relationship" to "Narrative Tropes",
    "Infidelity" to "Relationship",
    "Love Triangle" to "Narrative Tropes",
    "BDSM" to "Sexual Content",
    "Sadomasochism" to "Sexual Content",
    "Bondage" to "Sexual Content",
    "Sex Friends" to "Relationship",
    "Sex Friends to Lovers" to "Relationship",
    "One-Night Stand" to "Sexual Content",
    ADULT_CAST to "Character Types",
)

enum class MoodRelationship(val tags: Set<String>) {
    BoysLove(setOf("Boys Love", "Yaoi", "Shounen Ai", "Bara", "Korean Boys Love")),
    GirlsLove(setOf("Girls Love", "Yuri", "Shoujo Ai", "Korean Girls Love")),
    Heterosexual(setOf("Heterosexual")),
}

data class MoodSearch(
    val moods: Set<Mood>,
    val filter: PickFilter,
    /** Null for what fits the moods best. */
    val sort: CatalogueQuery.Sort? = null,
    val hiddenRelationships: Set<MoodRelationship> = emptySet(),
) {
    init {
        require(moods.size in 1..2)
    }

    fun queries(tags: List<BrowsableTag>): List<CatalogueQuery> {
        val ratings = if (moods.any { it.requiresAdultRating }) {
            filter.contentRatings.ifEmpty { SeriesContentRating.entries.toSet() }
                .filterTo(mutableSetOf()) { it.isAdult }
                .ifEmpty { return emptyList() }
        } else {
            filter.contentRatings
        }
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
        val avoid = if (second == null) first.avoid + first.avoidWhenAlone else first.avoid + second.avoid
        val isMature = ordered.any { it.isMature }
        val excludedNames = avoid + hiddenRelationships.flatMap { it.tags } +
            if (isMature) YOUNG_CAST else emptySet()
        val exclusions = tags.filter { it.seriesCount > 0 && it.name in excludedNames }
            .map { Tag(it.id, it.name) }

        return alternatives
            .map { names -> if (isMature) names + ADULT_CAST else names }
            .filterNot { names -> isMature && names.any { it in YOUNG_CAST } }
            .mapNotNull { names ->
                val included = names.map { available[it] ?: return@mapNotNull null }
                CatalogueQuery(
                    includedTags = included,
                    excludedTags = exclusions.filterNot { it.name in names },
                    seriesTypes = filter.seriesTypes,
                    statuses = filter.statuses,
                    contentRatings = ratings,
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

fun rankMoodMatches(
    matches: List<MoodMatch>,
    personalPicks: Set<Long>,
    mature: Boolean = false,
): List<MoodMatch> {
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
    val ordered = (different + repeated).sortedByDescending { it.strength }
    // Narrow adult searches can reward the same poorly rated title for several matching tags.
    return if (mature) ordered.sortedBy { (it.listing.rating ?: 0.0) < 60.0 } else ordered
}
