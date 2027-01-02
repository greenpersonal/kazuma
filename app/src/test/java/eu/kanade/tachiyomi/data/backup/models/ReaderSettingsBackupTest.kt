package eu.kanade.tachiyomi.data.backup.models

import eu.kanade.domain.ui.MangaPalette
import eu.kanade.tachiyomi.ui.reader.setting.ReaderBarAction
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import eu.kanade.tachiyomi.ui.reader.setting.readerBarActionOrder
import io.kotest.matchers.shouldBe
import kotlinx.serialization.protobuf.ProtoBuf
import org.junit.jupiter.api.Test

class ReaderSettingsBackupTest {
    @Test
    fun coverStylesRoundTripWithoutSendingUnknownPaletteNamesToKomikku() {
        val key = "pref_theme_cover_based_style_key"
        val fallbacks = mapOf("Dusk" to "TonalSpot", "Complementary" to "Vibrant", "Mist" to "Neutral")
        for (palette in MangaPalette.entries) {
            val native = BackupPreference("manga_palette", StringPreferenceValue(palette.name))
            val preferences = listOf(native).forReaderBackup()
            val bytes = ProtoBuf.encodeToByteArray(
                Backup.serializer(),
                Backup(emptyList(), backupPreferences = preferences),
            )
            val decoded = ProtoBuf.decodeFromByteArray(Backup.serializer(), bytes).backupPreferences
            decoded.forReaderRestore().contains(native) shouldBe true
            val shared = fallbacks[palette.name] ?: palette.name
            val alias = decoded.single { it.key == key }
            alias.value shouldBe StringPreferenceValue(shared)
            listOf(alias).forReaderRestore().single() shouldBe
                BackupPreference("manga_palette", StringPreferenceValue(shared))
        }
    }

    @Test
    fun chaptersVisibilityAndOrderSurviveSerializedAppBackup() {
        val order = BackupPreference("pref_reader_bottom_bar_order", StringPreferenceValue("CHAPTERS,SHARE,CROP"))
        for ((actions, buttons) in listOf(
            setOf("CHAPTERS", "SHARE") to setOf("vc", "sh"),
            setOf("SHARE") to setOf("sh"),
            emptySet<String>() to emptySet(),
        )) {
            val visibility = BackupPreference("pref_reader_bottom_bar_actions", StringSetPreferenceValue(actions))
            val backup = Backup(emptyList(), backupPreferences = listOf(order, visibility).forReaderBackup())
            val bytes = ProtoBuf.encodeToByteArray(Backup.serializer(), backup)
            val decoded = ProtoBuf.decodeFromByteArray(Backup.serializer(), bytes)
            decoded.backupSourcePreferences.isEmpty() shouldBe true
            val preferences = decoded.backupPreferences
            preferences.forReaderRestore().containsAll(listOf(order, visibility)) shouldBe true
            val komikku = preferences.single { it.key == "reader_bottom_buttons" }
            komikku.value shouldBe StringSetPreferenceValue(buttons)
            listOf(komikku).forReaderRestore().contains(visibility) shouldBe true
        }
    }

    @Test
    fun preservesKomikkuPageLayoutWhenChangingChaptersVisibility() {
        val imported = listOf(
            BackupPreference("reader_bottom_buttons", StringSetPreferenceValue(setOf("pl", "vc"))),
        ).forReaderRestore()
        val changed =
            imported + BackupPreference("pref_reader_bottom_bar_actions", StringSetPreferenceValue(setOf("SHARE")))
        changed.forReaderBackup().single { it.key == "reader_bottom_buttons" }.value shouldBe
            StringSetPreferenceValue(setOf("pl", "sh"))
    }

    @Test
    fun defaultsIncludeChapters() {
        val exported = emptyList<BackupPreference>().forReaderBackup().associate { it.key to it.value }
        exported["reader_bottom_buttons"] shouldBe StringSetPreferenceValue(
            setOf("rm", "rot", "vc", "cbp", "cbc", "cbw"),
        )
        exported["eh_util_autoscroll_interval"] shouldBe FloatPreferenceValue(8f)
        exported["pref_theme_cover_based_key"] shouldBe BooleanPreferenceValue(true)
        exported["pref_auto_sync_progress_from_trackers_key"] shouldBe BooleanPreferenceValue(true)
    }

    @Test
    fun restoreKomikkuSettings() {
        val restored = listOf(
            BackupPreference("reader_bottom_buttons", StringSetPreferenceValue(setOf("cbw", "vc", "pl", "br"))),
            BackupPreference("eh_util_autoscroll_interval", FloatPreferenceValue(2.6f)),
            BackupPreference("pref_theme_cover_based_key", BooleanPreferenceValue(false)),
            BackupPreference("pref_auto_sync_progress_from_trackers_key", BooleanPreferenceValue(false)),
        ).forReaderRestore().associate { it.key to it.value }
        restored["pref_reader_bottom_bar_actions"] shouldBe StringSetPreferenceValue(
            setOf("CHAPTERS", "CROP", "BROWSER"),
        )
        restored["pref_reader_auto_scroll_interval"] shouldBe IntPreferenceValue(3)
        restored["manga_colors"] shouldBe StringPreferenceValue("OFF")
        restored["import_tracker_progress"] shouldBe BooleanPreferenceValue(false)
    }

    @Test
    fun nativeSettingsSurviveRoundTrip() {
        val original = listOf(
            BackupPreference(
                "pref_reader_bottom_bar_actions",
                StringSetPreferenceValue(setOf("BOOKMARK", "AUTO_SCROLL")),
            ),
            BackupPreference("pref_reader_bottom_bar_order", StringPreferenceValue("BOOKMARK,AUTO_SCROLL")),
            BackupPreference("manga_colors", StringPreferenceValue("ACCENTS")),
            BackupPreference("pref_reader_auto_scroll", BooleanPreferenceValue(true)),
        )
        original.forReaderBackup().forReaderRestore().containsAll(original) shouldBe true
        readerBarActionOrder("BOOKMARK,BOOKMARK").last() shouldBe ReaderBarAction.CHAPTERS
    }

    @Test
    fun compareJoinsSavedLayoutsWithoutMovingOrShowingInThem() {
        val saved = "CHAPTERS,SHARE,CROP,READING_MODE,ORIENTATION,AUTO_SCROLL,BOOKMARK,WEB_VIEW,BROWSER"
        readerBarActionOrder(saved).map { it.name } shouldBe saved.split(",") + "COMPARE"
        (ReaderBarAction.COMPARE in ReaderPreferences.DEFAULT_BAR_ACTIONS) shouldBe false

        val chosen = listOf(
            BackupPreference("pref_reader_bottom_bar_actions", StringSetPreferenceValue(setOf("COMPARE", "SHARE"))),
            BackupPreference("pref_reader_bottom_bar_order", StringPreferenceValue("COMPARE,SHARE")),
        )
        chosen.forReaderBackup().forReaderRestore().containsAll(chosen) shouldBe true
    }

    @Test
    fun legacyAndInvalidIntervalsDoNotOverrideExistingPreferences() {
        val original = listOf(BackupPreference("other", IntPreferenceValue(5)))
        original.forReaderRestore() shouldBe original
        for (interval in listOf(-1f, Float.NaN)) {
            (original + BackupPreference("eh_util_autoscroll_interval", FloatPreferenceValue(interval)))
                .forReaderRestore() shouldBe original
        }
    }
}
