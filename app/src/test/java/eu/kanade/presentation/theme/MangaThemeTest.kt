package eu.kanade.presentation.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import eu.kanade.domain.ui.MangaColors
import eu.kanade.domain.ui.MangaPalette
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class MangaThemeTest {
    @Test
    fun paletteModesPreserveBaseSurfacesAndBlackBackgrounds() {
        val seed = Color(0xffd55638)
        val base = lightColorScheme()
        val colors = MangaPalette.entries.map { style ->
            val accents = mangaColorScheme(base, seed, false, false, MangaColors.ACCENTS, style)
            accents.surface shouldBe base.surface
            val full = mangaColorScheme(darkColorScheme(), seed, true, true, MangaColors.FULL, style)
            full.background shouldBe Color.Black
            mangaColorScheme(base, seed, false, false, MangaColors.OFF, style) shouldBe base
            listOf(accents.primary, accents.secondary, accents.tertiary, accents.primaryContainer)
        }
        colors.distinct().size shouldBe MangaPalette.entries.size
    }

    @Test
    fun neutralAndTransparentCoversFallBack() {
        coverSeed(intArrayOf(-1, 0xff222222.toInt(), 0x00ff0000)) shouldBe null
        coverSeed(IntArray(0)) shouldBe null
        coverSeed(IntArray(2304) { if (it == 0) 0xff00ffff.toInt() else -1 }) shouldBe null
    }

    @Test
    fun selectsTheDominantHueAcrossTheRedBoundary() {
        val red = 0xffff0001.toInt()
        val blue = 0xff0000ff.toInt()
        coverSeed(intArrayOf(-1, red, 0xffff0100.toInt(), blue)) shouldBe red
        coverSeed(intArrayOf(blue, blue, red, -1)) shouldBe blue
    }
}
