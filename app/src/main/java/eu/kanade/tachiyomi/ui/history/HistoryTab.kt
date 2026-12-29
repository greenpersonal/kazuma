package eu.kanade.tachiyomi.ui.history

import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.navigation3.runtime.result.ResultEffect
import eu.kanade.presentation.category.components.ChangeCategoryDialog
import eu.kanade.presentation.history.HistoryScreen
import eu.kanade.presentation.history.components.HistoryDeleteAllDialog
import eu.kanade.presentation.history.components.HistoryDeleteDialog
import eu.kanade.presentation.manga.DuplicateMangaDialog
import eu.kanade.tachiyomi.ui.home.TopLevelRoute
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import kotlinx.coroutines.flow.collectLatest
import mihon.core.navigation.CategoryRoute
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaRoute
import mihon.feature.migration.dialog.MigrateMangaDialog
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.i18n.MR

@Composable
internal fun HistoryTab(
    contentPadding: PaddingValues,
    active: Boolean,
    viewModel: HistoryViewModel,
    state: HistoryViewModel.State,
    snackbarHostState: SnackbarHostState,
) {
    val context = LocalContext.current
    val navigator = LocalNavigator.current

    HistoryScreen(
        state = state,
        contentPadding = contentPadding,
        onClickCover = { navigator.push(MangaRoute(it)) },
        onClickResume = viewModel::getNextChapterForManga,
        onDialogChange = viewModel::setDialog,
        onToggleSelection = viewModel::toggleSelection,
        onClickFavorite = viewModel::addFavorite,
    )

    if (active && state.dialog == HistoryViewModel.Dialog.DeleteSelected && state.selectedIds.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { viewModel.setDialog(null) },
            title = { Text(tachiyomi.presentation.core.i18n.stringResource(MR.strings.action_remove)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setDialog(null)
                    viewModel.removeSelected()
                }) {
                    Text(tachiyomi.presentation.core.i18n.stringResource(MR.strings.action_remove))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.setDialog(null) }) {
                    Text(tachiyomi.presentation.core.i18n.stringResource(MR.strings.action_cancel))
                }
            },
        )
    }
    if (!active) return

    val onDismissRequest = { viewModel.setDialog(null) }
    when (val dialog = state.dialog) {
        is HistoryViewModel.Dialog.Delete -> {
            HistoryDeleteDialog(
                onDismissRequest = onDismissRequest,
                onDelete = { all ->
                    if (all) {
                        viewModel.removeAllFromHistory(dialog.history.mangaId)
                    } else {
                        viewModel.removeFromHistory(dialog.history)
                    }
                },
            )
        }
        is HistoryViewModel.Dialog.DeleteAll -> {
            HistoryDeleteAllDialog(
                onDismissRequest = onDismissRequest,
                onDelete = viewModel::removeAllHistory,
            )
        }
        is HistoryViewModel.Dialog.DuplicateManga -> {
            DuplicateMangaDialog(
                duplicates = dialog.duplicates,
                onDismissRequest = onDismissRequest,
                onConfirm = { viewModel.addFavorite(dialog.manga) },
                onOpenManga = { navigator.push(MangaRoute(it.id)) },
                onMigrate = { viewModel.showMigrateDialog(dialog.manga, it) },
            )
        }
        is HistoryViewModel.Dialog.ChangeCategory -> {
            ChangeCategoryDialog(
                initialSelection = dialog.initialSelection,
                onDismissRequest = onDismissRequest,
                onEditCategories = { navigator.push(CategoryRoute) },
                onConfirm = { include, _ ->
                    viewModel.moveMangaToCategoriesAndAddToLibrary(dialog.manga, include)
                },
            )
        }
        is HistoryViewModel.Dialog.Migrate -> {
            MigrateMangaDialog(
                current = dialog.current,
                target = dialog.target,
                // Initiated from the context of [dialog.target] so we show [dialog.current].
                onClickTitle = { navigator.push(MangaRoute(dialog.current.id)) },
                onDismissRequest = onDismissRequest,
            )
        }
        HistoryViewModel.Dialog.DeleteSelected -> Unit
        null -> {}
    }

    LaunchedEffect(state.list) {
        if (state.list != null) {
            (context as? MainActivity)?.ready = true
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collectLatest { e ->
            when (e) {
                HistoryViewModel.Event.InternalError ->
                    snackbarHostState.showSnackbar(context.stringResource(MR.strings.internal_error))
                HistoryViewModel.Event.HistoryCleared ->
                    snackbarHostState.showSnackbar(context.stringResource(MR.strings.clear_history_completed))
                is HistoryViewModel.Event.OpenChapter -> openChapter(context, snackbarHostState, e.chapter)
            }
        }
    }

    ResultEffect<Unit>(resultKey = TopLevelRoute.Recent.reselectEventKey) {
        openChapter(context, snackbarHostState, viewModel.getNextChapter())
    }
}

private suspend fun openChapter(context: Context, snackbarHostState: SnackbarHostState, chapter: Chapter?) {
    if (chapter != null) {
        val intent = ReaderActivity.newIntent(context, chapter.mangaId, chapter.id)
        context.startActivity(intent)
    } else {
        snackbarHostState.showSnackbar(context.stringResource(MR.strings.no_next_chapter))
    }
}
