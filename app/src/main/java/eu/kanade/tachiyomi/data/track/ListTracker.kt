package eu.kanade.tachiyomi.data.track

import mihon.domain.discover.model.TrackerListEntry

/**
 * Tracker that can give everything on the user's list at once.
 */
interface ListTracker : Tracker {

    suspend fun getList(): List<TrackerListEntry>
}
