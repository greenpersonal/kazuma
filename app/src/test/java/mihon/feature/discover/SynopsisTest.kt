package mihon.feature.discover

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class SynopsisTest {
    @Test
    fun separatesEndNotes() {
        val (story, notes) = splitSynopsis("Story.\n\n(Source: Publisher)\n*Notes:*\n- Award")
        story shouldBe "Story."
        notes shouldBe "(Source: Publisher)\nNotes:\n- Award"
    }

    @Test
    fun preservesPlainTextAndLeadingNotes() {
        listOf("The source: a spring.", "Notes: a diary", null).forEach { text ->
            splitSynopsis(text) shouldBe (text to null)
        }
    }
}
