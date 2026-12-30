package eu.kanade.tachiyomi.data.backup.models

import com.materialkolor.PaletteStyle
import eu.kanade.domain.ui.MangaPalette
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import kotlin.math.roundToInt

private const val ACTIONS = "pref_reader_bottom_bar_actions"
private const val INTERVAL = "pref_reader_auto_scroll_interval"
private const val PALETTE = "manga_palette"
private const val COVER_STYLE = "pref_theme_cover_based_style_key"
private const val COLORS = "manga_colors"
private const val SYNC = "import_tracker_progress"

private const val BUTTONS = "reader_bottom_buttons"
private const val SECONDS = "eh_util_autoscroll_interval"
private const val COVER = "pref_theme_cover_based_key"
private const val PROGRESS = "pref_auto_sync_progress_from_trackers_key"

// Komikku has separate crop controls for each viewer.
private val buttons = mapOf(
    "vc" to "CHAPTERS", "wb" to "WEB_VIEW", "br" to "BROWSER", "sh" to "SHARE",
    "rm" to "READING_MODE", "rot" to "ORIENTATION",
    "cbp" to "CROP", "cbc" to "CROP", "cbw" to "CROP",
)

internal fun List<BackupPreference>.forReaderBackup(): List<BackupPreference> {
    val prefs = associate { it.key to it.value }.toMutableMap()
    // SharedPreferences omits untouched defaults. Restore those over customized installations too.
    val actions = prefs.getOrPut(ACTIONS) {
        StringSetPreferenceValue(ReaderPreferences.DEFAULT_BAR_ACTIONS.map { it.name }.toSet())
    }
    val _ = prefs.getOrPut("pref_reader_bottom_bar_order") { StringPreferenceValue("") }
    val _ = prefs.getOrPut("pref_reader_auto_scroll") { BooleanPreferenceValue(false) }
    val interval = prefs.getOrPut(INTERVAL) { IntPreferenceValue(8) }
    val palette = prefs.getOrPut(PALETTE) { StringPreferenceValue(MangaPalette.TonalSpot.name) }
    if (palette is StringPreferenceValue) {
        MangaPalette.entries.find { it.name == palette.value }?.let {
            prefs[COVER_STYLE] = StringPreferenceValue(it.style.name)
        }
    }
    val colors = prefs.getOrPut(COLORS) { StringPreferenceValue("FULL") }
    prefs[PROGRESS] = prefs.getOrPut(SYNC) { BooleanPreferenceValue(true) }
    if (actions is StringSetPreferenceValue) {
        val extra = (prefs[BUTTONS] as? StringSetPreferenceValue)?.value.orEmpty() - buttons.keys
        prefs[BUTTONS] = StringSetPreferenceValue(extra + buttons.filterValues { it in actions.value }.keys)
    }
    if (interval is IntPreferenceValue) prefs[SECONDS] = FloatPreferenceValue(interval.value.toFloat())
    if (colors is StringPreferenceValue) prefs[COVER] = BooleanPreferenceValue(colors.value != "OFF")
    return prefs.map { BackupPreference(it.key, it.value) }
}

internal fun List<BackupPreference>.forReaderRestore(): List<BackupPreference> {
    val prefs = associate { it.key to it.value }.toMutableMap()
    // Native keys retain the exact tint and actions. Never infer missing fields in legacy backups.
    (prefs[BUTTONS] as? StringSetPreferenceValue)?.let { selection ->
        val _ = prefs.getOrPut(ACTIONS) { StringSetPreferenceValue(selection.value.mapNotNull(buttons::get).toSet()) }
    }
    (prefs.remove(SECONDS) as? FloatPreferenceValue)?.value?.takeIf { it.isFinite() && it > 0 }?.let {
        val _ = prefs.getOrPut(INTERVAL) {
            IntPreferenceValue(it.roundToInt().coerceIn(ReaderPreferences.AUTO_SCROLL_INTERVALS))
        }
    }
    (prefs.remove(COVER_STYLE) as? StringPreferenceValue)?.let { style ->
        if (PALETTE !in prefs && PaletteStyle.entries.any { it.name == style.value }) prefs[PALETTE] = style
    }
    (prefs.remove(COVER) as? BooleanPreferenceValue)?.let {
        val _ = prefs.getOrPut(COLORS) { StringPreferenceValue(if (it.value) "FULL" else "OFF") }
    }
    (prefs.remove(PROGRESS) as? BooleanPreferenceValue)?.let { val _ = prefs.getOrPut(SYNC) { it } }
    return prefs.map { BackupPreference(it.key, it.value) }
}
