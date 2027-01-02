package eu.kanade.tachiyomi.ui.reader.enhancement

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import ca.mpreg.imagedecoder.ImageDecoder
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mihon.core.enhancement.ImageEnhancementEngine
import mihon.core.enhancement.ImageEnhancementEngine.Result
import okio.Buffer
import okio.ByteString
import kotlin.time.Duration

/**
 * Decodes pages, runs the models on them and encodes the result.
 */
@Inject
class PageRenderer(context: Context) {

    class ImageSize(val width: Int, val height: Int)

    private val engine = ImageEnhancementEngine(context)

    /**
     * The size of [image] when it's one the models can take, else null, as for an animation or an HDR image.
     */
    suspend fun measure(image: ByteString): ImageSize? = withContext(Dispatchers.Default) {
        ImageDecoder.open(image.inputStream()).use { decoder ->
            val isHdr = decoder.isHdr || decoder.hdrKind != ImageDecoder.HdrKind.NONE
            if (isHdr || decoder.isAnimated) null else ImageSize(decoder.width, decoder.height)
        }
    }

    sealed interface Rendering {
        class Done(val image: ByteString) : Rendering

        /** The models can't or shouldn't take the page. */
        class Skipped(val reason: SkipReason) : Rendering
    }

    @Volatile
    private var isRunning = false

    val progress: Float get() = if (isRunning) engine.progress else 0f

    /**
     * Whether the page being rendered takes less time to finish than is worth stopping it for.
     */
    val isNearlyDone: Boolean get() = isRunning && engine.progress >= NEARLY_DONE

    /**
     * The [image] as [plan] has it.
     */
    suspend fun render(image: ByteString, plan: EnhancementPlan): Rendering = withContext(Dispatchers.Default) {
        val input = ImageDecoder.open(image.inputStream()).use { it.decodeToBitmap() }
        try {
            val output = createBitmap(plan.width, plan.height)
            try {
                isRunning = true
                val result = engine.run(input, output, plan.step)
                when (result) {
                    Result.DONE -> Unit
                    Result.TRANSPARENT -> return@withContext Rendering.Skipped(SkipReason.TRANSPARENT)
                    Result.COLOUR -> return@withContext Rendering.Skipped(SkipReason.WIDE_COLOUR)
                }
                val encoded = Buffer()
                check(output.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, encoded.outputStream())) {
                    "Couldn't encode the page"
                }
                Rendering.Done(encoded.readByteString())
            } finally {
                isRunning = false
                output.recycle()
            }
        } finally {
            input.recycle()
        }
    }

    fun hold(duration: Duration) = engine.hold(duration)

    suspend fun release() = engine.unload()

    private fun ByteString.inputStream() = Buffer().write(this).inputStream()
}

// Lossless formats take several times as long to encode as the page does to enhance on a fast GPU
private const val JPEG_QUALITY = 95

private const val NEARLY_DONE = 0.8f
