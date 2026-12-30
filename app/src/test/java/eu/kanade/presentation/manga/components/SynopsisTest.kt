package eu.kanade.presentation.manga.components

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class SynopsisTest {
    @Test
    fun keepsSourceRatingsBelowSynopsis() {
        val stats = "★★★★☆ 9.1 (328)\n🔖 2,759"
        synopsisFirst("$stats\n\nChidori High") shouldBe "Chidori High\n\n$stats"
        synopsisFirst(stats) shouldBe stats
    }

    @Test
    fun leavesProseAndMarkdownAlone() {
        val text = "★ 2 friends at **Chidori High**\n\nChapter one"
        synopsisFirst(text) shouldBe text
    }
}
