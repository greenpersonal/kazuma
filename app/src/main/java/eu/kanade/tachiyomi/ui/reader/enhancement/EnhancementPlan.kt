package eu.kanade.tachiyomi.ui.reader.enhancement

import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences.ImageEnhancement
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences.ScaleType
import mihon.core.enhancement.ImageEnhancementEngine.Step
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * What to do to a page, and the size it then has.
 */
data class EnhancementPlan(val step: Step, val width: Int, val height: Int)

/**
 * The plan for a page of [imageWidth] by [imageHeight] shown [displayWidth] wide, or null when the page is best left as
 * it is.
 *
 * Only a page narrower than it's shown gains from upscaling or redrawing. One about as wide still gains from losing compression
 * marks, and keeps its size. A wider one hides them as it shrinks, and a copy as wide as the screen would lose the
 * detail zooming in shows.
 */
fun ImageEnhancement.plan(imageWidth: Int, imageHeight: Int, displayWidth: Int): EnhancementPlan? {
    if (this == ImageEnhancement.OFF || imageWidth <= 0 || imageHeight <= 0 || displayWidth <= 0) return null

    val ratio = imageWidth.toDouble() / displayWidth
    val plan = when {
        ratio < UPSCALE_BELOW -> {
            val width = min(displayWidth, imageWidth * MAX_UPSCALE)
            EnhancementPlan(
                step = when (this) {
                    ImageEnhancement.STRONG -> Step.REDRAW
                    ImageEnhancement.BEST -> Step.CLEAN_AND_UPSCALE
                    else -> Step.UPSCALE
                },
                width = width,
                height = (imageHeight.toDouble() * width / imageWidth).roundToInt(),
            )
        }
        ratio <= CLEAN_UP_TO && this != ImageEnhancement.LIGHT -> {
            EnhancementPlan(Step.CLEAN, imageWidth, imageHeight)
        }
        else -> null
    }
    return plan?.takeIf { it.height > 0 && it.width.toLong() * it.height <= MAX_PIXELS }
}

/**
 * How wide a pager shows a page of [imageWidth] by [imageHeight] before zooming.
 */
fun ScaleType.displayWidth(imageWidth: Int, imageHeight: Int, viewWidth: Int, viewHeight: Int): Int {
    val fitHeight = (viewHeight.toDouble() * imageWidth / imageHeight).roundToInt()
    return when (this) {
        ScaleType.FIT_SCREEN -> min(viewWidth, fitHeight)
        ScaleType.STRETCH -> max(viewWidth, fitHeight)
        ScaleType.FIT_WIDTH -> viewWidth
        ScaleType.FIT_HEIGHT -> fitHeight
        ScaleType.ORIGINAL_SIZE -> imageWidth
        ScaleType.SMART_FIT -> if (imageHeight > imageWidth) viewWidth else fitHeight
    }
}

private const val UPSCALE_BELOW = 0.99
private const val CLEAN_UP_TO = 1.10

// As far as the model upscales
private const val MAX_UPSCALE = 2

// 128 MB as a bitmap, which is also what the strips of one page may take
private const val MAX_PIXELS = 32L * 1024 * 1024
