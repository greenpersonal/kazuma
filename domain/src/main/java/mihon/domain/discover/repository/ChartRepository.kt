package mihon.domain.discover.repository

import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.model.Chart
import mihon.domain.discover.model.ChartPage
import mihon.domain.discover.model.ChartType
import mihon.domain.discover.model.SeriesType
import tachiyomi.domain.manga.model.MangaTracker

interface ChartRepository {

    /** Every tracker with charts, with what it can list for a [SeriesType], or for all of them when it's null. */
    fun getAvailable(seriesType: SeriesType?): Map<MangaTracker, List<ChartType>>

    /** @param page starts at 1 */
    suspend fun getPage(chart: Chart, page: Int): ChartPage

    /** @param page starts at 1 */
    suspend fun search(query: CatalogueQuery, page: Int): ChartPage
}
