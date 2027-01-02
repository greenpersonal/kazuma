package eu.kanade.tachiyomi.ui.reader.enhancement

import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences.ImageEnhancement
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences.ScaleType
import io.kotest.matchers.shouldBe
import mihon.core.enhancement.ImageEnhancementEngine.Step
import org.junit.jupiter.api.Test

class EnhancementPlanTest {

    @Test
    fun `off leaves every page`() {
        for (width in listOf(400, 800, 1080, 2000)) {
            ImageEnhancement.OFF.plan(width, 1500, displayWidth = 1080) shouldBe null
        }
    }

    @Test
    fun `narrow pages are doubled for zooming in`() {
        ImageEnhancement.LIGHT.plan(800, 1130, displayWidth = 1080) shouldBe
            EnhancementPlan(Step.UPSCALE, 1600, 2260)
        ImageEnhancement.BEST.plan(800, 1130, displayWidth = 1080) shouldBe
            EnhancementPlan(Step.CLEAN_AND_UPSCALE, 1600, 2260)
        ImageEnhancement.STRONG.plan(800, 1130, displayWidth = 1080) shouldBe
            EnhancementPlan(Step.REDRAW, 1600, 2260)
    }

    @Test
    fun `steps change with the width shown`() {
        fun steps(imageWidth: Int) = listOf(ImageEnhancement.LIGHT, ImageEnhancement.BEST, ImageEnhancement.STRONG)
            .map { it.plan(imageWidth, 1500, displayWidth = 1000)?.step }

        steps(989) shouldBe listOf(Step.UPSCALE, Step.CLEAN_AND_UPSCALE, Step.REDRAW)
        steps(990) shouldBe listOf(null, Step.CLEAN, Step.REDRAW)
        steps(1100) shouldBe listOf(null, Step.CLEAN, Step.REDRAW)
        steps(1101) shouldBe listOf(null, null, Step.REDRAW_BLACK_AND_WHITE)
        steps(1300) shouldBe listOf(null, null, Step.REDRAW_BLACK_AND_WHITE)
        steps(1301) shouldBe listOf(null, null, null)
    }

    @Test
    fun `cleaned pages keep their size`() {
        ImageEnhancement.BEST.plan(1100, 1600, displayWidth = 1080) shouldBe EnhancementPlan(Step.CLEAN, 1100, 1600)
    }

    @Test
    fun `pages shown pixel for pixel keep their size`() {
        ImageEnhancement.LIGHT.plan(800, 1200, displayWidth = null) shouldBe null
        ImageEnhancement.STRONG.plan(800, 1200, displayWidth = null) shouldBe EnhancementPlan(Step.CLEAN, 800, 1200)
    }

    @Test
    fun `long strips are doubled only as far as memory allows`() {
        ImageEnhancement.STRONG.plan(720, 3000, displayWidth = 1080) shouldBe EnhancementPlan(Step.REDRAW, 1440, 6000)
        ImageEnhancement.STRONG.plan(720, 8000, displayWidth = 1080) shouldBe EnhancementPlan(Step.REDRAW, 1228, 13644)
        ImageEnhancement.STRONG.plan(720, 12_000, displayWidth = 1080) shouldBe
            EnhancementPlan(Step.REDRAW, 1080, 18000)
        ImageEnhancement.STRONG.plan(1080, 20_000, displayWidth = 1080) shouldBe
            EnhancementPlan(Step.CLEAN, 1080, 20000)
    }

    @Test
    fun `pages too large to hold or without a size are left`() {
        ImageEnhancement.LIGHT.plan(720, 30_000, displayWidth = 1080)?.isTooLarge shouldBe true
        ImageEnhancement.STRONG.plan(1080, 20_000, displayWidth = 1080)?.isTooLarge shouldBe false
        ImageEnhancement.LIGHT.plan(800, 1130, displayWidth = 0) shouldBe null
        ImageEnhancement.LIGHT.plan(0, 0, displayWidth = 1080) shouldBe null
    }

    @Test
    fun `display width follows the scale type`() {
        fun width(type: ScaleType, imageWidth: Int = 800, imageHeight: Int = 1200) =
            type.displayWidth(imageWidth, imageHeight, viewWidth = 1000, viewHeight = 1200)

        width(ScaleType.FIT_SCREEN) shouldBe 800
        width(ScaleType.STRETCH) shouldBe 1000
        width(ScaleType.FIT_WIDTH) shouldBe 1000
        width(ScaleType.FIT_HEIGHT) shouldBe 800
        width(ScaleType.ORIGINAL_SIZE) shouldBe null
        width(ScaleType.SMART_FIT) shouldBe 1000
        width(ScaleType.SMART_FIT, imageWidth = 1200, imageHeight = 600) shouldBe 2400
    }
}
