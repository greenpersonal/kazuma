package eu.kanade.tachiyomi.ui.reader.enhancement

import eu.kanade.tachiyomi.ui.reader.model.InsertPage
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences.ImageEnhancement
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderPageImageView
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import mihon.core.enhancement.ImageEnhancementEngine.Step
import okio.ByteString.Companion.encodeUtf8
import org.junit.jupiter.api.Test

class ViewerEnhancementTest {
    private val page = ReaderPage(0)
    private val copy = "copy".encodeUtf8()
    private val candidate = PageEnhancer.Candidate(
        "original".encodeUtf8(),
        EnhancementPlan(Step.CLEAN, 800, 1200),
        ImageEnhancement.STRONG,
        sourceWidth = 800,
    )
    private val displayed = EnhancementStatus.Enhanced(ImageEnhancement.STRONG, Step.CLEAN)

    @Test
    fun `a split half only becomes enhanced when its own swap succeeds`() = runTest {
        page.chapter = mockk()
        page.enhancementStatus.value = displayed
        val half = InsertPage(page)
        lateinit var pending: ReaderPageImageView.Enhanced
        val job = launch {
            val _ = half.awaitReplacement(candidate, copy, { pending = it }) { error("discarded") }
        }
        runCurrent()
        half.enhancementStatus.value shouldBe EnhancementStatus.Working
        page.enhancementStatus.value shouldBe displayed
        pending.onShown()
        job.join()
        half.enhancementStatus.value shouldBe displayed
        half.compared(true)
        page.enhancementStatus.value shouldBe displayed
        half.enhancementStatus.value shouldBe displayed.copy(original = true)
    }

    @Test
    fun `a failed replacement cannot report success`() = runTest {
        var discarded = false
        page.awaitReplacement(candidate, copy, { it.onError() }) { discarded = true } shouldBe null
        discarded shouldBe true
        page.enhancementStatus.value shouldBe EnhancementStatus.Failed
    }

    @Test
    fun `comparison follows the actual swap and restoration`() = runTest {
        page.enhancementStatus.value = displayed
        val requested = MutableStateFlow(true)
        lateinit var show: () -> Unit
        val job = launch {
            page.compareOriginal(requested) {
                show = it
                awaitCancellation()
            }
        }
        runCurrent()
        page.enhancementStatus.value shouldBe displayed
        show()
        page.enhancementStatus.value shouldBe displayed.copy(original = true)
        job.cancelAndJoin()
        page.enhancementStatus.value shouldBe displayed
    }

    @Test
    fun `failed original decoding resets the request and keeps the copy`() = runTest {
        page.enhancementStatus.value = displayed
        val requested = MutableStateFlow(true)
        page.compareOriginal(requested) {}
        requested.value shouldBe false
        page.enhancementStatus.value shouldBe displayed
        requested.value = true
        page.compareOriginal(requested) { error("decode") }
        requested.value shouldBe false
        page.enhancementStatus.value shouldBe displayed
    }

    @Test
    fun `manual enhancement never overrides safety limits`() {
        SkipReason.entries.filter { EnhancementStatus.Skipped(it).canOverride } shouldBe
            listOf(SkipReason.ORIGINAL_SIZE, SkipReason.WIDE_ENOUGH, SkipReason.WIDE_COLOUR)
    }
}
