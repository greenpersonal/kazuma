package eu.kanade.tachiyomi.ui.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import eu.kanade.presentation.theme.TachiyomiTheme
import eu.kanade.tachiyomi.ui.base.activity.BaseActivity
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.launch
import mihon.app.di.appGraph
import tachiyomi.domain.category.model.Category
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

class LibraryWidgetActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        registerSecureActivity(this)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        setResult(RESULT_CANCELED, result)
        val provider = AppWidgetManager.getInstance(this).getAppWidgetInfo(id)?.provider
        if (provider != ComponentName(this, LibraryWidget::class.java)) {
            finish()
            return
        }
        if (appGraph.securityPreferences.useAuthenticator.get()) {
            toast(MR.strings.appwidget_unavailable_locked)
            finish()
            return
        }

        lifecycleScope.launch {
            val categories = appGraph.getCategories.await().sortedBy { it.order }
            val initial = shelf(id) ?: Shelf()
            setContent {
                TachiyomiTheme {
                    Surface {
                        Settings(initial, categories) { selection ->
                            selection.save(this@LibraryWidgetActivity, id)
                            LibraryWidget.refresh(this@LibraryWidgetActivity, id)
                            setResult(RESULT_OK, result)
                            finish()
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Settings(initial: Shelf, categories: List<Category>, apply: (Shelf) -> Unit) {
        var all by rememberSaveable { mutableStateOf(initial.categories == null) }
        var selected by rememberSaveable {
            mutableStateOf(categories.map { it.id }.filter { initial.categories?.contains(it) == true }.toLongArray())
        }
        var order by rememberSaveable { mutableStateOf(initial.order) }
        var titles by rememberSaveable { mutableStateOf(initial.titles) }
        var badges by rememberSaveable { mutableStateOf(initial.badges) }
        Column(Modifier.safeDrawingPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text(stringResource(MR.strings.library_widget), style = MaterialTheme.typography.headlineSmall)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Text(stringResource(MR.strings.widget_category_hint), Modifier.padding(vertical = 12.dp))
                Choice(stringResource(MR.strings.widget_all_categories), all) {
                    all = !all
                    selected = longArrayOf()
                }
                categories.forEach { category ->
                    val label = if (category.isSystemCategory) {
                        stringResource(MR.strings.bulk_link_uncategorized)
                    } else {
                        category.name
                    }
                    Choice(label, category.id in selected) {
                        all = false
                        selected = if (category.id in selected) {
                            selected.filterNot { it == category.id }.toLongArray()
                        } else {
                            selected + category.id
                        }
                    }
                }
                Text(stringResource(MR.strings.action_sort), color = MaterialTheme.colorScheme.primary)
                ShelfSort.entries.forEach { sort ->
                    val name = when (sort) {
                        ShelfSort.LAST_READ -> MR.strings.action_sort_last_read
                        ShelfSort.TITLE -> MR.strings.action_sort_alpha
                        ShelfSort.UNREAD -> MR.strings.action_sort_unread_count
                    }
                    Choice(stringResource(name), order == sort, radio = true) { order = sort }
                }
                Choice(stringResource(MR.strings.widget_titles), titles) { titles = !titles }
                Choice(stringResource(MR.strings.widget_badges), badges) { badges = !badges }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { finish() }) { Text(stringResource(MR.strings.action_cancel)) }
                Button(
                    enabled = all || selected.isNotEmpty(),
                    onClick = { apply(Shelf(if (all) null else selected.toSet(), order, titles, badges)) },
                ) { Text(stringResource(MR.strings.action_apply)) }
            }
        }
    }

    @Composable
    private fun Choice(label: String, checked: Boolean, radio: Boolean = false, onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (radio) RadioButton(checked, onClick = null) else Checkbox(checked, onCheckedChange = null)
            Text(label, Modifier.padding(start = 16.dp))
        }
    }
}
