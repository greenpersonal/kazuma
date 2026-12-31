package eu.kanade.tachiyomi.ui.manga

import android.content.Context
import android.net.Uri
import androidx.compose.material3.SnackbarHostState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.asDrawable
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.size.Size
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import eu.kanade.domain.manga.interactor.UpdateManga
import eu.kanade.tachiyomi.data.cache.CoverCache
import eu.kanade.tachiyomi.data.saver.Image
import eu.kanade.tachiyomi.data.saver.ImageSaver
import eu.kanade.tachiyomi.data.saver.Location
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.KAZUMA_API_USER_AGENT
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.util.editCover
import eu.kanade.tachiyomi.util.system.getBitmapOrNull
import eu.kanade.tachiyomi.util.system.startActivityOrToast
import eu.kanade.tachiyomi.util.system.toShareIntent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.domain.discover.interactor.GetOnlineCovers
import mihon.domain.discover.model.OnlineCover
import okhttp3.Headers.Companion.headersOf
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.source.local.image.LocalCoverManager
import tachiyomi.source.local.isLocal
import java.io.File
import kotlin.time.Duration.Companion.seconds

@AssistedInject
class MangaCoverViewModel(
    @Assisted private val mangaId: Long,
    private val getManga: GetManga,
    private val imageSaver: ImageSaver,
    private val coverCache: CoverCache,
    private val updateManga: UpdateManga,
    private val coverManager: LocalCoverManager,
    private val getOnlineCovers: GetOnlineCovers,
    private val network: NetworkHelper,
    val snackbarHostState: SnackbarHostState = SnackbarHostState(),
) : ViewModel() {

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(mangaId: Long): MangaCoverViewModel
    }

    val state: StateFlow<Manga?> = getManga.subscribe(mangaId)
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)

    private val mutableOnlineState = MutableStateFlow(OnlineState())
    val onlineState = mutableOnlineState.asStateFlow()

    fun loadOnlineCovers() {
        val manga = state.value ?: return
        if (mutableOnlineState.value.loading) return
        val currentUrl = mutableOnlineState.value.currentUrl
        mutableOnlineState.value = OnlineState(loading = true, currentUrl = currentUrl)
        viewModelScope.launch {
            try {
                val result = getOnlineCovers.await(manga)
                mutableOnlineState.value = OnlineState(
                    covers = result.covers,
                    failed = result.hasFailed,
                    currentUrl = currentUrl,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.WARN, e)
                mutableOnlineState.value = OnlineState(failed = true, currentUrl = currentUrl)
            }
        }
    }

    fun applyOnlineCover(context: Context, cover: OnlineCover, onApplied: () -> Unit) {
        val manga = state.value ?: return
        if (mutableOnlineState.value.applying || (!manga.favorite && !manga.isLocal())) return
        mutableOnlineState.value = mutableOnlineState.value.copy(applying = true)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val temp = File.createTempFile("online-cover", ".img", context.cacheDir)
                    try {
                        val request = GET(cover.url, headers = headersOf("User-Agent", KAZUMA_API_USER_AGENT))
                        network.client.newCall(request).awaitSuccess().use { response ->
                            temp.outputStream().use { output -> response.body.byteStream().copyTo(output) }
                        }
                        check(ImageUtil.findImageType { temp.inputStream() } != null)
                        val latest = getManga.await(mangaId) ?: error("Manga removed")
                        check(latest.favorite || latest.isLocal())
                        temp.inputStream().use { latest.editCover(coverManager, it, updateManga, coverCache) }
                    } finally {
                        temp.delete()
                    }
                }
                mutableOnlineState.value = mutableOnlineState.value.copy(currentUrl = cover.url)
                onApplied()
                notifyCoverUpdated(context)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notifyFailedCoverUpdate(context, e)
            } finally {
                mutableOnlineState.value = mutableOnlineState.value.copy(applying = false)
            }
        }
    }

    data class OnlineState(
        val covers: List<OnlineCover> = emptyList(),
        val loading: Boolean = false,
        val failed: Boolean = false,
        val applying: Boolean = false,
        val currentUrl: String? = null,
    )

    fun hasCustomCover(): Boolean = coverCache.hasCustomCover(mangaId)

    fun saveCover(context: Context) {
        viewModelScope.launch {
            try {
                val uri = saveCoverInternal(context, temp = false)
                val message = if (uri != null) MR.strings.cover_saved else MR.strings.error_saving_cover
                snackbarHostState.showSnackbar(
                    context.stringResource(message),
                    withDismissAction = true,
                )
            } catch (e: Throwable) {
                logcat(LogPriority.ERROR, e)
                snackbarHostState.showSnackbar(
                    context.stringResource(MR.strings.error_saving_cover),
                    withDismissAction = true,
                )
            }
        }
    }

    fun shareCover(context: Context) {
        viewModelScope.launch {
            try {
                val uri = saveCoverInternal(context, temp = true) ?: return@launch
                withContext(Dispatchers.Main) {
                    context.startActivityOrToast(uri.toShareIntent(context))
                }
            } catch (e: Throwable) {
                logcat(LogPriority.ERROR, e)
                snackbarHostState.showSnackbar(
                    context.stringResource(MR.strings.error_sharing_cover),
                    withDismissAction = true,
                )
            }
        }
    }

    /**
     * Save manga cover Bitmap to picture or temporary share directory.
     *
     * @param context The context for building and executing the ImageRequest
     * @return the uri to saved file
     */
    private suspend fun saveCoverInternal(context: Context, temp: Boolean): Uri? {
        val manga = state.value ?: return null
        val req = ImageRequest.Builder(context)
            .data(manga)
            .size(Size.ORIGINAL)
            .build()

        return withContext(Dispatchers.IO) {
            val result = context.imageLoader.execute(req).image?.asDrawable(context.resources)

            // TODO: Handle animated cover
            val bitmap = result?.getBitmapOrNull() ?: return@withContext null
            imageSaver.save(
                Image.Cover(
                    bitmap = bitmap,
                    name = manga.title,
                    location = if (temp) Location.Cache else Location.Pictures.create(),
                ),
            )
        }
    }

    /**
     * Update cover with local file.
     *
     * @param context Context.
     * @param data uri of the cover resource.
     */
    fun editCover(context: Context, data: Uri) {
        val manga = state.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            context.contentResolver.openInputStream(data)?.use {
                try {
                    manga.editCover(coverManager, it, updateManga, coverCache)
                    mutableOnlineState.value = mutableOnlineState.value.copy(currentUrl = null)
                    notifyCoverUpdated(context)
                } catch (e: Exception) {
                    notifyFailedCoverUpdate(context, e)
                }
            }
        }
    }

    fun deleteCustomCover(context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                coverCache.deleteCustomCover(mangaId)
                updateManga.awaitUpdateCoverLastModified(mangaId)
                mutableOnlineState.value = mutableOnlineState.value.copy(currentUrl = null)
                notifyCoverUpdated(context)
            } catch (e: Exception) {
                notifyFailedCoverUpdate(context, e)
            }
        }
    }

    fun addToLibraryWarning(context: Context) {
        viewModelScope.launch {
            snackbarHostState.showSnackbar(
                context.stringResource(MR.strings.notification_first_add_to_library),
                withDismissAction = true,
            )
        }
    }

    private fun notifyCoverUpdated(context: Context) {
        viewModelScope.launch {
            snackbarHostState.showSnackbar(
                context.stringResource(MR.strings.cover_updated),
                withDismissAction = true,
            )
        }
    }

    private fun notifyFailedCoverUpdate(context: Context, e: Throwable) {
        viewModelScope.launch {
            snackbarHostState.showSnackbar(
                context.stringResource(MR.strings.notification_cover_update_failed),
                withDismissAction = true,
            )
            logcat(LogPriority.ERROR, e)
        }
    }
}
