package eu.kanade.tachiyomi.ui.reader.enhancement

import dev.icerock.moko.resources.StringResource
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences.ImageEnhancement
import tachiyomi.i18n.MR

/**
 * How far enhancing a page has come, for telling the reader.
 */
sealed interface EnhancementStatus {

    data object Waiting : EnhancementStatus

    data object Working : EnhancementStatus

    data class Paused(val reason: PauseReason) : EnhancementStatus

    data object Retrying : EnhancementStatus

    /** The sharper copy is shown. */
    data class Enhanced(val mode: ImageEnhancement) : EnhancementStatus

    data class Skipped(val reason: SkipReason) : EnhancementStatus

    data object Failed : EnhancementStatus
}

enum class PauseReason(val titleRes: StringResource) {
    HOT(MR.strings.enhancement_paused_hot),
    SAVING_POWER(MR.strings.enhancement_paused_saving_power),
    SHORT_MEMORY(MR.strings.enhancement_paused_memory),
}

enum class SkipReason(val titleRes: StringResource) {
    WIDE_ENOUGH(MR.strings.enhancement_skipped_wide),
    WIDE_COLOUR(MR.strings.enhancement_skipped_colour),
    TOO_LARGE(MR.strings.enhancement_skipped_large),
    TRANSPARENT(MR.strings.enhancement_skipped_transparent),

    /** Animated, HDR or not readable. */
    UNSUPPORTED(MR.strings.enhancement_skipped_unsupported),
}
