package eu.kanade.tachiyomi.ui.reader.enhancement

import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences.ImageEnhancement
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences.ScaleType
import mihon.core.enhancement.ImageEnhancementEngine.Step
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * What to do to a page, and the size it then has.
 */
data class EnhancementPlan(val step: Step, val width: Int, val height: Int) {

    /** Whether the page would take more memory than can be spared, and is left as it is. */
    val isTooLarge: Boolean get() = width.toLong() * height > MAX_PIXELS
}

/**
 * The plan for a page of [imageWidth] by [imageHeight] shown [displayWidth] wide, or null when the page is best left as
 * it is. A null [displayWidth] is for a page shown pixel for pixel, which has to keep its size.
 *
 * Upscaled and redrawn pages stay at twice their size, more than the screen shows, for zooming in. They only get
 * smaller than that to spare memory. Black and white gains from redrawing until it's well wider than the screen, where
 * colour no longer does.
 */
fun ImageEnhancement.plan(imageWidth: Int, imageHeight: Int, displayWidth: Int?): EnhancementPlan? {
    if (this == ImageEnhancement.OFF || imageWidth <= 0 || imageHeight <= 0) return null
    if (displayWidth != null && displayWidth <= 0) return null

    val ratio = if (displayWidth == null) 1.0 else imageWidth.toDouble() / displayWidth
    val upscaledWidth = upscaledWidth(imageWidth, imageHeight, displayWidth ?: imageWidth)
    val canRedraw = this == ImageEnhancement.STRONG && displayWidth != null && upscaledWidth > imageWidth
    val step = when {
        ratio < UPSCALE_BELOW -> when (this) {
            ImageEnhancement.STRONG -> Step.REDRAW
            ImageEnhancement.BEST -> Step.CLEAN_AND_UPSCALE
            else -> Step.UPSCALE
        }
        ratio <= CLEAN_UP_TO && canRedraw -> Step.REDRAW
        ratio <= CLEAN_UP_TO && this != ImageEnhancement.LIGHT -> Step.CLEAN
        ratio <= REDRAW_BLACK_AND_WHITE_UP_TO && canRedraw -> Step.REDRAW_BLACK_AND_WHITE
        else -> return null
    }
    val width = if (step == Step.CLEAN) imageWidth else upscaledWidth
    val height = (imageHeight.toDouble() * width / imageWidth).roundToInt()
    return EnhancementPlan(step, width, height).takeIf { height > 0 }
}

private fun upscaledWidth(imageWidth: Int, imageHeight: Int, displayWidth: Int): Int {
    val largest = imageWidth * UPSCALE
    val affordable = sqrt(MAX_ZOOM_PIXELS.toDouble() * imageWidth / imageHeight).toInt()
    return affordable.coerceAtLeast(displayWidth).coerceAtMost(largest)
}

/**
 * How wide a pager shows a page of [imageWidth] by [imageHeight] before zooming, or null for pixel for pixel.
 */
fun ScaleType.displayWidth(imageWidth: Int, imageHeight: Int, viewWidth: Int, viewHeight: Int): Int? {
    val fitHeight = (viewHeight.toDouble() * imageWidth / imageHeight).roundToInt()
    return when (this) {
        ScaleType.FIT_SCREEN -> min(viewWidth, fitHeight)
        ScaleType.STRETCH -> max(viewWidth, fitHeight)
        ScaleType.FIT_WIDTH -> viewWidth
        ScaleType.FIT_HEIGHT -> fitHeight
        ScaleType.ORIGINAL_SIZE -> null
        ScaleType.SMART_FIT -> if (imageHeight > imageWidth) viewWidth else fitHeight
    }
}

private const val UPSCALE_BELOW = 0.99
private const val CLEAN_UP_TO = 1.10

private const val REDRAW_BLACK_AND_WHITE_UP_TO = 1.30

// What the models do
private const val UPSCALE = 2

// 64 MB as a bitmap. A long strip gets less than twice its size, as several are in memory.
private const val MAX_ZOOM_PIXELS = 16L * 1024 * 1024

// 128 MB as a bitmap, which is also what the strips of one page may take
private const val MAX_PIXELS = 32L * 1024 * 1024
