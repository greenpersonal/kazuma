package mihon.feature.discover

import androidx.paging.PagingSource
import androidx.paging.PagingState
import kotlinx.coroutines.CancellationException
import mihon.domain.discover.model.ChartEntry
import mihon.domain.discover.model.ChartPage

internal class ChartPagingSource(
    private val getPage: suspend (page: Int) -> ChartPage,
) : PagingSource<Int, ChartEntry>() {

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, ChartEntry> {
        val page = params.key ?: 1
        return try {
            val result = getPage(page)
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
