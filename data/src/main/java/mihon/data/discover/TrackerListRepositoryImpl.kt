package mihon.data.discover

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import logcat.LogPriority
import mihon.domain.discover.model.TrackerList
import mihon.domain.discover.repository.TrackerListRepository
import tachiyomi.core.common.util.system.logcat
import java.io.File

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class TrackerListRepositoryImpl(
    private val context: Context,
    private val json: Json,
) : TrackerListRepository {

    // The trackers have the originals, and don't want to be used for backups
    private val file by lazy { File(context.noBackupFilesDir, "tracker_lists.json") }
    private val lists = MutableStateFlow<List<TrackerList>?>(null)
    private val lock = Mutex()

    override fun getAsFlow(): Flow<List<TrackerList>> = flow {
        lock.withLock {
            if (lists.value == null) lists.value = read()
        }
        emitAll(lists.filterNotNull())
    }

    private suspend fun read(): List<TrackerList> = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext emptyList()
        try {
            json.decodeFromString<List<TrackerList>>(file.readText())
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to read the tracker lists" }
            emptyList()
        }
    }

    override suspend fun set(lists: List<TrackerList>) = lock.withLock {
        withContext(Dispatchers.IO) {
            val newFile = File(file.path + ".new")
            newFile.writeText(json.encodeToString(lists))
            check(newFile.renameTo(file)) { "Failed to save the tracker lists" }
        }
        this.lists.value = lists
    }
}
