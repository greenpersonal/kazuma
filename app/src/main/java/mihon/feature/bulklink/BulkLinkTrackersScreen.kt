package mihon.feature.bulklink

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.track.TrackerSearch
import eu.kanade.presentation.track.components.TrackLogoIcon
import kotlinx.coroutines.launch
import mihon.core.navigation.LocalNavigator
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Block
import mihon.icons.materialsymbols.rounded.Check
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.Delete
import mihon.icons.materialsymbols.rounded.Edit
import mihon.icons.materialsymbols.rounded.Error
import mihon.icons.materialsymbols.rounded.FlipToBack
import mihon.icons.materialsymbols.rounded.Schedule
import mihon.icons.materialsymbols.rounded.Search
import mihon.icons.materialsymbols.rounded.Sync
import mihon.icons.materialsymbols.roundedfilled.CheckCircle
import mihon.icons.materialsymbols.roundedfilled.VisibilityOff
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun BulkLinkTrackersScreen() {
    val model = metroViewModel<BulkLinkViewModel>()
    val navigator = LocalNavigator.current
    val setup = model.phase == Phase.Setup
    var discard by rememberSaveable { mutableStateOf(false) }
    fun back() {
        when (model.phase) {
            Phase.Setup -> navigator.pop()
            Phase.Link, Phase.Scan -> model.stop()
            Phase.Review -> discard = true
            Phase.Done -> model.discard()
        }
    }
    BackHandler(enabled = !setup) { back() }
    if (discard) {
        AlertDialog(
            onDismissRequest = { discard = false },
            title = { Text(stringResource(MR.strings.bulk_discard_question)) },
            confirmButton = {
                Button(onClick = {
                    discard = false
                    model.discard()
                }) { ActionLabel(MaterialSymbols.Rounded.Delete, stringResource(MR.strings.bulk_discard)) }
            },
            dismissButton = {
                TextButton(onClick = { discard = false }) { Text(stringResource(MR.strings.action_cancel)) }
            },
        )
    }
    val title = when (model.phase) {
        Phase.Setup -> MR.strings.bulk_link_trackers
        Phase.Scan -> MR.strings.bulk_scan_title
        Phase.Review -> MR.strings.bulk_link_review
        Phase.Link -> MR.strings.bulk_link_title
        Phase.Done -> MR.strings.bulk_result_title
    }
    Scaffold(
        topBar = {
            AppBar(
                title = stringResource(title),
                navigateUp = { back() },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when (model.phase) {
                Phase.Setup -> Setup(model, onBack = { navigator.pop() })
                Phase.Scan, Phase.Review -> Review(model, onDiscard = { discard = true })
                Phase.Link, Phase.Done -> Results(model)
            }
        }
    }
    val row = model.rows.find { it.manga.id == model.searchId } ?: return
    Dialog(
        onDismissRequest = model::closeSearch,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val field = rememberTextFieldState(row.manga.manga.title)
        var chosen by remember(row.manga.id) { mutableStateOf(row.result) }
        Surface(Modifier.fillMaxSize()) {
            TrackerSearch(
                state = field,
                onDispatchQuery = {
                    chosen = null
                    model.search(field.text.toString())
                },
                queryResult = model.results,
                selected = chosen,
                onSelectedChange = { chosen = it },
                onConfirmSelection = { private ->
                    val result = chosen ?: return@TrackerSearch
                    model.change(row.manga.id) {
                        it.copy(result = result, outcome = Outcome.Found, approved = true, private = private)
                    }
                    model.closeSearch()
                },
                onDismissRequest = model::closeSearch,
                supportsPrivateTracking = model.tracker?.supportsPrivateTracking == true,
                reviewOnly = true,
                initiallyPrivate = row.private,
            )
        }
    }
}

private fun LibraryManga.categoryIds() = categories.ifEmpty { listOf(0L) }

@Composable
private fun ColumnScope.Setup(model: BulkLinkViewModel, onBack: () -> Unit) {
    val service = model.tracker
    if (service == null || model.loadFailed) {
        Text(
            stringResource(if (service == null) MR.strings.bulk_link_no_trackers else MR.strings.unknown_error),
            Modifier.padding(16.dp),
        )
        TextButton(onClick = onBack) { Text(stringResource(MR.strings.bulk_login)) }
        return
    }
    var private by rememberSaveable(service.id) { mutableStateOf(false) }
    val eligible = remember(model.library, model.links) {
        model.trackers.associateWith { tracker ->
            model.library.filter { title -> model.links[title.id].orEmpty().none { it.trackerId == tracker.id } }
        }
    }
    val available = eligible.getValue(service)
    val counts = remember(available) { available.flatMap { it.categoryIds() }.groupingBy { it }.eachCount() }
    val chosen = remember(available, model.selected) {
        available.filter { manga -> manga.categoryIds().any { it in model.selected } }
    }
    LazyColumn(Modifier.weight(1f)) {
        item {
            Text(
                stringResource(MR.strings.bulk_trackers),
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(MR.strings.bulk_hint),
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(model.trackers, key = { "tracker-${it.id}" }) { tracker ->
            Row(
                Modifier.fillMaxWidth().selectable(service == tracker, role = Role.RadioButton, onClick = {
                    model.tracker = tracker
                }).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                TrackLogoIcon(tracker)
                Column(Modifier.weight(1f)) {
                    Text(tracker.name)
                    Text(
                        stringResource(MR.strings.bulk_link_count, eligible.getValue(tracker).size),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                RadioButton(selected = tracker == service, onClick = null)
            }
        }
        if (service.supportsPrivateTracking) {
            item {
                Row(
                    Modifier.fillMaxWidth().toggleable(private, role = Role.Switch) { private = it }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(MR.strings.bulk_private), Modifier.weight(1f))
                    Switch(private, onCheckedChange = null)
                }
            }
        }
        item {
            HorizontalDivider()
            val state = when (model.selected.size) {
                0 -> ToggleableState.Off
                model.categories.size -> ToggleableState.On
                else -> ToggleableState.Indeterminate
            }
            Row(
                Modifier.fillMaxWidth().triStateToggleable(state, role = Role.Checkbox) {
                    model.selected =
                        if (state == ToggleableState.On) emptySet() else model.categories.map { it.first }.toSet()
                }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(MR.strings.categories),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                TriStateCheckbox(state, onClick = null)
            }
        }
        items(model.categories, key = { "category-${it.first}" }) { (id, name) ->
            val checked = id in model.selected
            Row(
                Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) {
                    model.selected = if (it) model.selected + id else model.selected - id
                }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(name.ifBlank { stringResource(MR.strings.bulk_link_uncategorized) }, Modifier.weight(1f))
                Text((counts[id] ?: 0).toString(), Modifier.padding(end = 16.dp))
                Checkbox(checked, onCheckedChange = null)
            }
        }
    }
    Button(
        onClick = { model.scan(chosen, private) },
        enabled = chosen.isNotEmpty(),
        modifier = Modifier.fillMaxWidth().padding(16.dp),
    ) {
        ActionLabel(
            MaterialSymbols.Rounded.Search,
            if (chosen.size == 1) {
                stringResource(MR.strings.bulk_scan_one)
            } else {
                stringResource(MR.strings.bulk_scan, chosen.size)
            },
        )
    }
}

@Composable
private fun ActionLabel(icon: ImageVector, label: String) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(8.dp))
    Text(label)
}

@Composable
private fun ColumnScope.Review(model: BulkLinkViewModel, onDiscard: () -> Unit) {
    val rows = model.rows
    val service = model.tracker ?: return
    val scanning = model.phase == Phase.Scan
    val approved = rows.filter { it.approved }
    val duplicates = rows.mapNotNull { it.result?.remote_id }.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
    val conflict = approved.distinctBy { it.result?.remote_id }.size != approved.size
    val review = rows.filter {
        it.outcome == Outcome.Miss || it.outcome == Outcome.Error ||
            (!scanning && it.outcome == Outcome.Pending)
    }
    val matched = rows.filter { it.result != null }
    val pages = listOf(rows, review, matched)
    val labels = listOf(MR.strings.bulk_all, MR.strings.bulk_review, MR.strings.bulk_link_matched)
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    var confirm by rememberSaveable { mutableStateOf(false) }
    val summary = when (model.blocked) {
        null -> stringResource(MR.strings.bulk_scanned, service.name, model.progress, rows.size)
        429 -> stringResource(MR.strings.bulk_paused)
        else -> stringResource(MR.strings.bulk_auth)
    }
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (scanning) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        Text(summary, style = MaterialTheme.typography.bodyMedium)
    }
    if (scanning) {
        LinearProgressIndicator(progress = { model.progress.toFloat() / rows.size }, modifier = Modifier.fillMaxWidth())
    } else {
        Spacer(Modifier.height(4.dp))
    }
    PrimaryTabRow(selectedTabIndex = pager.currentPage) {
        labels.forEachIndexed { index, label ->
            Tab(
                selected = index == pager.currentPage,
                onClick = { scope.launch { pager.animateScrollToPage(index) } },
                text = { Text("${stringResource(label)} (${pages[index].size})") },
            )
        }
    }
    HorizontalPager(
        state = pager,
        modifier = Modifier.weight(1f).fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) { index ->
        val visible = pages[index]
        Column(Modifier.fillMaxSize()) {
            if (index != 1) {
                val selectable = visible.filter { it.outcome == Outcome.Found }
                if (scanning || selectable.isNotEmpty()) {
                    SelectionBar(selectable, enabled = !scanning) { model.select(visible, it) }
                }
            }
            if (visible.isEmpty()) {
                Column(
                    Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(stringResource(if (index == 1) MR.strings.bulk_no_review else MR.strings.bulk_no_matches))
                    TextButton(onClick = { scope.launch { pager.animateScrollToPage(0) } }) {
                        Text(stringResource(MR.strings.bulk_all))
                    }
                }
            } else {
                LazyColumn {
                    item(key = "cover-order") {
                        Text(
                            stringResource(MR.strings.bulk_order, service.name),
                            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(visible, key = { it.manga.id }) { row ->
                        MatchRow(
                            row = row,
                            scanning = scanning,
                            active = scanning && rows.getOrNull(model.progress)?.manga?.id == row.manga.id,
                            duplicate = row.result?.remote_id in duplicates,
                            onEdit = {
                                model.searchId = row.manga.id
                                model.search(row.manga.manga.title)
                            },
                            onCheck = { value -> model.change(row.manga.id) { it.copy(approved = value) } },
                        )
                    }
                }
            }
        }
    }
    HorizontalDivider()
    Row(
        Modifier.fillMaxWidth().padding(12.dp).heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (scanning) {
            OutlinedButton(onClick = model::stop, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                ActionLabel(MaterialSymbols.Rounded.Close, stringResource(MR.strings.bulk_stop))
            }
        } else {
            TextButton(onClick = onDiscard) {
                ActionLabel(MaterialSymbols.Rounded.Delete, stringResource(MR.strings.bulk_discard))
            }
            Button(
                enabled = approved.isNotEmpty() && !conflict,
                onClick = { confirm = true },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
                val text = when {
                    conflict -> stringResource(MR.strings.bulk_duplicate)
                    approved.isEmpty() -> stringResource(MR.strings.bulk_choose)
                    approved.size == 1 -> stringResource(MR.strings.bulk_link_one)
                    else -> stringResource(MR.strings.bulk_link_selected, approved.size)
                }
                ActionLabel(MaterialSymbols.Rounded.Check, text)
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(MR.strings.bulk_confirm)) },
            text = {
                LazyColumn {
                    item {
                        val count = approved.count { it.private }
                        Text(stringResource(MR.strings.bulk_summary, approved.size, service.name, count))
                    }
                    items(approved, key = { it.manga.id }) { row ->
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        PairDetails(row)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) {
                    ActionLabel(MaterialSymbols.Rounded.Close, stringResource(MR.strings.action_cancel))
                }
            },
            confirmButton = {
                Button(onClick = {
                    confirm = false
                    model.link()
                }) { ActionLabel(MaterialSymbols.Rounded.Sync, stringResource(MR.strings.bulk_link_link)) }
            },
        )
    }
}

@Composable
private fun SelectionBar(matches: List<Match>, enabled: Boolean, onSelect: (Selection) -> Unit) {
    val count = matches.count { it.approved }
    val state = when (count) {
        0 -> ToggleableState.Off
        matches.size -> ToggleableState.On
        else -> ToggleableState.Indeterminate
    }
    val clear = state == ToggleableState.On
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).heightIn(min = 48.dp).triStateToggleable(
                state,
                enabled = enabled,
                role = Role.Checkbox,
            ) {
                onSelect(if (clear) Selection.Clear else Selection.All)
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TriStateCheckbox(state, onClick = null, enabled = enabled)
            Text(
                stringResource(if (clear) MR.strings.bulk_clear else MR.strings.bulk_select_matches),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.5f),
                style = MaterialTheme.typography.labelLarge,
            )
        }
        TextButton(enabled = enabled, onClick = { onSelect(Selection.Invert) }) {
            ActionLabel(MaterialSymbols.Rounded.FlipToBack, stringResource(MR.strings.bulk_invert))
        }
    }
}

