package eu.kanade.tachiyomi.data.track.mangaupdates

import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.track.mangaupdates.MangaUpdates.Companion.READING_LIST
import eu.kanade.tachiyomi.data.track.mangaupdates.MangaUpdates.Companion.WISH_LIST
import eu.kanade.tachiyomi.data.track.mangaupdates.dto.MUContext
import eu.kanade.tachiyomi.data.track.mangaupdates.dto.MUCurrentUser
import eu.kanade.tachiyomi.data.track.mangaupdates.dto.MUListItem
import eu.kanade.tachiyomi.data.track.mangaupdates.dto.MULoginResponse
import eu.kanade.tachiyomi.data.track.mangaupdates.dto.MURating
import eu.kanade.tachiyomi.data.track.mangaupdates.dto.MURecord
import eu.kanade.tachiyomi.data.track.mangaupdates.dto.MUSearchResult
import eu.kanade.tachiyomi.data.track.mangaupdates.dto.MUUserList
import eu.kanade.tachiyomi.data.track.mangaupdates.dto.MUUserListPage
import eu.kanade.tachiyomi.network.DELETE
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.PUT
import eu.kanade.tachiyomi.network.await
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.parseAs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import mihon.domain.discover.model.ReadingStatus
import mihon.domain.discover.model.TrackerListEntry
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import kotlin.time.Duration.Companion.seconds
import tachiyomi.domain.track.model.Track as DomainTrack

