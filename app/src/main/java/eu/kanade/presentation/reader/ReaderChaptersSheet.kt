package eu.kanade.presentation.reader

import android.graphics.BitmapFactory
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.presentation.manga.MangaChapterRow
import eu.kanade.presentation.manga.components.ChapterDownloadAction
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.manga.ChapterList
import eu.kanade.tachiyomi.ui.manga.thumbnailRatio
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Close
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.TabText
import tachiyomi.presentation.core.i18n.stringResource

@Composable
internal fun ReaderChaptersSheet(
    manga: Manga,
    chapters: List<ChapterList.Item>?,
    current: ReaderChapter,
    currentPage: Int,
    onDismiss: () -> Unit,
    navigation: List<Chapter>,
    downloads: Map<Long, Download>,
    onDownload: ((ChapterList.Item, ChapterDownloadAction) -> Unit)?,
    loadChapter: suspend (ReaderChapter) -> Unit,
    onSelect: (Chapter, Int?) -> Unit,
) {
    val pages = current.pages.orEmpty()
    val pageIndex = (currentPage - 1).coerceIn(0, pages.lastIndex.coerceAtLeast(0))
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState { 2 }
    val origin = remember(navigation, current) { navigation.indexOfFirst { it.id == current.chapter.id } }
    val sections = remember(navigation, current) { mutableStateMapOf(origin to pages.size) }
    val pageScroll = rememberLazyGridState((if (origin > 0) 1 else 0) + if (pageIndex == 0) 0 else pageIndex + 1)
    val permits = remember { Semaphore(2) }
    AdaptiveSheet(onDismissRequest = onDismiss, sheetGesturesEnabled = false) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.8f)) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        current.chapter.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (pages.isNotEmpty()) {
                        Text(
                            stringResource(MR.strings.reader_jump_position, pageIndex + 1, pages.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(MaterialSymbols.Rounded.Close, stringResource(MR.strings.action_close))
                }
            }
            PrimaryTabRow(selectedTabIndex = pager.currentPage, containerColor = Color.Transparent) {
                listOf(MR.strings.chapters, MR.strings.reader_jump_pages).forEachIndexed { index, title ->
                    Tab(
                        selected = pager.currentPage == index,
                        onClick = { scope.launch { pager.animateScrollToPage(index, animationSpec = tween(240)) } },
                        text = { TabText(stringResource(title), if (index == 0) chapters?.size else pages.size) },
                    )
                }
            }
            val snap = PagerDefaults.flingBehavior(state = pager, snapAnimationSpec = tween(220))
            HorizontalPager(
                state = pager,
                overscrollEffect = rememberReaderStretch(),
                modifier = Modifier.weight(1f),
                flingBehavior = remember(pager, snap) { ReaderTabFling(snap) { pager.currentPageOffsetFraction } },
            ) { tab ->
                if (tab == 0) {
                    when {
                        chapters == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                        chapters.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(stringResource(MR.strings.no_chapters_error))
                        }
                        else -> {
                            val ratio = remember(chapters) { chapters.thumbnailRatio() }
                            val start = remember(chapters, current) {
                                (chapters.indexOfFirst { it.id == current.chapter.id } - 2).coerceAtLeast(0)
                            }
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                state = rememberLazyListState(start),
                                overscrollEffect = rememberReaderStretch(),
                            ) {
                                items(chapters, key = { it.id }) { item ->
                                    val download = downloads[item.id]
                                    val progress = download?.progressFlow?.collectAsState(initial = download.progress)
                                    MangaChapterRow(
                                        manga = manga,
                                        item = item,
                                        thumbnailRatio = ratio,
                                        selected = item.id == current.chapter.id,
                                        showDownloadAction = onDownload != null,
                                        downloadIndicatorEnabled = onDownload != null,
                                        downloadProgressProvider = { progress?.value ?: 0 },
                                        onDownloadClick = onDownload?.let { action -> { action(item, it) } },
                                        onClick = { onSelect(item.chapter, null) },
                                    )
                                }
                            }
                        }
                    }
                } else {
                    ChapterPages(
                        navigation, origin, current, pageIndex, sections, pageScroll, permits, loadChapter, onSelect,
                    )
                }
            }
        }
    }
}

