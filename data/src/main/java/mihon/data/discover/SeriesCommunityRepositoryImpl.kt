package mihon.data.discover

import android.util.LruCache
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.network.POST
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import mihon.data.discover.CatalogueClient.Companion.ANILIST_URL
import mihon.data.discover.CatalogueClient.Companion.MANGA_UPDATES_URL
import mihon.data.discover.CatalogueClient.Companion.MY_ANIME_LIST_URL
import mihon.data.discover.CatalogueClient.Companion.myAnimeListHeaders
import mihon.domain.discover.model.SeriesReview
import mihon.domain.discover.model.SeriesReviewPage
import mihon.domain.discover.model.SeriesTrackerInfo
import mihon.domain.discover.model.TrackerTag
import mihon.domain.discover.repository.SeriesCommunityRepository
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import tachiyomi.domain.manga.model.MangaTracker
import java.io.IOException
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlin.time.TimeMark
import kotlin.time.TimeSource

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class SeriesCommunityRepositoryImpl(private val client: CatalogueClient) : SeriesCommunityRepository {
    private val aniListInfoCache = LruCache<Long, Pair<TimeMark, SeriesTrackerInfo>>(64)

    override suspend fun getInfo(tracker: MangaTracker, remoteId: Long): SeriesTrackerInfo? = when (tracker) {
        MangaTracker.AniList -> getAniListInfo(remoteId)
        MangaTracker.MyAnimeList -> getMyAnimeListInfo(remoteId)
        MangaTracker.MangaUpdates -> getMangaUpdatesInfo(remoteId)
        MangaTracker.Kitsu -> getKitsuInfo(remoteId)
        MangaTracker.Shikimori -> getShikimoriInfo(remoteId)
        MangaTracker.Bangumi -> getBangumiInfo(remoteId)
        else -> null
    }

    private suspend fun getAniListInfo(id: Long): SeriesTrackerInfo? {
        aniListInfoCache.get(id)?.takeIf { it.first.elapsedNow() < 1.hours }?.second?.let { return it }
        val response =
            aniList<AniListInfoResponse>(INFO_QUERY, id).data
                ?: throw IOException("AniList did not return series information")
        val data = response.Media ?: return null
        val distribution = data.stats?.scoreDistribution.orEmpty().filterNotNull().associate { it.score to it.amount }
        val info = SeriesTrackerInfo(
            tracker = MangaTracker.AniList,
            remoteId = id,
            score = data.averageScore?.takeIf { it > 0 }?.div(10.0),
            ratingCount = distribution.values.sum().takeIf { it > 0 },
            readerCount = data.popularity,
            chapters = data.chapters?.takeIf { it > 0 },
            volumes = data.volumes?.takeIf { it > 0 },
            startDate = data.startDate?.format(),
            endDate = data.endDate?.format(),
            alternateTitles = data.synonyms.orEmpty().filterNotNull(),
            scoreDistribution = distribution,
            tags = data.genres.orEmpty().filterNotNull().map { TrackerTag(it) } +
                data.tags.orEmpty().filterNotNull().map {
                    TrackerTag(it.name, it.isMediaSpoiler || it.isGeneralSpoiler)
                },
        )
        aniListInfoCache.put(id, TimeSource.Monotonic.markNow() to info)
        return info
    }

    private suspend fun getMyAnimeListInfo(id: Long): SeriesTrackerInfo? {
        val url = "$MY_ANIME_LIST_URL/manga/$id".toHttpUrl().newBuilder()
            .addQueryParameter(
                "fields",
                "mean,rank,popularity,num_list_users,num_scoring_users,num_chapters,num_volumes,start_date,end_date,serialization,alternative_titles,genres",
            )
            .build()
        val data = client.getOrNull<MalInfo>(url, myAnimeListHeaders) ?: return null
        return SeriesTrackerInfo(
            tracker = MangaTracker.MyAnimeList,
            remoteId = id,
            score = data.mean?.takeIf { it > 0 },
            ratingCount = data.numScoringUsers,
            readerCount = data.numListUsers,
            rank = data.rank?.takeIf { it > 0 },
            popularityRank = data.popularity?.takeIf { it > 0 },
            chapters = data.numChapters?.takeIf { it > 0 },
            volumes = data.numVolumes?.takeIf { it > 0 },
            startDate = data.startDate,
            endDate = data.endDate,
            serialization = data.serialization.orEmpty().mapNotNull { it.node?.name },
            alternateTitles = data.alternativeTitles?.let { it.synonyms + listOfNotNull(it.en, it.ja) }.orEmpty(),
            tags = data.genres.orEmpty().map { TrackerTag(it.name) },
        )
    }

    private suspend fun getMangaUpdatesInfo(id: Long): SeriesTrackerInfo? {
        val data = client.getOrNull<MuInfo>("$MANGA_UPDATES_URL/series/$id".toHttpUrl()) ?: return null
        return SeriesTrackerInfo(
            tracker = MangaTracker.MangaUpdates,
            remoteId = id,
            score = data.bayesianRating?.takeIf { it > 0 },
            ratingCount = data.ratingVotes,
            startDate = data.year,
            tags = data.genres.orEmpty().map { TrackerTag(it.genre) } +
                data.categories.orEmpty().map { TrackerTag(it.category) },
        )
    }

    private suspend fun getKitsuInfo(id: Long): SeriesTrackerInfo? {
        val url = "https://kitsu.app/api/edge/manga/$id".toHttpUrl().newBuilder()
            .addQueryParameter("include", "categories")
            .build()
        val data = client.getOrNull<KitsuInfo>(url) ?: return null
        return SeriesTrackerInfo(
            tracker = MangaTracker.Kitsu,
            remoteId = id,
            tags = data.included.orEmpty().mapNotNull { it.attributes?.title?.let { title -> TrackerTag(title) } },
        )
    }

    private suspend fun getShikimoriInfo(id: Long): SeriesTrackerInfo? {
        val data = client.getOrNull<NamedTags>("https://shikimori.io/api/mangas/$id".toHttpUrl()) ?: return null
        return SeriesTrackerInfo(
            tracker = MangaTracker.Shikimori,
            remoteId = id,
            tags = data.genres.orEmpty().map { TrackerTag(it.name) },
        )
    }

    private suspend fun getBangumiInfo(id: Long): SeriesTrackerInfo? {
        val data = client.getOrNull<NamedTags>("https://api.bgm.tv/v0/subjects/$id".toHttpUrl()) ?: return null
        return SeriesTrackerInfo(
            tracker = MangaTracker.Bangumi,
            remoteId = id,
            tags = data.tags.orEmpty().map { TrackerTag(it.name) },
        )
    }

    override suspend fun getHikkaInfo(slug: String, remoteId: Long): SeriesTrackerInfo? {
        val url = "https://api.hikka.io/manga".toHttpUrl().newBuilder().addPathSegment(slug).build()
        val data = client.getOrNull<HikkaInfo>(url) ?: return null
        return SeriesTrackerInfo(
            tracker = MangaTracker.Hikka,
            remoteId = remoteId,
            tags = data.genres.orEmpty().mapNotNull { genre ->
                (genre.nameEn ?: genre.nameUa)?.let { TrackerTag(it) }
            },
        )
    }

    override suspend fun getReviews(
        tracker: MangaTracker,
        remoteId: Long,
        page: Int,
    ): SeriesReviewPage = when (tracker) {
        MangaTracker.AniList -> getAniListReviews(remoteId, page)
        MangaTracker.MyAnimeList -> getMyAnimeListReviews(remoteId, page)
        else -> error("Unsupported review tracker: $tracker")
    }

    private suspend fun getAniListReviews(remoteId: Long, page: Int): SeriesReviewPage {
        val response = aniList<AniListReviewsResponse>(REVIEWS_QUERY, remoteId, page)
        val result = response.data?.Page ?: throw IOException("AniList did not return reviews")
        val reviews = result.reviews.orEmpty().filterNotNull().mapNotNull { review ->
            if (review.isPrivate == true) return@mapNotNull null
            SeriesReview(
                id = review.id,
                author = review.user?.name.orEmpty(),
                summary = review.summary.orEmpty(),
                bodyHtml = review.bodyHtml.orEmpty(),
                score = review.score,
                rating = review.rating,
                ratingCount = review.ratingAmount,
                avatarUrl = review.user?.avatar?.medium,
                date = review.createdAt?.let { Instant.fromEpochSeconds(it).toString().take(10) },
            )
        }
        return SeriesReviewPage(reviews, result.pageInfo?.hasNextPage == true)
    }

    private suspend fun getMyAnimeListReviews(remoteId: Long, page: Int): SeriesReviewPage {
        // Tenrai exposes public MAL reviews that are absent from the official MAL API.
        val url = "$TENRAI_URL/manga/$remoteId/reviews".toHttpUrl().newBuilder()
            .addQueryParameter("page", page.toString())
            .addQueryParameter("preliminary", "true")
            .addQueryParameter("spoilers", "true")
            .build()
        val result = client.get<MalReviewResponse>(url, client.searchClient, maxAge = CatalogueClient.SEARCH_AGE)
        val reviews = result.data.map { review ->
            SeriesReview(
                id = review.malId,
                author = review.user?.username.orEmpty(),
                summary = "",
                bodyHtml = "",
                score = review.score?.takeIf { it in 1..10 }?.times(10),
                rating = review.reactions?.overall,
                ratingCount = null,
                bodyText = review.review.orEmpty(),
                avatarUrl = review.user?.images?.jpg?.imageUrl ?: review.user?.images?.webp?.imageUrl,
                date = review.date?.take(10),
                tags = review.tags.orEmpty(),
                isSpoiler = review.isSpoiler,
                isPreliminary = review.isPreliminary,
                chaptersRead = review.chaptersRead?.takeIf { it > 0 },
            )
        }
        return SeriesReviewPage(reviews, result.pagination.hasNextPage)
    }

    private suspend inline fun <reified T> aniList(query: String, id: Long, page: Int? = null): T {
        val body = buildJsonObject {
            put("query", query)
            putJsonObject("variables") {
                put("id", id)
                page?.let { put("page", it) }
            }
        }.toString().toRequestBody("application/json".toMediaType())
        return client.execute(client.searchClient, POST(ANILIST_URL, body = body))
    }

    @Serializable
    private data class AniListInfoResponse(val data: InfoData? = null) {
        @Serializable
        data class InfoData(val Media: AniListInfo? = null)
    }

    @Serializable
    private data class AniListInfo(
        val averageScore: Int? = null,
        val popularity: Int? = null,
        val chapters: Int? = null,
        val volumes: Int? = null,
        val startDate: Date? = null,
        val endDate: Date? = null,
        val synonyms: List<String?>? = null,
        val stats: Stats? = null,
        val genres: List<String?>? = null,
        val tags: List<AniTag?>? = null,
    )

    @Serializable
    private data class Date(val year: Int? = null, val month: Int? = null, val day: Int? = null) {
        fun format(): String? = year?.let { year ->
            listOfNotNull(year.toString(), month?.toString()?.padStart(2, '0'), day?.toString()?.padStart(2, '0'))
                .joinToString("-")
        }
    }

    @Serializable
    private data class Stats(val scoreDistribution: List<ScoreDistribution?>? = null)

    @Serializable
    private data class ScoreDistribution(val score: Int, val amount: Int)

    @Serializable
    private data class MalInfo(
        val mean: Double? = null,
        val rank: Int? = null,
        val popularity: Int? = null,
        @SerialName("num_list_users") val numListUsers: Int? = null,
        @SerialName("num_scoring_users") val numScoringUsers: Int? = null,
        @SerialName("num_chapters") val numChapters: Int? = null,
        @SerialName("num_volumes") val numVolumes: Int? = null,
        @SerialName("start_date") val startDate: String? = null,
        @SerialName("end_date") val endDate: String? = null,
        val serialization: List<Serialization>? = null,
        val genres: List<NamedTag>? = null,
        @SerialName("alternative_titles") val alternativeTitles: AlternateTitles? = null,
    )

    @Serializable
    private data class Serialization(val node: SerializationNode? = null)

    @Serializable
    private data class SerializationNode(val name: String? = null)

    @Serializable
    private data class AlternateTitles(
        val synonyms: List<String> = emptyList(),
        val en: String? = null,
        val ja: String? = null,
    )

    @Serializable
    private data class MuInfo(
        @SerialName("bayesian_rating") val bayesianRating: Double? = null,
        @SerialName("rating_votes") val ratingVotes: Int? = null,
        val year: String? = null,
        val genres: List<MuGenre>? = null,
        val categories: List<MuCategory>? = null,
    )

    @Serializable
    private data class AniTag(
        val name: String,
        val isMediaSpoiler: Boolean = false,
        val isGeneralSpoiler: Boolean = false,
    )

    @Serializable
    private data class NamedTag(val name: String)

    @Serializable
    private data class NamedTags(val genres: List<NamedTag>? = null, val tags: List<NamedTag>? = null)

    @Serializable
    private data class MuGenre(val genre: String)

    @Serializable
    private data class MuCategory(val category: String)

    @Serializable
    private data class HikkaInfo(val genres: List<HikkaGenre>? = null)

    @Serializable
    private data class HikkaGenre(
        @SerialName("name_en") val nameEn: String? = null,
        @SerialName("name_ua") val nameUa: String? = null,
    )

    @Serializable
    private data class KitsuInfo(val included: List<KitsuCategory>? = null)

    @Serializable
    private data class KitsuCategory(val attributes: KitsuCategoryAttributes? = null)

    @Serializable
    private data class KitsuCategoryAttributes(val title: String? = null)

    @Serializable
    private data class AniListReviewsResponse(val data: ReviewsData? = null) {
        @Serializable
        data class ReviewsData(val Page: ReviewsPage? = null)
    }

    @Serializable
    private data class ReviewsPage(val pageInfo: PageInfo? = null, val reviews: List<Review?>? = null)

    @Serializable
    private data class PageInfo(val hasNextPage: Boolean = false)

    @Serializable
    private data class Review(
        val id: Long,
        val user: ReviewUser? = null,
        val summary: String? = null,
        val bodyHtml: String? = null,
        val score: Int? = null,
        val rating: Int? = null,
        val ratingAmount: Int? = null,
        val createdAt: Long? = null,
        @SerialName("private") val isPrivate: Boolean? = null,
    )

    @Serializable
    private data class ReviewUser(val name: String? = null, val avatar: Avatar? = null)

    @Serializable
    private data class Avatar(val medium: String? = null)

    @Serializable
    private data class MalReviewResponse(val data: List<MalReview>, val pagination: MalReviewPagination)

    @Serializable
    private data class MalReviewPagination(@SerialName("has_next_page") val hasNextPage: Boolean = false)

    @Serializable
    private data class MalReview(
        @SerialName("mal_id") val malId: Long,
        val user: MalReviewUser? = null,
        val review: String? = null,
        val score: Int? = null,
        val reactions: MalReactions? = null,
        val date: String? = null,
        val tags: List<String>? = null,
        @SerialName("is_spoiler") val isSpoiler: Boolean = false,
        @SerialName("is_preliminary") val isPreliminary: Boolean = false,
        @SerialName("chapters_read") val chaptersRead: Int? = null,
    )

    @Serializable
    private data class MalReactions(val overall: Int? = null)

    @Serializable
    private data class MalReviewUser(val username: String? = null, val images: MalImages? = null)

    @Serializable
    private data class MalImages(val jpg: MalImage? = null, val webp: MalImage? = null)

    @Serializable
    private data class MalImage(@SerialName("image_url") val imageUrl: String? = null)

    companion object {
        private const val TENRAI_URL = "https://api.tenrai.org/v1"
        private val INFO_QUERY = $$"""
            query($id: Int!) {
                Media(id: $id, type: MANGA) {
                    averageScore popularity chapters volumes synonyms genres
                    tags { name isMediaSpoiler isGeneralSpoiler }
                    startDate { year month day }
                    endDate { year month day }
                    stats { scoreDistribution { score amount } }
                }
            }
        """.trimIndent()

        private val REVIEWS_QUERY = $$"""
            query($id: Int!, $page: Int!) {
                Page(page: $page, perPage: 10) {
                    pageInfo { hasNextPage }
                    reviews(mediaId: $id, mediaType: MANGA, sort: RATING_DESC) {
                        id user { name avatar { medium } } summary bodyHtml: body(asHtml: true)
                        score rating ratingAmount createdAt private
                    }
                }
            }
        """.trimIndent()
    }
}
