package mihon.domain.discover.service

import mihon.domain.discover.model.CatalogueEntry
import mihon.domain.discover.model.CatalogueTag
import mihon.domain.discover.model.DiscoverPick
import mihon.domain.discover.model.DiscoverRow
import mihon.domain.discover.model.TasteEntry
import tachiyomi.domain.manga.model.MangaTracker
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * What the catalogue and the readers on trackers suggest for a series the reader likes, as series IDs with a score or votes.
 */
data class Suggestions(
    val coRead: List<Pair<Long, Double>>,
    val voted: List<Pair<Long, Int>>,
)

/**
 * Picks series that fit the reader's taste, favouring the lesser known ones among those that fit.
 *
 * The weights were tuned by hiding some of what readers liked, and seeing how high those come out.
 *
 * @param pastSubjects of the rows the reader had before, the latest ones last
 */
class DiscoverRanker(
    private val taste: List<TasteEntry>,
    private val suggestions: Map<Long, Suggestions>,
    candidates: Collection<CatalogueEntry>,
    libraryTitles: List<String> = emptyList(),
    private val timesShown: Map<Long, Int> = emptyMap(),
    private val rejectedIds: Set<Long> = emptySet(),
    private val listedIds: Set<Pair<MangaTracker, Long>> = emptySet(),
    private val pastSubjects: List<String> = emptyList(),
) {
    private val known = taste.associateBy { it.entry.id }
    private val liked = taste.filter { (it.weight ?: 0.0) > 0 }
    private val disliked = taste.filter { (it.weight ?: 0.0) < MIN_SEED_WEIGHT }

    private val entries = (candidates + taste.map { it.entry }).associateBy { it.id }
    private val tagVectors = entries.mapValues { (_, entry) -> tagVector(entry) }

    private val tagScores = HashMap<Long, Double>()
    private val coReadScores = HashMap<Long, Double>()
    private val voteScores = HashMap<Long, Double>()
    private val suggestedBy = HashMap<Long, HashMap<Long, Double>>()

    private val knownTitles = (taste.flatMap { listOf(it.entry.series.title, it.title) } + libraryTitles)
        .mapTo(HashSet()) { TitleMatcher.normalize(it) }
    private val relatedToKnown = taste.flatMapTo(HashSet()) { it.entry.relatedIds }

    fun rankAdditional(excluded: Set<Long>, limit: Int): List<DiscoverPick> {
        if (liked.isEmpty() || limit <= 0) return emptyList()
        addUpSuggestions()
        val eligible = entries.values.filter { it.id !in excluded && isEligible(it) && !isLikeDisliked(it) }
        val fits = fits(eligible)
        val ranked = eligible.sortedByDescending { score(it, fits.getValue(it.id), 0.7) }
        return pickRow(ranked, limit, SEED_LIMIT, MIN_CLOSENESS)
    }

    fun rank(): List<DiscoverRow> {
        if (liked.isEmpty()) return emptyList()
        addUpSuggestions()

        val eligible = entries.values.filter(::isEligible)
        val fits = fits(eligible)
        val used = HashSet<Long>()

        /** Empty when there are fewer than [minSize], which leaves them for the rows after it. */
        fun row(
            size: Int,
            obscurityWeight: Double,
            seedLimit: Int,
            minSize: Int = MIN_ROW_SIZE,
            minCloseness: Double = MIN_CLOSENESS,
            filter: (CatalogueEntry) -> Boolean,
        ): List<DiscoverPick> {
            val picks = pickRow(
                ranked = eligible
                    .filter { it.id !in used && filter(it) }
                    .sortedByDescending { score(it, fits.getValue(it.id), obscurityWeight) },
                size = size,
                seedLimit = seedLimit,
                minCloseness = minCloseness,
            )
            if (picks.size < minSize) return emptyList()
            picks.mapTo(used) { it.series.id }
            return picks
        }

        // Those before get the first choice, so the one for others comes last
        val best = row(14, 0.7, SEED_LIMIT, minSize = 1) { it.rank < GEM_RANK }
        val (favourite, similar) = freshest(favourites(), { it.title }) { seed ->
            row(10, 0.6, seedLimit = 10) { closestLiked(it).firstOrNull() == seed }
        }
        val gems = row(14, 0.8, SEED_LIMIT) { it.rank >= GEM_RANK }
        val older = row(12, 0.8, SEED_LIMIT) { (it.series.year ?: 2000) < 2000 && it.rank > 300 }
        val likedTags = likedTags(taste)
        val (tag, tagged) = freshest(likedTags.filter { it.isTopic }.take(TAG_CHOICE), { it.name }) { tag ->
            row(12, 0.4, seedLimit = 4) { it.isAbout(tag) }
        }
        val usualTags = likedTags.take(USUAL_TAGS).mapTo(HashSet()) { it.id }
        // What's left are the ones that others with the same taste like
        val unusual = eligible.sortedBy { tagScore(it.id) }.take(eligible.size / 2).mapTo(HashSet()) { it.id }
        val different = row(DIFFERENT_SIZE, 0.4, seedLimit = 1, minCloseness = 0.0) { entry ->
            entry.id in unusual &&
                entry.rank < DIFFERENT_RANK &&
                entry.tags.none { it.tag.id in usualTags && it.weight >= DEFINING_WEIGHT } &&
                !isLikeDisliked(entry)
        }

        return listOf(
            DiscoverRow(DiscoverRow.Type.ForYou, best),
            DiscoverRow(DiscoverRow.Type.BecauseOf, similar, favourite?.title),
            DiscoverRow(DiscoverRow.Type.HiddenGems, gems),
            DiscoverRow(DiscoverRow.Type.TopIn, tagged, tag?.name),
            DiscoverRow(DiscoverRow.Type.Older, older),
            DiscoverRow(DiscoverRow.Type.Different, different),
        )
            .filter { it.picks.isNotEmpty() }
    }

    private fun CatalogueEntry.isAbout(tag: CatalogueTag): Boolean {
        return tags.any { it.tag.id == tag.id && it.weight >= DEFINING_WEIGHT && !it.isSpoiler }
    }

    /** The first subject with enough picks, going over the ones the reader had lately last. */
    private fun <T : Any> freshest(
        subjects: List<T>,
        name: (T) -> String,
        picks: (T) -> List<DiscoverPick>,
    ): Pair<T?, List<DiscoverPick>> {
        return subjects.sortedBy { pastSubjects.lastIndexOf(name(it)) }
            .firstNotNullOfOrNull { subject -> picks(subject).ifEmpty { null }?.let { subject to it } }
            ?: (null to emptyList())
    }

    private fun favourites(): List<TasteEntry> = liked.sortedByDescending { it.weight }.take(FAVOURITE_CHOICE)

    private fun isLikeDisliked(entry: CatalogueEntry): Boolean {
        val closest = disliked.maxOfOrNull { similarity(entry.id, it.entry.id) } ?: return false
        return closest > liked.maxOf { similarity(entry.id, it.entry.id) }
    }

    private var suggestionsAdded = false

    private fun addUpSuggestions() {
        if (suggestionsAdded) return
        suggestionsAdded = true
        suggestions.forEach { (seedId, suggestion) ->
            val seedWeight = seedStrength(known[seedId]?.weight ?: return@forEach)
            suggestion.coRead.forEach { (id, score) ->
                coReadScores.merge(id, seedWeight * score, Double::plus)
                suggestedBy.getOrPut(id, ::HashMap).merge(seedId, seedWeight * score, Double::plus)
            }
            suggestion.voted.forEach { (id, votes) ->
                val score = seedWeight * ln1p(votes.toDouble())
                voteScores.merge(id, score, Double::plus)
                suggestedBy.getOrPut(id, ::HashMap).merge(seedId, score / 12, Double::plus)
            }
        }
    }

    private fun isEligible(entry: CatalogueEntry): Boolean {
        return entry.isRecommendable &&
            entry.id !in known &&
            entry.id !in rejectedIds &&
            entry.allTrackerIds().none { it in listedIds } &&
            entry.id !in relatedToKnown &&
            entry.relatedIds.none { it in known } &&
            !entry.isFollowUp &&
            entry.tags.size >= (if (entry.id in suggestedBy) MIN_SUGGESTED_TAGS else MIN_TAGS) &&
            (entry.rating ?: 0.0) >= MIN_RATING &&
            TitleMatcher.normalize(entry.series.title) !in knownTitles
    }

    private fun fits(eligible: List<CatalogueEntry>): Map<Long, Double> {
        val tagScores = eligible.associate { it.id to tagScore(it.id) }
        val sorted = tagScores.values.sorted()
        if (sorted.isEmpty()) return emptyMap()
        val low = sorted[(sorted.size * 0.3).toInt()]
        val high = sorted[(sorted.size * 0.995).toInt().coerceAtMost(sorted.lastIndex)]
        val range = (high - low).takeIf { it > 0 } ?: 1.0

        return tagScores.mapValues { (id, tagScore) ->
            TAG_SHARE * ((tagScore - low) / range).coerceIn(0.0, 1.0) +
                CO_READ_SHARE * saturate(coReadScores[id], 0.5) +
                VOTE_SHARE * saturate(voteScores[id], 4.0)
        }
    }

    private fun tagScore(id: Long): Double = tagScores.getOrPut(id) {
        val likedScore = liked
            .map { similarity(id, it.entry.id) * (0.5 + it.weight!!.coerceAtMost(1.5) / 2) }
            .sortedDescending()
            .take(5)
            .sum() / 5
        val dislikedScore = disliked
            .map { similarity(id, it.entry.id) * (-it.weight!!).coerceAtMost(1.5) }
            .sortedDescending()
            .take(3)
            .sum() / 3
        likedScore - 0.5 * dislikedScore
    }

    private fun score(entry: CatalogueEntry, fit: Double, obscurityWeight: Double): Double {
        val shown = timesShown[entry.id] ?: 0
        return fit * quality(entry) * (1 + obscurityWeight * obscurity(entry)) * SHOWN_FACTOR.pow(shown)
    }

    /** With few readers the rating says little, so it's pulled towards the average. */
    private fun quality(entry: CatalogueEntry): Double {
        val confidence = 1 / (1 + (entry.rank / 9000.0).pow(0.8))
        val rating = (entry.rating ?: 60.0) * confidence + 68 * (1 - confidence)
        return ((rating - 55) / 32).coerceIn(0.05, 1.0)
    }

    private fun obscurity(entry: CatalogueEntry): Double {
        return (log10(entry.rank / 30.0) / 3).coerceIn(0.0, 1.0)
    }

    private fun pickRow(
        ranked: List<CatalogueEntry>,
        size: Int,
        seedLimit: Int,
        minCloseness: Double,
    ): List<DiscoverPick> {
        val picks = mutableListOf<DiscoverPick>()
        val picksPerSeed = HashMap<Long, Int>()
        // A new reader has too few to share a row between
        val limit = maxOf(seedLimit, ceil(size.toDouble() / liked.size).toInt())
        val authors = HashSet<String>()
        val related = HashSet<Long>()
        for (entry in ranked) {
            if (picks.size == size) break
            val entryAuthors = entry.series.authors.map(TitleMatcher::normalize)
            if (entry.id in related || entryAuthors.any { it in authors }) continue
            val seed =
                closestLiked(entry, minCloseness).firstOrNull { (picksPerSeed[it.entry.id] ?: 0) < limit } ?: continue

            picksPerSeed.merge(seed.entry.id, 1, Int::plus)
            authors += entryAuthors
            related += entry.relatedIds + entry.id
            picks += DiscoverPick(entry.series, seed.title, sharedTags(entry, seed.entry))
        }
        return picks
    }

    private fun closestLiked(entry: CatalogueEntry, minCloseness: Double = MIN_CLOSENESS): List<TasteEntry> {
        val suggestedFrom = suggestedBy[entry.id].orEmpty()
        return liked
            .filter { it.weight!! > 0.05 }
            .map { seed ->
                val suggested = suggestedFrom[seed.entry.id] ?: 0.0
                seed to similarity(entry.id, seed.entry.id) + 0.12 * suggested.coerceAtMost(1.0)
            }
            .filter { (_, closeness) -> closeness > minCloseness }
            .sortedByDescending { (_, closeness) -> closeness }
            .take(4)
            .map { (seed, _) -> seed }
    }

    private fun sharedTags(entry: CatalogueEntry, seed: CatalogueEntry): List<String> {
        val spoilers = (entry.tags + seed.tags).filter { it.isSpoiler }.mapTo(HashSet()) { it.tag.id }
        val seedVector = tagVectors.getValue(seed.id)
        val entryVector = tagVectors.getValue(entry.id)
        return entry.tags
            .filter { it.tag.id !in spoilers && it.tag.id in seedVector && it.tag.id in entryVector }
            .distinctBy { it.tag.id }
            .sortedByDescending { entryVector.getValue(it.tag.id) * seedVector.getValue(it.tag.id) }
            .take(3)
            .map { it.tag.name }
    }

    private fun similarity(first: Long, second: Long): Double {
        val firstVector = tagVectors.getValue(first)
        val secondVector = tagVectors.getValue(second)
        val (small, large) = if (firstVector.size < secondVector.size) {
            firstVector to secondVector
        } else {
            secondVector to firstVector
        }
        return small.entries.sumOf { (tag, weight) -> weight * (large[tag] ?: 0.0) }
    }

    private val CatalogueEntry.rank: Int
        get() = popularityRank ?: UNKNOWN_RANK

    companion object {
        /** Entries the reader disliked less than this still suggest others. */
        const val MIN_SEED_WEIGHT = -0.3

        private const val TAG_SHARE = 0.45
        private const val CO_READ_SHARE = 0.35
        private const val VOTE_SHARE = 0.20

        private const val CATALOGUE_SIZE = 310_000.0
        private const val UNKNOWN_RANK = 200_000
        private const val MIN_TAGS = 8
        private const val MIN_SUGGESTED_TAGS = 4
        private const val MIN_RATING = 68.0
        private const val SHOWN_FACTOR = 0.7

        private const val SEED_LIMIT = 2
        private const val FAVOURITE_CHOICE = 10
        private const val TAG_CHOICE = 10
        private const val USUAL_TAGS = 10
        private const val MIN_ROW_SIZE = 4
        private const val MIN_CLOSENESS = 0.12
        private const val GEM_RANK = 1500

        /** About one in ten picks. */
        private const val DIFFERENT_SIZE = 7
        private const val DIFFERENT_RANK = 6000
        private const val DEFINING_WEIGHT = 0.7
        private const val MIN_TAG_SERIES = 150

        /** A series can be disliked for more than what it's about. */
        private const val DISLIKED_TAG_SHARE = 0.5

        // They describe how a series was published rather than what it's about
        private val ignoredTags = Regex(
            "Adapted|Award|Based on|Licensed|Furigana|Full Color|Publish|Classic Manga|Webtoon|Art Evolution",
        )

        fun seedStrength(weight: Double): Double = (0.4 + weight).coerceAtLeast(0.1)

        /** How much each tag says about a series, where rare tags say more. The vector has a length of one. */
        fun tagVector(entry: CatalogueEntry): Map<Long, Double> {
            val weights = HashMap<Long, Double>()
            entry.tags.forEach { (tag, weight) ->
                if (ignoredTags.containsMatchIn(tag.name)) return@forEach
                val value = weight * ln(CATALOGUE_SIZE / (1 + tag.seriesCount))
                if (value > 0) weights.merge(tag.id, value, ::maxOf)
            }
            val length = sqrt(weights.values.sumOf { it * it }).takeIf { it > 0 } ?: 1.0
            return weights.mapValues { (_, value) -> value / length }
        }

        /** The tags that set apart what the reader likes, the most telling ones first. */
        fun likedTags(taste: List<TasteEntry>): List<CatalogueTag> {
            val scores = HashMap<Long, Double>()
            taste.forEach { entry ->
                val weight = (entry.weight ?: return@forEach).let { if (it < 0) it * DISLIKED_TAG_SHARE else it }
                tagVector(entry.entry).forEach { (tag, value) -> scores.merge(tag, weight * value, Double::plus) }
            }
            return taste.flatMap { it.entry.tags }
                .filter { !it.isSpoiler && it.tag.seriesCount > MIN_TAG_SERIES }
                .map { it.tag }
                .distinctBy { it.id }
                .filter { (scores[it.id] ?: 0.0) > 0 }
                .sortedByDescending { scores.getValue(it.id) }
        }

        private fun saturate(value: Double?, half: Double): Double = if (value == null) 0.0 else value / (value + half)
    }
}
