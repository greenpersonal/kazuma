package eu.kanade.presentation.theme

import android.util.LruCache
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import coil3.asDrawable
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import com.materialkolor.PaletteStyle
import eu.kanade.domain.ui.MangaColors
import eu.kanade.presentation.theme.colorscheme.MonetCompatColorScheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mihon.app.di.appGraph
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaCover
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.presentation.core.util.collectAsState

private val seeds by lazy { LruCache<MangaCover, Color>(128) }

@Composable
internal fun MangaTheme(manga: Manga?, cacheOnly: Boolean = false, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val preferences = context.appGraph.uiPreferences
    val mode by preferences.mangaColors.collectAsState()
    val amoled by preferences.themeDarkAmoled.collectAsState()
    val cover = if (mode == MangaColors.OFF) null else manga?.asMangaCover()
    val seed = key(cover) {
        val color by produceState(cover?.let(seeds::get), cover, cacheOnly) {
            if (cover == null || value != null) return@produceState
            value = withContext(Dispatchers.IO) {
                try {
                    val request = ImageRequest.Builder(context)
                        .data(cover)
                        .size(64, 64)
                        .allowHardware(false)
                        .apply { if (cacheOnly) networkCachePolicy(CachePolicy.DISABLED) }
                        .build()
                    val image = context.imageLoader.execute(request).image ?: return@withContext null
                    val bitmap = image.asDrawable(context.resources).toBitmap(48, 48)
                    val pixels = IntArray(48 * 48)
                    bitmap.getPixels(pixels, 0, 48, 0, 0, 48, 48)
                    val result = coverSeed(pixels)?.let { Color(it) } ?: Color.Unspecified
                    val _ = seeds.put(cover, result)
                    result
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
        }
        color
    }
    val base = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val scheme = remember(base, seed, dark, amoled, mode) {
        if (seed == null || seed == Color.Unspecified) return@remember base
        val tint = MonetCompatColorScheme(seed, PaletteStyle.TonalSpot)
            .getColorScheme(dark, amoled, overrideDarkSurfaceContainers = true)
        if (mode == MangaColors.FULL) {
            val pureBlack = dark && amoled
            fun wash(color: Color, amount: Float) = lerp(color, tint.primary, amount)
            tint.copy(
                background = if (pureBlack) Color.Black else wash(tint.background, 0.04f),
                surface = if (pureBlack) Color.Black else wash(tint.surface, 0.04f),
                surfaceContainerLowest = wash(tint.surfaceContainerLowest, 0.03f),
                surfaceContainerLow = wash(tint.surfaceContainerLow, 0.05f),
                surfaceContainer = wash(tint.surfaceContainer, 0.07f),
                surfaceContainerHigh = wash(tint.surfaceContainerHigh, 0.08f),
                surfaceContainerHighest = wash(tint.surfaceContainerHighest, 0.09f),
            )
        } else {
            base.copy(
                primary = tint.primary,
                onPrimary = tint.onPrimary,
                primaryContainer = tint.primaryContainer,
                onPrimaryContainer = tint.onPrimaryContainer,
                inversePrimary = tint.inversePrimary,
                secondary = tint.secondary,
                onSecondary = tint.onSecondary,
                secondaryContainer = tint.secondaryContainer,
                onSecondaryContainer = tint.onSecondaryContainer,
                tertiary = tint.tertiary,
                onTertiary = tint.onTertiary,
                tertiaryContainer = tint.tertiaryContainer,
                onTertiaryContainer = tint.onTertiaryContainer,
            )
        }
    }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalContentColor provides scheme.onSurface, content = content)
    }
}

// Weight hue groups by chroma so white margins and black line art do not dominate.
internal fun coverSeed(pixels: IntArray): Int? {
    val weights = LongArray(24)
    val samples = IntArray(24)
    val strongest = IntArray(24)
    var colored = 0
    for (pixel in pixels) {
        if (pixel ushr 24 < 160) continue
        val r = pixel shr 16 and 255
        val g = pixel shr 8 and 255
        val b = pixel and 255
        val high = maxOf(r, g, b)
        val delta = high - minOf(r, g, b)
        if (high < 48 || delta < 20) continue
        colored++
        val hue = when (high) {
            r -> (g - b) * 60 / delta
            g -> 120 + (b - r) * 60 / delta
            else -> 240 + (r - g) * 60 / delta
        }
        val bin = (hue + 367) % 360 / 15
        weights[bin] += (delta * delta).toLong()
        if (delta > strongest[bin]) {
            strongest[bin] = delta
            samples[bin] = pixel or 0xff000000.toInt()
        }
    }
    if (colored == 0 || colored < pixels.size / 100) return null
    return samples[weights.indices.maxBy { weights[it] }]
}
