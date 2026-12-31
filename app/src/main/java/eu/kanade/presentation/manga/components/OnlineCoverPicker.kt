package eu.kanade.presentation.manga.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.DropdownMenu
import eu.kanade.tachiyomi.network.KAZUMA_API_USER_AGENT
import eu.kanade.tachiyomi.ui.manga.MangaCoverViewModel
import eu.kanade.tachiyomi.util.system.LocaleHelper
import mihon.domain.discover.model.CoverProvider
import mihon.domain.discover.model.CoverType
import mihon.domain.discover.model.OnlineCover
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.KeyboardArrowDown
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.LoadingScreen

@Composable
fun OnlineCoverPicker(
    manga: Manga,
    state: MangaCoverViewModel.OnlineState,
    isCustomCover: Boolean,
    snackbarHostState: SnackbarHostState,
    onRetry: () -> Unit,
    onApply: (OnlineCover) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val context = LocalContext.current
    var provider by rememberSaveable { mutableStateOf<CoverProvider?>(null) }
    var language by rememberSaveable { mutableStateOf<String?>(null) }
    var type by rememberSaveable { mutableStateOf<CoverType?>(CoverType.Front) }
    var selectedUrl by rememberSaveable { mutableStateOf<String?>(null) }
    val providers = state.covers.map { it.provider }.distinct()
    val activeProvider = provider?.takeIf { it in providers } ?: providers.firstOrNull()
    val fromProvider = state.covers.filter { it.provider == activeProvider }
    val selected = fromProvider.firstOrNull { it.url == selectedUrl }
    val currentUrl = state.currentUrl ?: manga.thumbnailUrl.takeUnless { isCustomCover }
    val languages = fromProvider.mapNotNull { it.language }.distinct().sortedWith(LocaleHelper.comparator)
    val types = fromProvider.map { it.type }.distinct().sorted()
    val activeLanguage = language?.takeIf { it in languages }
    val activeType = type?.takeIf { it in types }
    val visible = fromProvider.filter {
        (activeLanguage == null || it.language == activeLanguage) &&
            (activeType == null || it.type == activeType)
    }

    val gridState = rememberLazyGridState()
    LaunchedEffect(activeProvider, activeLanguage, activeType) { gridState.scrollToItem(0) }
    val back = {
        if (!state.applying) {
            if (selected != null) selectedUrl = null else onDismissRequest()
        }
    }
    Dialog(
        onDismissRequest = back,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Scaffold(
            topBar = {
                AppBar(
                    title = stringResource(if (selected != null) MR.strings.cover_preview else MR.strings.cover_choose),
                    navigateUp = back,
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { padding ->
            AnimatedContent(
                targetState = selected,
                transitionSpec = {
                    val direction = if (targetState == null) -1 else 1
                    (fadeIn(spring()) + slideInHorizontally(spring()) { it * direction / 3 })
                        .togetherWith(fadeOut(spring()) + slideOutHorizontally(spring()) { -it * direction / 3 })
                },
                modifier = Modifier.fillMaxSize().padding(padding),
            ) { preview ->
                if (preview != null) {
                    Column(Modifier.fillMaxSize()) {
                        var imageLoaded by remember(preview.url) { mutableStateOf(false) }
                        var imageFailed by remember(preview.url) { mutableStateOf(false) }
                        var attempt by remember { mutableIntStateOf(0) }
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            androidx.compose.runtime.key(preview.url, attempt) {
                                AsyncImage(
                                    model = remember(preview.url, attempt) {
                                        onlineCoverRequest(context, preview.url, retry = attempt > 0)
                                    },
                                    contentDescription = coverLabel(preview),
                                    modifier = Modifier.fillMaxSize().padding(16.dp),
                                    contentScale = ContentScale.Fit,
                                    onLoading = {
                                        imageLoaded = false
                                        imageFailed = false
                                    },
                                    onSuccess = {
                                        imageLoaded = true
                                        imageFailed = false
                                    },
                                    onError = {
                                        imageFailed = true
                                        imageLoaded = false
                                    },
                                )
                            }
                            if (!imageLoaded && !imageFailed) CircularProgressIndicator()
                            if (imageFailed) {
                                TextButton(onClick = { attempt++ }) { Text(stringResource(MR.strings.action_retry)) }
                            }
                        }
                        Column(Modifier.padding(16.dp)) {
                            Text(coverLabel(preview), style = MaterialTheme.typography.titleMedium)
                            Text(
                                listOfNotNull(
                                    preview.provider.displayName,
                                    preview.language?.let(::coverLanguageName),
                                )
                                    .joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Button(
                                onClick = { onApply(preview) },
                                enabled = imageLoaded && !state.applying,
                                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                            ) {
                                if (state.applying) {
                                    CircularProgressIndicator(Modifier.size(20.dp))
                                } else {
                                    Text(stringResource(MR.strings.cover_use))
                                }
                            }
                        }
                    }
                } else if (state.loading) {
                    LoadingScreen()
                } else {
                    Column(Modifier.fillMaxSize()) {
                        Text(
                            manga.title,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                        if (providers.isNotEmpty()) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(providers) { item ->
                                    FilterChip(
                                        selected = activeProvider == item,
                                        onClick = {
                                            provider = item
                                            language = null
                                            type = CoverType.Front
                                        },
                                        label = { Text(item.displayName) },
                                    )
                                }
                            }
                            FlowRow(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp).animateContentSize(spring()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (languages.isNotEmpty()) {
                                    CoverFilter(
                                        label = activeLanguage?.let(::coverLanguageName)
                                            ?: stringResource(MR.strings.cover_all_languages),
                                        options = listOf(null) + languages,
                                        text = {
                                            it?.let(::coverLanguageName)
                                                ?: stringResource(MR.strings.cover_all_languages)
                                        },
                                        onSelect = { language = it },
                                    )
                                }
                                if (types.isNotEmpty()) {
                                    CoverFilter(
                                        label = activeType?.let { coverTypeLabel(it) }
                                            ?: stringResource(MR.strings.cover_all_types),
                                        options = listOf(null) + types,
                                        text = {
                                            it?.let { coverTypeLabel(it) } ?: stringResource(MR.strings.cover_all_types)
                                        },
                                        onSelect = { type = it },
                                    )
                                }
                            }
                            Text(
                                pluralStringResource(MR.plurals.cover_count, visible.size, visible.size),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (state.failed) {
                            TextButton(onClick = onRetry, modifier = Modifier.padding(horizontal = 16.dp)) {
                                Text(stringResource(MR.strings.cover_partial_retry))
                            }
                        }
                        if (visible.isEmpty()) {
                            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                Text(stringResource(MR.strings.cover_no_results), Modifier.padding(16.dp))
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(144.dp),
                                state = gridState,
                                contentPadding = PaddingValues(16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(visible, key = { it.url }) { cover ->
                                    Column(
                                        Modifier.animateItem().clickable { selectedUrl = cover.url },
                                    ) {
                                        Box {
                                            MangaCover.Book(
                                                data = remember(cover.thumbnailUrl) {
                                                    onlineCoverRequest(context, cover.thumbnailUrl)
                                                },
                                                contentDescription = coverLabel(cover),
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                            if (currentUrl != null &&
                                                (currentUrl == cover.url || currentUrl == cover.thumbnailUrl)
                                            ) {
                                                androidx.compose.material3.Surface(
                                                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                                                    color = MaterialTheme.colorScheme.primaryContainer,
                                                    shape = MaterialTheme.shapes.small,
                                                ) {
                                                    Text(
                                                        stringResource(MR.strings.cover_current),
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                        style = MaterialTheme.typography.labelSmall,
                                                    )
                                                }
                                            }
                                        }
                                        Text(coverLabel(cover), style = MaterialTheme.typography.bodyMedium)
                                        cover.language?.let {
                                            Text(
                                                coverLanguageName(it),
                                                style = MaterialTheme.typography.bodySmall,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> CoverFilter(
    label: String,
    options: List<T>,
    text: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(),
        label = "cover filter arrow",
    )
    Box {
        FilterChip(
            selected = false,
            onClick = { expanded = !expanded },
            label = { Text(label) },
            trailingIcon = {
                Icon(
                    MaterialSymbols.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    modifier = Modifier.size(FilterChipDefaults.IconSize).rotate(rotation),
                )
            },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(text(option)) },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

@Composable
private fun coverLabel(cover: OnlineCover): String {
    val index = cover.index ?: return coverTypeLabel(cover.type)
    return when (cover.type) {
        CoverType.Front -> stringResource(MR.strings.cover_label_volume, index)
        CoverType.Back -> stringResource(MR.strings.cover_label_back, index)
        CoverType.Chapter -> stringResource(MR.strings.cover_label_chapter, index)
        CoverType.Season -> stringResource(MR.strings.cover_label_season, index)
        else -> stringResource(MR.strings.cover_label_indexed, coverTypeLabel(cover.type), index)
    }
}

@Composable
private fun coverTypeLabel(type: CoverType): String = stringResource(
    when (type) {
        CoverType.Front -> MR.strings.cover_type_front
        CoverType.Back -> MR.strings.cover_type_back
        CoverType.Chapter -> MR.strings.cover_type_chapter
        CoverType.Season -> MR.strings.cover_type_season
        CoverType.Audiobook -> MR.strings.cover_type_audiobook
        CoverType.Banner -> MR.strings.cover_type_banner
        CoverType.Other -> MR.strings.cover_type_other
    },
)

private fun coverLanguageName(code: String): String = LocaleHelper.getDisplayName(
    if (code.equals("es-la", ignoreCase = true)) "es-419" else code,
)

private fun onlineCoverRequest(context: android.content.Context, url: String, retry: Boolean = false): ImageRequest {
    return ImageRequest.Builder(context)
        .data(url)
        .httpHeaders(NetworkHeaders.Builder().set("User-Agent", KAZUMA_API_USER_AGENT).build())
        .diskCacheKey("online-cover:$url")
        .diskCachePolicy(if (retry) CachePolicy.WRITE_ONLY else CachePolicy.ENABLED)
        .build()
}
