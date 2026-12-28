package mihon.feature.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.paging.cachedIn
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import mihon.domain.discover.interactor.GetChart
import mihon.domain.discover.model.Chart
import mihon.domain.discover.model.ChartEntry

@AssistedInject
class DiscoverChartViewModel(
    @Assisted private val chart: Chart,
    private val getChart: GetChart,
) : ViewModel() {

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(chart: Chart): DiscoverChartViewModel
    }

    val entries: Flow<PagingData<ChartEntry>> = Pager(PagingConfig(pageSize = 50, prefetchDistance = 10)) {
        ChartPagingSource()
    }
        .flow
        .cachedIn(viewModelScope)

    private inner class ChartPagingSource : PagingSource<Int, ChartEntry>() {
        override suspend fun load(params: LoadParams<Int>): LoadResult<Int, ChartEntry> {
            val page = params.key ?: 1
            return try {
                val result = getChart.await(chart, page)
                LoadResult.Page(
                    data = result.entries,
                    prevKey = null,
                    nextKey = (page + 1).takeIf { result.hasNext },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LoadResult.Error(e)
            }
        }

        override fun getRefreshKey(state: PagingState<Int, ChartEntry>): Int? = null
    }
}
