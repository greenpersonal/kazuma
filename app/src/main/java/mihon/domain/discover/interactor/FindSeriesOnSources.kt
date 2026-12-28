package mihon.domain.discover.interactor

import com.aallam.similarity.NormalizedLevenshtein
import dev.zacsweers.metro.Inject
import eu.kanade.domain.manga.model.toSManga
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.source.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import logcat.LogPriority
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.service.TitleMatcher
import mihon.domain.manga.model.toDomainManga
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.model.legacyLang
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.source.local.isLocal
import kotlin.time.Duration.Companion.seconds

/**
 * Searches the reader's sources for a series in the catalogue, and gives what each source found as it answers.
 */
@Inject
class FindSeriesOnSources(
    private val sourceManager: SourceManager,
    private val sourcePreferences: SourcePreferences,
) {
    private val levenshtein = NormalizedLevenshtein()

    /**
     * Searches for the titles of [series] on the pinned sources, or on all of them when none is pinned.
     */
    fun byTitles(series: CatalogueSeries): Flow<List<SourceMatch>> = searchEach(pinnedOnly = true) { source ->
        val queries = (listOf(series.title) + series.altTitles.take(MAX_ALT_TITLES))
            .distinctBy(TitleMatcher::normalize)

        val found = LinkedHashMap<String, Manga>()
        for (query in queries) {
            val results = search(source, query)
            results.forEach { found.putIfAbsent(it.url, it) }
            if (results.any { TitleMatcher.hasTitle(series, it.title) }) break
        }
        found.values
            .map { SourceMatch(it, source, similarity(series, it.title)) }
            .filter { it.similarity >= MIN_SIMILARITY }
            .sortedByDescending { it.similarity }
            .take(MAX_MATCHES_PER_SOURCE)
            .map { confirm(series, it) }
    }

    /** Searches for what the reader typed on every source. */
    fun byQuery(query: String): Flow<List<SourceMatch>> = searchEach(pinnedOnly = false) { source ->
        search(source, query)
            .take(MAX_MATCHES_PER_SOURCE)
            .map { SourceMatch(it, source, levenshtein.similarity(query.lowercase(), it.title.lowercase())) }
    }

    private fun searchEach(
        pinnedOnly: Boolean,
        search: suspend (Source) -> List<SourceMatch>,
    ): Flow<List<SourceMatch>> = channelFlow {
        val semaphore = Semaphore(5)
        getSources(pinnedOnly).forEach { source ->
            launch {
                val matches = semaphore.withPermit {
                    try {
                        withTimeout(SOURCE_TIMEOUT) { search(source) }
                    } catch (e: TimeoutCancellationException) {
                        logcat(LogPriority.WARN, e) { "${source.name} took too long to search" }
                        emptyList()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        // Extensions can also fail with errors, such as for a method they were built without
                        logcat(LogPriority.WARN, e) { "Failed to search ${source.name}" }
                        emptyList()
                    }
                }
                send(matches)
            }
        }
    }
        .flowOn(Dispatchers.IO)

    private suspend fun getSources(pinnedOnly: Boolean): List<Source> {
        val languages = sourcePreferences.enabledLanguages.get()
        val disabled = sourcePreferences.disabledSources.get()
        val pinned = sourcePreferences.pinnedSources.get()
        val enabled = sourceManager.getAll()
            .filter { (it.legacyLang in languages || it.isLocal()) && "${it.id}" !in disabled }
        return enabled.filter { pinnedOnly && "${it.id}" in pinned }.ifEmpty { enabled }
    }

    private suspend fun search(source: Source, query: String): List<Manga> {
        return source.getSearchManga(1, query, source.getFilterList()).mangas.map { it.toDomainManga(source.id) }
    }

    /** Search results rarely name the author, so it's compared with the one on the manga's own page. */
    private suspend fun confirm(series: CatalogueSeries, match: SourceMatch): SourceMatch {
        if (!TitleMatcher.hasTitle(series, match.manga.title)) return match
        return try {
            match.copy(isCertain = isSameAuthor(series, match))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logcat(LogPriority.WARN, e) { "Failed to open a match on ${match.source.name}" }
            match
        }
    }

    private suspend fun isSameAuthor(series: CatalogueSeries, match: SourceMatch): Boolean {
        val update = match.source.getMangaUpdate(
            manga = match.manga.toSManga(),
            chapters = emptyList(),
            fetchDetails = true,
            fetchChapters = true,
        )
        val details = update.manga()
        val names = listOfNotNull(details.author, details.artist).joinToString().ifBlank { match.manga.author }
        // A page without chapters is no use even when it's the right one
        return TitleMatcher.hasAuthor(series, names) == true && update.chapters().isNotEmpty()
    }

    private fun similarity(series: CatalogueSeries, title: String): Double {
        val normalized = TitleMatcher.normalize(title)
        return (series.altTitles + series.title).maxOf {
            levenshtein.similarity(TitleMatcher.normalize(it), normalized)
        }
    }

    companion object {
        private const val MAX_ALT_TITLES = 3
        private const val MAX_MATCHES_PER_SOURCE = 3
        private const val MIN_SIMILARITY = 0.6
        private val SOURCE_TIMEOUT = 30.seconds
    }
}

/**
 * @property isCertain whether the title and author are those of the series, and it has chapters to read
 */
data class SourceMatch(
    val manga: Manga,
    val source: Source,
    val similarity: Double,
    val isCertain: Boolean = false,
)
