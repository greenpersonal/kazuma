package mihon.data.discover

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.network.POST
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import mihon.data.discover.CatalogueClient.Companion.ANILIST_URL
import mihon.data.discover.CatalogueClient.Companion.MANGABAKA_URL
import mihon.data.discover.CatalogueClient.Companion.MANGA_UPDATES_URL
import mihon.data.discover.CatalogueClient.Companion.MY_ANIME_LIST_URL
import mihon.data.discover.CatalogueClient.Companion.addContentRatings
import mihon.data.discover.CatalogueClient.Companion.myAnimeListHeaders
import mihon.data.discover.model.AniListRecommendations
import mihon.data.discover.model.MangaUpdatesRecommendations
import mihon.data.discover.model.MyAnimeListRecommendations
import mihon.data.discover.model.NetworkBrowsableTag
import mihon.data.discover.model.NetworkListing
import mihon.data.discover.model.NetworkPage
import mihon.data.discover.model.NetworkRelatedSeries
import mihon.data.discover.model.NetworkResponse
import mihon.data.discover.model.NetworkSeries
import mihon.data.discover.model.NetworkTrackerLookup
import mihon.domain.discover.model.BrowsableTag
import mihon.domain.discover.model.CatalogueEntry
import mihon.domain.discover.model.CatalogueListing
import mihon.domain.discover.model.CataloguePage
import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.model.CatalogueTag
import mihon.domain.discover.model.RelatedEntry
import mihon.domain.discover.model.SeriesContentRating
import mihon.domain.discover.model.SeriesRelation
import mihon.domain.discover.model.SeriesType
import mihon.domain.discover.repository.CatalogueRepository
import mihon.domain.discover.service.DiscoverPreferences
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import tachiyomi.domain.manga.model.MangaTracker
import java.util.concurrent.ConcurrentHashMap

/**
 * The MangaBaka catalogue, with the recommendations readers voted for on trackers.
 */
