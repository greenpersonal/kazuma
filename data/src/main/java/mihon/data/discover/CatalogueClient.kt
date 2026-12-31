package mihon.data.discover

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.network.KAZUMA_API_USER_AGENT
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.interceptor.rateLimit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.okio.decodeFromBufferedSource
import mihon.domain.discover.model.SeriesContentRating
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.Headers
import okhttp3.Headers.Companion.headersOf
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Asks the catalogue and the trackers, staying within what they allow.
 */
@Inject
@SingleIn(AppScope::class)
class CatalogueClient(
    private val context: Context,
    private val network: NetworkHelper,
    val json: Json,
) {

    // Every refresh asks about mostly the same series, whose details rarely change
    val client by lazy {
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

    /** For searches and charts. MangaBaka and AniList allow 30 of those a minute, and MangaUpdates two a second. */
    val searchClient by lazy {
        client.newBuilder()
            .rateLimit(permits = 5, period = 10500.milliseconds)
            .build()
    }

    suspend inline fun <reified T> getOrNull(url: HttpUrl, headers: Headers = userAgent): T? {
        return try {
            get<T>(url, headers = headers)
        } catch (e: HttpException) {
            if (e.code == 404) null else throw e
        }
    }

    suspend inline fun <reified T> get(
        url: HttpUrl,
        client: OkHttpClient = this.client,
        headers: Headers = userAgent,
        maxAge: Duration = CACHE_AGE,
    ): T {
        return execute(
            client,
            GET(
                url = url,
                headers = headers,
                cache = CacheControl.Builder().maxAge(maxAge).build(),
            ),
        )
    }

    suspend inline fun <reified T> execute(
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
        const val MANGABAKA_URL = "https://api.mangabaka.org/v1"
        private const val MANGABAKA_LISTING_URL = "https://api.mangabaka.org/v2"

        /** Leaves out the tags. The one at [MANGABAKA_URL] has them, but takes eight times the data. */
        fun searchUrl(
            page: Int,
            contentRatings: Set<SeriesContentRating>,
            isOlder: Boolean = false,
        ): HttpUrl {
            return "${if (isOlder) MANGABAKA_URL else MANGABAKA_LISTING_URL}/series/search".toHttpUrl().newBuilder()
                .addQueryParameter("page", "$page")
                .addQueryParameter("limit", "$SEARCH_PAGE_SIZE")
                .addContentRatings(contentRatings)
                .build()
        }

        fun HttpUrl.Builder.addContentRatings(contentRatings: Set<SeriesContentRating>) = apply {
            contentRatings.sorted().forEach { addQueryParameter("content_rating", it.name.lowercase()) }
        }

        const val MANGA_UPDATES_URL = "https://api.mangaupdates.com/v1"
        const val MY_ANIME_LIST_URL = "https://api.myanimelist.net/v2"
        const val ANILIST_URL = "https://graphql.anilist.co"

        val userAgent = headersOf("User-Agent", KAZUMA_API_USER_AGENT)

        // The ID is the one the tracker signs in with
        val myAnimeListHeaders = userAgent.newBuilder()
            .add("X-MAL-CLIENT-ID", "c46c9e24640a64dad5be5ca7a1a53a0f")
            .build()

        const val SEARCH_PAGE_SIZE = 50

        val CACHE_AGE = 7.days
        val SEARCH_AGE = 6.hours
        val RETRY_DELAY = 10.seconds
    }
}