@Composable
private fun PairDetails(row: Match) {
    val local = row.manga.manga
    val hit = row.result
    Text(local.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (hit != null && !hit.title.trim().equals(local.title.trim(), ignoreCase = true)) {
        Text(hit.title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
    }
    val details = listOfNotNull(
        hit?.authors?.takeIf { it.isNotEmpty() }?.joinToString() ?: local.author,
        hit?.start_date?.take(4),
        hit?.publishing_type,
    ).filter(String::isNotBlank).joinToString(" · ")
    if (details.isNotEmpty()) {
        Text(
            details,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (row.private && hit != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(MaterialSymbols.RoundedFilled.VisibilityOff, null, Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(stringResource(MR.strings.bulk_private), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun MatchRow(
    row: Match,
    scanning: Boolean,
    active: Boolean,
    duplicate: Boolean,
    onEdit: () -> Unit,
    onCheck: (Boolean) -> Unit,
) {
    val local = row.manga.manga
    val hit = row.result
    val label = stringResource(MR.strings.bulk_edit_match)
    Surface(
        color = if (row.approved) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
        } else {
            androidx.compose.ui.graphics.Color.Transparent
        },
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(enabled = !scanning, onClickLabel = label, onClick = onEdit)
                .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MangaCover.Book(local.asMangaCover(), Modifier.width(44.dp), stringResource(MR.strings.bulk_cover_local))
            Spacer(Modifier.width(4.dp))
            if (hit != null && hit.cover_url.isNotBlank()) {
                MangaCover.Book(hit.cover_url, Modifier.width(44.dp), stringResource(MR.strings.bulk_cover_remote))
            } else {
                Surface(
                    modifier = Modifier.size(44.dp, 66.dp),
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        when {
                            active -> CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                            scanning && row.outcome == Outcome.Pending -> Icon(MaterialSymbols.Rounded.Schedule, null)
                            hit != null -> Icon(MaterialSymbols.Rounded.Check, null)
                            else -> Icon(MaterialSymbols.Rounded.Search, null)
                        }
                    }
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                PairDetails(row)
                val status = when {
                    duplicate -> MR.strings.bulk_duplicate
                    active -> MR.strings.bulk_scan_active
                    row.outcome == Outcome.Pending && scanning -> MR.strings.bulk_pending
                    row.outcome == Outcome.Pending -> MR.strings.bulk_not_scanned
                    row.outcome == Outcome.Error -> MR.strings.bulk_error
                    hit == null -> MR.strings.bulk_miss
                    scanning -> MR.strings.bulk_link_matched
                    else -> MR.strings.bulk_change
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val tint = if (duplicate || row.outcome == Outcome.Error) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                    if (!scanning) {
                        val icon = if (hit == null) MaterialSymbols.Rounded.Search else MaterialSymbols.Rounded.Edit
                        Icon(icon, null, Modifier.size(14.dp), tint = tint)
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(stringResource(status), style = MaterialTheme.typography.labelMedium, color = tint)
                }
            }
            if (!scanning && hit != null) {
                Checkbox(
                    checked = row.approved,
                    onCheckedChange = onCheck,
                    modifier = Modifier.semantics { contentDescription = local.title },
                )
            } else {
                Spacer(Modifier.width(48.dp))
            }
        }
    }
    HorizontalDivider(Modifier.padding(start = 16.dp))
}

@Composable
private fun ColumnScope.Results(model: BulkLinkViewModel) {
    val service = model.tracker ?: return
    val done = model.phase == Phase.Done
    val submitted = model.rows.resultsFor(model.submitted)
    val linked = submitted.count { it.outcome == Outcome.Linked }
    val failed = submitted.count { it.outcome == Outcome.Failed }
    val skipped = submitted.size - linked - failed
    val message = when {
        model.stopping -> stringResource(MR.strings.bulk_stopping)
        model.blocked == 429 -> stringResource(MR.strings.bulk_paused)
        model.blocked != null -> stringResource(MR.strings.bulk_auth)
        !done -> stringResource(MR.strings.bulk_linking, service.name, model.progress, model.total)
        failed > 0 -> stringResource(MR.strings.bulk_check_tracker, service.name)
        else -> service.name
    }
    Text(message, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
    if (done) {
        Surface(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.large,
        ) {
            Row(Modifier.padding(vertical = 16.dp)) {
                val labels = listOf(MR.strings.bulk_synced, MR.strings.bulk_link_failed, MR.strings.bulk_skipped)
                listOf(linked, failed, skipped).forEachIndexed { index, count ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        val color = when {
                            count == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
                            index == 1 -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.primary
                        }
                        Text(count.toString(), style = MaterialTheme.typography.headlineMedium, color = color)
                        Text(stringResource(labels[index]), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    } else {
        LinearProgressIndicator(progress = {
            model.progress.toFloat() / model.total
        }, modifier = Modifier.fillMaxWidth())
    }
    val plan = model.rows.filter { it.manga.id in model.submitted }
    LazyColumn(Modifier.weight(1f)) {
        items(if (done) submitted else plan, key = { it.manga.id }) { row ->
            val active = !done && plan.getOrNull(model.progress) == row
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MangaCover.Book(row.manga.manga.asMangaCover(), Modifier.width(36.dp))
                Column(Modifier.weight(1f)) {
                    Text(row.manga.manga.title, style = MaterialTheme.typography.titleSmall)
                    val status = when (row.outcome) {
                        Outcome.Linked -> MR.strings.bulk_synced
                        Outcome.Failed -> MR.strings.bulk_link_failed_row
                        Outcome.Conflict -> MR.strings.bulk_link_linked
                        else -> when {
                            done -> MR.strings.bulk_unprocessed
                            active -> MR.strings.bulk_link_title
                            else -> MR.strings.bulk_pending
                        }
                    }
                    Text(stringResource(status), style = MaterialTheme.typography.bodySmall)
                }
                when {
                    row.outcome == Outcome.Linked -> Icon(MaterialSymbols.RoundedFilled.CheckCircle, null)
                    row.outcome == Outcome.Failed -> Icon(
                        MaterialSymbols.Rounded.Error,
                        null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                    active -> CircularProgressIndicator(Modifier.size(22.dp))
                    done || row.outcome == Outcome.Conflict -> Icon(MaterialSymbols.Rounded.Block, null)
                    else -> Icon(MaterialSymbols.Rounded.Schedule, null)
                }
            }
        }
    }
    val button = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 52.dp)
    if (done) {
        Button(onClick = model::discard, modifier = button) {
            ActionLabel(MaterialSymbols.Rounded.Check, stringResource(MR.strings.action_ok))
        }
    } else {
        OutlinedButton(onClick = model::stop, enabled = !model.stopping, modifier = button) {
            ActionLabel(MaterialSymbols.Rounded.Close, stringResource(MR.strings.bulk_stop_link))
        }
    }
}
