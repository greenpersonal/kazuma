package eu.kanade.presentation.theme

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class MangaThemeTest {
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
