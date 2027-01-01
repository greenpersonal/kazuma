package eu.kanade.tachiyomi.data.track.anilist

import android.net.Uri
import androidx.core.net.toUri
import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.Optional
import com.apollographql.apollo.network.okHttpClient
import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.track.anilist.dto.ALUser
import eu.kanade.tachiyomi.data.track.model.TrackSearch
import eu.kanade.tachiyomi.network.dataOrElse
import eu.kanade.tachiyomi.network.interceptor.rateLimit
import kotlinx.coroutines.Dispatchers
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.number
import mihon.domain.discover.model.OwnSeriesReview
import mihon.domain.discover.model.ReadingStatus
import mihon.domain.discover.model.TrackerListEntry
import mihon.graphql.anilist.AniListAddMangaMutation
import mihon.graphql.anilist.AniListDeleteMangaMutation
import mihon.graphql.anilist.AniListGetCurrentUserQuery
import mihon.graphql.anilist.AniListGetLibMangaQuery
import mihon.graphql.anilist.AniListGetListQuery
import mihon.graphql.anilist.AniListGetMangaDetailsQuery
import mihon.graphql.anilist.AniListGetOwnReviewQuery
import mihon.graphql.anilist.AniListSaveReviewMutation
import mihon.graphql.anilist.AniListSearchMangaQuery
import mihon.graphql.anilist.AniListUpdateMangaMutation
import mihon.graphql.anilist.type.FuzzyDateInput
import mihon.graphql.anilist.type.MediaFormat
import mihon.graphql.anilist.type.MediaListStatus
import okhttp3.OkHttpClient
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.track.model.TrackDate
import kotlin.time.Duration.Companion.minutes
import tachiyomi.domain.track.model.Track as DomainTrack

