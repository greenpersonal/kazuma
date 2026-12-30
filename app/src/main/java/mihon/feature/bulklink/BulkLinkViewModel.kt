package mihon.feature.bulklink

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import eu.kanade.domain.track.interactor.AddTracks
import eu.kanade.domain.track.model.toDbTrack
import eu.kanade.domain.track.model.toDomainTrack
import eu.kanade.tachiyomi.data.track.EnhancedTracker
import eu.kanade.tachiyomi.data.track.TrackerManager
import eu.kanade.tachiyomi.data.track.model.TrackSearch
import eu.kanade.tachiyomi.network.HttpException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.track.interactor.GetTracks
import tachiyomi.domain.track.interactor.GetTracksPerManga
import tachiyomi.domain.track.model.Track

internal enum class Outcome { Pending, Miss, Error, Found, Linked, Failed, Conflict }

internal data class Match(
    val manga: LibraryManga,
    val result: TrackSearch? = null,
    val outcome: Outcome = Outcome.Pending,
    val approved: Boolean = false,
    val private: Boolean = false,
)

internal fun List<Match>.linkPlan(): List<Track> {
    val selected = filter { it.approved && it.outcome == Outcome.Found }
    if (selected.distinctBy { it.result?.remote_id }.size != selected.size) return emptyList()
    return selected.map {
        requireNotNull(it.result?.toDomainTrack(idRequired = false)).copy(mangaId = it.manga.id, private = it.private)
    }
}

internal enum class Selection { All, Clear, Invert }

internal fun List<Match>.selectMatches(visible: List<Match>, action: Selection): List<Match> {
    val ids = visible.mapTo(mutableSetOf()) { it.manga.id }
    return map { row ->
        if (row.manga.id !in ids || row.outcome != Outcome.Found || row.result == null) {
            row
        } else {
            row.copy(
                approved = when (action) {
                    Selection.All -> true
                    Selection.Clear -> false
                    Selection.Invert -> !row.approved
                },
            )
        }
    }
}

internal fun List<Match>.resultsFor(submitted: Set<Long>) = filter { it.manga.id in submitted }
    .sortedBy {
        when (it.outcome) {
            Outcome.Failed -> 0
            Outcome.Linked -> 2
            else -> 1
        }
    }

