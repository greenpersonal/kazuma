package eu.kanade.presentation.more.settings.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import eu.kanade.domain.ui.MangaColors
import eu.kanade.domain.ui.MangaPalette
import eu.kanade.domain.ui.model.AppTheme
import eu.kanade.presentation.theme.getThemeColorScheme
import eu.kanade.presentation.theme.mangaColorScheme
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

private val samples = listOf(
    Color(0xffd55638) to MR.strings.cover_palette_coral,
    Color(0xffd5a529) to MR.strings.cover_palette_gold,
    Color(0xff009d85) to MR.strings.cover_palette_teal,
    Color(0xff366dda) to MR.strings.cover_palette_blue,
    Color(0xff993bca) to MR.strings.cover_palette_purple,
)

@Composable
internal fun CoverPaletteDialog(
    initial: MangaPalette,
    mode: MangaColors,
    appTheme: AppTheme,
    amoled: Boolean,
    onDismiss: () -> Unit,
    onApply: (MangaPalette) -> Unit,
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    var dark by rememberSaveable { mutableStateOf(systemDark) }
    var selected by rememberSaveable { mutableStateOf(initial) }
    var sample by rememberSaveable { mutableIntStateOf(0) }
    val seed = samples[sample].first
    val base = remember(context, dark, amoled, appTheme) { getThemeColorScheme(context, appTheme, dark, amoled) }
    val schemes = remember(seed, base, dark, amoled, mode) {
        MangaPalette.entries.associateWith { mangaColorScheme(base, seed, dark, amoled, mode, it) }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            BoxWithConstraints(Modifier.fillMaxWidth().heightIn(max = 680.dp)) {
                val compact = maxHeight < 480.dp
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(MR.strings.cover_palette_style),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        TextButton(onClick = { dark = !dark }) {
                            Text(stringResource(if (dark) MR.strings.theme_light else MR.strings.theme_dark))
                        }
                    }
                    val preview: @Composable () -> Unit = {
                        PalettePreview(schemes.getValue(selected), sample) { sample = it }
                    }
                    if (!compact) preview()
                    LazyColumn(
                        modifier = Modifier.weight(1f, fill = false).selectableGroup(),
                        state = rememberLazyListState(if (compact) 0 else (initial.ordinal - 2).coerceAtLeast(0)),
                    ) {
                        if (compact) item { preview() }
                        items(MangaPalette.entries, key = { it.name }) { style ->
                            val scheme = schemes.getValue(style)
                            val active = style == selected
                            Row(
                                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                                    .background(
                                        if (active) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                                    )
                                    .selectable(active, role = Role.RadioButton) { selected = style }
                                    .heightIn(min = 50.dp).padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = active, onClick = null)
                                Text(
                                    stringResource(style.title),
                                    Modifier.weight(1f).padding(horizontal = 10.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    listOf(
                                        scheme.primary,
                                        scheme.secondary,
                                        scheme.tertiary,
                                        scheme.primaryContainer,
                                    ).forEach {
                                        Box(Modifier.size(18.dp).background(it, CircleShape))
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        TextButton(onClick = onDismiss) { Text(stringResource(MR.strings.action_cancel)) }
                        Button(onClick = { onApply(selected) }) { Text(stringResource(MR.strings.action_apply)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PalettePreview(scheme: ColorScheme, sample: Int, onSample: (Int) -> Unit) {
    val seed = samples[sample].first
    Surface(shape = MaterialTheme.shapes.large, color = scheme.surfaceContainer, contentColor = scheme.onSurface) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Canvas(Modifier.size(64.dp, 96.dp).clip(MaterialTheme.shapes.small)) {
                val night = Color(0xff15253d)
                drawRect(Brush.verticalGradient(listOf(night, seed, seed)))
                drawCircle(Color(0xffffedc2), size.width * 0.18f, Offset(size.width * 0.64f, size.height * 0.34f))
                listOf(0.50f, 0.72f).forEach { level ->
                    drawPath(
                        Path().apply {
                            moveTo(0f, size.height * (level + 0.23f))
                            lineTo(size.width, size.height * (level - 0.12f))
                            lineTo(size.width, size.height)
                            lineTo(0f, size.height)
                            close()
                        },
                        night,
                        alpha = if (level < 0.6f) 0.55f else 1f,
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(MR.strings.cover_palette_sample), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(MR.strings.display_mode_chapter, "12"), style = MaterialTheme.typography.bodySmall)
                Surface(shape = CircleShape, color = scheme.primary, contentColor = scheme.onPrimary) {
                    Text(
                        stringResource(MR.strings.action_resume),
                        Modifier.padding(horizontal = 18.dp, vertical = 7.dp),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.Center) {
        samples.forEachIndexed { index, (color, title) ->
            val label = stringResource(title)
            Box(
                Modifier.size(48.dp).semantics { contentDescription = label }
                    .selectable(index == sample, role = Role.RadioButton) { onSample(index) },
                contentAlignment = Alignment.Center,
            ) {
                val ring = if (index ==
                    sample
                ) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                } else {
                    Modifier
                }
                Box(Modifier.size(32.dp).then(ring).padding(4.dp).background(color, CircleShape))
            }
        }
    }
}