class MangaUpdatesApi(
    private val client: OkHttpClient,
    interceptor: MangaUpdatesInterceptor,
    private val json: Json,
) {

    private val authClient by lazy {
        client.newBuilder()
            .addInterceptor(interceptor)
            .build()
    }

    suspend fun getSeriesListItem(track: Track): Pair<MUListItem, MURating?> {
        val listItem = withContext(Dispatchers.IO) {
            with(json) {
                authClient.newCall(GET("$BASE_URL/v1/lists/series/${track.remote_id}"))
                    .awaitSuccess()
                    .parseAs<MUListItem>()
            }
        }

        val rating = getSeriesRating(track)

        return listItem to rating
    }

    suspend fun getList(): List<TrackerListEntry> = withContext(Dispatchers.IO) {
        val lists = with(json) {
            authClient.newCall(GET("$BASE_URL/v1/lists"))
                .awaitSuccess()
                .parseAs<List<MUUserList>>()
        }
        lists.flatMap { list ->
            val status = when (list.type) {
                "read" -> ReadingStatus.Reading
                "wish" -> ReadingStatus.Planned
                "complete" -> ReadingStatus.Completed
                // Those the user stopped reading, as the ones they may go on with are on hold
                "unfinished" -> ReadingStatus.Dropped
                "hold" -> ReadingStatus.Paused
                else -> return@flatMap emptyList()
            }
            getListItems(list.id).mapNotNull { (item, metadata) ->
                TrackerListEntry(
                    remoteId = item.series?.id ?: return@mapNotNull null,
                    status = status,
                    score = metadata?.userRating?.takeIf { it > 0 },
                    chaptersRead = item.status?.chapter?.toLong() ?: 0,
                )
            }
        }
    }

    private suspend fun getListItems(listId: Long): List<MUUserListPage.Result> {
        val items = mutableListOf<MUUserListPage.Result>()
        var pageNumber = 1
        do {
            val body = buildJsonObject {
                put("page", pageNumber++)
                put("perpage", LIST_PAGE_SIZE)
            }
            val page = with(json) {
                authClient.newCall(
                    POST(
                        url = "$BASE_URL/v1/lists/$listId/search",
                        body = body.toString().toRequestBody(CONTENT_TYPE),
                    ),
                )
                    .awaitSuccess()
                    .parseAs<MUUserListPage>()
            }
            items += page.results
            // It asks apps to space out their requests
            delay(1.seconds)
        } while (items.size < page.totalHits && page.results.isNotEmpty())
        return items
    }

    suspend fun addSeriesToList(track: Track, hasReadChapters: Boolean) {
        val status = if (hasReadChapters) READING_LIST else WISH_LIST
        val body = buildJsonArray {
            addJsonObject {
                putJsonObject("series") {
                    put("id", track.remote_id)
                }
                put("list_id", status)
            }
        }
        authClient.newCall(
            POST(
                url = "$BASE_URL/v1/lists/series",
                body = body.toString().toRequestBody(CONTENT_TYPE),
            ),
        )
            .awaitSuccess()
            .use {
                if (it.code == 200) {
                    track.status = status
                    track.last_chapter_read = if (hasReadChapters) 1.0 else 0.0
                }
            }
    }

    suspend fun updateSeriesListItem(track: Track) {
        val body = buildJsonArray {
            addJsonObject {
                putJsonObject("series") {
                    put("id", track.remote_id)
                }
                put("list_id", track.status)
                putJsonObject("status") {
                    put("volume", track.last_volume_read.toInt())
                    put("chapter", track.last_chapter_read.toInt())
                }
            }
        }
        authClient.newCall(
            POST(
                url = "$BASE_URL/v1/lists/series/update",
                body = body.toString().toRequestBody(CONTENT_TYPE),
            ),
        )
            .awaitSuccess().close()

        updateSeriesRating(track)
    }

    suspend fun deleteSeriesFromList(track: DomainTrack) {
        val body = buildJsonArray {
            add(track.remoteId)
        }
        authClient.newCall(
            POST(
                url = "$BASE_URL/v1/lists/series/delete",
                body = body.toString().toRequestBody(CONTENT_TYPE),
            ),
        )
            .awaitSuccess().close()
    }

    private suspend fun getSeriesRating(track: Track): MURating? {
        return try {
            withContext(Dispatchers.IO) {
                with(json) {
                    authClient.newCall(GET("$BASE_URL/v1/series/${track.remote_id}/rating"))
                        .awaitSuccess()
                        .parseAs<MURating>()
                }
            }
        } catch (e: HttpException) {
            if (e.code != 404) throw e
            null
        }
    }

    private suspend fun updateSeriesRating(track: Track) {
        if (track.score < 0.0) return
        if (track.score != 0.0) {
            val body = buildJsonObject {
                put("rating", track.score)
            }
            authClient.newCall(
                PUT(
                    url = "$BASE_URL/v1/series/${track.remote_id}/rating",
                    body = body.toString().toRequestBody(CONTENT_TYPE),
                ),
            )
                .awaitSuccess().close()
        } else {
            authClient.newCall(
                DELETE(url = "$BASE_URL/v1/series/${track.remote_id}/rating"),
            )
                .awaitSuccess().close()
        }
    }

    suspend fun search(query: String): List<MURecord> {
        val body = buildJsonObject {
            put("search", query)
            put(
                "filter_types",
                buildJsonArray {
                    add("drama cd")
                    add("novel")
                },
            )
        }

        return withContext(Dispatchers.IO) {
            with(json) {
                client.newCall(
                    POST(
                        url = "$BASE_URL/v1/series/search",
                        body = body.toString().toRequestBody(CONTENT_TYPE),
                    ),
                )
                    .awaitSuccess()
                    .parseAs<MUSearchResult>()
                    .results
                    .map { it.record }
            }
        }
    }

    suspend fun getSeriesDetails(id: Long): MURecord? {
        return withContext(Dispatchers.IO) {
            val url = "$BASE_URL/v1/series/$id"

            with(json) {
                val response = client.newCall(GET(url))
                    .await()

                if (response.code == 404) {
                    null
                } else {
                    response.parseAs<MURecord>()
                }
            }
        }
    }

    suspend fun authenticate(username: String, password: String): MUContext {
        val body = buildJsonObject {
            put("username", username)
            put("password", password)
        }
        return withContext(Dispatchers.IO) {
            with(json) {
                client.newCall(
                    PUT(
                        url = "$BASE_URL/v1/account/login",
                        body = body.toString().toRequestBody(CONTENT_TYPE),
                    ),
                )
                    .awaitSuccess()
                    .parseAs<MULoginResponse>()
                    .context
            }
        }
    }

    suspend fun getCurrentUser(): MUCurrentUser {
        return withContext(Dispatchers.IO) {
            with(json) {
                authClient.newCall(GET("$BASE_URL/v1/account/profile"))
                    .awaitSuccess()
                    .parseAs<MUCurrentUser>()
            }
        }
    }

    companion object {
        private const val BASE_URL = "https://api.mangaupdates.com"
        private const val LIST_PAGE_SIZE = 500

        private val CONTENT_TYPE = "application/json".toMediaType()
    }
}
