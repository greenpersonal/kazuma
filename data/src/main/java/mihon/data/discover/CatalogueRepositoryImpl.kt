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
import mihon.data.discover.CatalogueClient.Companion.myAnimeListHeaders
import mihon.data.discover.model.AniListRecommendations
import mihon.data.discover.model.MangaUpdatesRecommendations
import mihon.data.discover.model.MyAnimeListRecommendations
import mihon.data.discover.model.NetworkRelatedSeries
import mihon.data.discover.model.NetworkResponse
import mihon.data.discover.model.NetworkSeries
import mihon.data.discover.model.NetworkTrackerLookup
import mihon.domain.discover.model.CatalogueEntry
import mihon.domain.discover.model.CatalogueTag
import mihon.domain.discover.model.RelatedEntry
import mihon.domain.discover.repository.CatalogueRepository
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
) : CatalogueRepository {

    // Thousands of series share a few thousand tags
    private val knownTags = ConcurrentHashMap<Long, CatalogueTag>()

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

    override suspend fun getBestRated(tagId: Long, publishedBefore2000: Boolean): List<CatalogueEntry> {
        val url = seriesUrl("search").newBuilder()
            .addQueryParameter("tag", "$tagId")
            .addQueryParameter("sort_by", "score_desc")
            .addQueryParameter("limit", "50")
            .addQueryParameter("rating_lower", "74")
            .addQueryParameter("content_rating", "safe")
            .addQueryParameter("content_rating", "suggestive")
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

    override suspend fun getSimilar(id: Long): List<RelatedEntry> = getRelated(id, "similar")

    override suspend fun getReadersAlsoLike(id: Long): List<RelatedEntry> = getRelated(id, "readers-also-like")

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
    ): Map<Long, List<Pair<Long, Int>>> {
        return when (tracker) {
            MangaTracker.AniList -> getAniListRecommendations(remoteIds)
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

    private suspend fun getAniListRecommendations(aniListIds: List<Long>): Map<Long, List<Pair<Long, Int>>> {
        if (aniListIds.isEmpty()) return emptyMap()
        val body = buildJsonObject {
            put("query", RECOMMENDATIONS_QUERY)
            putJsonObject("variables") {
                put("ids", buildJsonArray { aniListIds.forEach { add(JsonPrimitive(it)) } })
            }
        }
            .toString()
            .toRequestBody("application/json".toMediaType())
        return catalogueClient.execute<AniListRecommendations>(
            catalogueClient.client,
            POST(ANILIST_URL, body = body),
        ).data.Page.media
            .associate { media ->
                media.id to media.recommendations?.nodes.orEmpty().mapNotNull { node ->
                    val recommended = node.mediaRecommendation ?: return@mapNotNull null
                    val votes = node.rating ?: 0
                    val isManga = recommended.type == "MANGA" && recommended.format != "NOVEL"
                    (recommended.id to votes).takeIf { isManga && votes > 0 }
                }
            }
    }

    private fun List<NetworkSeries>.toEntries(): List<CatalogueEntry> {
        return filter { it.isReadable }.map { it.toEntry() }
    }

    private fun NetworkSeries.toEntry(): CatalogueEntry {
        return toCatalogueEntry { tag -> knownTags.getOrPut(tag.id) { tag } }
    }

    private fun seriesUrl(path: String): HttpUrl = "$MANGABAKA_URL/series/$path".toHttpUrl()

    companion object {
        private val RECOMMENDATIONS_QUERY = $$"""
            query($ids: [Int]) {
                Page(perPage: 25) {
                    media(id_in: $ids, type: MANGA) {
                        id
                        recommendations(perPage: 20, sort: RATING_DESC) {
                            nodes { rating mediaRecommendation { id type format } }
                        }
                    }
                }
            }
        """.trimIndent()
    }
}
