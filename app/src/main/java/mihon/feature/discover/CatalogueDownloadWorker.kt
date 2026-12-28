package mihon.feature.discover

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.text.format.Formatter
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.util.system.cancelNotification
import eu.kanade.tachiyomi.util.system.notificationBuilder
import eu.kanade.tachiyomi.util.system.notify
import eu.kanade.tachiyomi.util.system.setForegroundSafely
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import logcat.LogPriority
import mihon.app.di.AppGraph
import mihon.core.metro.metroGraph
import mihon.domain.discover.repository.OfflineCatalogueRepository
import mihon.domain.discover.repository.OfflineCatalogueRepository.NotEnoughSpaceException
import mihon.domain.discover.repository.OfflineCatalogueRepository.Step
import okio.IOException
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR
import mihon.icons.materialsymbols.R as MaterialSymbolsR

/** Gets the whole catalogue onto the device, or the latest one when it's there already. */
class CatalogueDownloadWorker(private val context: Context, workerParams: WorkerParameters) :
    CoroutineWorker(context, workerParams) {

    private val graph: AppGraph = context.metroGraph()

    @Inject private lateinit var offlineCatalogue: OfflineCatalogueRepository

    init {
        graph.inject(this)
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        return ForegroundInfo(
            Notifications.ID_CATALOGUE_PROGRESS,
            progressNotification(Step.Download, percent = 0).build(),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            },
        )
    }

    override suspend fun doWork(): Result {
        setForegroundSafely()
        var shown: Pair<Step, Int>? = null
        return try {
            offlineCatalogue.download { step, progress ->
                val current = step to (progress * 100).toInt()
                if (current != shown) {
                    shown = current
                    setProgress(workDataOf(STEP_KEY to step.name, PERCENT_KEY to current.second))
                    context.notify(
                        Notifications.ID_CATALOGUE_PROGRESS,
                        progressNotification(step, current.second).build(),
                    )
                }
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: NotEnoughSpaceException) {
            val needed = Formatter.formatShortFileSize(context, e.needed)
            showError(context.stringResource(MR.strings.discover_download_no_space, needed))
            Result.failure()
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to download the catalogue" }
            // What's there already isn't downloaded again
            if (e is IOException && runAttemptCount < MAX_RETRIES) return Result.retry()
            showError(context.stringResource(MR.strings.discover_download_failed))
            Result.failure()
        } finally {
            context.cancelNotification(Notifications.ID_CATALOGUE_PROGRESS)
        }
    }

    private fun progressNotification(step: Step, percent: Int): NotificationCompat.Builder {
        return context.notificationBuilder(Notifications.CHANNEL_DOWNLOADER_PROGRESS) {
            setSmallIcon(android.R.drawable.stat_sys_download)
            setContentTitle(context.stringResource(step.titleRes))
            setProgress(100, percent, false)
            setOngoing(true)
            setOnlyAlertOnce(true)
            addAction(
                MaterialSymbolsR.drawable.rounded_close,
                context.stringResource(MR.strings.action_cancel),
                WorkManager.getInstance(context).createCancelPendingIntent(id),
            )
        }
    }

    private fun showError(text: String) {
        context.notify(Notifications.ID_CATALOGUE_ERROR, Notifications.CHANNEL_DOWNLOADER_ERROR) {
            setSmallIcon(android.R.drawable.stat_sys_warning)
            setContentTitle(context.stringResource(MR.strings.discover_download_title))
            setContentText(text)
            setStyle(NotificationCompat.BigTextStyle().bigText(text))
            setAutoCancel(true)
        }
    }

    data class Progress(val step: Step, val percent: Int)

    companion object {
        private const val TAG = "CatalogueDownload"
        private const val STEP_KEY = "step"
        private const val PERCENT_KEY = "percent"
        private const val MAX_RETRIES = 3

        fun start(context: Context) {
            val request = OneTimeWorkRequestBuilder<CatalogueDownloadWorker>()
                .addTag(TAG)
                .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(TAG, ExistingWorkPolicy.KEEP, request)
        }

        fun stop(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(TAG)
        }

        /** Null while it isn't downloading or about to. */
        fun progressFlow(context: Context): Flow<Progress?> {
            return WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(TAG).map { list ->
                val work = list.firstOrNull { !it.state.isFinished } ?: return@map null
                val step = work.progress.getString(STEP_KEY)?.let(Step::valueOf)
                if (work.state != WorkInfo.State.RUNNING || step == null) {
                    Progress(Step.Download, 0)
                } else {
                    Progress(step, work.progress.getInt(PERCENT_KEY, 0))
                }
            }
        }
    }
}

internal val Step.titleRes
    get() = when (this) {
        Step.Download -> MR.strings.discover_download_running
        Step.Prepare -> MR.strings.discover_download_preparing
    }
