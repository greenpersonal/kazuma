package eu.kanade.tachiyomi.ui.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.edit
import androidx.core.graphics.drawable.toBitmap
import androidx.core.net.toUri
import coil3.asDrawable
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.transformations
import coil3.transform.RoundedCornersTransformation
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.main.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import mihon.app.di.appGraph
import tachiyomi.core.common.Constants
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.model.asMangaCover
import tachiyomi.i18n.MR

class LibraryWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(8000) { render(context.applicationContext, manager, ids) }
            } finally {
                pending.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        onUpdate(context, manager, intArrayOf(id))
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        ids.forEach { context.shelfPreferences(it).edit { clear() } }
    }

    override fun onDisabled(context: Context) {
        active.value = false
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == REFRESH) {
            val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1)
            onUpdate(context, AppWidgetManager.getInstance(context), intArrayOf(id))
            return
        }
        if (intent.action != PAGE) {
            super.onReceive(context, intent)
            return
        }
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1)
        if (context.shelf(id) == null) return
        context.shelfPreferences(id).edit { putInt("page", intent.getIntExtra("page", 0)) }
        onUpdate(context, AppWidgetManager.getInstance(context), intArrayOf(id))
    }

    companion object {
        private const val REFRESH = "io.github.greenpersonal.kazuma.LIBRARY_REFRESH"
        private const val PAGE = "io.github.greenpersonal.kazuma.LIBRARY_PAGE"
        private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        private val active = MutableStateFlow(false)
        private val renderLock = Mutex()

        fun refresh(context: Context, id: Int) {
            val intent = Intent(context, LibraryWidget::class.java)
                .setAction(REFRESH)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            context.sendBroadcast(intent)
        }

        @OptIn(ExperimentalCoroutinesApi::class)
        fun observe(context: Context, scope: CoroutineScope) {
            scope.launch(Dispatchers.IO) {
                val manager = AppWidgetManager.getInstance(context)
                val provider = ComponentName(context, LibraryWidget::class.java)
                if (manager.getAppWidgetIds(provider).isNotEmpty()) active.value = true
                val graph = context.appGraph
                active.flatMapLatest { placed ->
                    if (!placed) return@flatMapLatest emptyFlow()
                    combine(
                        graph.getLibraryManga.subscribe(),
                        graph.getCategories.subscribe(),
                        graph.securityPreferences.useAuthenticator.changes(),
                    ) { books, categories, locked -> Triple(books, categories, locked) }
                }.distinctUntilChanged().collectLatest { (books, _, _) ->
                    render(context, manager, manager.getAppWidgetIds(provider), books)
                }
            }
        }

        private suspend fun render(
            context: Context,
            manager: AppWidgetManager,
            ids: IntArray,
            books: List<LibraryManga>? = null,
        ) {
            if (ids.isEmpty()) return
            active.value = true
            try {
                renderLock.withLock {
                    val graph = context.appGraph
                    val locked = graph.securityPreferences.useAuthenticator.get()
                    val library = if (locked) emptyList() else books ?: graph.getLibraryManga.await()
                    val names = if (locked) {
                        emptyMap()
                    } else {
                        graph.getCategories.await().associate {
                            it.id to
                                if (it.isSystemCategory) {
                                    context.stringResource(
                                        MR.strings.bulk_link_uncategorized,
                                    )
                                } else {
                                    it.name
                                }
                        }
                    }
                    for (id in ids) {
                        val shelf = context.shelf(id) ?: continue
                        val options = manager.getAppWidgetOptions(id)
                        val tall = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) >= 230
                        val views = context.shelfViews(id, shelf, library, names, locked, tall)
                        if (locked == graph.securityPreferences.useAuthenticator.get() && shelf == context.shelf(id)) {
                            manager.updateAppWidget(id, views)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e)
            }
        }

        private suspend fun Context.shelfViews(
            id: Int,
            shelf: Shelf,
            library: List<LibraryManga>,
            names: Map<Long, String>,
            locked: Boolean,
            tall: Boolean,
        ): RemoteViews {
            val result = RemoteViews(packageName, R.layout.library_widget)
            val home = Intent(this, MainActivity::class.java).setAction(Constants.SHORTCUT_LIBRARY)
            result.setOnClickPendingIntent(R.id.shelf_header, PendingIntent.getActivity(this, id, home, FLAGS))
            val config = Intent(this, LibraryWidgetActivity::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            result.setOnClickPendingIntent(R.id.shelf_settings, PendingIntent.getActivity(this, id, config, FLAGS))
            val labels = shelf.categories?.mapNotNull { names[it] }.orEmpty()
            val title = when (labels.size) {
                0 -> stringResource(MR.strings.label_library)
                1 -> labels.first()
                else -> stringResource(MR.strings.widget_selected_categories, labels.size)
            }
            result.setTextViewText(R.id.shelf_header, title)
            val entries = shelf.entries(library)
            val size = if (tall) 8 else 4
            val pages = ((entries.size + size - 1) / size).coerceAtLeast(1)
            val page = shelf.page.coerceIn(0, pages - 1)
            for ((button, delta) in listOf(R.id.shelf_next to 1, R.id.shelf_back to -1)) {
                result.setViewVisibility(button, if (pages > 1) View.VISIBLE else View.GONE)
                val intent = Intent(this, LibraryWidget::class.java).setAction(PAGE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .putExtra("page", (page + delta + pages) % pages)
                result.setOnClickPendingIntent(button, PendingIntent.getBroadcast(this, id * delta, intent, FLAGS))
            }
            result.removeAllViews(R.id.shelf_first)
            result.removeAllViews(R.id.shelf_second)
            result.setViewVisibility(R.id.shelf_second, if (tall) View.VISIBLE else View.GONE)
            if (entries.isEmpty()) {
                val text = if (locked) MR.strings.appwidget_unavailable_locked else MR.strings.widget_empty
                result.setTextViewText(R.id.shelf_message, stringResource(text))
                return result
            }
            result.setViewVisibility(R.id.shelf_message, View.GONE)
            repeat(size) { index ->
                val book = entries.getOrNull(page * size + index)
                val cell = RemoteViews(packageName, R.layout.library_widget_book)
                if (book == null) {
                    cell.setViewVisibility(R.id.shelf_book, View.INVISIBLE)
                } else {
                    bindBook(cell, book, shelf)
                }
                result.addView(if (index < 4) R.id.shelf_first else R.id.shelf_second, cell)
            }
            return result
        }

        private suspend fun Context.bindBook(cell: RemoteViews, book: LibraryManga, shelf: Shelf) {
            val intent = Intent(this, MainActivity::class.java)
                .setAction(Constants.SHORTCUT_MANGA)
                .setData("kazuma://library/${book.id}".toUri())
                .putExtra(Constants.MANGA_EXTRA, book.id)
            cell.setOnClickPendingIntent(R.id.shelf_book, PendingIntent.getActivity(this, 0, intent, FLAGS))
            cell.setContentDescription(R.id.shelf_book, book.manga.title)
            cell.setTextViewText(R.id.shelf_title, book.manga.title)
            cell.setViewVisibility(R.id.shelf_title, if (shelf.titles) View.VISIBLE else View.GONE)
            val showCount = shelf.badges && book.unreadCount > 0
            cell.setViewVisibility(R.id.shelf_count, if (showCount) View.VISIBLE else View.GONE)
            cell.setTextViewText(R.id.shelf_count, book.unreadCount.toString())
            val request = ImageRequest.Builder(this)
                .data(book.manga.asMangaCover())
                .size(160, 240)
                .allowHardware(false)
                .networkCachePolicy(CachePolicy.DISABLED)
                .transformations(RoundedCornersTransformation(16f))
                .build()
            val image = (imageLoader.execute(request) as? SuccessResult)?.image ?: return
            cell.setImageViewBitmap(R.id.shelf_cover, image.asDrawable(resources).toBitmap(160, 240))
        }
    }
}
