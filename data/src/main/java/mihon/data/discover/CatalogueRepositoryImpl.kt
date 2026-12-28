package mihon.data.discover

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.interceptor.rateLimit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.okio.decodeFromBufferedSource
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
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
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.Headers
import okhttp3.Headers.Companion.headersOf
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import tachiyomi.domain.manga.model.MangaTracker
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The MangaBaka catalogue, with the recommendations readers voted for on trackers.
 */
@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class CatalogueRepositoryImpl(
    context: Context,
    private val network: NetworkHelper,
    private val json: Json,
) : CatalogueRepository {

    // Every refresh asks about mostly the same series, whose details rarely change
    private val client by lazy {
        network.client.newBuilder()
            .cache(Cache(File(context.cacheDir, "catalogue_cache"), maxSize = 60L * 1024 * 1024))
            .addNetworkInterceptor { chain ->
                val response = chain.proceed(chain.request())
                if (!response.isSuccessful && response.code != 404) return@addNetworkInterceptor response
                response.newBuilder()
                    .header("Cache-Control", "max-age=${CACHE_AGE.inWholeSeconds}")
                    .build()
            }
            .rateLimit(permits = 5, period = 2.seconds)
            .build()
    }

    // MangaBaka allows 30 searches a minute, and 180 of the other requests
    private val searchClient by lazy {
        client.newBuilder()
            .rateLimit(permits = 1, period = 2100.milliseconds)
            .build()
    }

    // Thousands of series share a few thousand tags
    private val knownTags = ConcurrentHashMap<Long, CatalogueTag>()

    override suspend fun getById(id: Long): CatalogueEntry? {
        val url = seriesUrl("$id").newBuilder().addQueryParameter("schema", "full").build()
        return getOrNull<NetworkResponse<NetworkSeries>>(url)?.data?.toEntry()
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
        val url = "$BASE_URL/source/$site/$id".toHttpUrl()
        val series = getOrNull<NetworkResponse<NetworkTrackerLookup>>(url)?.data?.series.orEmpty()
        return series.firstOrNull { it.isReadable }?.toEntry()
    }

    override suspend fun search(title: String): List<CatalogueEntry> {
        val url = seriesUrl("search").newBuilder()
            .addQueryParameter("q", title)
            .addQueryParameter("type_not", "novel")
            .addQueryParameter("limit", "10")
            .build()
        return get<NetworkResponse<List<NetworkSeries>>>(url, searchClient).data.toEntries()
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
        return get<NetworkResponse<List<NetworkSeries>>>(url, searchClient).data.toEntries()
    }

    override suspend fun getSimilar(id: Long): List<RelatedEntry> = getRelated(id, "similar")

    override suspend fun getReadersAlsoLike(id: Long): List<RelatedEntry> = getRelated(id, "readers-also-like")

    private suspend fun getRelated(id: Long, relation: String): List<RelatedEntry> {
        val url = seriesUrl("$id/$relation").newBuilder()
            .addQueryParameter("limit", "24")
            .addQueryParameter("schema", "full")
            .build()
        return getOrNull<NetworkResponse<List<NetworkRelatedSeries>>>(url)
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
        return getOrNull<MyAnimeListRecommendations>(url, headersOf("X-MAL-CLIENT-ID", MY_ANIME_LIST_CLIENT_ID))
            ?.recommendations
            .orEmpty()
            .map { it.node.id to it.votes }
    }

    private suspend fun getMangaUpdatesRecommendations(id: Long): List<Pair<Long, Int>> {
        return getOrNull<MangaUpdatesRecommendations>("$MANGA_UPDATES_URL/series/$id".toHttpUrl())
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
        return execute<AniListRecommendations>(client, POST(ANILIST_URL, body = body)).data.Page.media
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

    private fun seriesUrl(path: String): HttpUrl = "$BASE_URL/series/$path".toHttpUrl()

    private suspend inline fun <reified T> getOrNull(url: HttpUrl, headers: Headers = userAgent): T? {
        return try {
            get<T>(url, headers = headers)
        } catch (e: HttpException) {
            if (e.code == 404) null else throw e
        }
    }

    private suspend inline fun <reified T> get(
        url: HttpUrl,
        client: OkHttpClient = this.client,
        headers: Headers = userAgent,
    ): T {
        return execute(
            client,
            GET(
                url = url,
                headers = headers,
                // The default asks for a response that's at most ten minutes old
                cache = CacheControl.Builder().build(),
            ),
        )
    }

    private suspend inline fun <reified T> execute(
        client: OkHttpClient,
        request: Request,
    ): T = withContext(Dispatchers.IO) {
        val response = try {
            client.newCall(request).awaitSuccess()
        } catch (e: HttpException) {
            // Others on the same network share the limits, so staying under them doesn't always help
            if (e.code != 429) throw e
            delay(RETRY_DELAY)
            client.newCall(request).awaitSuccess()
        }
        response.use { json.decodeFromBufferedSource<T>(it.body.source()) }
    }

    companion object {
        private const val BASE_URL = "https://api.mangabaka.org/v1"
        private const val MANGA_UPDATES_URL = "https://api.mangaupdates.com/v1"
        private const val MY_ANIME_LIST_URL = "https://api.myanimelist.net/v2"

        // The one the tracker signs in with
        private const val MY_ANIME_LIST_CLIENT_ID = "c46c9e24640a64dad5be5ca7a1a53a0f"
        private const val ANILIST_URL = "https://graphql.anilist.co"
        private val userAgent = headersOf("User-Agent", "Kazuma (Android)")
        private val CACHE_AGE = 7.days
        private val RETRY_DELAY = 10.seconds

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
