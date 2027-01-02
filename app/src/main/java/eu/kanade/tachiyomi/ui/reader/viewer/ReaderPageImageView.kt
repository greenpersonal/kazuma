package eu.kanade.tachiyomi.ui.reader.viewer

import android.content.Context
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.drawable.Animatable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.annotation.AttrRes
import androidx.annotation.CallSuper
import androidx.annotation.StyleRes
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.os.postDelayed
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import coil3.asDrawable
import coil3.dispose
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.Disposable
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Precision
import coil3.size.SizeResolver
import coil3.size.ViewSizeResolver
import com.davemorrissey.labs.subscaleview.ImageSource
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView.EASE_IN_OUT_QUAD
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView.EASE_OUT_QUAD
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView.SCALE_TYPE_CENTER_INSIDE
import com.github.chrisbanes.photoview.PhotoView
import eu.kanade.tachiyomi.data.coil.ImageDecoder
import eu.kanade.tachiyomi.data.coil.cropBorders
import eu.kanade.tachiyomi.data.coil.webtoonStrips
import eu.kanade.tachiyomi.ui.reader.viewer.webtoon.WebtoonStripImageView
import eu.kanade.tachiyomi.util.system.animatorDurationScale
import eu.kanade.tachiyomi.util.view.isVisibleOnScreen
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import logcat.LogPriority
import okio.Buffer
import okio.BufferedSource
import okio.ByteString
import tachiyomi.core.common.util.system.logcat
import kotlin.coroutines.resume
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * A wrapper view for showing page image.
 *
 * Animated image will be drawn by [PhotoView] while [SubsamplingScaleImageView] will take non-animated image.
 *
 * @param isWebtoon if true, [WebtoonStripImageView] will be used instead of [SubsamplingScaleImageView]
 * and [AppCompatImageView] will be used instead of [PhotoView]
 */
