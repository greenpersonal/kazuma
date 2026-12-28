package mihon.feature.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import mihon.domain.discover.interactor.SearchCatalogue
import mihon.domain.discover.model.CatalogueQuery
import mihon.domain.discover.model.ChartEntry
import mihon.domain.discover.model.SeriesType
import kotlin.time.Duration.Companion.milliseconds

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class DiscoverCatalogueViewModel(
    private val searchCatalogue: SearchCatalogue,
) : ViewModel() {

    private val mutableSearchText = MutableStateFlow<String?>(null)

    /** Null while the search bar is closed. */
    val searchText: StateFlow<String?> = mutableSearchText.asStateFlow()

    private val mutableSeriesType = MutableStateFlow<SeriesType?>(null)
    val seriesType: StateFlow<SeriesType?> = mutableSeriesType.asStateFlow()

    val entries: Flow<PagingData<ChartEntry>> = combine(
        // The catalogue only allows a few searches a minute, so it waits until they stop typing
        searchText.map { it.orEmpty().trim() }
            .distinctUntilChanged()
            .debounce { if (it.isEmpty()) 0.milliseconds else 600.milliseconds },
        seriesType,
        ::CatalogueQuery,
    )
        .distinctUntilChanged()
        .flatMapLatest { query ->
            Pager(PagingConfig(pageSize = 50, prefetchDistance = 10)) {
                ChartPagingSource { page -> searchCatalogue.await(query, page) }
            }.flow
        }
        .cachedIn(viewModelScope)

    fun search(text: String?) {
        mutableSearchText.value = text
    }

    fun setSeriesType(seriesType: SeriesType?) {
        mutableSeriesType.value = seriesType
    }
}
