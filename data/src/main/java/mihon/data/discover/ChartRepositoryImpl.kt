package mihon.data.discover

import android.util.LruCache
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.network.POST
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import mihon.data.discover.CatalogueClient.Companion.ANILIST_URL
import mihon.data.discover.CatalogueClient.Companion.MANGA_UPDATES_URL
import mihon.data.discover.CatalogueClient.Companion.MY_ANIME_LIST_URL
import mihon.data.discover.CatalogueClient.Companion.myAnimeListHeaders
import mihon.data.discover.CatalogueClient.Companion.userAgent
import mihon.data.discover.model.AniListChart
import mihon.data.discover.model.MangaUpdatesChart
import mihon.data.discover.model.MyAnimeListChart
import mihon.data.discover.model.NetworkListing
import mihon.data.discover.model.NetworkPage
import mihon.domain.discover.model.Chart
import mihon.domain.discover.model.ChartEntry
import mihon.domain.discover.model.ChartPage
import mihon.domain.discover.model.ChartType
import mihon.domain.discover.model.SeriesType
import mihon.domain.discover.repository.ChartRepository
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import tachiyomi.domain.manga.model.MangaTracker
import java.time.LocalDate
import kotlin.time.TimeMark
import kotlin.time.TimeSource

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class ChartRepositoryImpl(
    private val catalogueClient: CatalogueClient,
) : ChartRepository {

    // Going back and forth between charts shouldn't ask for them again
    private val pages = LruCache<Pair<Chart, Int>, Pair<TimeMark, ChartPage>>(100)

    override fun getAvailable(seriesType: SeriesType?): Map<MangaTracker, List<ChartType>> = mapOf(
        MangaTracker.MangaBaka to ChartType.entries,
        MangaTracker.AniList to ChartType.entries - ChartType.Random,
        // It only splits its ranking by score into types
        MangaTracker.MyAnimeList to if (seriesType == null) {
            listOf(ChartType.Popular, ChartType.TopRated)
        } else {
            listOf(ChartType.TopRated)
        },
        MangaTracker.MangaUpdates to listOf(ChartType.Trending, ChartType.Popular, ChartType.TopRated, ChartType.New),
    )

    override suspend fun getPage(chart: Chart, page: Int): ChartPage {
        // Asking for none of them would give all of them
        if (chart.contentRatings.isEmpty()) return ChartPage(emptyList(), hasNext = false)
        val key = chart to page
        pages[key]?.let { (loadedAt, saved) -> if (loadedAt.elapsedNow() < CatalogueClient.SEARCH_AGE) return saved }
        return when (chart.tracker) {
            MangaTracker.MangaBaka -> getFromMangaBaka(chart, page)
            MangaTracker.AniList -> getFromAniList(chart, page)
            MangaTracker.MyAnimeList -> getFromMyAnimeList(chart, page)
            MangaTracker.MangaUpdates -> getFromMangaUpdates(chart, page)
            else -> throw IllegalArgumentException("${chart.tracker} has no charts")
        }
            .also { pages.put(key, TimeSource.Monotonic.markNow() to it) }
    }

    private suspend fun getFromMangaBaka(chart: Chart, page: Int): ChartPage {
        val url = CatalogueClient.searchUrl(page, chart.contentRatings).newBuilder()
            .apply { chart.seriesType.orAll().forEach { addQueryParameter("type", it.name.lowercase()) } }
            .apply {
                when (chart.type) {
                    ChartType.Trending -> addQueryParameter("sort_by", "trending_7d")
                    ChartType.Popular -> addQueryParameter("sort_by", "popularity_asc")
                    ChartType.TopRated -> addQueryParameter("sort_by", "score_desc")
                    ChartType.New -> {
                        addQueryParameter("sort_by", "published_start_date_desc")
                        addQueryParameter("published_start_date_upper", LocalDate.now().toString())
                    }
                    ChartType.Random -> {
                        addQueryParameter("sort_by", "random")
                        addQueryParameter("random_seed", "${chart.randomSeed}")
                        // Most of the catalogue has hardly any readers, and often not even a description
                        addQueryParameter("rating_lower", "60")
                    }
                }
            }
            .build()
        val result = catalogueClient.get<NetworkPage<NetworkListing>>(
            url = url,
            client = catalogueClient.searchClient,
            maxAge = CatalogueClient.SEARCH_AGE,
        )
        return ChartPage(
            entries = result.data.filter { it.state == "active" }
                .map { it.toListing() }
                .map { (series, _, trackerIds) ->
                    ChartEntry(
                        remoteId = series.id,
                        title = series.title,
                        coverUrl = series.coverUrl,
                        altTitles = series.altTitles,
                        authors = series.authors + series.artists,
                        trackerIds = trackerIds,
                    )
                },
            hasNext = result.pagination.next != null,
        )
    }

    private suspend fun getFromAniList(chart: Chart, page: Int): ChartPage {
        val sort = when (chart.type) {
            ChartType.Trending -> "TRENDING_DESC"
            ChartType.Popular -> "POPULARITY_DESC"
            ChartType.TopRated -> "SCORE_DESC"
            ChartType.New -> "START_DATE_DESC"
            ChartType.Random -> throw IllegalArgumentException("AniList has no random chart")
        }
        val country = when (chart.seriesType) {
            SeriesType.Manga -> "JP"
            SeriesType.Manhwa -> "KR"
            SeriesType.Manhua -> "CN"
            null -> null
        }
        val today = LocalDate.now()
        val body = buildJsonObject {
            put("query", ANILIST_QUERY)
            putJsonObject("variables") {
                put("page", page)
                put("perPage", PAGE_SIZE)
                put("sort", JsonArray(listOf(JsonPrimitive(sort))))
                if (country != null) put("country", country)
                if (!chart.allowsAll) put("isAdult", chart.allowsAdult)
                if (chart.type == ChartType.New) {
                    // Those without a date would come first
                    put("startedAfter", 19000101)
                    put("startedBefore", today.year * 10000 + today.monthValue * 100 + today.dayOfMonth + 1)
                }
            }
        }
        val result = catalogueClient.execute<AniListChart>(
            catalogueClient.searchClient,
            POST(ANILIST_URL, headers = userAgent, body = body.toRequestBody()),
        ).data.Page
        return ChartPage(
            entries = result.media.map {
                ChartEntry(
                    remoteId = it.id,
                    title = it.title.english ?: it.title.userPreferred,
                    coverUrl = it.coverImage?.large,
                    altTitles = listOfNotNull(it.title.userPreferred, it.title.romaji, it.title.native) + it.synonyms,
                    authors = it.staff?.nodes.orEmpty().mapNotNull { person -> person.name?.full },
                    trackerIds = it.idMal?.let { id -> mapOf(MangaTracker.MyAnimeList to id) }.orEmpty(),
                )
            },
            hasNext = result.pageInfo.hasNextPage,
        )
    }

    private suspend fun getFromMyAnimeList(chart: Chart, page: Int): ChartPage {
        val ranking = when (chart.type) {
            ChartType.Popular -> "bypopularity"
            ChartType.TopRated -> chart.seriesType?.name?.lowercase() ?: "all"
            else -> throw IllegalArgumentException("MyAnimeList has no chart for ${chart.type}")
        }
        val url = "$MY_ANIME_LIST_URL/manga/ranking".toHttpUrl().newBuilder()
            .addQueryParameter("ranking_type", ranking)
            .addQueryParameter("fields", "media_type,alternative_titles,nsfw,authors{first_name,last_name}")
            .addQueryParameter("nsfw", "${chart.allowsAdult}")
            .addQueryParameter("limit", "$PAGE_SIZE")
            .addQueryParameter("offset", "${(page - 1) * PAGE_SIZE}")
            .build()
        val result = catalogueClient.get<MyAnimeListChart>(
            url = url,
            client = catalogueClient.searchClient,
            headers = myAnimeListHeaders,
            maxAge = CatalogueClient.SEARCH_AGE,
        )
        return ChartPage(
            entries = result.data.map { it.node }
                .filter { it.mediaType !in NOVEL_TYPES }
                .filter { if (it.nsfw == "black") chart.allowsAdult else chart.allowsOthers }
                .map {
                    ChartEntry(
                        remoteId = it.id,
                        title = it.alternativeTitles?.en?.ifBlank { null } ?: it.title,
                        coverUrl = it.cover?.large ?: it.cover?.medium,
                        altTitles = listOfNotNull(it.title, it.alternativeTitles?.ja) +
                            it.alternativeTitles?.synonyms.orEmpty(),
                        authors = it.authors.map { (person) -> "${person.firstName} ${person.lastName}" },
                    )
                },
            hasNext = result.paging?.next != null,
        )
    }

    private suspend fun getFromMangaUpdates(chart: Chart, page: Int): ChartPage {
        val order = when (chart.type) {
            ChartType.Trending -> "week_pos"
            ChartType.Popular -> "year_pos"
            ChartType.TopRated -> "rating"
            ChartType.New -> "date_added"
            ChartType.Random -> throw IllegalArgumentException("MangaUpdates has no random chart")
        }
        val body = buildJsonObject {
            put("orderby", order)
            put("page", page)
            put("perpage", PAGE_SIZE)
            put("type", JsonArray(chart.seriesType.orAll().map { JsonPrimitive(it.name) }))
            if (!chart.allowsAdult) put("exclude_genre", JsonArray(ADULT_GENRES.map(::JsonPrimitive)))
            if (!chart.allowsOthers) put("genre", JsonArray(ADULT_GENRES.take(1).map(::JsonPrimitive)))
        }
        val result = catalogueClient.execute<MangaUpdatesChart>(
            catalogueClient.searchClient,
            POST("$MANGA_UPDATES_URL/series/search", headers = userAgent, body = body.toRequestBody()),
        )
        return ChartPage(
            entries = result.results.map { it.record }.map { ChartEntry(it.id, it.title, it.image?.url?.original) },
            hasNext = result.page * result.pageSize < result.total,
        )
    }

    private val Chart.allowsAdult: Boolean
        get() = contentRatings.any { it.isAdult }

    private val Chart.allowsOthers: Boolean
        get() = contentRatings.any { !it.isAdult }

    private val Chart.allowsAll: Boolean
        get() = allowsAdult && allowsOthers

    private fun SeriesType?.orAll(): List<SeriesType> = this?.let(::listOf) ?: SeriesType.entries

    private fun JsonObject.toRequestBody(): RequestBody {
        return toString().toRequestBody("application/json".toMediaType())
    }

    companion object {
        private const val PAGE_SIZE = 50

        private val NOVEL_TYPES = setOf("novel", "light_novel")
        private val ADULT_GENRES = listOf("Adult", "Hentai", "Smut")

        private val ANILIST_QUERY = $$"""
            query(
                $page: Int, $perPage: Int, $sort: [MediaSort], $country: CountryCode,
                $startedAfter: FuzzyDateInt, $startedBefore: FuzzyDateInt, $isAdult: Boolean
            ) {
                Page(page: $page, perPage: $perPage) {
                    pageInfo { hasNextPage }
                    media(
                        type: MANGA, format_not: NOVEL, isAdult: $isAdult, status_not: NOT_YET_RELEASED, sort: $sort,
                        countryOfOrigin: $country, startDate_greater: $startedAfter, startDate_lesser: $startedBefore
                    ) {
                        id
                        idMal
                        title { english userPreferred romaji native }
                        synonyms
                        staff(perPage: 5, sort: RELEVANCE) { nodes { name { full } } }
                        coverImage { large }
                    }
                }
            }
        """.trimIndent()
    }
}
