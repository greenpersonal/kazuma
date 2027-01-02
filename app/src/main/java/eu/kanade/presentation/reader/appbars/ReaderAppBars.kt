package eu.kanade.presentation.reader.appbars

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.reader.components.ChapterNavigator
import eu.kanade.presentation.reader.components.ChapterNavigatorType
import eu.kanade.presentation.reader.components.EnhancementStatusLabel
import eu.kanade.tachiyomi.ui.reader.enhancement.EnhancementStatus
import eu.kanade.tachiyomi.ui.reader.setting.ReaderBarAction
import eu.kanade.tachiyomi.ui.reader.setting.ReaderOrientation
import eu.kanade.tachiyomi.ui.reader.setting.ReadingMode
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

private val readerBarsSlideAnimationSpec = tween<IntOffset>(200)
private val readerBarsFadeAnimationSpec = tween<Float>(150)

@Composable
fun ReaderAppBars(
    visible: Boolean,

    mangaTitle: String?,
    chapterTitle: String?,
    navigateUp: () -> Unit,
    onClickTopAppBar: () -> Unit,
    bookmarked: Boolean,
    onToggleBookmarked: () -> Unit,
    onOpenInWebView: (() -> Unit)?,
    onOpenInBrowser: (() -> Unit)?,
    onShare: (() -> Unit)?,

    chapterNavigatorType: ChapterNavigatorType,
    verticalNavigatorHeight: Float,
    onNextChapter: () -> Unit,
    enabledNext: Boolean,
    onPreviousChapter: () -> Unit,
    enabledPrevious: Boolean,
    currentPage: Int,
    totalPages: Int,
    onPageIndexChange: (Int) -> Unit,
    onPageIndexChangeFinished: () -> Unit,

    bottomBarActions: Set<ReaderBarAction>,
    bottomBarOrder: List<ReaderBarAction>,
    autoScrollEnabled: Boolean,
    autoScrollInterval: Int,
    onAutoScrollIntervalChange: (Int) -> Unit,
    onStartAutoScroll: () -> Unit,

    enhancementStatus: EnhancementStatus?,
    showsOriginal: Boolean,
    onShowOriginal: (Boolean) -> Unit,
    onEnhance: () -> Unit,
    showComparisonHint: Boolean,

    readingMode: ReadingMode,
    onClickReadingMode: () -> Unit,
    orientation: ReaderOrientation,
    onClickOrientation: () -> Unit,
    cropEnabled: Boolean,
    onClickCropBorder: () -> Unit,
    onChapters: () -> Unit,
    onClickSettings: () -> Unit,
) {
    var showAutoScrollDialog by rememberSaveable { mutableStateOf(false) }
    val backgroundColor = MaterialTheme.colorScheme
        .surfaceColorAtElevation(3.dp)
        .copy(alpha = if (isSystemInDarkTheme()) 0.9f else 0.95f)
    // Comparing stays in its place while a page has no copy yet, so that the others don't move as pages turn
    val hasEnhancing = enhancementStatus != null
    val canCompare = enhancementStatus is EnhancementStatus.Enhanced
    val navigatorInsets = WindowInsets.navigationBars.union(WindowInsets.displayCutout)

    Column(modifier = Modifier.fillMaxHeight()) {
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(readerBarsSlideAnimationSpec) { -it } + fadeIn(readerBarsFadeAnimationSpec),
            exit = slideOutVertically(readerBarsSlideAnimationSpec) { -it } + fadeOut(readerBarsFadeAnimationSpec),
        ) {
            ReaderTopBar(
                modifier = Modifier
                    .background(backgroundColor)
                    .clickable(onClick = onClickTopAppBar),
                mangaTitle = mangaTitle,
                chapterTitle = chapterTitle,
                navigateUp = navigateUp,
                showBookmark = ReaderBarAction.BOOKMARK !in bottomBarActions,
                bookmarked = bookmarked,
                onToggleBookmarked = onToggleBookmarked,
                onOpenInWebView = onOpenInWebView.takeUnless { ReaderBarAction.WEB_VIEW in bottomBarActions },
                onOpenInBrowser = onOpenInBrowser.takeUnless { ReaderBarAction.BROWSER in bottomBarActions },
                onShare = onShare.takeUnless { ReaderBarAction.SHARE in bottomBarActions },
                extraActions = buildList {
                    if (ReaderBarAction.CHAPTERS !in bottomBarActions) {
                        add(AppBar.OverflowAction(stringResource(MR.strings.chapters), onChapters))
                    }
                    if (!bottomBarActions.contains(ReaderBarAction.READING_MODE)) {
                        add(AppBar.OverflowAction(stringResource(MR.strings.viewer), onClickReadingMode))
                    }
                    if (!bottomBarActions.contains(ReaderBarAction.ORIENTATION)) {
                        add(AppBar.OverflowAction(stringResource(MR.strings.rotation_type), onClickOrientation))
                    }
                    if (!bottomBarActions.contains(ReaderBarAction.CROP)) {
                        add(AppBar.OverflowAction(stringResource(MR.strings.pref_crop_borders), onClickCropBorder))
                    }
                    if (autoScrollEnabled && ReaderBarAction.AUTO_SCROLL !in bottomBarActions) {
                        add(
                            AppBar.OverflowAction(
                                title = stringResource(MR.strings.pref_auto_scroll),
                                onClick = { showAutoScrollDialog = true },
                            ),
                        )
                    }
                    if (hasEnhancing && ReaderBarAction.COMPARE !in bottomBarActions) {
                        add(
                            AppBar.OverflowAction(
                                title = stringResource(compareTitle(showsOriginal)),
                                onClick = { onShowOriginal(!showsOriginal) },
                                enabled = canCompare,
                            ),
                        )
                    }
                },
            )
        }

        if (!chapterNavigatorType.isHorizontal()) {
            val sliderOnLeft = chapterNavigatorType == ChapterNavigatorType.VERTICAL_LEFT
            CompositionLocalProvider(
                LocalLayoutDirection provides if (sliderOnLeft) LayoutDirection.Ltr else LayoutDirection.Rtl,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .windowInsetsPadding(navigatorInsets.only(WindowInsetsSides.Horizontal)),
                ) {
                    AnimatedVisibility(
                        visible = visible,
                        enter = slideInHorizontally(readerBarsSlideAnimationSpec) { if (sliderOnLeft) -it else it } +
                            fadeIn(readerBarsFadeAnimationSpec),
                        exit = slideOutHorizontally(readerBarsSlideAnimationSpec) { if (sliderOnLeft) -it else it } +
                            fadeOut(readerBarsFadeAnimationSpec),
                    ) {
                        Row {
                            Spacer(modifier = Modifier.width(MaterialTheme.padding.small))
                            Box(
                                modifier = Modifier.fillMaxHeight(),
                                contentAlignment = Alignment.BottomCenter,
                            ) {
                                ChapterNavigator(
                                    modifier = Modifier.fillMaxHeight(verticalNavigatorHeight),
                                    type = chapterNavigatorType,
                                    onNextChapter = onNextChapter,
                                    enabledNext = enabledNext,
                                    onPreviousChapter = onPreviousChapter,
                                    enabledPrevious = enabledPrevious,
                                    currentPage = currentPage,
                                    totalPages = totalPages,
                                    onPageIndexChange = onPageIndexChange,
                                    onPageIndexChangeFinished = onPageIndexChangeFinished,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }

        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(readerBarsSlideAnimationSpec) { it } + fadeIn(readerBarsFadeAnimationSpec),
            exit = slideOutVertically(readerBarsSlideAnimationSpec) { it } + fadeOut(readerBarsFadeAnimationSpec),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (enhancementStatus != null) {
                    EnhancementStatusLabel(
                        status = enhancementStatus,
                        onEnhance = onEnhance,
                        showHint = showComparisonHint,
                        onShowOriginal = onShowOriginal,
                        showsOriginal = showsOriginal,
                        containerColor = backgroundColor,
                        modifier = Modifier
                            .windowInsetsPadding(navigatorInsets.only(WindowInsetsSides.Horizontal))
                            .padding(horizontal = MaterialTheme.padding.medium),
                    )
                }
                if (chapterNavigatorType.isHorizontal()) {
                    ChapterNavigator(
                        modifier = Modifier.windowInsetsPadding(navigatorInsets.only(WindowInsetsSides.Horizontal)),
                        type = chapterNavigatorType,
                        onNextChapter = onNextChapter,
                        enabledNext = enabledNext,
                        onPreviousChapter = onPreviousChapter,
                        enabledPrevious = enabledPrevious,
                        currentPage = currentPage,
                        totalPages = totalPages,
                        onPageIndexChange = onPageIndexChange,
                        onPageIndexChangeFinished = onPageIndexChangeFinished,
                    )
                }
                ReaderBottomBar(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(backgroundColor)
                        .padding(horizontal = MaterialTheme.padding.small)
                        .windowInsetsPadding(WindowInsets.navigationBars),
                    actions = bottomBarOrder.filter {
                        it in bottomBarActions &&
                            (it != ReaderBarAction.AUTO_SCROLL || autoScrollEnabled) &&
                            (it != ReaderBarAction.COMPARE || hasEnhancing)
                    },
                    onChapters = onChapters,
                    onAutoScroll = { showAutoScrollDialog = true },
                    canCompare = canCompare,
                    showsOriginal = showsOriginal,
                    onShowOriginal = onShowOriginal,
                    bookmarked = bookmarked,
                    onToggleBookmarked = onToggleBookmarked,
                    onOpenInWebView = onOpenInWebView,
                    onOpenInBrowser = onOpenInBrowser,
                    onShare = onShare,
                    readingMode = readingMode,
                    onClickReadingMode = onClickReadingMode,
                    orientation = orientation,
                    onClickOrientation = onClickOrientation,
                    cropEnabled = cropEnabled,
                    onClickCropBorder = onClickCropBorder,
                    onClickSettings = onClickSettings,
                )
            }
        }
    }
    if (showAutoScrollDialog && autoScrollEnabled) {
        ReaderAutoScrollDialog(
            interval = autoScrollInterval,
            onIntervalChange = onAutoScrollIntervalChange,
            onStart = {
                showAutoScrollDialog = false
                onStartAutoScroll()
            },
            onDismiss = { showAutoScrollDialog = false },
        )
    }
}
