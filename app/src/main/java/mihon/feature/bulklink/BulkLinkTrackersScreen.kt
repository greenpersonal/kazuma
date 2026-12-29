package mihon.feature.bulklink

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import eu.kanade.domain.track.model.toDomainTrack
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.track.TrackerSearch
import eu.kanade.presentation.track.components.TrackLogoIcon
import eu.kanade.tachiyomi.data.track.Tracker
import eu.kanade.tachiyomi.data.track.model.TrackSearch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mihon.app.di.appGraph
import mihon.core.navigation.LocalNavigator
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.FlipToBack
import mihon.icons.materialsymbols.rounded.SelectAll
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource

private data class Match(val manga: LibraryManga, val result: TrackSearch? = null, val failed: Boolean = false)

@Composable
fun BulkLinkTrackersScreen() {
    val graph = LocalContext.current.appGraph
    val navigator = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val trackers = remember { graph.trackerManager.loggedInTrackers() }
    var tracker by remember { mutableStateOf(trackers.firstOrNull()) }
    var library by remember { mutableStateOf<List<LibraryManga>>(emptyList()) }
    var links by remember { mutableStateOf<Map<Long, List<tachiyomi.domain.track.model.Track>>>(emptyMap()) }
    var categories by remember { mutableStateOf<List<Pair<Long, String>>>(emptyList()) }
    var selectedCategories by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var approved by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showMatched by remember { mutableStateOf(false) }
    var matches by remember { mutableStateOf<List<Match>>(emptyList()) }
    var reviewing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var progress by remember { mutableStateOf(0) }
    var linked by remember { mutableStateOf(0) }
    var failed by remember { mutableStateOf(0) }
    var done by remember { mutableStateOf(false) }
    var searchFor by remember { mutableStateOf<Long?>(null) }
    var results by remember { mutableStateOf<List<TrackSearch>?>(null) }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    var searchFailed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        library = graph.getLibraryManga.await().distinctBy { it.id }.sortedBy { it.manga.title.lowercase() }
        links = graph.getTracksPerManga.await()
        val savedCategories = graph.getCategories.await().sortedBy { it.order }
        categories = savedCategories.map { it.id to it.name }.let {
            if (it.none { category -> category.first == 0L }) listOf(0L to "") + it else it
        }
        selectedCategories = categories.map { it.first }.toSet()
    }
    val eligible = library.filter { manga -> links[manga.id].orEmpty().none { it.trackerId == tracker?.id } }
    fun categoryIds(manga: LibraryManga) = manga.categories.ifEmpty { listOf(0L) }
    val chosenLibrary = eligible.filter { categoryIds(it).any { id -> id in selectedCategories } }
    fun matchAll(service: Tracker) {
        val chosen = chosenLibrary
        approved = emptySet()
        showMatched = false
        matches = chosen.map { Match(it) }
        reviewing = true
        scanning = true
        busy = true
        progress = 0
        done = false
        job = scope.launch {
            try {
                chosen.forEachIndexed { index, manga ->
                    val match = try {
                        val candidates = withContext(Dispatchers.IO) { service.search(manga.manga.title) }
                        val exact = candidates.distinctBy { it.remote_id }.filter {
                            it.title.trim().equals(manga.manga.title.trim(), ignoreCase = true)
                        }.singleOrNull()
                        Match(manga, exact)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        Match(manga, failed = true)
                    }
                    matches = matches.toMutableList().apply { this[index] = match }
                    if (match.result != null) approved = approved + manga.id
                    progress = index + 1
                    if (index < chosen.lastIndex) delay(2000)
                }
            } finally {
                scanning = false
                busy = false
            }
        }
    }
    fun linkAll(service: Tracker) {
        val chosen = matches.filter { it.result != null && it.manga.id in approved }
        busy = true
        progress = 0
        linked = 0
        failed = 0
        job = scope.launch {
            try {
                chosen.forEachIndexed { index, match ->
                    // Finish each remote bind and local save together before honoring cancellation.
                    withContext(NonCancellable + Dispatchers.IO) {
                        try {
                            val current = graph.getTracksPerManga.await()[match.manga.id].orEmpty()
                            if (current.none { it.trackerId == service.id }) {
                                val item = match.result!!
                                item.manga_id = match.manga.id
                                val bound = service.bind(item, false)
                                bound.manga_id = match.manga.id
                                graph.upsertTrack.await(bound.toDomainTrack(idRequired = false)!!)
                                check(
                                    graph.getTracksPerManga.await()[match.manga.id].orEmpty().any {
                                        it.trackerId == service.id
                                    },
                                )
                            }
                            withContext(Dispatchers.Main) { linked++ }
                        } catch (_: Exception) {
                            withContext(Dispatchers.Main) { failed++ }
                        }
                    }
                    progress = index + 1
                    if (index < chosen.lastIndex) delay(2000)
                }
                done = true
                links = graph.getTracksPerManga.await()
            } finally {
                busy = false
            }
        }
    }
    fun search(service: Tracker, term: String) {
        searchJob?.cancel()
        results = null
        searchFailed = false
        searchJob = scope.launch {
            try {
                results = withContext(Dispatchers.IO) { service.search(term).distinctBy { it.remote_id } }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                searchFailed = true
            }
        }
    }
    Scaffold(
        topBar = {
            AppBar(
                title = stringResource(MR.strings.bulk_link_trackers),
                navigateUp = navigator::pop,
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (!reviewing) {
                LazyColumn(Modifier.weight(1f)) {
                    item { Text(stringResource(MR.strings.pref_category_tracking), Modifier.padding(16.dp)) }
                    items(trackers, key = { "tracker-${it.id}" }) { service ->
                        val count = library.count { manga ->
                            links[manga.id].orEmpty().none { it.trackerId == service.id }
                        }
                        ListItem(
                            headlineContent = { Text(service.name) },
                            supportingContent = { Text(stringResource(MR.strings.bulk_link_count, count)) },
                            leadingContent = { TrackLogoIcon(service) },
                            trailingContent = {
                                RadioButton(selected = tracker == service, onClick = null)
                            },
                            modifier = Modifier.fillMaxWidth().clickable { tracker = service },
                        )
                        HorizontalDivider()
                    }
                    item {
                        ListItem(
                            headlineContent = { Text(stringResource(MR.strings.categories)) },
                            trailingContent = {
                                Checkbox(
                                    checked = categories.isNotEmpty() && selectedCategories.size == categories.size,
                                    onCheckedChange = { checked ->
                                        selectedCategories =
                                            if (checked) categories.map { it.first }.toSet() else emptySet()
                                    },
                                )
                            },
                            modifier = Modifier.clickable {
                                selectedCategories = if (selectedCategories.size == categories.size) {
                                    emptySet()
                                } else {
                                    categories.map { it.first }.toSet()
                                }
                            },
                        )
                    }
                    items(categories, key = { "category-${it.first}" }) { (id, name) ->
                        val count = eligible.count { id in categoryIds(it) }
                        ListItem(
                            headlineContent = {
                                Text(
                                    if (id == 0L &&
                                        name.isEmpty()
                                    ) {
                                        stringResource(MR.strings.bulk_link_uncategorized)
                                    } else {
                                        name
                                    },
                                )
                            },
                            supportingContent = { Text(stringResource(MR.strings.bulk_link_count, count)) },
                            trailingContent = {
                                Checkbox(
                                    checked = id in selectedCategories,
                                    onCheckedChange = { checked ->
                                        selectedCategories =
                                            if (checked) selectedCategories + id else selectedCategories - id
                                    },
                                )
                            },
                            modifier = Modifier.fillMaxWidth().clickable {
                                selectedCategories =
                                    if (id in selectedCategories) selectedCategories - id else selectedCategories + id
                            },
                        )
                        HorizontalDivider()
                    }
                }
                Button(
                    onClick = { tracker?.let(::matchAll) },
                    enabled = tracker != null && chosenLibrary.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                ) { Text(stringResource(MR.strings.bulk_link_scan)) }
            } else {
                if (busy) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text("$progress / ${matches.size}", Modifier.padding(16.dp))
                    TextButton(onClick = { job?.cancel() }) { Text(stringResource(MR.strings.action_cancel)) }
                }
                if (done) {
                    Text(
                        stringResource(MR.strings.bulk_link_complete) + " · $linked / ${linked + failed}",
                        Modifier.padding(16.dp),
                    )
                    Text(stringResource(MR.strings.bulk_link_failed) + ": $failed", Modifier.padding(16.dp))
                }
                val reviewedMatches = if (scanning) matches.take(progress) else matches
                val visibleMatches = reviewedMatches.filter { (it.result != null) == showMatched }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    TextButton(onClick = { showMatched = false }) {
                        Text(
                            stringResource(MR.strings.bulk_link_needs_review) +
                                " (${reviewedMatches.count { it.result == null }})",
                        )
                    }
                    TextButton(onClick = { showMatched = true }) {
                        Text(
                            stringResource(MR.strings.bulk_link_matched) +
                                " (${reviewedMatches.count { it.result != null }})",
                        )
                    }
                }
                HorizontalDivider()
                LazyColumn(Modifier.weight(1f)) {
                    items(visibleMatches, key = { it.manga.id }) { match ->
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = !done) {
                                searchFor = match.manga.id
                                results = null
                                searchFailed = false
                            }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                MangaCover.Book(
                                    data = match.manga.manga.asMangaCover(),
                                    modifier = Modifier.width(64.dp),
                                )
                                Text(match.manga.manga.title, style = MaterialTheme.typography.titleSmall)
                            }
                            Text("↔", Modifier.padding(8.dp))
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                MangaCover.Book(data = match.result?.cover_url, modifier = Modifier.width(64.dp))
                                Text(
                                    match.result?.title ?: stringResource(MR.strings.bulk_link_search),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Checkbox(
                                checked = match.manga.id in approved,
                                enabled = match.result != null && !done,
                                onCheckedChange = { checked ->
                                    approved = if (checked) approved + match.manga.id else approved - match.manga.id
                                },
                            )
                        }
                        HorizontalDivider()
                    }
                }
                if (!busy) {
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        TextButton(onClick = {
                            reviewing = false
                            done = false
                            approved = emptySet()
                            scope.launch { links = graph.getTracksPerManga.await() }
                        }) { Text(stringResource(MR.strings.action_cancel)) }
                        if (!done) {
                            Button(
                                onClick = { tracker?.let(::linkAll) },
                                enabled = approved.isNotEmpty(),
                            ) { Text(stringResource(MR.strings.bulk_link_link)) }
                        }
                    }
                }
            }
        }
    }
    val searchId = searchFor
    if (searchId != null) {
        val match = matches.find { it.manga.id == searchId } ?: return
        val field = rememberTextFieldState(match.manga.manga.title)
        var chosen by remember(searchId) { mutableStateOf(match.result) }
        LaunchedEffect(searchId) {
            tracker?.let { search(it, field.text.toString()) }
        }
        ModalBottomSheet(
            onDismissRequest = {
                searchJob?.cancel()
                searchFor = null
            },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            modifier = Modifier.fillMaxHeight(0.95f),
            dragHandle = null,
        ) {
            TrackerSearch(
                state = field,
                onDispatchQuery = { tracker?.let { search(it, field.text.toString()) } },
                queryResult = if (searchFailed) Result.failure(Exception()) else results?.let { Result.success(it) },
                selected = chosen,
                onSelectedChange = { chosen = it },
                onConfirmSelection = { private ->
                    val result = chosen ?: return@TrackerSearch
                    result.private = private
                    matches = matches.map { if (it.manga.id == searchId) it.copy(result = result) else it }
                    approved = approved + searchId
                    showMatched = true
                    searchJob?.cancel()
                    searchFor = null
                },
                onDismissRequest = {
                    searchJob?.cancel()
                    searchFor = null
                },
                supportsPrivateTracking = tracker?.supportsPrivateTracking == true,
            )
        }
    }
}
