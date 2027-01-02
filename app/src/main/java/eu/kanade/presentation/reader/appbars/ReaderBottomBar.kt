package eu.kanade.presentation.reader.appbars

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import eu.kanade.tachiyomi.ui.reader.setting.ReaderBarAction
import eu.kanade.tachiyomi.ui.reader.setting.ReaderOrientation
import eu.kanade.tachiyomi.ui.reader.setting.ReadingMode
import kotlinx.coroutines.delay
import mihon.icons.custommaterialsymbols.CustomMaterialSymbols
import mihon.icons.custommaterialsymbols.rounded.Compare
import mihon.icons.custommaterialsymbols.rounded.CompareOriginal
import mihon.icons.custommaterialsymbols.rounded.CropOff
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.FormatListBulleted
import mihon.icons.materialsymbols.rounded.Bookmark
import mihon.icons.materialsymbols.rounded.Crop
import mihon.icons.materialsymbols.rounded.Public
import mihon.icons.materialsymbols.rounded.Settings
import mihon.icons.materialsymbols.rounded.Share
import mihon.icons.materialsymbols.rounded.TravelExplore
import mihon.icons.materialsymbols.roundedfilled.Bookmark
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun ReaderBottomBar(
    actions: List<ReaderBarAction>,
    onChapters: () -> Unit,
    onAutoScroll: () -> Unit,
    canCompare: Boolean,
    showsOriginal: Boolean,
    onShowOriginal: (Boolean) -> Unit,
    bookmarked: Boolean,
    onToggleBookmarked: () -> Unit,
    onOpenInWebView: (() -> Unit)?,
    onOpenInBrowser: (() -> Unit)?,
    onShare: (() -> Unit)?,
    readingMode: ReadingMode,
    onClickReadingMode: () -> Unit,
    orientation: ReaderOrientation,
    onClickOrientation: () -> Unit,
    cropEnabled: Boolean,
    onClickCropBorder: () -> Unit,
    onClickSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val visibleActions = actions.filter {
        when (it) {
            ReaderBarAction.WEB_VIEW -> onOpenInWebView != null
            ReaderBarAction.BROWSER -> onOpenInBrowser != null
            ReaderBarAction.SHARE -> onShare != null
            else -> true
        }
    }
    BoxWithConstraints(modifier = modifier.pointerInput(Unit) {}) {
        val barWidth = maxOf(maxWidth, 48.dp * (visibleActions.size + 1))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()).width(barWidth),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            visibleActions.forEach { action ->
                if (action == ReaderBarAction.COMPARE) {
                    CompareButton(
                        enabled = canCompare,
                        showsOriginal = showsOriginal,
                        onShowOriginal = onShowOriginal,
                        modifier = Modifier.weight(1f),
                    )
                    return@forEach
                }
                val (icon, title, onClick) = when (action) {
                    ReaderBarAction.CHAPTERS -> Triple(
                        MaterialSymbols.AutoMirroredRounded.FormatListBulleted,
                        MR.strings.chapters,
                        onChapters,
                    )
                    ReaderBarAction.READING_MODE -> Triple(
                        readingMode.icon,
                        MR.strings.viewer,
                        onClickReadingMode,
                    )
                    ReaderBarAction.ORIENTATION -> Triple(
                        orientation.icon,
                        MR.strings.rotation_type,
                        onClickOrientation,
                    )
                    ReaderBarAction.CROP -> {
                        val icon = if (cropEnabled) {
                            MaterialSymbols.Rounded.Crop
                        } else {
                            CustomMaterialSymbols.Rounded.CropOff
                        }
                        Triple(icon, MR.strings.pref_crop_borders, onClickCropBorder)
                    }
                    ReaderBarAction.AUTO_SCROLL -> Triple(
                        MaterialSymbols.RoundedFilled.PlayArrow,
                        MR.strings.pref_auto_scroll,
                        onAutoScroll,
                    )
                    ReaderBarAction.BOOKMARK -> {
                        val icon = if (bookmarked) {
                            MaterialSymbols.RoundedFilled.Bookmark
                        } else {
                            MaterialSymbols.Rounded.Bookmark
                        }
                        val title = if (bookmarked) {
                            MR.strings.action_remove_bookmark
                        } else {
                            MR.strings.action_bookmark
                        }
                        Triple(icon, title, onToggleBookmarked)
                    }
                    ReaderBarAction.WEB_VIEW -> Triple(
                        MaterialSymbols.Rounded.Public,
                        MR.strings.action_open_in_web_view,
                        onOpenInWebView ?: {},
                    )
                    ReaderBarAction.BROWSER -> Triple(
                        MaterialSymbols.Rounded.TravelExplore,
                        MR.strings.action_open_in_browser,
                        onOpenInBrowser ?: {},
                    )
                    ReaderBarAction.COMPARE -> return@forEach
                    ReaderBarAction.SHARE -> Triple(
                        MaterialSymbols.Rounded.Share,
                        MR.strings.action_share,
                        onShare ?: {},
                    )
                }
                IconButton(onClick = onClick, modifier = Modifier.weight(1f)) {
                    Icon(icon, stringResource(title))
                }
            }
            IconButton(onClick = onClickSettings, modifier = Modifier.weight(1f)) {
                Icon(MaterialSymbols.Rounded.Settings, stringResource(MR.strings.action_settings))
            }
        }
    }
}

/**
 * Shows the page as it was while it's held, and switches between the two when tapped.
 */
@Composable
private fun CompareButton(
    enabled: Boolean,
    showsOriginal: Boolean,
    onShowOriginal: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val comparison = rememberComparison(showsOriginal, onShowOriginal)
    IconButton(
        onClick = comparison.onClick,
        modifier = modifier,
        enabled = enabled,
        interactionSource = comparison.source,
    ) {
        Icon(
            imageVector = if (showsOriginal) {
                CustomMaterialSymbols.Rounded.CompareOriginal
            } else {
                CustomMaterialSymbols.Rounded.Compare
            },
            contentDescription = stringResource(compareTitle(showsOriginal)),
        )
    }
}

internal fun compareTitle(showsOriginal: Boolean): StringResource {
    return if (showsOriginal) MR.strings.action_show_enhanced else MR.strings.action_show_original
}

internal class Comparison(val source: MutableInteractionSource, val onClick: () -> Unit)

@Composable
internal fun rememberComparison(showsOriginal: Boolean, onShowOriginal: (Boolean) -> Unit): Comparison {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val holdTimeout = LocalViewConfiguration.current.longPressTimeoutMillis
    val currentOnShowOriginal by rememberUpdatedState(onShowOriginal)
    var isHeld by remember { mutableStateOf(false) }

    LaunchedEffect(isPressed) {
        if (isPressed) {
            delay(holdTimeout)
            isHeld = true
            currentOnShowOriginal(true)
        } else if (isHeld) {
            isHeld = false
            currentOnShowOriginal(false)
        }
    }
    DisposableEffect(Unit) {
        onDispose { if (isHeld) currentOnShowOriginal(false) }
    }

    return Comparison(interactionSource) { if (!isHeld) onShowOriginal(!showsOriginal) }
}
