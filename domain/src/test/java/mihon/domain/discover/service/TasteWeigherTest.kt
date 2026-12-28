package mihon.domain.discover.service

import io.kotest.matchers.shouldBe
import mihon.domain.discover.model.DiscoverFeedback
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode

@Execution(ExecutionMode.CONCURRENT)
class TasteWeigherTest {

    @Test
    fun `Not for me counts for a series that was read`() {
        TasteWeigher.weigh(readCount = 20) shouldBe 0.3
        TasteWeigher.weigh(readCount = 20, feedback = DiscoverFeedback.NotForMe) shouldBe -0.5
        TasteWeigher.weigh(isReread = true, feedback = DiscoverFeedback.NotForMe) shouldBe -0.5
    }

    @Test
    fun `A score counts more than feedback`() {
        TasteWeigher.weigh(score = 1.2, feedback = DiscoverFeedback.NotForMe) shouldBe 1.2
    }

    @Test
    fun `Already read says nothing about the taste`() {
        TasteWeigher.weigh(feedback = DiscoverFeedback.AlreadyRead) shouldBe null
        TasteWeigher.weigh(readCount = 20, feedback = DiscoverFeedback.AlreadyRead) shouldBe 0.3
    }
}
