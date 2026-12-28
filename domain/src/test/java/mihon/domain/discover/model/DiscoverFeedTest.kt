package mihon.domain.discover.model

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import kotlin.time.Instant

@Execution(ExecutionMode.CONCURRENT)
class DiscoverFeedTest {

    @Test
    fun `Counts only what was seen, and fades what wasn't`() {
        val feed = DiscoverFeed(
            rows = emptyList(),
            createdAt = Instant.fromEpochSeconds(0),
            timesShown = mapOf(1L to 2, 2L to 3, 3L to 1, 4L to 6),
            seen = setOf(1L, 4L, 5L),
        )
        feed.countShown() shouldBe mapOf(1L to 4, 2L to 2, 4L to 6, 5L to 2)
    }
}