// A leading load row is present unless this is the first chapter, followed by the chapter header.
internal fun previousChapterAnchor(position: Int, count: Int): Int = count + if (position > 0) 1 else 0

// Retain section sizes for scroll positioning. Only visible chapters own open archives or HTTP loaders.
@Composable
private fun ChapterPages(
    navigation: List<Chapter>,
    origin: Int,
    current: ReaderChapter,
    pageIndex: Int,
    sections: MutableMap<Int, Int>,
    grid: LazyGridState,
    permits: Semaphore,
    loadChapter: suspend (ReaderChapter) -> Unit,
    onSelect: (Chapter, Int?) -> Unit,
) {
    val loaded = remember { mutableStateMapOf<Int, ReaderChapter>() }
    val failed = remember { mutableStateMapOf<Int, Boolean>() }
    val visible by remember(grid) {
        derivedStateOf { grid.layoutInfo.visibleItemsInfo.mapNotNull { it.contentType as? Int }.toSet() }
    }
    val first = sections.keys.min()
    val last = sections.keys.max()
    for (position in visible) {
        if (position == origin || position !in navigation.indices || failed[position] == true) continue
        key(position) {
            LaunchedEffect(position) {
                val preview = ReaderChapter(navigation[position])
                preview.ref()
                try {
                    delay(100)
                    loadChapter(preview)
                    val count = checkNotNull(preview.pages).size
                    // When the upper loader is the first visible item, keep the last row of
                    // the previous chapter next to the chapter that was already on screen.
                    if (position < sections.keys.min() && grid.firstVisibleItemIndex == 0) {
                        grid.requestScrollToItem(previousChapterAnchor(position, count))
                    }
                    sections[position] = count
                    loaded[position] = preview
                    awaitCancellation()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed[position] = true
                } finally {
                    loaded.remove(position)
                    preview.unref()
                }
            }
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(92.dp),
        modifier = Modifier.fillMaxSize(),
        state = grid,
        overscrollEffect = rememberReaderStretch(),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        for (position in maxOf(0, first - 1)..minOf(navigation.lastIndex, last + 1)) {
            val chapter = navigation[position]
            val count = sections[position]
            item(key = "header-${chapter.id}", span = { GridItemSpan(maxLineSpan) }, contentType = position) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(chapter.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    if (failed[position] == true) {
                        TextButton(onClick = {
                            failed.remove(position)
                        }) { Text(stringResource(MR.strings.action_retry)) }
                    } else if (count == null) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    } else {
                        Text(count.toString(), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            if (count == null) continue
            items(count, key = { "${chapter.id}-$it" }, contentType = { position }) { index ->
                val owner = if (position == origin) current else loaded[position]
                val page = owner?.pages?.getOrNull(index)
                if (page != null) {
                    PageTile(page, position == origin && index == pageIndex, permits) { onSelect(chapter, index) }
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth().aspectRatio(0.7f), contentAlignment = Alignment.Center) {
                            if (failed[position] == true) {
                                TextButton(onClick = {
                                    failed.remove(position)
                                }) { Text(stringResource(MR.strings.action_retry)) }
                            } else {
                                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                            }
                        }
                        Text(
                            stringResource(MR.strings.reader_jump_page, index + 1),
                            Modifier.padding(vertical = 6.dp),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PageTile(page: ReaderPage, active: Boolean, permits: Semaphore, onClick: () -> Unit) {
    var attempt by remember(page) { mutableIntStateOf(0) }
    val thumbnail by produceState<Result<ImageBitmap?>?>(null, page, attempt) {
        value = null
        delay(120) // Skip offscreen tiles during fast scrolling.
        value = try {
            Result.success(permits.withPermit { withTimeoutOrNull(30000) { loadPreview(page) } })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    val interactions = remember(page) { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    var preview by remember(page) { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        if (!pressed) preview = false
    }
    val image = thumbnail?.getOrNull()
    val label = stringResource(MR.strings.reader_jump_page, page.number)
    if (preview && image != null) {
        // Show the cached tile immediately while decoding the original for this hold only.
        val detail by produceState<ImageBitmap?>(null, page) {
            value = try {
                withTimeoutOrNull(30000) { loadPreview(page, large = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        // Keep the original press in the grid. A focusable dialog would cancel it.
        Popup(popupPositionProvider = PagePreviewPosition, onDismissRequest = { preview = false }) {
            Surface(shape = shape, shadowElevation = 12.dp, color = colors.surfaceContainerHigh) {
                Column(
                    Modifier.fillMaxWidth(0.96f).padding(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(
                        detail ?: image,
                        null,
                        Modifier.fillMaxWidth().fillMaxHeight(0.80f).clip(MaterialTheme.shapes.small),
                        filterQuality = FilterQuality.Medium,
                        contentScale = ContentScale.Fit,
                    )
                    Text(label, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
    Column(
        Modifier.clip(shape).semantics { selected = active }.combinedClickable(
            interactionSource = interactions,
            onLongClickLabel = stringResource(MR.strings.reader_preview_page),
            onLongClick = { preview = true },
            onClick = onClick,
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.7f).clip(shape).background(colors.surfaceContainerHighest)
                .then(if (active) Modifier.border(3.dp, colors.primary, shape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            when {
                image != null -> Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                thumbnail == null -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                else -> TextButton(onClick = { attempt++ }) { Text(stringResource(MR.strings.action_retry)) }
            }
        }
        Text(
            label,
            modifier = Modifier.padding(vertical = 6.dp),
            color = if (active) colors.primary else colors.onSurface,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

private object PagePreviewPosition : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val space = windowSize.height - popupContentSize.height
        // Prefer the half of the screen away from the finger.
        val y = if (anchorBounds.center.y > windowSize.height / 2) space / 4 else space * 3 / 4
        return IntOffset((windowSize.width - popupContentSize.width) / 2, y)
    }
}

// Use the reader's authenticated loader and cache without selecting the page or saving progress.
private suspend fun loadPreview(page: ReaderPage, large: Boolean = false): ImageBitmap? = withContext(Dispatchers.IO) {
    val loader = page.chapter.pageLoader ?: return@withContext null
    if (loader.isRecycled) return@withContext null
    loader.loadPage(page)
    val status = page.statusFlow.first { it == Page.State.Ready || it is Page.State.Error }
    if (status != Page.State.Ready || loader.isRecycled) return@withContext null
    val stream = page.stream ?: return@withContext null
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    stream().use { BitmapFactory.decodeStream(it, null, options) }
    if (options.outWidth <= 0 || options.outHeight <= 0 || loader.isRecycled) return@withContext null
    options.inJustDecodeBounds = false
    // Keep full resolution for typical manga scans. Bound the allocation for large spreads
    // and long strips to roughly 24 MiB at four bytes per pixel.
    val longestSide = if (large) 3072 else 640
    options.inSampleSize = 1
    while (true) {
        val width = options.outWidth / options.inSampleSize
        val height = options.outHeight / options.inSampleSize
        if (maxOf(width, height) <= longestSide && width.toLong() * height <= 6_000_000L) break
        options.inSampleSize *= 2
    }
    stream().use { BitmapFactory.decodeStream(it, null, options) }?.asImageBitmap()
}

// Vertical lists dispatch their remaining fling to the pager too. A fixed-duration
// snap from zero to zero would capture the next touch for the whole animation.
internal class ReaderTabFling(
    private val snap: TargetedFlingBehavior,
    private val offset: () -> Float,
) : TargetedFlingBehavior {
    override suspend fun ScrollScope.performFling(
        initialVelocity: Float,
        onRemainingDistanceUpdated: (Float) -> Unit,
    ): Float {
        if (initialVelocity == 0f && offset() == 0f) return 0f
        return with(snap) { performFling(initialVelocity, onRemainingDistanceUpdated) }
    }
}

// Keep native edge rendering, but wait for touch slop to determine the next gesture's
// axis. Otherwise a releasing vertical stretch grabs a horizontal tab swipe on DOWN.
@Composable
private fun rememberReaderStretch(): OverscrollEffect? {
    val native = rememberOverscrollEffect() ?: return null
    return remember(native) {
        object : OverscrollEffect by native {
            override val isInProgress: Boolean get() = false
        }
    }
}
