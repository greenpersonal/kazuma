package mihon.feature.discover

import androidx.paging.PagingSource
import androidx.paging.PagingState
import kotlinx.coroutines.CancellationException

/** Pages that are asked for by their number, starting at 1. */
internal class NumberedPagingSource<T : Any>(
    private val getPage: suspend (page: Int) -> Page<T>,
) : PagingSource<Int, T>() {

    data class Page<T>(val entries: List<T>, val hasNext: Boolean)

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, T> {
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

    override fun getRefreshKey(state: PagingState<Int, T>): Int? = null
}
