package eu.kanade.presentation.reader

import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class ReaderTabFlingTest {
    @Test
    fun verticalFlingDoesNotAnimateAnAlignedTab() = runTest {
        var snaps = 0
        val delegate = object : TargetedFlingBehavior {
            override suspend fun ScrollScope.performFling(
                initialVelocity: Float,
                onRemainingDistanceUpdated: (Float) -> Unit,
            ): Float {
                snaps++
                return 0f
            }
        }
        val scope = object : ScrollScope {
            override fun scrollBy(pixels: Float) = pixels
        }
        var offset = 0f
        with(ReaderTabFling(delegate) { offset }) {
            scope.performFling(0f) shouldBe 0f
            snaps shouldBe 0
            scope.performFling(500f) shouldBe 0f
            snaps shouldBe 1
            offset = 0.2f
            scope.performFling(0f) shouldBe 0f
            snaps shouldBe 2
        }
    }
}
