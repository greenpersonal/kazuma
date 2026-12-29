package mihon.feature.discover

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.presentation.manga.components.MarkdownRender
import eu.kanade.presentation.more.stats.components.StatsOverviewItem
import eu.kanade.tachiyomi.R
import kotlinx.coroutines.launch
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaSeriesInfoRoute
import mihon.domain.discover.interactor.GetMangaSeriesInfo
import mihon.domain.discover.model.OwnSeriesReview
import mihon.domain.discover.model.SeriesReview
import mihon.domain.discover.model.SeriesTrackerInfo
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.ArrowForward
import mihon.icons.materialsymbols.automirroredrounded.OpenInNew
import mihon.icons.materialsymbols.rounded.Book
import mihon.icons.materialsymbols.rounded.CollectionsBookmark
import mihon.icons.materialsymbols.rounded.Info
import tachiyomi.domain.manga.model.MangaTracker
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.SectionCard
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.TabText
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.LoadingScreen
import java.text.NumberFormat

/** A compact entry point on the reader's manga page. It shares the existing related-manga lookup. */
@Composable
fun MangaSeriesInfoRow(mangaId: Long) {
    val navigator = LocalNavigator.current
    val model = assistedMetroViewModel<RelatedMangaViewModel, RelatedMangaViewModel.Factory>(key = "related-$mangaId") {
        create(mangaId = mangaId, isComplete = false)
    }
    val state by model.state.collectAsStateWithLifecycle()
    Surface(
        onClick = { navigator.push(MangaSeriesInfoRoute(mangaId)) },
        modifier = Modifier.fillMaxWidth().padding(horizontal = MaterialTheme.padding.medium, vertical = 4.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(MaterialSymbols.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(
                stringResource(MR.strings.series_info_reviews),
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
            )
            state.catalogueRating?.takeIf { it > 0 }?.let { rating ->
                Text(
                    "★ %.1f".format(rating / 10),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            Icon(
                MaterialSymbols.AutoMirroredRounded.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
fun MangaSeriesInfoScreen(mangaId: Long) {
    val navigator = LocalNavigator.current
    val model = assistedMetroViewModel<MangaSeriesInfoViewModel, MangaSeriesInfoViewModel.Factory> { create(mangaId) }
    val state by model.state.collectAsStateWithLifecycle()
    val loggedIn by model.aniListLoggedIn.collectAsStateWithLifecycle()
    val info = state.info
    val snackbar = remember { SnackbarHostState() }
    val savedMessage = stringResource(MR.strings.series_review_saved)
    val pager = rememberPagerState { 2 }
    val scope = rememberCoroutineScope()
    var selectedTrackerName by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedTracker = selectedTrackerName?.let(MangaTracker::valueOf)
        ?: if (info?.aniListId != null || info?.trackerIds?.get(MangaTracker.MyAnimeList) == null) {
            MangaTracker.AniList
        } else {
            MangaTracker.MyAnimeList
        }
    val reviewState = state.reviews(selectedTracker)
    val overviewScroll = rememberLazyListState()
    val aniListScroll = rememberLazyListState()
    val malScroll = rememberLazyListState()
    LaunchedEffect(pager.currentPage, selectedTracker, info?.trackerIds?.get(selectedTracker)) {
        if (pager.currentPage == 1 && reviewState.nextPage == 1 &&
            !reviewState.hasFailed
        ) {
            model.loadReviews(selectedTracker)
        }
    }
    LaunchedEffect(state.reviewSaved) {
        if (state.reviewSaved) {
            snackbar.showSnackbar(savedMessage)
            model.acknowledgeSaved()
        }
    }

    Scaffold(
        topBar = {
            AppBar(
                title = stringResource(MR.strings.series_info_reviews),
                subtitle = if (pager.currentPage == 1) info?.catalogue?.series?.title ?: info?.manga?.title else null,
                navigateUp = navigator::pop,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (info == null) {
            if (state.isLoading) {
                LoadingScreen(Modifier.padding(padding))
            } else {
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    TextButton(onClick = model::load) { Text(stringResource(MR.strings.action_retry)) }
                }
            }
            return@Scaffold
        }
        Column(Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(selectedTabIndex = pager.currentPage, modifier = Modifier.zIndex(1f)) {
                listOf(MR.strings.series_info_overview, MR.strings.series_info_reviews_tab).forEachIndexed {
                        index,
                        res,
                    ->
                    Tab(
                        selected = pager.currentPage == index,
                        onClick = { scope.launch { pager.animateScrollToPage(index) } },
                        text = { TabText(text = stringResource(res)) },
                        unselectedContentColor = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            HorizontalPager(
                state = pager,
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.Top,
            ) { page ->
                if (page == 0) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        state = overviewScroll,
                        contentPadding = PaddingValues(vertical = MaterialTheme.padding.small),
                        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                    ) {
                        overview(info)
                        if (state.infoFailed) {
                            item {
                                TextButton(onClick = model::load, enabled = !state.isLoading) {
                                    Text(stringResource(MR.strings.series_info_partial_retry))
                                }
                            }
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        ReviewTrackerSelector(selectedTracker) { selectedTrackerName = it.name }
                        ReviewsContent(
                            state = state,
                            tracker = selectedTracker,
                            reviewState = reviewState,
                            listState = if (selectedTracker == MangaTracker.AniList) aniListScroll else malScroll,
                            loggedIn = loggedIn,
                            onLoad = { model.loadReviews(selectedTracker) },
                            onWrite = model::openReviewEditor,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
    state.editor?.let { review ->
        ReviewEditor(review, state.isSaving, state.editorFailed, model::saveReview, model::dismissReviewEditor)
    }
}

private fun LazyListScope.overview(info: GetMangaSeriesInfo.Info) {
    val series = info.catalogue?.series
    val publication = info.catalogue?.publication
    val trackerDetails = info.trackers.filter { it.tracker != MangaTracker.MangaBaka }
    val manga = info.manga
    item(key = "series") {
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                MangaCover.Book(data = manga.asMangaCover(), modifier = Modifier.width(72.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(series?.title ?: manga.title, style = MaterialTheme.typography.titleLarge)
                    val authors = series?.authors?.joinToString().orEmpty().ifBlank { manga.author.orEmpty() }
                    if (authors.isNotBlank()) Text(authors, style = MaterialTheme.typography.bodyMedium)
                    val status = (series?.status ?: manga.status).titleRes?.let { stringResource(it) }
                    val details = listOfNotNull(series?.year?.toString(), status).joinToString(" · ")
                    if (details.isNotBlank()) {
                        Text(
                            details,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
    val description = series?.description?.takeIf { it.isNotBlank() }
        ?: manga.description?.takeIf { it.isNotBlank() }
    if (description != null) {
        item(key = "description") {
            var expanded by rememberSaveable(description) { mutableStateOf(false) }
            SectionCard {
                Column(
                    Modifier.fillMaxWidth()
                        .animateContentSize(animationSpec = spring())
                        .clickable { expanded = !expanded },
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (expanded) {
                        MarkdownRender(content = description)
                    } else {
                        Text(
                            text = description.replace(Regex("<[^>]*>"), "").trim(),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        stringResource(if (expanded) MR.strings.manga_info_collapse else MR.strings.manga_info_expand),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
    item(key = "ratings") {
        SectionCard(MR.strings.discover_ratings) {
            if (info.trackers.isEmpty()) {
                Text(stringResource(MR.strings.series_info_no_match), style = MaterialTheme.typography.bodyMedium)
            }
            info.trackers.forEachIndexed { index, tracker ->
                if (index > 0) HorizontalDivider()
                TrackerRating(tracker)
            }
            trackerDetails.firstOrNull { it.scoreDistribution.isNotEmpty() }?.let { tracker ->
                HorizontalDivider()
                ScoreDistribution(tracker)
            }
        }
    }
    item(key = "publication") {
        SectionCard(MR.strings.discover_publication) {
            val chapters = publication?.chapters ?: trackerDetails.firstNotNullOfOrNull { it.chapters }
            val volumes = publication?.volumes ?: trackerDetails.firstNotNullOfOrNull { it.volumes }
            if (chapters != null || volumes != null) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(bottom = 16.dp)) {
                    chapters?.let {
                        StatsOverviewItem(
                            it.toString(),
                            stringResource(MR.strings.chapters),
                            MaterialSymbols.Rounded.Book,
                        )
                    }
                    volumes?.let {
                        StatsOverviewItem(
                            it.toString(),
                            stringResource(MR.strings.series_info_volumes),
                            MaterialSymbols.Rounded.CollectionsBookmark,
                        )
                    }
                }
                HorizontalDivider()
            }
            InfoLine(
                MR.strings.series_info_authors,
                series?.authors?.joinToString().orEmpty().ifBlank {
                    manga.author.orEmpty()
                },
            )
            InfoLine(
                MR.strings.series_info_artists,
                series?.artists?.joinToString().orEmpty().ifBlank {
                    manga.artist.orEmpty()
                },
            )
            val start =
                publication?.startDate ?: trackerDetails.firstNotNullOfOrNull { it.startDate }
                    ?: series?.year?.toString()
            val end = publication?.endDate ?: trackerDetails.firstNotNullOfOrNull { it.endDate }
            InfoLine(
                MR.strings.series_info_publication_dates,
                listOfNotNull(
                    start,
                    end?.takeIf {
                        it != start
                    },
                ).joinToString(" – "),
            )
            InfoLine(MR.strings.series_info_publishers, publication?.publishers.orEmpty().joinToString())
            InfoLine(
                MR.strings.series_info_serialization,
                trackerDetails.flatMap {
                    it.serialization
                }.distinct().joinToString(),
            )
            val titles = (series?.altTitles.orEmpty() + manga.altTitles + trackerDetails.flatMap { it.alternateTitles })
                .filter { it.isNotBlank() && it != (series?.title ?: manga.title) }.distinct()
            if (titles.isNotEmpty()) {
                var expanded by rememberSaveable { mutableStateOf(false) }
                HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(MR.strings.series_info_alternate_titles) + " (${titles.size})",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    ExpansionArrow(expanded)
                }
                if (expanded) {
                    titles.forEach { title ->
                        Text(title, Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
    val links = publication?.links.orEmpty()
    if (links.isNotEmpty()) {
        item(key = "official-links") {
            SectionCard(MR.strings.series_info_official_links) {
                links.forEach { link -> ExternalLinkRow(link.name, link.url) }
            }
        }
    }
    val sourceLinks = manga.externalLinks.filter { it.url.startsWith("https://") }
    if (manga.rating != null || manga.extraInfo.isNotEmpty() || sourceLinks.isNotEmpty() ||
        listOf(manga.stats.views, manga.stats.likes, manga.stats.followers).any { it != null }
    ) {
        item(key = "source-details") {
            SectionCard(MR.strings.series_info_source_details) {
                val count = remember { NumberFormat.getIntegerInstance() }
                manga.rating?.let { rating ->
                    val score = "★ %.1f".format(rating.score / 10.0)
                    val votes = rating.votes?.let {
                        stringResource(MR.strings.series_info_ratings_count, count.format(it))
                    }
                    InfoLine(MR.strings.discover_ratings, listOfNotNull(score, votes).joinToString(" · "))
                }
                InfoLine(MR.strings.series_info_views, manga.stats.views?.let(count::format))
                InfoLine(MR.strings.series_info_likes, manga.stats.likes?.let(count::format))
                InfoLine(MR.strings.series_info_followers, manga.stats.followers?.let(count::format))
                manga.extraInfo.forEach { extra -> InfoLine(extra.label, extra.value) }
                sourceLinks.distinctBy {
                    it.url
                }.forEach { link -> ExternalLinkRow(link.label.ifBlank { link.url }, link.url) }
            }
        }
    }
}

@Composable
private fun ExternalLinkRow(label: String, url: String) {
    val uri = LocalUriHandler.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { uri.openUri(url) }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            label,
            Modifier.weight(1f),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.bodyMedium,
        )
        Icon(MaterialSymbols.AutoMirroredRounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun InfoLine(label: StringResource, value: String?) {
    InfoLine(stringResource(label), value)
}

@Composable
private fun InfoLine(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            label,
            Modifier.weight(0.42f),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(value, Modifier.weight(0.58f), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun TrackerRating(info: SeriesTrackerInfo) {
    val uri = LocalUriHandler.current
    val url = trackerUrl(info.tracker, info.remoteId)
    val count = remember { NumberFormat.getIntegerInstance() }
    Row(
        modifier = Modifier.fillMaxWidth().clickable(enabled = url != null) { url?.let(uri::openUri) }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TrackerLogo(info.tracker, Modifier.size(40.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(info.tracker.name, style = MaterialTheme.typography.titleSmall)
            val detail = listOfNotNull(
                info.rank?.let { stringResource(MR.strings.series_info_rank, count.format(it)) },
                info.popularityRank?.let { stringResource(MR.strings.series_info_popularity_rank, count.format(it)) },
                info.ratingCount?.takeIf {
                    it > 0
                }?.let { stringResource(MR.strings.series_info_ratings_count, count.format(it)) },
                info.readerCount?.takeIf {
                    it > 0
                }?.let { stringResource(MR.strings.series_info_readers_count, count.format(it)) },
            ).joinToString(" · ")
            if (detail.isNotBlank()) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        info.score?.let { ScoreBadge(it) }
        if (url !=
            null
        ) {
            Icon(
                MaterialSymbols.AutoMirroredRounded.OpenInNew,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TrackerLogo(tracker: MangaTracker, modifier: Modifier) {
    val logo = when (tracker) {
        MangaTracker.MangaBaka -> R.drawable.brand_mangabaka
        MangaTracker.AniList -> R.drawable.brand_anilist
        MangaTracker.MyAnimeList -> R.drawable.brand_myanimelist
        MangaTracker.MangaUpdates -> R.drawable.brand_mangaupdates
        else -> return
    }
    Image(painterResource(logo), contentDescription = null, modifier = modifier.clip(MaterialTheme.shapes.medium))
}

@Composable
private fun ScoreBadge(score: Double) {
    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.small) {
        Text(
            "★ %.1f".format(score),
            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            style = MaterialTheme.typography.titleSmall,
        )
    }
}

@Composable
private fun ScoreDistribution(info: SeriesTrackerInfo) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(MR.strings.series_info_score_distribution, info.tracker.name),
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall,
        )
        ExpansionArrow(expanded)
    }
    if (expanded) {
        val max = info.scoreDistribution.values.maxOrNull()?.coerceAtLeast(1) ?: 1
        val count = remember { NumberFormat.getIntegerInstance() }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            info.scoreDistribution.toSortedMap(reverseOrder()).forEach { (score, amount) ->
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("${score / 10}", Modifier.width(22.dp), style = MaterialTheme.typography.labelMedium)
                    LinearProgressIndicator(progress = { amount.toFloat() / max }, modifier = Modifier.weight(1f))
                    Text(count.format(amount), Modifier.width(44.dp), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun ReviewTrackerSelector(selected: MangaTracker, onSelect: (MangaTracker) -> Unit) {
    SingleChoiceSegmentedButtonRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = MaterialTheme.padding.medium, vertical = 12.dp),
    ) {
        MangaSeriesInfoViewModel.reviewTrackers.forEachIndexed { index, tracker ->
            SegmentedButton(
                selected = tracker == selected,
                onClick = { onSelect(tracker) },
                shape = SegmentedButtonDefaults.itemShape(index, MangaSeriesInfoViewModel.reviewTrackers.size),
                icon = {},
                label = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TrackerLogo(tracker, Modifier.size(20.dp))
                        Text(tracker.name)
                    }
                },
            )
        }
    }
}

@Composable
private fun ReviewsContent(
    state: MangaSeriesInfoViewModel.State,
    tracker: MangaTracker,
    reviewState: MangaSeriesInfoViewModel.ReviewsState,
    listState: LazyListState,
    loggedIn: Boolean,
    onLoad: () -> Unit,
    onWrite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uri = LocalUriHandler.current
    val info = state.info ?: return
    val remoteId = info.trackerIds[tracker]
    if (remoteId == null) {
        EmptyScreen(
            stringRes = if (tracker ==
                MangaTracker.AniList
            ) {
                MR.strings.series_review_no_anilist
            } else {
                MR.strings.series_review_no_mal
            },
            modifier = modifier,
        )
        return
    }
    LazyColumn(
        modifier = modifier,
        state = listState,
        contentPadding = PaddingValues(
            start = MaterialTheme.padding.medium,
            end = MaterialTheme.padding.medium,
            bottom = 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "review-header") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        MaterialSymbols.Rounded.Info,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        stringResource(MR.strings.series_review_spoilers),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (tracker == MangaTracker.AniList && loggedIn) {
                    FilledTonalButton(
                        onClick = onWrite,
                        enabled = !state.editorLoading,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            stringResource(
                                if (state.editorLoading) MR.strings.loading else MR.strings.series_review_write,
                            ),
                        )
                    }
                    if (state.editorFailed && state.editor == null) InfoMessage(MR.strings.series_review_load_failed)
                }
                if (tracker == MangaTracker.MyAnimeList) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(MR.strings.series_review_mal_credit),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = { uri.openUri("https://myanimelist.net/manga/$remoteId/-/reviews") }) {
                            Text(stringResource(MR.strings.action_open_in_browser))
                        }
                    }
                }
            }
        }
        items(reviewState.entries, key = { "${tracker.name}-${it.id}" }) { review -> ReviewItem(review, tracker) }
        item(key = "review-footer") {
            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                when {
                    reviewState.isLoading -> CircularProgressIndicator()
                    reviewState.hasFailed -> TextButton(onClick = onLoad) {
                        Text(stringResource(MR.strings.action_retry))
                    }
                    reviewState.hasMore -> FilledTonalButton(onClick = onLoad) {
                        Text(stringResource(MR.strings.series_review_load_more))
                    }
                    reviewState.entries.isEmpty() -> InfoMessage(MR.strings.series_review_no_results)
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun ReviewItem(review: SeriesReview, tracker: MangaTracker) {
    var expanded by rememberSaveable(tracker, review.id) { mutableStateOf(false) }
    val uri = LocalUriHandler.current
    val title = review.author.ifBlank { stringResource(MR.strings.unknown) }
    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(MaterialTheme.padding.medium), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ReviewAvatar(review.avatarUrl, title)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    review.date?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                review.score?.let { ScoreBadge(it / 10.0) }
            }
            val labels = review.tags.filterNot {
                it.equals("spoiler", true) || it.equals("preliminary", true)
            }.toMutableList()
            if (review.isSpoiler) labels.add(0, stringResource(MR.strings.series_review_spoiler))
            if (review.isPreliminary) labels.add(stringResource(MR.strings.series_review_preliminary))
            if (labels.isNotEmpty()) {
                Text(
                    labels.distinct().joinToString(" · "),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            review.chaptersRead?.let {
                Text(
                    stringResource(MR.strings.series_review_chapters_read, it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (review.isSpoiler && !expanded) {
                Text(
                    stringResource(MR.strings.series_review_spoiler_hidden),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (review.summary.isNotBlank()) {
                Text(review.summary, style = MaterialTheme.typography.titleSmall)
            } else if (!expanded) {
                Text(
                    review.bodyText.orEmpty().trim(),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val rating = review.rating
                val votes = review.ratingCount
                if (rating != null && votes != null && votes > 0) {
                    Text(
                        stringResource(MR.strings.series_review_rating, rating, votes),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (rating != null && tracker == MangaTracker.MyAnimeList) {
                    val count = remember { NumberFormat.getIntegerInstance() }
                    Text(
                        stringResource(MR.strings.series_review_reactions, count.format(rating)),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (review.bodyHtml.isNotBlank() || !review.bodyText.isNullOrBlank()) {
                    TextButton(onClick = { expanded = !expanded }) {
                        Text(stringResource(if (expanded) MR.strings.discover_less else MR.strings.discover_more))
                    }
                }
                IconButton(onClick = {
                    val url = if (tracker ==
                        MangaTracker.AniList
                    ) {
                        "https://anilist.co/review/${review.id}"
                    } else {
                        "https://myanimelist.net/reviews.php?id=${review.id}"
                    }
                    uri.openUri(url)
                }) {
                    Icon(
                        MaterialSymbols.AutoMirroredRounded.OpenInNew,
                        stringResource(MR.strings.action_open_in_browser),
                    )
                }
            }
            if (expanded) {
                HorizontalDivider()
                val bodyText = review.bodyText
                if (bodyText != null) {
                    Text(bodyText, style = MaterialTheme.typography.bodyMedium)
                } else {
                    val rendered = remember(review.bodyHtml) {
                        val html = review.bodyHtml.replace(
                            reviewImageTag,
                            "",
                        ).replace("\r\n", "\n").replace("\n", "<br>")
                        AnnotatedString.fromHtml(html)
                    }
                    Text(rendered, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun ReviewAvatar(url: String?, author: String) {
    Box(
        modifier = Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            author.take(1).uppercase(),
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            style = MaterialTheme.typography.titleMedium,
        )
        if (url?.startsWith("https://") == true) {
            AsyncImage(
                model = url,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

private val reviewImageTag = Regex("<img\\b[^>]*>", RegexOption.IGNORE_CASE)

@Composable
private fun ReviewEditor(
    review: OwnSeriesReview,
    saving: Boolean,
    failed: Boolean,
    onSave: (OwnSeriesReview) -> Unit,
    onDismiss: () -> Unit,
) {
    var summary by rememberSaveable(review.id) { mutableStateOf(review.summary) }
    var body by rememberSaveable(review.id) { mutableStateOf(review.body) }
    var score by rememberSaveable(review.id) { mutableStateOf(review.score.toString()) }
    var isPrivate by rememberSaveable(review.id) { mutableStateOf(review.isPrivate) }
    val scoreValue = score.toIntOrNull()
    val valid =
        summary.trim().length in 20..120 && body.trim().length >= 2600 && scoreValue != null && scoreValue in 0..100
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (review.id ==
                        null
                    ) {
                        MR.strings.series_review_write_title
                    } else {
                        MR.strings.series_review_edit
                    },
                ),
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = summary,
                    onValueChange = { if (it.length <= 120) summary = it },
                    label = { Text(stringResource(MR.strings.series_review_summary)) },
                    supportingText = {
                        Text("${summary.trim().length}/120 · ${stringResource(MR.strings.series_review_summary_min)}")
                    },
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text(stringResource(MR.strings.series_review_body)) },
                    supportingText = {
                        Text("${body.trim().length} / 2600 ${stringResource(MR.strings.series_review_minimum)}")
                    },
                    minLines = 6,
                    maxLines = 12,
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = score,
                    onValueChange = { if (it.length <= 3 && it.all(Char::isDigit)) score = it },
                    label = { Text(stringResource(MR.strings.series_review_score)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = isPrivate, onCheckedChange = { isPrivate = it }, enabled = !saving)
                    Text(stringResource(MR.strings.series_review_private))
                }
                if (failed) {
                    Text(
                        stringResource(MR.strings.series_review_save_failed),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid && !saving,
                onClick = {
                    onSave(OwnSeriesReview(review.id, summary.trim(), body.trim(), checkNotNull(scoreValue), isPrivate))
                },
            ) {
                Text(stringResource(if (saving) MR.strings.loading else MR.strings.series_review_publish))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving) { Text(stringResource(MR.strings.action_cancel)) }
        },
    )
}

@Composable
private fun InfoMessage(res: StringResource) {
    Text(
        stringResource(res),
        Modifier.padding(MaterialTheme.padding.medium),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
}

private fun trackerUrl(tracker: MangaTracker, id: Long): String? = when (tracker) {
    MangaTracker.MangaBaka -> "https://mangabaka.org/manga/$id"
    MangaTracker.AniList -> "https://anilist.co/manga/$id"
    MangaTracker.MyAnimeList -> "https://myanimelist.net/manga/$id"
    MangaTracker.MangaUpdates -> "https://www.mangaupdates.com/series/${id.toString(36)}"
    else -> null
}
