package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Colors for Kazuma theme, matching the app icon
 *
 * Key colors:
 * Primary #2E6265
 * Secondary #2E6265
 * Tertiary #DBB869
 * Neutral #333342
 */
internal object KazumaColorScheme : BaseColorScheme() {

    override val darkScheme = darkColorScheme(
        primary = Color(0xFF95D0D4),
        onPrimary = Color(0xFF00363A),
        primaryContainer = Color(0xFF2E6265),
        onPrimaryContainer = Color(0xFFE0F9FA),
        secondary = Color(0xFF95D0D4), // Unread badge
        onSecondary = Color(0xFF00363A), // Unread badge text
        secondaryContainer = Color(0xFF2E6265), // Navigation bar selector pill & progress indicator (remaining)
        onSecondaryContainer = Color(0xFFE0F9FA), // Navigation bar selector icon
        tertiary = Color(0xFFE6C373), // Downloaded badge
        onTertiary = Color(0xFF3E2E00), // Downloaded badge text
        tertiaryContainer = Color(0xFF594400),
        onTertiaryContainer = Color(0xFFFFDF9A),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        background = Color(0xFF191921),
        onBackground = Color(0xFFE4E2E9),
        surface = Color(0xFF191921),
        onSurface = Color(0xFFE4E2E9),
        surfaceVariant = Color(0xFF252530), // Navigation bar background (ThemePrefWidget)
        onSurfaceVariant = Color(0xFFC7C6D0),
        outline = Color(0xFF91909B),
        outlineVariant = Color(0xFF474752),
        scrim = Color(0xFF000000),
        inverseSurface = Color(0xFFE4E2E9),
        inverseOnSurface = Color(0xFF333342),
        inversePrimary = Color(0xFF2E6265),
        surfaceDim = Color(0xFF191921),
        surfaceBright = Color(0xFF3F3F4C),
        surfaceContainerLowest = Color(0xFF14141B),
        surfaceContainerLow = Color(0xFF1F1F28),
        surfaceContainer = Color(0xFF252530), // Navigation bar background
        surfaceContainerHigh = Color(0xFF2C2C39),
        surfaceContainerHighest = Color(0xFF333342),
    )

    override val lightScheme = lightColorScheme(
        primary = Color(0xFF2E6265),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFC0E8EA),
        onPrimaryContainer = Color(0xFF002022),
        secondary = Color(0xFF2E6265), // Unread badge
        onSecondary = Color(0xFFFFFFFF), // Unread badge text
        secondaryContainer = Color(0xFFC0E8EA), // Navigation bar selector pill & progress indicator (remaining)
        onSecondaryContainer = Color(0xFF002022), // Navigation bar selector icon
        tertiary = Color(0xFF765A0B), // Downloaded badge
        onTertiary = Color(0xFFFFFFFF), // Downloaded badge text
        tertiaryContainer = Color(0xFFFFDF9A),
        onTertiaryContainer = Color(0xFF251A00),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        background = Color(0xFFF9F9FA),
        onBackground = Color(0xFF1B1B21),
        surface = Color(0xFFF9F9FA),
        onSurface = Color(0xFF1B1B21),
        surfaceVariant = Color(0xFFE6EAEB), // Navigation bar background (ThemePrefWidget)
        onSurfaceVariant = Color(0xFF42484A),
        outline = Color(0xFF72787A),
        outlineVariant = Color(0xFFC2C8CA),
        scrim = Color(0xFF000000),
        inverseSurface = Color(0xFF333342),
        inverseOnSurface = Color(0xFFF2F0F5),
        inversePrimary = Color(0xFF95D0D4),
        surfaceDim = Color(0xFFD9DBDC),
        surfaceBright = Color(0xFFF9F9FA),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF3F4F5),
        surfaceContainer = Color(0xFFEDEFF0), // Navigation bar background
        surfaceContainerHigh = Color(0xFFE7E9EA),
        surfaceContainerHighest = Color(0xFFE1E4E5),
    )
}
