package eu.kanade.tachiyomi.ui.reader.enhancement

import eu.kanade.tachiyomi.ui.reader.enhancement.PageRenderer.ImageSize
import eu.kanade.tachiyomi.ui.reader.enhancement.PageRenderer.Rendering
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences.ImageEnhancement
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import mihon.core.enhancement.ImageEnhancementEngine
import mihon.data.cache.ChapterCache
import okio.Buffer
import okio.ByteString
import okio.ByteString.Companion.encodeUtf8
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class PageEnhancerTest {

    private val stored = HashMap<String, ByteString>()

    private val chapterCache = mockk<ChapterCache> {
        coEvery { getEnhancedImage(any()) } answers { stored[firstArg()] }
        coEvery { putEnhancedImage(any(), any()) } answers { stored[firstArg()] = secondArg() }
        coEvery { removeEnhancedImage(any()) } answers { stored.remove(firstArg<String>()) }
    }

    private val renderer = mockk<PageRenderer> {
        every { progress } returns 0f
        every { isNearlyDone } returns false
        coEvery { measure(any()) } answers { original }
        coEvery { render(any(), any()) } returns Rendering.Done(SHARPER)
    }

    private var original: PageRenderer.ImageSize? = PageRenderer.ImageSize(720, 1080)

    private val conditions = mockk<DeviceConditions> {
        every { pauseReason } returns null
        every { hasMemoryFor(any()) } returns true
    }

    private fun TestScope.enhancer() = PageEnhancer(renderer, conditions, chapterCache, backgroundScope)

    private suspend fun PageEnhancer.candidate(
        image: String = "page",
        mode: ImageEnhancement = ImageEnhancement.LIGHT,
        displayWidth: Int = 1080,
    ) = candidate(Buffer().writeUtf8(image), mode) { _, _ -> displayWidth }

    @BeforeEach
    fun setUp() {
        mockkObject(ImageEnhancementEngine)
        every { ImageEnhancementEngine.isSupported } returns true
    }

    @AfterEach
    fun tearDown() = unmockkAll()

    @Test
    fun `nothing is measured when off or unsupported`() = runTest {
        enhancer().candidate(mode = ImageEnhancement.OFF) shouldBe null
        every { ImageEnhancementEngine.isSupported } returns false
        enhancer().candidate() shouldBe null
        coVerify(exactly = 0) {
            val _ = renderer.measure(any())
        }
    }

    @Test
    fun `looking at an image leaves it whole`() = runTest {
        val image = Buffer().writeUtf8("page")
        enhancer().candidate(image, ImageEnhancement.LIGHT) { _, _ -> 1080 } shouldNotBe null
        image.readUtf8() shouldBe "page"
    }

    @Test
    fun `animated, unreadable and wide images are left`() = runTest {
        original = PageRenderer.ImageSize(1600, 2400)
        enhancer().candidate() shouldBe null
        original = null
        enhancer().candidate() shouldBe null
        coEvery { renderer.measure(any()) } throws IllegalArgumentException("Unknown format")
        enhancer().candidate() shouldBe null
    }

    @Test
    fun `the key tells images, modes and steps apart`() = runTest {
        val enhancer = enhancer()
        val keys = listOf(
            enhancer.candidate(),
            enhancer.candidate(image = "other"),
            enhancer.candidate(mode = ImageEnhancement.BEST),
            enhancer.candidate(mode = ImageEnhancement.STRONG),
            enhancer.candidate(mode = ImageEnhancement.STRONG, displayWidth = 600),
        ).map { it?.key }

        keys.toSet().size shouldBe keys.size
        enhancer.candidate()?.key shouldBe keys.first()
    }

    @Test
    fun `a page is made once and then cached`() = runTest {
        val enhancer = enhancer()
        val page = enhancer.candidate()!!
        enhancer.cached(page) shouldBe null

        enhancer.enhance(page) { 0 } shouldBe SHARPER
        enhancer.enhance(page) { 0 } shouldBe SHARPER
        enhancer.cached(page) shouldBe SHARPER
        verifyRenders(1)
    }

    @Test
    fun `callers waiting for the same page share it`() = runTest {
        val enhancer = enhancer()
        val page = enhancer.candidate()!!
        val made = CompletableDeferred<Unit>()
        coEvery { renderer.render(any(), any()) } coAnswers {
            made.await()
            Rendering.Done(SHARPER)
        }
        val jobs = List(2) { launch { enhancer.enhance(page) { 0 } shouldBe SHARPER } }
        runCurrent()
        made.complete(Unit)
        jobs.forEach { it.join() }

        verifyRenders(1)
    }

    @Test
    fun `duplicates share retries even when the cache is unavailable`() = runTest {
        val enhancer = enhancer()
        val page = enhancer.candidate()!!
        coEvery { renderer.render(any(), any()) } coAnswers {
            delay(100)
            error("decode failed")
        }
        val jobs = List(2) { launch { enhancer.enhance(page) { 0 } shouldBe null } }
        advanceTimeBy(29_000)
        verifyRenders(1)
        jobs.forEach { it.join() }
        verifyRenders(3)
    }

    @Test
    fun `leaving a prefetched page keeps a visible subscriber and its progress`() = runTest {
        val enhancer = enhancer()
        val page = enhancer.candidate()!!
        val status = MutableStateFlow<EnhancementStatus?>(null)
        every { renderer.progress } returns 0.5f
        coEvery { renderer.render(any(), any()) } coAnswers {
            delay(4_000)
            Rendering.Done(SHARPER)
        }
        val first = launch { val _ = enhancer.enhance(page) { 1 } }
        val second = launch { enhancer.enhance(page, status) { 0 } shouldBe SHARPER }
        advanceTimeBy(2_500)
        first.cancelAndJoin()
        status.value shouldBe EnhancementStatus.Progress(0.5f)
        second.join()
        verifyRenders(1)
    }

    @Test
    fun `a damaged copy is removed and made again`() = runTest {
        val enhancer = enhancer()
        val page = enhancer.candidate()!!
        val whole = SHARPER.withChecksum()
        val changed = Buffer().write(whole.substring(0, whole.size - 1)).writeUtf8("?").readByteString()
        for (damaged in listOf("damaged".encodeUtf8(), whole.substring(0, whole.size - 1), changed)) {
            stored[page.key] = damaged
            enhancer.cached(page) shouldBe null
            stored.size shouldBe 0
        }
        stored[page.key] = changed

        enhancer.cached(page) shouldBe null
        stored.size shouldBe 0
        enhancer.enhance(page) { 0 } shouldBe SHARPER
    }

    @Test
    fun `a failure is tried again after a pause, up to a point`() = runTest {
        for (failure in listOf(IllegalStateException(), OutOfMemoryError(), UnsatisfiedLinkError())) {
            val enhancer = enhancer()
            val page = enhancer.candidate(image = failure.toString())!!
            coEvery { renderer.render(page.image, any()) } throws failure andThen Rendering.Done(SHARPER)
            enhancer.enhance(page) { 0 } shouldBe SHARPER

            val hopeless = enhancer.candidate(image = "never $failure")!!
            coEvery { renderer.render(hopeless.image, any()) } throws failure
            enhancer.enhance(hopeless) { 0 } shouldBe null
            enhancer.enhance(hopeless) { 0 } shouldBe null
            verifyRenders(3, hopeless.image)

            // Opening the reader again starts over
            enhancer.release()
            coEvery { renderer.render(hopeless.image, any()) } returns Rendering.Done(SHARPER)
            enhancer.enhance(hopeless) { 0 } shouldBe SHARPER
        }
    }

    @Test
    fun `a page the models can't take is left for good`() = runTest {
        val enhancer = enhancer()
        val page = enhancer.candidate()!!
        coEvery { renderer.render(any(), any()) } returns Rendering.Skipped(SkipReason.TRANSPARENT)
        enhancer.enhance(page) { 0 } shouldBe null
        enhancer.enhance(page) { 0 } shouldBe null
        verifyRenders(1)
    }

    @Test
    fun `a copy that couldn't be shown is made again`() = runTest {
        val enhancer = enhancer()
        val page = enhancer.candidate()!!
        enhancer.enhance(page) { 0 } shouldBe SHARPER
        enhancer.discard(page)
        runCurrent()

        enhancer.cached(page) shouldBe null
        enhancer.enhance(page) { 0 } shouldBe SHARPER
        verifyRenders(2)
    }

    @Test
    fun `the status follows the page`() = runTest {
        val enhancer = enhancer()
        val status = MutableStateFlow<EnhancementStatus?>(null)
        val page = enhancer.candidate()!!
        every { conditions.pauseReason } returns PauseReason.SAVING_POWER
        coEvery { renderer.render(any(), any()) } coAnswers {
            delay(5_000)
            error("")
        }
        val job = launch { enhancer.enhance(page, status) { 0 } shouldBe null }
        runCurrent()
        status.value shouldBe EnhancementStatus.Paused(PauseReason.SAVING_POWER)

        every { conditions.pauseReason } returns null
        advanceTimeBy(11_000)
        status.value shouldBe EnhancementStatus.Working

        advanceTimeBy(10_000)
        status.value shouldBe EnhancementStatus.Retrying

        job.join()
        status.value shouldBe EnhancementStatus.Failed
    }

    @Test
    fun `asking twice doesn't hide that a page is paused`() = runTest {
        val enhancer = enhancer()
        val status = MutableStateFlow<EnhancementStatus?>(null)
        val page = enhancer.candidate()!!
        every { conditions.pauseReason } returns PauseReason.HOT
        val jobs = List(2) { launch { val _ = enhancer.enhance(page, status) { 0 } } }
        runCurrent()
        status.value shouldBe EnhancementStatus.Paused(PauseReason.HOT)
        jobs.forEach { it.cancel() }
    }

    @Test
    fun `a stopped page is waiting again`() = runTest {
        val enhancer = enhancer()
        val status = MutableStateFlow<EnhancementStatus?>(null)
        val page = enhancer.candidate()!!
        coEvery { renderer.render(any(), any()) } coAnswers { awaitCancellation() }
        val job = launch { val _ = enhancer.enhance(page, status) { 0 } }
        runCurrent()
        status.value shouldBe EnhancementStatus.Working
        job.cancelAndJoin()
        status.value shouldBe EnhancementStatus.Waiting
    }

    @Test
    fun `the status says why a page is left as it is`() = runTest {
        suspend fun reason(size: ImageSize?, mode: ImageEnhancement): EnhancementStatus? {
            val status = MutableStateFlow<EnhancementStatus?>(null)
            val enhancer = enhancer()
            coEvery { renderer.measure(any()) } returns size
            enhancer.candidate(Buffer().writeUtf8("page"), mode, status) { _, _ -> 1080 } shouldBe null
            return status.value
        }
        reason(ImageSize(2000, 3000), ImageEnhancement.STRONG) shouldBe
            EnhancementStatus.Skipped(SkipReason.WIDE_ENOUGH)
        reason(ImageSize(720, 30_000), ImageEnhancement.LIGHT) shouldBe EnhancementStatus.Skipped(SkipReason.TOO_LARGE)
        reason(null, ImageEnhancement.LIGHT) shouldBe EnhancementStatus.Skipped(SkipReason.UNSUPPORTED)
        reason(ImageSize(800, 1130), ImageEnhancement.OFF) shouldBe null
    }

    @Test
    fun `a page that can't be stored is still shown`() = runTest {
        coEvery { chapterCache.putEnhancedImage(any(), any()) } throws java.io.IOException("No space")
        val enhancer = enhancer()
        enhancer.enhance(enhancer.candidate()!!) { 0 } shouldBe SHARPER
    }

    @Test
    fun `short memory keeps the original until there's more`() = runTest {
        val enhancer = enhancer()
        val page = enhancer.candidate()!!
        every { conditions.hasMemoryFor(any()) } returns false
        val job = launch { enhancer.enhance(page) { 0 } shouldBe SHARPER }
        advanceTimeBy(300_000)
        verifyRenders(0)

        every { conditions.hasMemoryFor(any()) } returns true
        job.join()
        verifyRenders(1)
    }

    @Test
    fun `a page being made stops when the device gets hot, unless it's nearly done`() = runTest {
        for (isNearlyDone in listOf(false, true)) {
            val enhancer = enhancer()
            val page = enhancer.candidate(image = "$isNearlyDone")!!
            coEvery { renderer.render(page.image, any()) } coAnswers {
                delay(10_000)
                Rendering.Done(SHARPER)
            }
            every { renderer.isNearlyDone } returns isNearlyDone
            every { conditions.pauseReason } returns null
            val job = launch { enhancer.enhance(page) { 0 } shouldBe SHARPER }
            advanceTimeBy(5_000)
            every { conditions.pauseReason } returns PauseReason.HOT
            advanceTimeBy(60_000)
            (enhancer.cached(page) != null) shouldBe isNearlyDone

            every { conditions.pauseReason } returns null
            job.join()
            verifyRenders(if (isNearlyDone) 1 else 2, page.image)
        }
    }

    @Test
    fun `waits while the device is hot or saves power`() = runTest {
        val enhancer = enhancer()
        val page = enhancer.candidate()!!
        every { conditions.pauseReason } returns PauseReason.HOT
        val job = launch {
            val _ = enhancer.enhance(page) { 0 }
        }
        advanceTimeBy(60_000)
        verifyRenders(0)

        every { conditions.pauseReason } returns null
        job.join()
        verifyRenders(1)
    }

    @Test
    fun `cancelling stops the page being made and lets the next one go`() = runTest {
        val enhancer = enhancer()
        val passed = enhancer.candidate(image = "passed")!!
        val next = enhancer.candidate(image = "next")!!
        coEvery { renderer.render(passed.image, any()) } coAnswers { awaitCancellation() }
        val job = launch {
            val _ = enhancer.enhance(passed) { 0 }
        }
        runCurrent()
        job.cancel()

        enhancer.enhance(next) { 1 } shouldBe SHARPER
        enhancer.cached(passed) shouldBe null
        coEvery { renderer.render(passed.image, any()) } returns Rendering.Done(SHARPER)
        enhancer.enhance(passed) { 0 } shouldBe SHARPER
    }

    private fun verifyRenders(count: Int, image: ByteString? = null) = coVerify(exactly = count) {
        val _ = renderer.render(image ?: any(), any())
    }

    private companion object {
        val SHARPER = "sharper page".encodeUtf8()
    }
}
