package mihon.domain.discover.repository

import kotlinx.coroutines.flow.Flow
import mihon.domain.discover.model.TrackerList

interface TrackerListRepository {

    fun getAsFlow(): Flow<List<TrackerList>>

    suspend fun set(lists: List<TrackerList>)
}