class AnilistApi(
    val trackerId: Long,
    val client: OkHttpClient,
    interceptor: AnilistInterceptor,
) {

    private val authClient = client.newBuilder()
        .addInterceptor(interceptor)
        .rateLimit(permits = 25, period = 1.minutes)
        .build()

    private val graphQlClient by lazy {
        ApolloClient.Builder()
            .serverUrl("https://graphql.anilist.co")
            .okHttpClient(authClient)
            .dispatcher(Dispatchers.IO)
            // required to log the error body in dataOrElse, which also properly closes it
            .httpExposeErrorBody(true)
            .build()
    }

    suspend fun getOwnReview(mediaId: Int, userId: Int): OwnSeriesReview? {
        val response = graphQlClient.query(AniListGetOwnReviewQuery(mediaId, userId)).execute()
        val page = response.data?.Page?.takeUnless { response.hasErrors() }
            ?: throw IllegalStateException("Could not load AniList review")
        return page.reviews.orEmpty().filterNotNull().firstOrNull()?.let {
            OwnSeriesReview(it.id, it.summary.orEmpty(), it.body.orEmpty(), it.score ?: 0, it.private == true)
        }
    }

    suspend fun saveReview(mediaId: Int, review: OwnSeriesReview): Int {
        val response = graphQlClient.mutation(
            AniListSaveReviewMutation(
                id = Optional.presentIfNotNull(review.id),
                mediaId = mediaId,
                summary = review.summary,
                body = review.body,
                score = review.score,
                private = review.isPrivate,
            ),
        ).execute()
        return response.data?.SaveReview?.id?.takeUnless { response.hasErrors() }
            ?: throw IllegalStateException("Could not save AniList review")
    }

    suspend fun addLibManga(track: Track): Track {
        return graphQlClient
            .mutation(
                AniListAddMangaMutation(
                    manga_id = track.remote_id.toInt(),
                    progressVolumes = track.last_volume_read.toInt(),
                    progress = track.last_chapter_read.toInt(),
                    status = track.toApiStatus(),
                    private = track.private,
                ),
            )
            .execute()
            .dataOrElse(
                errorLog = "AniList: Failed to add manga",
                default = { null },
            ) {
                it.SaveMediaListEntry?.id?.let { libraryId ->
                    track.library_id = libraryId.toLong()
                    track
                }
            }
            ?: throw Exception("Failed to add manga")
    }

    suspend fun updateLibManga(track: Track): Track {
        val libraryId = track.library_id
        requireNotNull(libraryId) { "AniList cannot update track with null library_id" }

        return graphQlClient
            .mutation(
                AniListUpdateMangaMutation(
                    library_id = libraryId.toInt(),
                    progressVolumes = track.last_volume_read.toInt(),
                    progress = track.last_chapter_read.toInt(),
                    status = track.toApiStatus(),
                    private = track.private,
                    score = track.score.toInt(),
                    startedAt = createFuzzyDate(track.started_reading_date),
                    completedAt = createFuzzyDate(track.finished_reading_date),
                ),
            )
            .execute()
            .dataOrElse(
                errorLog = "AniList: Failed to update manga",
                default = { null },
            ) {
                it.SaveMediaListEntry?.id?.let { remoteLibraryId ->
                    track.library_id = remoteLibraryId.toLong()
                    track
                }
            }
            ?: throw Exception("Failed to update manga")
    }

    suspend fun deleteLibManga(track: DomainTrack) {
        val libraryId = track.libraryId
        requireNotNull(libraryId) { "AniList cannot delete track with null library_id" }

        val deletion = graphQlClient
            .mutation(
                AniListDeleteMangaMutation(library_id = libraryId.toInt()),
            )
            .execute()
            .dataOrElse(
                errorLog = "AniList: Failed to delete manga",
                default = { null },
            ) {
                it.DeleteMediaListEntry?.deleted?.let { deleted ->
                    if (deleted) {
                        logcat { "AniList: Deleted manga ${track.libraryId} successfully" }
                    }
                }
            }
        if (deletion == null) throw Exception("Failed to delete manga")
    }

    suspend fun search(search: String): List<TrackSearch> {
        return graphQlClient
            .query(
                AniListSearchMangaQuery(search = search),
            )
            .execute()
            .dataOrElse(
                errorLog = "AniList: Search failed",
                default = { emptyList() },
            ) {
                it.Page?.media
                    ?.mapNotNull { alManga -> alManga?.toTrackSearch(trackerId) }
                    ?: emptyList()
            }
    }

    suspend fun findLibManga(track: Track, userId: Int): Track? {
        return graphQlClient
            .query(
                AniListGetLibMangaQuery(
                    user_id = userId,
                    manga_id = track.remote_id.toInt(),
                ),
            )
            .execute()
            .dataOrElse(
                errorLog = "AniList: Failed to find manga in library",
                default = { null },
            ) {
                it.Page?.mediaList
                    ?.firstOrNull()
                    ?.toTrack(trackerId)
            }
    }

    suspend fun getList(userId: Int): List<TrackerListEntry> {
        val entries = HashMap<Long, TrackerListEntry>()
        var chunk = 1
        do {
            val collection = graphQlClient
                .query(AniListGetListQuery(user_id = userId, chunk = chunk))
                .execute()
                .dataOrElse(
                    errorLog = "AniList: Failed to get list",
                    default = { null },
                ) {
                    it.MediaListCollection
                }
                ?: throw Exception("Failed to get the AniList list")
            // Those on custom lists come up more than once
            collection.lists.orEmpty()
                .flatMap { it?.entries.orEmpty() }
                .filterNotNull()
                .filter { it.media?.format != MediaFormat.NOVEL }
                .forEach { entry -> entry.toListEntry()?.let { entries[it.remoteId] = it } }
            chunk++
        } while (collection.hasNextChunk == true)
        return entries.values.toList()
    }

    private fun AniListGetListQuery.Entry.toListEntry(): TrackerListEntry? {
        return TrackerListEntry(
            remoteId = mediaId.toLong(),
            status = when (status) {
                MediaListStatus.CURRENT, MediaListStatus.REPEATING -> ReadingStatus.Reading
                MediaListStatus.COMPLETED -> ReadingStatus.Completed
                MediaListStatus.PAUSED -> ReadingStatus.Paused
                MediaListStatus.DROPPED -> ReadingStatus.Dropped
                MediaListStatus.PLANNING -> ReadingStatus.Planned
                else -> return null
            },
            score = scoreRaw?.takeIf { it > 0 }?.div(10),
            isReread = status == MediaListStatus.REPEATING || (repeat ?: 0) > 0,
            chaptersRead = progress?.toLong() ?: 0,
        )
    }

    suspend fun getCurrentUser(): ALUser {
        return graphQlClient
            .query(AniListGetCurrentUserQuery())
            .execute()
            .dataOrElse(
                errorLog = "AniList: Failed to get current user",
                default = { null },
            ) {
                it.Viewer?.toALUser()
            }
            ?: throw Exception("Failed to get AniList user data")
    }

    suspend fun getMangaDetails(id: Int): TrackSearch? {
        return graphQlClient
            .query(
                AniListGetMangaDetailsQuery(manga_id = id),
            )
            .execute()
            .dataOrElse(
                errorLog = "AniList: Failed to get manga details",
                default = { null },
            ) {
                it.Page?.media
                    ?.firstOrNull()
                    ?.toTrackSearch(trackerId)
            }
    }

    private fun createFuzzyDate(trackDate: TrackDate?): FuzzyDateInput {
        // all absent/null
        val date = trackDate?.toLocalDate(TimeZoneContext.System.currentTimeZone()) ?: return FuzzyDateInput()

        return FuzzyDateInput(
            year = Optional.present(date.year),
            month = Optional.present(date.month.number),
            day = Optional.present(date.day),
        )
    }

    companion object {
        private const val CLIENT_ID = "16329"

        fun authUrl(): Uri = "https://anilist.co/api/v2/oauth/authorize".toUri().buildUpon()
            .appendQueryParameter("client_id", CLIENT_ID)
            .appendQueryParameter("response_type", "token")
            .build()
    }
}
