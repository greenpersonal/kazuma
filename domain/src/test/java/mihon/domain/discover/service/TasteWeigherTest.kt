package mihon.domain.discover.service

import io.kotest.matchers.doubles.shouldBeGreaterThan
import io.kotest.matchers.doubles.shouldBeLessThan
import io.kotest.matchers.shouldBe
import mihon.domain.discover.model.DiscoverFeedback
import mihon.domain.discover.model.ReadingSignals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

@Execution(ExecutionMode.CONCURRENT)
class TasteWeigherTest {

    private val now = Instant.fromEpochSeconds(1_800_000_000)
    private val usual = TasteWeigher(listOf(5.0, 6.0, 7.0, 8.0, 9.0), now)

    @Test
    fun `Not for me counts for a series that was read`() {
        usual.weigh(ReadingSignals(readCount = 20))!! shouldBeGreaterThan 0.0
        usual.weigh(ReadingSignals(readCount = 20, feedback = DiscoverFeedback.NotForMe)) shouldBe -0.5
        usual.weigh(ReadingSignals(isReread = true, feedback = DiscoverFeedback.NotForMe)) shouldBe -0.5
    }

    @Test
    fun `A score counts more than feedback or dropping it`() {
        val liked = usual.weigh(ReadingSignals(score = 9.0))
        liked!! shouldBeGreaterThan 0.0
        usual.weigh(ReadingSignals(score = 9.0, feedback = DiscoverFeedback.NotForMe)) shouldBe liked
        usual.weigh(ReadingSignals(score = 9.0, isDropped = true)) shouldBe liked
        usual.weigh(ReadingSignals(isDropped = true))!! shouldBeLessThan 0.0
    }

    @Test
    fun `Already read says nothing about the taste`() {
        usual.weigh(ReadingSignals(feedback = DiscoverFeedback.AlreadyRead)) shouldBe null
        usual.weigh(ReadingSignals(readCount = 20, feedback = DiscoverFeedback.AlreadyRead)) shouldBe
            usual.weigh(ReadingSignals(readCount = 20))
    }

    @Test
    fun `A reader who gives only high scores dislikes none of them`() {
        val generous = TasteWeigher(List(20) { 10.0 } + List(5) { 9.0 }, now)
        generous.weigh(ReadingSignals(score = 9.0))!! shouldBeGreaterThan 0.0
        generous.weigh(ReadingSignals(score = 5.0))!! shouldBeLessThan 0.0
    }

    @Test
    fun `A single score already says something`() {
        TasteWeigher(listOf(9.0), now).weigh(ReadingSignals(score = 9.0))!! shouldBeGreaterThan 0.0
        TasteWeigher(listOf(3.0), now).weigh(ReadingSignals(score = 3.0))!! shouldBeLessThan 0.0
    }

    @Test
    fun `Scores don't fade, while reading without one does`() {
        val scoredLongAgo = usual.weigh(ReadingSignals(score = 9.0, lastRead = now - 3000.days))!!
        val scoredLately = usual.weigh(ReadingSignals(score = 9.0, lastRead = now))!!
        scoredLongAgo shouldBeGreaterThan 0.9 * usual.weigh(ReadingSignals(score = 9.0))!!
        scoredLately shouldBeGreaterThan scoredLongAgo

        val readLongAgo = usual.weigh(ReadingSignals(readCount = 20, lastRead = now - 3000.days))!!
        val readLately = usual.weigh(ReadingSignals(readCount = 20, lastRead = now))!!
        readLongAgo shouldBeGreaterThan 0.0
        readLongAgo shouldBeLessThan readLately / 2
    }
}
