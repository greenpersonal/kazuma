package eu.kanade.tachiyomi.ui.updates

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class UpdateSelectionTest {
    @Test
    fun `Selecting after group selection does not extend from the start`() {
        val group = setOf(85L, 86L, 87L)
        updateSelection(group, null, 2, true, (1L..87L).toList()) shouldBe group + 2L
    }

    @Test
    fun `Only displayed chapters participate in a range`() {
        val visible = listOf(5L, 3L, 9L)
        updateSelection(setOf(9), 9, 5, true, visible) shouldBe visible.toSet()
        updateSelection(setOf(1), 1, 5, true, visible) shouldBe setOf(1L, 5L)
        updateSelection(setOf(5), 5, 9, true, emptyList()) shouldBe setOf(5L, 9L)
    }
}
