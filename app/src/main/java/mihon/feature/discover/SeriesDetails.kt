package mihon.feature.discover

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.manga.components.ExpandableMangaDescription
import eu.kanade.presentation.manga.components.MangaActionButton
import eu.kanade.presentation.manga.components.MangaInfoBox
import eu.kanade.tachiyomi.util.system.copyToClipboard
import mihon.domain.discover.model.CatalogueSeries
import mihon.domain.discover.model.DiscoverFeedback
import mihon.domain.discover.model.DiscoverPick
import mihon.domain.discover.model.withCatalogueDetails
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Block
import mihon.icons.materialsymbols.rounded.Book
import mihon.icons.materialsymbols.rounded.DoneAll
import mihon.presentation.core.util.isTabletUi
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.model.StubSource
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.DISABLED_ALPHA
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

/** What the catalogue tells about a series, laid out like the top of the manga page. */
@Composable
internal fun SeriesDetails(
    series: CatalogueSeries,
    pick: DiscoverPick?,
    appBarPadding: Dp,
    expandDescription: Boolean,
    onGlobalSearch: (String) -> Unit,
    onFeedback: (DiscoverFeedback) -> Unit,
    onOpen: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val manga = remember(series) { Manga.create().withCatalogueDetails(series) }
    Column {
        MangaInfoBox(
            isTabletUi = isTabletUi(),
            appBarPadding = appBarPadding,
            manga = manga,
            source = remember { StubSource(id = manga.source, language = "", name = CATALOGUE_NAME) },
            sourceName = CATALOGUE_NAME,
            isStubSource = false,
            onCoverClick = { onOpen?.invoke() },
            doSearch = { query, _ -> onGlobalSearch(query) },
        )
        Row(modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp)) {
            val color = MaterialTheme.colorScheme.onSurface.copy(alpha = DISABLED_ALPHA)
            MangaActionButton(
                title = stringResource(MR.strings.discover_not_for_me),
                icon = MaterialSymbols.Rounded.Block,
                color = color,
                onClick = { onFeedback(DiscoverFeedback.NotForMe) },
            )
            MangaActionButton(
                title = stringResource(MR.strings.discover_already_read),
                icon = MaterialSymbols.Rounded.DoneAll,
                color = color,
                onClick = { onFeedback(DiscoverFeedback.AlreadyRead) },
            )
            if (onOpen != null) {
                MangaActionButton(
                    title = stringResource(MR.strings.discover_open),
                    icon = MaterialSymbols.Rounded.Book,
                    color = MaterialTheme.colorScheme.primary,
                    onClick = onOpen,
                )
            }
        }
        if (pick != null) {
            Text(
                text = pick.reason(),
                modifier = Modifier.padding(
                    horizontal = MaterialTheme.padding.medium,
                    vertical = MaterialTheme.padding.small,
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        ExpandableMangaDescription(
            defaultExpandState = expandDescription,
            description = manga.description,
            tagsProvider = { manga.genre },
            notes = "",
            onTagSearch = onGlobalSearch,
            onCopyTagToClipboard = { context.copyToClipboard(it, it) },
            onEditNotes = {},
        )
    }
}

private const val CATALOGUE_NAME = "MangaBaka"