internal enum class Phase { Setup, Scan, Review, Link, Done }

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
internal class BulkLinkViewModel(
    manager: TrackerManager,
    libraryManga: GetLibraryManga,
    categoriesQuery: GetCategories,
    private val allTracks: GetTracksPerManga,
    private val tracks: GetTracks,
    private val addTracks: AddTracks,
) : ViewModel() {
    val trackers = manager.loggedInTrackers().filterNot { it is EnhancedTracker }
    var tracker by mutableStateOf(trackers.firstOrNull())
    var library by mutableStateOf(emptyList<LibraryManga>())
    var links by mutableStateOf(emptyMap<Long, List<Track>>())
    var categories by mutableStateOf(emptyList<Pair<Long, String>>())
    var selected by mutableStateOf(emptySet<Long>())
    var rows by mutableStateOf(emptyList<Match>())
    var phase by mutableStateOf(Phase.Setup)
    var progress by mutableIntStateOf(0)
    var total by mutableIntStateOf(0)
    var stopping by mutableStateOf(false)
    var blocked by mutableStateOf<Int?>(null)
    var loadFailed by mutableStateOf(false)
    var submitted by mutableStateOf(emptySet<Long>())
        private set
    var searchId by mutableStateOf<Long?>(null)
    var results by mutableStateOf<Result<List<TrackSearch>>?>(null)
    private var job: Job? = null
    private var query: Job? = null
    private val gate = Mutex()
    private val nextRequests = mutableMapOf<Long, Long>()

    init {
        viewModelScope.launch {
            try {
                library = libraryManga.await().distinctBy { it.id }.sortedBy { it.manga.title.lowercase() }
                links = allTracks.await()
                categories = (categoriesQuery.await().sortedBy { it.order }.map { it.id to it.name } + (0L to ""))
                    .distinctBy { it.first }.sortedBy { it.first != 0L }
                selected = categories.map { it.first }.toSet()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                loadFailed = true
            }
        }
    }

    private suspend fun <T> request(block: suspend () -> T): T = gate.withLock {
        val trackerId = requireNotNull(tracker).id
        val next = nextRequests[trackerId] ?: 0L
        delay((next - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L))
        var pause = 2500L
        try {
            withContext(Dispatchers.IO) { block() }
        } catch (e: HttpException) {
            if (e.code == 429) pause = maxOf(pause, (e.retryAfterSeconds ?: 60L).coerceIn(1, 86400) * 1000)
            if (e.code in listOf(401, 403, 429)) blocked = e.code
            throw e
        } finally {
            nextRequests[trackerId] = android.os.SystemClock.elapsedRealtime() + pause
        }
    }

    fun scan(chosen: List<LibraryManga>, private: Boolean) {
        val service = tracker ?: return
        if (phase != Phase.Setup || chosen.isEmpty()) return
        rows = chosen.map { Match(it, private = private) }
        submitted = emptySet()
        phase = Phase.Scan
        blocked = null
        total = rows.size
        progress = 0
        job = viewModelScope.launch {
            try {
                for (manga in chosen) {
                    if (blocked != null) break
                    val hit = try {
                        request { service.search(manga.manga.title) }.distinctBy { it.remote_id }.singleOrNull {
                            it.title.trim().equals(manga.manga.title.trim(), ignoreCase = true)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        change(manga.id) { it.copy(outcome = Outcome.Error) }
                        progress++
                        continue
                    }
                    val outcome = if (hit == null) Outcome.Miss else Outcome.Found
                    change(manga.id) { it.copy(result = hit, outcome = outcome) }
                    progress++
                }
            } finally {
                phase = Phase.Review
            }
        }
    }

    fun select(visible: List<Match>, action: Selection) {
        if (phase != Phase.Review) return
        rows = rows.selectMatches(visible, action)
    }

    fun change(id: Long, transform: (Match) -> Match) {
        rows = rows.map { if (it.manga.id == id) transform(it) else it }
    }

    fun search(term: String) {
        val service = tracker ?: return
        query?.cancel()
        results = null
        query = viewModelScope.launch {
            try {
                val found = request { service.search(term) }
                blocked = null
                results = Result.success(found.distinctBy { it.remote_id })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                results = Result.failure(e)
            }
        }
    }

    fun closeSearch() {
        query?.cancel()
        searchId = null
        results = null
    }

    fun stop() {
        if (phase == Phase.Scan) job?.cancel()
        if (phase == Phase.Link) stopping = true
    }

    fun discard() {
        if (phase == Phase.Link || phase == Phase.Scan) return
        rows = emptyList()
        phase = Phase.Setup
        blocked = null
    }

    fun link() {
        val service = tracker ?: return
        if (phase != Phase.Review) return
        val plan = rows.linkPlan()
        if (plan.isEmpty()) return
        total = plan.size
        progress = 0
        phase = Phase.Link
        blocked = null
        stopping = false
        submitted = plan.mapTo(mutableSetOf()) { it.mangaId }
        job = viewModelScope.launch {
            for (target in plan) {
                if (stopping || blocked != null) break
                val outcome = try {
                    request {
                        if (stopping) return@request Outcome.Found
                        check(service.isLoggedIn)
                        val current = tracks.requireTracks(target.mangaId).find { it.trackerId == service.id }
                        if (current != null) {
                            Outcome.Conflict
                        } else {
                            val item = target.toDbTrack().apply { id = null }
                            addTracks.bind(service, item, target.mangaId)
                            check(
                                tracks.requireTracks(target.mangaId).any {
                                    it.trackerId == service.id && it.remoteId == target.remoteId
                                },
                            )
                            Outcome.Linked
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    Outcome.Failed
                }
                if (outcome == Outcome.Found) break
                change(target.mangaId) { it.copy(outcome = outcome, approved = false) }
                progress++
            }
            try {
                links = allTracks.await()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                loadFailed = true
            }
            phase = Phase.Done
            stopping = false
        }
    }
}