open class ReaderPageImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    @AttrRes defStyleAttrs: Int = 0,
    @StyleRes defStyleRes: Int = 0,
    private val isWebtoon: Boolean = false,
) : FrameLayout(context, attrs, defStyleAttrs, defStyleRes) {

    private var pageView: View? = null

    val readerZoom: Float
        get() {
            val image = pageView as? SubsamplingScaleImageView ?: return 1f
            return if (image.isReady && image.minScale > 0f) image.scale / image.minScale else 1f
        }

    private var isTouched = false

    private var isLandscapeZoomPending = false

    /**
     * The reader's grayscale and inverted colours for the page image alone, so the transition and error views
     * keep theirs - see [LocalPageColorFilter].
     */
    var pageColorFilter: ColorFilter? = null
        set(value) {
            if (field == value) return
            field = value
            applyPageColorFilter()
        }

    private fun applyPageColorFilter(view: View? = pageView) {
        val filter = pageColorFilter
        when (view) {
            is ImageView -> view.colorFilter = filter
            is WebtoonStripImageView -> view.colorFilter = filter
            // Drawn with its own paints: a layer takes the filter instead, as wide as the screen it fills.
            is SubsamplingScaleImageView -> view.setLayerType(
                if (filter == null) LAYER_TYPE_NONE else LAYER_TYPE_HARDWARE,
                filter?.let { Paint().apply { colorFilter = it } },
            )
        }
    }

    private var stripRequest: Disposable? = null

    private var config: Config? = null

    /** What to do when the sharper copy given to the paged view can't be shown, or null when that has the original. */
    private var onPagedCopyError: ((Throwable) -> Unit)? = null
    private var onPagedShown: () -> Unit = {}

    var onImageLoaded: (() -> Unit)? = null
    var onImageLoadError: ((Throwable?) -> Unit)? = null
    var onScaleChanged: ((newScale: Float) -> Unit)? = null
    var onViewClicked: (() -> Unit)? = null

    /**
     * For automatic background. Will be set as background color when [onImageLoaded] is called.
     */
    var pageBackground: Drawable? = null

    @CallSuper
    open fun onImageLoaded() {
        onImageLoaded?.invoke()
        background = pageBackground
    }

    @CallSuper
    open fun onImageLoadError(error: Throwable?) {
        onImageLoadError?.invoke(error)
    }

    @CallSuper
    open fun onScaleChanged(newScale: Float) {
        onScaleChanged?.invoke(newScale)
    }

    @CallSuper
    open fun onViewClicked() {
        onViewClicked?.invoke()
    }

    /**
     * Called for every step of a zoom or pan, and ahead of one that starts after [delay].
     */
    open fun onMovement(delay: Duration = Duration.ZERO) = Unit

    /** Zooms by [factor], keeping the image point at [x], [y] of this view in place. */
    fun zoomBy(factor: Float, x: Float, y: Float) {
        when (val view = pageView) {
            is SubsamplingScaleImageView -> {
                if (!view.isReady) return
                val newScale = (view.scale * factor).coerceIn(view.minScale, view.maxScale)
                // The image point under x, y has to stay there, so the new centre is that point less the offset
                // from the view's centre to x, y, in image pixels at the new scale
                val focus = view.viewToSourceCoord(x, y) ?: return
                view.setScaleAndCenter(
                    newScale,
                    PointF(
                        focus.x - (x - view.width / 2f) / newScale,
                        focus.y - (y - view.height / 2f) / newScale,
                    ),
                )
                onScaleChanged(newScale)
            }
            is PhotoView -> {
                val newScale = (view.scale * factor).coerceIn(view.minimumScale, view.maximumScale)
                view.setScale(newScale, x, y, false)
                onScaleChanged(view.scale)
            }
        }
    }

    open fun onPageSelected(forward: Boolean) {
        with(pageView as? SubsamplingScaleImageView) {
            if (this == null) return
            if (isReady) {
                landscapeZoom(forward)
            } else {
                setOnImageEventListener(
                    object : SubsamplingScaleImageView.DefaultOnImageEventListener() {
                        override fun onReady() {
                            setupZoom(config)
                            landscapeZoom(forward)
                            this@ReaderPageImageView.onImageLoaded()
                        }

                        override fun onImageLoaded() = onPagedShown()

                        override fun onImageLoadError(e: Exception) = onPagedError(e)

                        override fun onTileLoadError(e: Exception) = onPagedTileError(e)
                    },
                )
            }
        }
    }

    private fun SubsamplingScaleImageView.landscapeZoom(forward: Boolean) {
        if (
            config != null &&
            config!!.landscapeZoom &&
            config!!.minimumScaleType == SCALE_TYPE_CENTER_INSIDE &&
            sWidth > sHeight &&
            scale == minScale
        ) {
            onMovement(LANDSCAPE_ZOOM_DELAY_MS.milliseconds)
            isLandscapeZoomPending = handler?.postDelayed(LANDSCAPE_ZOOM_DELAY_MS) {
                isLandscapeZoomPending = false
                val point = when (config!!.zoomStartPosition) {
                    ZoomStartPosition.LEFT -> if (forward) PointF(0F, 0F) else PointF(sWidth.toFloat(), 0F)
                    ZoomStartPosition.RIGHT -> if (forward) PointF(sWidth.toFloat(), 0F) else PointF(0F, 0F)
                    ZoomStartPosition.CENTER -> center
                }

                val targetScale = height.toFloat() / sHeight.toFloat()
                (animateScaleAndCenter(targetScale, point) ?: return@postDelayed)
                    .withDuration(500)
                    .withEasing(EASE_IN_OUT_QUAD)
                    .withInterruptible(true)
                    .start()
            } != null
        }
    }

    fun setImage(drawable: Drawable, config: Config) {
        this.config = config
        if (drawable is Animatable) {
            prepareAnimatedImageView()
            setAnimatedImage(drawable, config)
        } else {
            prepareNonAnimatedImageView()
            setNonAnimatedImage(drawable, config)
        }
    }

    fun setImage(source: BufferedSource, isAnimated: Boolean, config: Config) {
        this.config = config
        if (isAnimated) {
            prepareAnimatedImageView()
            setAnimatedImage(source, config)
        } else if (isWebtoon) {
            prepareStripImageView()
            setStripImage(source, config)
        } else {
            prepareNonAnimatedImageView()
            setNonAnimatedImage(source, config)
        }
    }

    /**
     * A sharper copy of a page, [image], and the page as it was, [original]. [onError] is called when the copy can't be
     * shown, once the original is in its place.
     */
    class Enhanced(val image: ByteString, val original: ByteString, val onShown: () -> Unit, val onError: () -> Unit)

    /**
     * Shows a sharper copy of the page.
     */
    fun setEnhancedImage(enhanced: Enhanced, config: Config) {
        this.config = config
        val source = Buffer().write(enhanced.image)
        val onError = { error: Throwable ->
            logcat(LogPriority.WARN, error) { "Couldn't show the enhanced page" }
            setImage(Buffer().write(enhanced.original), isAnimated = false, config)
            enhanced.onError()
        }
        if (isWebtoon) {
            prepareStripImageView()
            setStripImage(source, config, isEnhanced = true, onError, enhanced.onShown)
        } else {
            prepareNonAnimatedImageView()
            setNonAnimatedImage(source, config, onError, enhanced.onShown)
        }
    }

    /**
     * Shows a sharper copy of the page being shown, in its place once it's ready to draw. The position and
     * zoom stay, and so does the page if the copy can't be shown.
     */
    suspend fun replaceImage(enhanced: Enhanced, config: Config) {
        when (val view = pageView) {
            is SubsamplingScaleImageView -> {
                // Only a view on screen draws, which is when it loads
                if (isVisibleOnScreen()) {
                    replacePagedView(
                        view,
                        enhanced,
                        config,
                    )
                } else {
                    setEnhancedImage(enhanced, config)
                }
            }
            is WebtoonStripImageView -> setEnhancedImage(enhanced, config)
        }
    }

    private suspend fun replacePagedView(current: SubsamplingScaleImageView, enhanced: Enhanced, config: Config) {
        val next = SubsamplingScaleImageView(context)
        applyPageColorFilter(next)
        // Behind the current one, which hides it until it's complete
        addView(next, 0, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        try {
            if (!next.load(Buffer().write(enhanced.image), config, isEnhanced = true)) {
                enhanced.onError()
                return
            }
            current.awaitRest()
            if (pageView !== current || current.center == null) return

            next.takePosition(current)
            next.setUpGestures()
            pageView = next
            enhanced.onShown()
        } finally {
            val unused = if (pageView === next) current else next
            removeView(unused)
            unused.recycle()
        }
    }

    /** Shows the same part of the page, and as large, as [other] does at another resolution. */
    private fun SubsamplingScaleImageView.takePosition(other: SubsamplingScaleImageView) {
        val center = other.center ?: return
        val ratio = sWidth.toFloat() / other.sWidth
        setScaleAndCenter(other.scale / ratio, PointF(center.x * ratio, center.y * ratio))
    }

    /**
     * Shows the page as it was in place of its sharper copy, where and as large as that is, until cancelled.
     */
    suspend fun showOriginal(enhanced: Enhanced, config: Config, onShown: () -> Unit) {
        when (val view = pageView) {
            is SubsamplingScaleImageView -> showPagedOriginal(view, enhanced.original, config, onShown)
            is WebtoonStripImageView -> showOriginalStrips(view, enhanced.original, config, onShown)
        }
    }

    private suspend fun showPagedOriginal(
        copy: SubsamplingScaleImageView,
        image: ByteString,
        config: Config,
        onShown: () -> Unit,
    ) {
        val original = SubsamplingScaleImageView(context)
        applyPageColorFilter(original)
        addView(original, 0, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        try {
            val isLoaded = original.load(Buffer().write(image), config, isEnhanced = false)
            if (!isLoaded || pageView !== copy) return
            original.takePosition(copy)
            original.setUpGestures()
            pageView = original
            copy.isInvisible = true
            onShown()
            awaitCancellation()
        } finally {
            if (pageView === original) {
                copy.takePosition(original)
                copy.isInvisible = false
                pageView = copy
            }
            removeView(original)
            original.recycle()
        }
    }

    private suspend fun showOriginalStrips(
        view: WebtoonStripImageView,
        image: ByteString,
        config: Config,
        onShown: () -> Unit,
    ) {
        val request = stripRequestBuilder(Buffer().write(image), config, isEnhanced = false).build()
        val original = context.imageLoader.execute(request).image as? ImageDecoder.StripsImage ?: return
        view.setOriginal(original)
        try {
            onShown()
            awaitCancellation()
        } finally {
            view.removeOriginal(original)
        }
    }

    /**
     * Returns whether [source] loaded, once it has.
     */
    private suspend fun SubsamplingScaleImageView.load(
        source: BufferedSource,
        config: Config,
        isEnhanced: Boolean,
    ): Boolean {
        return suspendCancellableCoroutine { continuation ->
            configure(config, isEnhanced)
            setOnImageEventListener(
                object : SubsamplingScaleImageView.DefaultOnImageEventListener() {
                    override fun onReady() = setupZoom(config)

                    override fun onImageLoaded() = finish(true)

                    override fun onImageLoadError(e: Exception) = finish(false)

                    override fun onTileLoadError(e: Exception) = finish(false)

                    private fun finish(isLoaded: Boolean) {
                        if (continuation.isActive) continuation.resume(isLoaded)
                    }
                },
            )
            setImage(ImageSource.inputStream(source.inputStream()))
        }
    }

    /**
     * Waits for the end of any touch, fling or zoom, which replacing the view would cut short.
     */
    private suspend fun SubsamplingScaleImageView.awaitRest() {
        do {
            val scaleBefore = scale
            val centerBefore = center
            delay(REST_CHECK_MS)
            val isResting = isReady && !isTouched && !isLandscapeZoomPending &&
                scale == scaleBefore && center == centerBefore
        } while (!isResting)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        isTouched = event.actionMasked != MotionEvent.ACTION_UP && event.actionMasked != MotionEvent.ACTION_CANCEL
        return super.dispatchTouchEvent(event)
    }

    fun recycle() {
        onPagedShown = {}
        onPagedCopyError = null
        stripRequest?.dispose()
        stripRequest = null
        pageView?.let {
            when (it) {
                is SubsamplingScaleImageView -> it.recycle()
                is AppCompatImageView -> it.dispose()
                is WebtoonStripImageView -> it.recycle()
            }
            it.isVisible = false
        }
    }

    /**
     * Check if the image can be panned to the left
     */
    fun canPanLeft(): Boolean = canPan { it.left }

    /**
     * Check if the image can be panned to the right
     */
    fun canPanRight(): Boolean = canPan { it.right }

    /**
     * Check whether the image can be panned.
     * @param fn a function that returns the direction to check for
     */
    private fun canPan(fn: (RectF) -> Float): Boolean {
        (pageView as? SubsamplingScaleImageView)?.let { view ->
            RectF().let {
                view.getPanRemaining(it)
                return fn(it) > 1
            }
        }
        return false
    }

    /**
     * Pans the image to the left by a screen's width worth.
     */
    fun panLeft() {
        pan { center, view -> center.also { it.x -= view.width / view.scale } }
    }

    /**
     * Pans the image to the right by a screen's width worth.
     */
    fun panRight() {
        pan { center, view -> center.also { it.x += view.width / view.scale } }
    }

    /**
     * Pans the image.
     * @param fn a function that computes the new center of the image
     */
    private fun pan(fn: (PointF, SubsamplingScaleImageView) -> PointF) {
        (pageView as? SubsamplingScaleImageView)?.let { view ->

            val target = fn(view.center ?: return, view)
            view.animateCenter(target)!!
                .withEasing(EASE_OUT_QUAD)
                .withDuration(250)
                .withInterruptible(true)
                .start()
        }
    }

    private fun prepareNonAnimatedImageView() {
        if (pageView is SubsamplingScaleImageView) return
        removeView(pageView)

        pageView = SubsamplingScaleImageView(context).apply { setUpGestures() }
        addView(pageView, MATCH_PARENT, MATCH_PARENT)
        applyPageColorFilter()
    }

    private fun SubsamplingScaleImageView.setUpGestures() {
        setOnStateChangedListener(
            object : SubsamplingScaleImageView.OnStateChangedListener {
                override fun onScaleChanged(newScale: Float, origin: Int) {
                    onMovement()
                    this@ReaderPageImageView.onScaleChanged(newScale)
                }

                override fun onCenterChanged(newCenter: PointF?, origin: Int) = onMovement()
            },
        )
        setOnClickListener { this@ReaderPageImageView.onViewClicked() }
    }

    private fun SubsamplingScaleImageView.configure(config: Config, isEnhanced: Boolean) {
        setDoubleTapZoomStyle(SubsamplingScaleImageView.ZOOM_FOCUS_CENTER)
        setPanLimit(SubsamplingScaleImageView.PAN_LIMIT_INSIDE)
        // A limit below the screen's density would halve an enhanced image, and with it lose what it's for
        setMinimumTileDpi(if (isEnhanced) NO_TILE_DPI_LIMIT else 180)
        setDoubleTapZoomDuration(config.zoomDuration.getSystemScaledDuration())
        if (isEnhanced && config.minimumScaleType == SubsamplingScaleImageView.SCALE_TYPE_ORIGINAL_SIZE) {
            setMinimumScaleType(SubsamplingScaleImageView.SCALE_TYPE_CUSTOM)
            minScale = config.originalScale
        } else {
            setMinimumScaleType(config.minimumScaleType)
        }
        setMinimumDpi(1) // Just so that very small image will be fit for initial load
        setCropBorders(config.cropBorders)
    }

    private fun SubsamplingScaleImageView.setupZoom(config: Config?) {
        // 5x zoom
        maxScale = scale * MAX_ZOOM_SCALE
        setDoubleTapZoomScale(scale * 2)

        when (config?.zoomStartPosition) {
            ZoomStartPosition.LEFT -> setScaleAndCenter(scale, PointF(0F, 0F))
            ZoomStartPosition.RIGHT -> setScaleAndCenter(scale, PointF(sWidth.toFloat(), 0F))
            ZoomStartPosition.CENTER -> setScaleAndCenter(scale, center)
            null -> {}
        }
    }

    private fun onPagedError(error: Throwable) {
        val onCopyError = onPagedCopyError ?: ::onImageLoadError
        onCopyError(error)
    }

    // Keep a usable base image if only a higher-resolution zoom tile failed.
    private fun onPagedTileError(error: Throwable) {
        val image = pageView as? SubsamplingScaleImageView ?: return
        if (image.isImageLoaded) onPagedCopyError?.invoke(error) else onPagedError(error)
    }

    @IgnorableReturnValue
    private fun setNonAnimatedImage(
        data: Any,
        config: Config,
        onCopyError: ((Throwable) -> Unit)? = null,
        onShown: () -> Unit = {},
    ) = (pageView as? SubsamplingScaleImageView)?.apply {
        configure(config, isEnhanced = onCopyError != null)
        onPagedShown = onShown
        onPagedCopyError = onCopyError
        setOnImageEventListener(
            object : SubsamplingScaleImageView.DefaultOnImageEventListener() {
                override fun onReady() {
                    setupZoom(config)
                    if (isVisibleOnScreen()) landscapeZoom(true)
                    this@ReaderPageImageView.onImageLoaded()
                }

                override fun onImageLoaded() = onShown()

                override fun onImageLoadError(e: Exception) = onPagedError(e)

                override fun onTileLoadError(e: Exception) = onPagedTileError(e)
            },
        )

        when (data) {
            is BitmapDrawable -> {
                setImage(ImageSource.bitmap(data.bitmap))
                isVisible = true
            }
            is BufferedSource -> {
                setImage(ImageSource.inputStream(data.inputStream()))
                isVisible = true
            }
            else -> {
                throw IllegalArgumentException("Not implemented for class ${data::class.simpleName}")
            }
        }
    }

    private fun prepareStripImageView() {
        if (pageView is WebtoonStripImageView) return
        removeView(pageView)

        pageView = WebtoonStripImageView(context)
        addView(pageView, MATCH_PARENT, WRAP_CONTENT)
        applyPageColorFilter()
    }

    private fun setStripImage(
        data: BufferedSource,
        config: Config,
        isEnhanced: Boolean = false,
        onError: (Throwable) -> Unit = ::onImageLoadError,
        onShown: () -> Unit = {},
    ) {
        val view = pageView as? WebtoonStripImageView ?: return
        view.onReload = { requestStrips(view, data, config, isEnhanced, isReload = true, onError, onShown) }
        requestStrips(view, data, config, isEnhanced, isReload = false, onError, onShown)
    }

    private fun requestStrips(
        view: WebtoonStripImageView,
        data: BufferedSource,
        config: Config,
        isEnhanced: Boolean,
        isReload: Boolean,
        onError: (Throwable) -> Unit,
        onShown: () -> Unit,
    ) {
        // A recycled view is reused for another page, where a request still running for the old one must not land
        stripRequest?.dispose()
        // Peeking leaves the data whole for decoding again after the strips were freed off screen
        stripRequest = stripRequestBuilder(data.peek(), config, isEnhanced)
            .target(
                onSuccess = { result ->
                    view.setImage(result as ImageDecoder.StripsImage)
                    onShown()
                    if (!isReload) {
                        view.isVisible = true
                        onImageLoaded()
                    }
                },
            )
            .listener(
                onError = { _, result ->
                    onError(result.throwable)
                },
            )
            .build()
            .let(context.imageLoader::enqueue)
    }

    private fun stripRequestBuilder(data: BufferedSource, config: Config, isEnhanced: Boolean): ImageRequest.Builder {
        return ImageRequest.Builder(context)
            .data(data)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .diskCachePolicy(CachePolicy.DISABLED)
            // An enhanced image is as large as memory allows, and made at twice the view's width, which would be halved
            .size(if (isEnhanced) SizeResolver.ORIGINAL else ViewSizeResolver(this))
            .precision(Precision.INEXACT)
            .cropBorders(config.cropBorders)
            .webtoonStrips(true)
            .crossfade(false)
    }

    private fun prepareAnimatedImageView() {
        if (pageView is AppCompatImageView) return
        removeView(pageView)

        pageView = if (isWebtoon) {
            AppCompatImageView(context)
        } else {
            PhotoView(context)
        }.apply {
            adjustViewBounds = true

            if (this is PhotoView) {
                setScaleLevels(1F, 2F, MAX_ZOOM_SCALE)
                // Force 2 scale levels on double tap
                setOnDoubleTapListener(
                    object : GestureDetector.SimpleOnGestureListener() {
                        override fun onDoubleTap(e: MotionEvent): Boolean {
                            if (scale > 1F) {
                                setScale(1F, e.x, e.y, true)
                            } else {
                                setScale(2F, e.x, e.y, true)
                            }
                            return true
                        }

                        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                            this@ReaderPageImageView.onViewClicked()
                            return super.onSingleTapConfirmed(e)
                        }
                    },
                )
                setOnScaleChangeListener { _, _, _ ->
                    this@ReaderPageImageView.onScaleChanged(scale)
                }
            }
        }
        addView(pageView, MATCH_PARENT, MATCH_PARENT)
        applyPageColorFilter()
    }

    @IgnorableReturnValue
    private fun setAnimatedImage(
        data: Any,
        config: Config,
    ) = (pageView as? AppCompatImageView)?.apply {
        if (this is PhotoView) {
            setZoomTransitionDuration(config.zoomDuration.getSystemScaledDuration())
        }

        val request = ImageRequest.Builder(context)
            .data(data)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .diskCachePolicy(CachePolicy.DISABLED)
            .target(
                onSuccess = { result ->
                    val drawable = result.asDrawable(context.resources)
                    setImageDrawable(drawable)
                    (drawable as? Animatable)?.start()
                    isVisible = true
                    this@ReaderPageImageView.onImageLoaded()
                },
            )
            .listener(
                onError = { _, result ->
                    onImageLoadError(result.throwable)
                },
            )
            .crossfade(false)
            .build()
        context.imageLoader.enqueue(request)
    }

    private fun Int.getSystemScaledDuration(): Int {
        return (this * context.animatorDurationScale).toInt().coerceAtLeast(1)
    }

    /**
     * All of the config except [zoomDuration] will only be used for non-animated image.
     */
    data class Config(
        val zoomDuration: Int,
        val minimumScaleType: Int = SCALE_TYPE_CENTER_INSIDE,
        val originalScale: Float = 1f,
        val cropBorders: Boolean = false,
        val zoomStartPosition: ZoomStartPosition = ZoomStartPosition.CENTER,
        val landscapeZoom: Boolean = false,
    )

    enum class ZoomStartPosition {
        LEFT,
        CENTER,
        RIGHT,
    }
}

private const val MAX_ZOOM_SCALE = 5F

private const val NO_TILE_DPI_LIMIT = -1

private const val REST_CHECK_MS = 100L

private const val LANDSCAPE_ZOOM_DELAY_MS = 500L
