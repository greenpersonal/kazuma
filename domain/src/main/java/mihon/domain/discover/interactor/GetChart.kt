package mihon.domain.discover.interactor

import dev.zacsweers.metro.Inject
import mihon.domain.discover.model.Chart
import mihon.domain.discover.model.ChartPage
import mihon.domain.discover.model.ChartType
import mihon.domain.discover.model.SeriesType
import mihon.domain.discover.repository.ChartRepository
import tachiyomi.domain.manga.model.MangaTracker

@Inject
class GetChart(
    private val chartRepository: ChartRepository,
) {

    fun available(seriesType: SeriesType?): Map<MangaTracker, List<ChartType>> {
        return chartRepository.getAvailable(seriesType)
    }

    suspend fun await(chart: Chart, page: Int): ChartPage = chartRepository.getPage(chart, page)
}