@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class CatalogueRepositoryImpl(
    private val catalogueClient: CatalogueClient,
    private val offlineCatalogue: OfflineCatalogueRepositoryImpl,
    private val discoverPreferences: DiscoverPreferences,
) : CatalogueRepository {

    // Thousands of series share a few thousand tags
    private val knownTags = ConcurrentHashMap<Long, CatalogueTag>()

    @Volatile
    private var browsableTags: List<BrowsableTag>? = null

    override suspend fun getById(id: Long): CatalogueEntry? {
        val url = seriesUrl("$id").newBuilder().addQueryParameter("schema", "full").build()
        return catalogueClient.getOrNull<NetworkResponse<NetworkSeries>>(url)?.data?.toEntry()
    }

    override suspend fun getByTracker(tracker: MangaTracker, remoteId: Long): CatalogueEntry? {
        val (site, id) = when (tracker) {
            MangaTracker.MangaBaka -> return getById(remoteId)
            MangaTracker.AniList -> "anilist" to "$remoteId"
            MangaTracker.MyAnimeList, MangaTracker.Shikimori -> "my-anime-list" to "$remoteId"
            MangaTracker.Kitsu -> "kitsu" to "$remoteId"
            MangaTracker.MangaUpdates -> "manga-updates" to remoteId.toString(36)
            else -> return null
        }
        val url = "$MANGABAKA_URL/source/$site/$id".toHttpUrl()
        val series = catalogueClient.getOrNull<NetworkResponse<NetworkTrackerLookup>>(url)?.data?.series.orEmpty()
        return series.firstOrNull { it.isReadable }?.toEntry()
    }

    override suspend fun search(title: String): List<CatalogueEntry> {
        val url = seriesUrl("search").newBuilder()
            .addQueryParameter("q", title)
            .addQueryParameter("type_not", "novel")
            .addQueryParameter("limit", "10")
            .build()
        return catalogueClient.get<NetworkResponse<List<NetworkSeries>>>(
            url,
            catalogueClient.searchClient,
        ).data.toEntries()
    }

    override suspend fun search(query: CatalogueQuery, page: Int, randomSeed: Float): CataloguePage {
        return offlineCatalogue.search(query, page, randomSeed)
            ?: searchOnline(query.forOnline(), page, randomSeed)
    }

    private suspend fun searchOnline(query: CatalogueQuery, page: Int, randomSeed: Float): CataloguePage {
        val sort = query.sort ?: CatalogueQuery.Sort(CatalogueQuery.Sort.By.Popularity).takeIf { query.text.isEmpty() }
        // Only the older search sorts by title
        val isOlder = sort?.by == CatalogueQuery.Sort.By.Title
        val url = CatalogueClient.searchUrl(page, query.contentRatings, isOlder).newBuilder()
            .addFilters(query)
            .addSort(sort, randomSeed)
            .build()
        return if (isOlder) {
            getPage<NetworkSeries>(url, page) { series -> series.toListing().takeIf { series.isReadable } }
        } else {
            getPage<NetworkListing>(url, page) { listing -> listing.toListing().takeIf { listing.state == "active" } }
        }
    }

    private suspend inline fun <reified T> getPage(
        url: HttpUrl,
        page: Int,
        transform: (T) -> CatalogueListing?,
    ): CataloguePage {
        val result = catalogueClient.get<NetworkPage<T>>(
            url = url,
            client = catalogueClient.searchClient,
            maxAge = CatalogueClient.SEARCH_AGE,
        )
        return CataloguePage(
            entries = result.data.mapNotNull(transform),
            total = result.pagination.count,
            // It doesn't give any after that
            hasNext = result.pagination.next != null &&
                (page + 1) * CatalogueClient.SEARCH_PAGE_SIZE <= MAX_SEARCH_RESULTS,
        )
    }

    private fun HttpUrl.Builder.addFilters(query: CatalogueQuery) = apply {
        if (query.text.isNotEmpty()) addQueryParameter("q", query.text)
        query.creator?.let { addQueryParameter("staff", it) }
        query.seriesTypes.ifEmpty { SeriesType.entries }.forEach { addQueryParameter("type", it.name.lowercase()) }
        query.includedTags.forEach { addQueryParameter("tag", "${it.id}") }
        query.excludedTags.forEach { addQueryParameter("tag_not", "${it.id}") }
        if (query.matchAnyTag) addQueryParameter("tag_mode", "or")
        query.yearFrom?.let { addQueryParameter("published_start_date_lower", "$it-01-01") }
        query.yearTo?.let { addQueryParameter("published_start_date_upper", "$it-12-31") }
        NetworkSeries.STATUSES.filterValues { it in query.statuses }.keys.forEach { addQueryParameter("status", it) }
        query.chaptersFrom?.let { addQueryParameter("chapters_lower", "$it") }
        query.chaptersTo?.let { addQueryParameter("chapters_upper", "$it") }
        query.minRating?.let { addQueryParameter("rating_lower", "${it * 10}") }
    }

    private fun HttpUrl.Builder.addSort(sort: CatalogueQuery.Sort?, randomSeed: Float) = apply {
        if (sort == null) return@apply
        val direction = if (sort.isDescending) "desc" else "asc"
        val value = when (sort.by) {
            // It sorts by rank, where the most popular is the lowest
            CatalogueQuery.Sort.By.Popularity -> if (sort.isDescending) "popularity_asc" else "popularity_desc"
            CatalogueQuery.Sort.By.Rating -> "score_$direction"
            CatalogueQuery.Sort.By.StartDate -> "published_start_date_$direction"
            CatalogueQuery.Sort.By.EndDate -> "published_end_date_$direction"
            CatalogueQuery.Sort.By.Chapters -> "chapters_$direction"
            CatalogueQuery.Sort.By.Volumes -> "volumes_$direction"
            CatalogueQuery.Sort.By.Title -> "name_$direction"
            CatalogueQuery.Sort.By.Random -> "random"
            CatalogueQuery.Sort.By.AniListRating,
            CatalogueQuery.Sort.By.MyAnimeListRating,
            CatalogueQuery.Sort.By.MangaUpdatesRating,
            CatalogueQuery.Sort.By.KitsuRating,
            CatalogueQuery.Sort.By.RatingCount,
            -> throw IllegalArgumentException("${sort.by} only works offline")
        }
        addQueryParameter("sort_by", value)
        if (sort.by == CatalogueQuery.Sort.By.Random) addQueryParameter("random_seed", "$randomSeed")
    }

    override suspend fun getTags(): List<BrowsableTag> {
        offlineCatalogue.getTags()?.let { return it }
        browsableTags?.let { return it }
        return catalogueClient.get<NetworkResponse<List<NetworkBrowsableTag>>>("$MANGABAKA_URL/tags".toHttpUrl()).data
            .filter { it.seriesCount > 0 }
            .sortedByDescending { it.seriesCount }
            .map { it.toBrowsableTag() }
            .also { browsableTags = it }
    }

    override suspend fun getCreators(name: String): List<String> {
        offlineCatalogue.getCreators(name)?.let { return it }
        val url = CatalogueClient.searchUrl(page = 1, SeriesContentRating.DEFAULT).newBuilder()
            .addQueryParameter("staff", name)
            .addQueryParameter("type_not", "novel")
            .build()
        return catalogueClient.get<NetworkPage<NetworkListing>>(url, catalogueClient.searchClient).data
            .flatMap { it.authors.orEmpty() + it.artists.orEmpty() }
            .distinct()
    }

    override suspend fun getBestRated(tagId: Long, publishedBefore2000: Boolean): List<CatalogueEntry> {
        val contentRatings = discoverPreferences.contentRatings.get()
        if (contentRatings.isEmpty()) return emptyList()
        val url = seriesUrl("search").newBuilder()
            .addQueryParameter("tag", "$tagId")
            .addQueryParameter("sort_by", "score_desc")
            .addQueryParameter("limit", "50")
            .addQueryParameter("rating_lower", "74")
            .addContentRatings(contentRatings)
            .addQueryParameter("type", "manga")
            .addQueryParameter("type", "manhwa")
            .addQueryParameter("type", "manhua")
            .addQueryParameter(
                if (publishedBefore2000) "published_start_date_upper" else "published_start_date_lower",
                if (publishedBefore2000) "1999-12-31" else "2000",
            )
            .build()
        return catalogueClient.get<NetworkResponse<List<NetworkSeries>>>(
            url,
            catalogueClient.searchClient,
        ).data.toEntries()
    }

    override suspend fun getRecommendationCandidates(query: CatalogueQuery): List<CatalogueEntry> {
        val allowed = discoverPreferences.contentRatings.get() intersect query.contentRatings
        if (allowed.isEmpty() || query.includedTags.isEmpty()) return emptyList()
        val url = seriesUrl("search").newBuilder()
            .addQueryParameter("limit", "50")
            .addQueryParameter("sort_by", "score_desc")
            .addContentRatings(allowed)
            .addFilters(query)
            .build()
        return catalogueClient.get<NetworkResponse<List<NetworkSeries>>>(
            url,
            catalogueClient.searchClient,
        ).data.toEntries()
    }

    override suspend fun getSimilar(id: Long): List<RelatedEntry> = getRelated(id, "similar")

    override suspend fun getReadersAlsoLike(id: Long): List<RelatedEntry> = getRelated(id, "readers-also-like")

    override suspend fun getSameSeries(id: Long): List<Pair<SeriesRelation, CatalogueEntry>> {
        val contentRatings = discoverPreferences.contentRatings.get()
        return catalogueClient.getOrNull<NetworkResponse<Map<String, List<NetworkSeries>>>>(seriesUrl("$id/related"))
            ?.data
            .orEmpty()
            .flatMap { (relation, related) ->
                related.toEntries()
                    .filter { it.series.contentRating in contentRatings }
                    .map { (NetworkSeries.RELATIONS[relation] ?: SeriesRelation.Other) to it }
            }
            .distinctBy { (_, entry) -> entry.id }
    }

    private suspend fun getRelated(id: Long, relation: String): List<RelatedEntry> {
        val url = seriesUrl("$id/$relation").newBuilder()
            .addQueryParameter("limit", "24")
            .addQueryParameter("schema", "full")
            .build()
        return catalogueClient.getOrNull<NetworkResponse<List<NetworkRelatedSeries>>>(url)
            ?.data
            .orEmpty()
            .filter { it.series.isReadable }
            .map { RelatedEntry(it.series.toEntry(), it.score) }
    }

    override suspend fun getVotedRecommendations(
        tracker: MangaTracker,
        remoteIds: List<Long>,
        allPages: Boolean,
    ): Map<Long, List<Pair<Long, Int>>> {
        return when (tracker) {
            MangaTracker.AniList -> getAniListRecommendations(remoteIds, allPages)
            MangaTracker.MyAnimeList -> remoteIds.associateWith { getMyAnimeListRecommendations(it) }
            MangaTracker.MangaUpdates -> remoteIds.associateWith { getMangaUpdatesRecommendations(it) }
            else -> throw IllegalArgumentException("$tracker doesn't tell what its readers recommend")
        }
    }

    private suspend fun getMyAnimeListRecommendations(id: Long): List<Pair<Long, Int>> {
        val url = "$MY_ANIME_LIST_URL/manga/$id".toHttpUrl().newBuilder()
            .addQueryParameter("fields", "recommendations")
            .build()
        return catalogueClient.getOrNull<MyAnimeListRecommendations>(url, myAnimeListHeaders)
            ?.recommendations
            .orEmpty()
            .map { it.node.id to it.votes }
    }

    private suspend fun getMangaUpdatesRecommendations(id: Long): List<Pair<Long, Int>> {
        return catalogueClient.getOrNull<MangaUpdatesRecommendations>("$MANGA_UPDATES_URL/series/$id".toHttpUrl())
            ?.recommendations
            .orEmpty()
            .filter { it.weight > 0 }
            .map { it.seriesId to it.weight }
    }

    private suspend fun getAniListRecommendations(
        aniListIds: List<Long>,
        allPages: Boolean,
    ): Map<Long, List<Pair<Long, Int>>> {
        val recommendations = mutableMapOf<Long, MutableList<Pair<Long, Int>>>()
        var remaining = aniListIds
        var page = 1
        while (remaining.isNotEmpty()) {
            val media = getAniListRecommendationsPage(remaining, page)
            media.forEach { entry ->
                val votes = entry.recommendations?.nodes.orEmpty().mapNotNull { node ->
                    val recommended = node.mediaRecommendation ?: return@mapNotNull null
                    val rating = node.rating ?: 0
                    val isManga = recommended.type == "MANGA" && recommended.format != "NOVEL"
                    (recommended.id to rating).takeIf { isManga && rating > 0 }
                }
                recommendations.getOrPut(entry.id, ::mutableListOf).addAll(votes)
            }
            if (!allPages) break
            remaining = media.filter { it.recommendations?.pageInfo?.hasNextPage == true }.map { it.id }
            page++
        }
        return recommendations.mapValues { (_, votes) -> votes.distinctBy { it.first } }
    }

    private suspend fun getAniListRecommendationsPage(
        aniListIds: List<Long>,
        page: Int,
    ): List<AniListRecommendations.Media> {
        val body = buildJsonObject {
            put("query", RECOMMENDATIONS_QUERY)
            putJsonObject("variables") {
                put("ids", buildJsonArray { aniListIds.forEach { add(JsonPrimitive(it)) } })
                put("page", page)
            }
        }
            .toString()
            .toRequestBody("application/json".toMediaType())
        return catalogueClient.execute<AniListRecommendations>(
            if (page == 1) catalogueClient.client else catalogueClient.searchClient,
            POST(ANILIST_URL, body = body),
        ).data.Page.media
    }

    private fun List<NetworkSeries>.toEntries(): List<CatalogueEntry> {
        return filter { it.isReadable }.map { it.toEntry() }
    }

    private fun NetworkSeries.toEntry(): CatalogueEntry {
        return toCatalogueEntry(discoverPreferences.contentRatings.get()) { tag -> knownTags.getOrPut(tag.id) { tag } }
    }

    private fun seriesUrl(path: String): HttpUrl = "$MANGABAKA_URL/series/$path".toHttpUrl()

    companion object {
        private const val MAX_SEARCH_RESULTS = 12_000

        private val RECOMMENDATIONS_QUERY = $$"""
            query($ids: [Int], $page: Int) {
                Page(perPage: 25) {
                    media(id_in: $ids, type: MANGA) {
                        id
                        recommendations(page: $page, perPage: 20, sort: RATING_DESC) {
                            pageInfo { hasNextPage }
                            nodes { rating mediaRecommendation { id type format } }
                        }
                    }
                }
            }
        """.trimIndent()
    }
}
