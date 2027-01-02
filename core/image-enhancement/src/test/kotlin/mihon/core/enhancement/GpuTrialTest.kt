package mihon.core.enhancement

import io.kotest.matchers.shouldBe
import mihon.core.enhancement.GpuTrial.Exit
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class GpuTrialTest {

    @TempDir
    lateinit var directory: File

    private var installedAt = 1L
    private var exit = Exit.ENDED

    /** A trial in a new start of the app. */
    private fun trial() = GpuTrial(File(directory, "trial"), { installedAt }, { exit })

    @Test
    fun `a trial that ends leaves nothing behind`() {
        exit = Exit.CRASHED
        trial().run {
            start() shouldBe true
            end()
        }
        trial().start() shouldBe true
    }

    @Test
    fun `a crash keeps the GPU off until an update`() {
        trial().start() shouldBe true
        exit = Exit.CRASHED
        trial().start() shouldBe false
        exit = Exit.ENDED
        trial().start() shouldBe false

        installedAt = 2
        trial().start() shouldBe true
    }

    @Test
    fun `ending the app gives the GPU another chance`() {
        trial().start() shouldBe true
        trial().run {
            start() shouldBe true
            end()
        }
        repeat(3) { trial().start() shouldBe true }
        trial().start() shouldBe false
    }

    @Test
    fun `an unknown end is given one more chance`() {
        exit = Exit.UNKNOWN
        trial().start() shouldBe true
        trial().start() shouldBe true
        trial().start() shouldBe false
    }

    @Test
    fun `a damaged file counts for nothing`() {
        File(directory, "trial").writeText("?")
        trial().start() shouldBe true
    }
}
