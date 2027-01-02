package eu.kanade.tachiyomi.ui.reader.enhancement

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class PriorityTurnsTest {

    private val turns = PriorityTurns()
    private val done = mutableListOf<String>()

    @IgnorableReturnValue
    private fun TestScope.work(name: String, priority: () -> Int) = launch {
        turns.withTurn(priority) {
            delay(10)
            done += name
        }
    }

    @Test
    fun `runs one at a time, the lowest first`() = runTest {
        work("running") { 9 }
        runCurrent()
        work("far") { 5 }
        work("near") { 1 }
        work("middle") { 3 }
        testScheduler.advanceUntilIdle()

        done shouldBe listOf("running", "near", "middle", "far")
        testScheduler.currentTime shouldBe 40
    }

    @Test
    fun `asks for priorities when the turn is passed on`() = runTest {
        var current = 0
        work("running") { 0 }
        runCurrent()
        work("page 1") { kotlin.math.abs(1 - current) }
        work("page 8") { kotlin.math.abs(8 - current) }
        runCurrent()
        current = 8
        testScheduler.advanceUntilIdle()

        done shouldBe listOf("running", "page 8", "page 1")
    }

    @Test
    fun `a page the reader turned to stops another and comes first`() = runTest {
        var current = 0
        val started = mutableListOf<Int>()

        @IgnorableReturnValue
        fun page(index: Int) = launch {
            turns.withTurn({ kotlin.math.abs(index - current) }) {
                started += index
                delay(5000)
                done += "page $index"
            }
        }
        page(1)
        page(4)
        testScheduler.advanceTimeBy(1000)
        current = 4
        testScheduler.advanceTimeBy(300)

        started shouldBe listOf(1, 4)
        testScheduler.advanceUntilIdle()
        done shouldBe listOf("page 4", "page 1")
    }

    @Test
    fun `a page that's nearly done is finished first`() = runTest {
        val running = launch {
            turns.withTurn(priority = { 1 }, isNearlyDone = { testScheduler.currentTime >= 900 }) {
                delay(2000)
                done += "nearly done"
            }
        }
        testScheduler.advanceTimeBy(1000)
        work("visible") { 0 }
        running.join()
        testScheduler.advanceUntilIdle()

        done shouldBe listOf("nearly done", "visible")
    }

    @Test
    fun `a cancelled caller gives its place up, waiting or running`() = runTest {
        val running = launch { turns.withTurn({ 0 }) { awaitCancellation() } }
        runCurrent()
        val waiting = work("cancelled") { 1 }
        work("next") { 2 }
        runCurrent()
        waiting.cancel()
        running.cancel()
        testScheduler.advanceUntilIdle()

        done shouldBe listOf("next")
    }

    @Test
    fun `a caller cancelled just as its turn comes passes it on`() = runTest {
        work("first") { 0 }
        runCurrent()
        val second = work("second") { 1 }
        work("third") { 2 }
        testScheduler.advanceTimeBy(10)
        testScheduler.runCurrent()
        second.cancel()
        testScheduler.advanceUntilIdle()

        done shouldBe listOf("first", "third")
    }

    @Test
    fun `a failure passes the turn on`() = runTest {
        shouldThrow<IllegalStateException> { turns.withTurn({ 0 }) { error("failed") } }
        work("next") { 0 }
        testScheduler.advanceUntilIdle()

        done shouldBe listOf("next")
    }
}
