package mihon.feature.recent

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.util.fastForEach
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.result.ResultEffect
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metrox.viewmodel.metroViewModel
import eu.kanade.presentation.components.AppBarTitle
import eu.kanade.presentation.components.SearchToolbar
import eu.kanade.presentation.history.HistoryActions
import eu.kanade.presentation.updates.UpdatesActions
import eu.kanade.presentation.updates.UpdatesBottomBar
import eu.kanade.presentation.updates.UpdatesSelectionAppBar
import eu.kanade.tachiyomi.ui.history.HistoryTab
import eu.kanade.tachiyomi.ui.history.HistoryViewModel
import eu.kanade.tachiyomi.ui.updates.UpdatesTab
import eu.kanade.tachiyomi.ui.updates.UpdatesViewModel
import kotlinx.coroutines.launch
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.UpcomingRoute
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.TabText
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun RecentTab() {
    val context = LocalContext.current
    val prefs = context.getSharedPreferences("recent", Context.MODE_PRIVATE)
    val pager = rememberPagerState(
        initialPage = if (prefs.getBoolean("history", false)) {
            RecentPage.History.ordinal
        } else {
            RecentPage.Updates.ordinal
        },
        pageCount = { RecentPage.entries.size },
    )
    val scope = rememberCoroutineScope()
    val navigator = LocalNavigator.current
    val updates = metroViewModel<UpdatesViewModel>()
    val history = metroViewModel<HistoryViewModel>()
    val updateState by updates.state.collectAsStateWithLifecycle()
    val historyState by history.state.collectAsStateWithLifecycle()
    val historyMessages = remember { SnackbarHostState() }
    val current = RecentPage.entries[pager.currentPage]
    val selecting = when (current) {
        RecentPage.Updates -> updateState.selectionMode
        RecentPage.History -> historyState.selectedIds.isNotEmpty()
    }
    BackHandler(enabled = current == RecentPage.History && historyState.selectedIds.isNotEmpty()) {
        history.clearSelection()
    }
    LaunchedEffect(pager.settledPage) {
        prefs.edit().putBoolean("history", pager.settledPage == RecentPage.History.ordinal).apply()
    }
    ResultEffect<RecentPage> { target ->
        scope.launch { pager.scrollToPage(target.ordinal) }
    }
    Scaffold(
        topBar = {
            Column {
                if (selecting) {
                    if (current == RecentPage.Updates) {
                        UpdatesSelectionAppBar(
                            selectedCount = updateState.selected.size,
                            onSelectAll = { updates.toggleAllSelection(true) },
                            onInvertSelection = updates::invertSelection,
                            onCancel = { updates.toggleAllSelection(false) },
                        )
                    } else {
                        UpdatesSelectionAppBar(
                            selectedCount = historyState.selectedIds.size,
                            onSelectAll = history::selectAll,
                            onInvertSelection = history::invertSelection,
                            onCancel = history::clearSelection,
                            onDelete = { history.setDialog(HistoryViewModel.Dialog.DeleteSelected) },
                        )
                    }
                } else {
                    val searchQuery = historyState.searchQuery.takeIf { current == RecentPage.History }
                    SearchToolbar(
                        titleContent = { AppBarTitle(stringResource(MR.strings.label_recent)) },
                        // The button that opens the search is one of History's actions, to fade along with them
                        searchEnabled = searchQuery != null,
                        searchQuery = searchQuery,
                        onChangeSearchQuery = history::updateSearchQuery,
                        actions = {
                            AnimatedContent(
                                targetState = current,
                                transitionSpec = { (fadeIn() togetherWith fadeOut()).using(null) },
                                contentAlignment = Alignment.CenterEnd,
                                label = "Recent actions",
                            ) { page ->
                                Row {
                                    when (page) {
                                        RecentPage.Updates -> UpdatesActions(
                                            onCalendarClicked = { navigator.push(UpcomingRoute) },
                                            onUpdateLibrary = { scope.launch { val _ = updates.updateLibrary() } },
                                            onFilterClicked = updates::showFilterDialog,
                                            hasFilters = updateState.hasActiveFilters,
                                        )
                                        RecentPage.History -> HistoryActions(
                                            searching = historyState.searchQuery != null,
                                            onSearch = { history.updateSearchQuery("") },
                                            onDialogChange = history::setDialog,
                                        )
                                    }
                                }
                            }
                        },
                    )
                }
                RecentPageSwitch(current, enabled = !selecting) { target ->
                    scope.launch { pager.animateScrollToPage(target.ordinal) }
                }
            }
        },
        bottomBar = {
            if (current == RecentPage.Updates) {
                UpdatesBottomBar(
                    selected = updateState.selected,
                    onDownloadChapter = updates::downloadChapters,
                    onMultiBookmarkClicked = updates::bookmarkUpdates,
                    onMultiMarkAsReadClicked = updates::markUpdatesRead,
                    onMultiDeleteClicked = updates::showConfirmDeleteChapters,
                )
            }
        },
        snackbarHost = {
            SnackbarHost(if (current == RecentPage.Updates) updates.snackbarHostState else historyMessages)
        },
    ) { padding ->
        HorizontalPager(
            modifier = Modifier
                .padding(
                    top = padding.calculateTopPadding(),
                    start = padding.calculateStartPadding(LocalLayoutDirection.current),
                    end = padding.calculateEndPadding(LocalLayoutDirection.current),
                )
                .fillMaxSize(),
            state = pager,
            userScrollEnabled = !selecting,
            verticalAlignment = Alignment.Top,
        ) { index ->
            val active = pager.settledPage == index
            val bottom = PaddingValues(bottom = padding.calculateBottomPadding())
            when (RecentPage.entries[index]) {
                RecentPage.Updates -> UpdatesTab(bottom, active, updates, updateState)
                RecentPage.History -> HistoryTab(bottom, active, history, historyState, historyMessages)
            }
        }
    }
}

@Composable
private fun RecentPageSwitch(
    page: RecentPage,
    enabled: Boolean,
    onChange: (RecentPage) -> Unit,
) {
    PrimaryTabRow(selectedTabIndex = page.ordinal) {
        RecentPage.entries.fastForEach {
            Tab(
                selected = it == page,
                enabled = enabled,
                onClick = { onChange(it) },
                text = { TabText(text = stringResource(it.titleRes)) },
                unselectedContentColor = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** Sent as a result to show that page. */
enum class RecentPage(val titleRes: StringResource) {
    Updates(MR.strings.label_recent_updates),
    History(MR.strings.label_recent_manga),
}
