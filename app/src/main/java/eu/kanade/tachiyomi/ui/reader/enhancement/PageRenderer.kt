package eu.kanade.tachiyomi.ui.reader.enhancement

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import ca.mpreg.imagedecoder.ImageDecoder
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mihon.core.enhancement.ImageEnhancementEngine
import okio.Buffer
import okio.ByteString
import java.io.ByteArrayOutputStream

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
    fun measure(image: ByteString): ImageSize? {
        return ImageDecoder.open(image.inputStream()).use { decoder ->
            val isHdr = decoder.isHdr || decoder.hdrKind != ImageDecoder.HdrKind.NONE
            if (isHdr || decoder.isAnimated) null else ImageSize(decoder.width, decoder.height)
        }
    }

    /**
     * The [image] as [plan] has it, or null when it has transparency.
     */
    suspend fun render(image: ByteString, plan: EnhancementPlan): ByteArray? = withContext(Dispatchers.Default) {
        val input = ImageDecoder.open(image.inputStream()).use { it.decodeToBitmap() }
        try {
            val output = createBitmap(plan.width, plan.height)
            try {
                if (!engine.run(input, output, plan.step)) return@withContext null
                val encoded = ByteArrayOutputStream()
                check(output.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, encoded)) { "Couldn't encode the page" }
                encoded.toByteArray()
            } finally {
                output.recycle()
            }
        } finally {
            input.recycle()
        }
    }

    suspend fun release() = engine.unload()

    private fun ByteString.inputStream() = Buffer().write(this).inputStream()
}

// Lossless formats take several times as long to encode as the page does to enhance on a fast GPU
private const val JPEG_QUALITY = 95
