package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Colors for Darkness theme, based on her golden yellow outfit, orange trim and charcoal sleeves
 *
 * Key colors:
 * Primary #C88F2C
 * Secondary #C88F2C
 * Tertiary #C67C36
 * Neutral #54433B
 */
internal object DarknessColorScheme : BaseColorScheme() {

    override val darkScheme = darkColorScheme(
        primary = Color(0xFFF2BE48),
        onPrimary = Color(0xFF412D00),
        primaryContainer = Color(0xFF6B4B00),
        onPrimaryContainer = Color(0xFFFFEFD6),
        secondary = Color(0xFFF2BE48), // Unread badge
        onSecondary = Color(0xFF412D00), // Unread badge text
        secondaryContainer = Color(0xFF6B4B00), // Navigation bar selector pill & progress indicator (remaining)
        onSecondaryContainer = Color(0xFFFFEFD6), // Navigation bar selector icon
        tertiary = Color(0xFFFFB68A), // Downloaded badge
        onTertiary = Color(0xFF522300), // Downloaded badge text
        tertiaryContainer = Color(0xFF743500),
        onTertiaryContainer = Color(0xFFFFDBC7),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        background = Color(0xFF1A1816),
        onBackground = Color(0xFFEBE1D8),
        surface = Color(0xFF1A1816),
        onSurface = Color(0xFFEBE1D8),
        surfaceVariant = Color(0xFF26231F), // Navigation bar background (ThemePrefWidget)
        onSurfaceVariant = Color(0xFFD1C5B4),
        outline = Color(0xFF9A8F80),
        outlineVariant = Color(0xFF4D463C),
        scrim = Color(0xFF000000),
        inverseSurface = Color(0xFFEBE1D8),
        inverseOnSurface = Color(0xFF34302A),
        inversePrimary = Color(0xFF805600),
        surfaceDim = Color(0xFF1A1816),
        surfaceBright = Color(0xFF413D38),
        surfaceContainerLowest = Color(0xFF141210),
        surfaceContainerLow = Color(0xFF211E1B),
        surfaceContainer = Color(0xFF26231F), // Navigation bar background
        surfaceContainerHigh = Color(0xFF312D28),
        surfaceContainerHighest = Color(0xFF3D3832),
    )

    override val lightScheme = lightColorScheme(
        primary = Color(0xFF805600),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFC94F),
        onPrimaryContainer = Color(0xFF271900),
        secondary = Color(0xFF805600), // Unread badge
        onSecondary = Color(0xFFFFFFFF), // Unread badge text
        secondaryContainer = Color(0xFFFFC94F), // Navigation bar selector pill & progress indicator (remaining)
        onSecondaryContainer = Color(0xFF271900), // Navigation bar selector icon
        tertiary = Color(0xFF97470B), // Downloaded badge
        onTertiary = Color(0xFFFFFFFF), // Downloaded badge text
        tertiaryContainer = Color(0xFFFFDBC7),
        onTertiaryContainer = Color(0xFF331200),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        background = Color(0xFFFFFBF6),
        onBackground = Color(0xFF1F1B16),
        surface = Color(0xFFFFFBF6),
        onSurface = Color(0xFF1F1B16),
        surfaceVariant = Color(0xFFF1E8DC), // Navigation bar background (ThemePrefWidget)
        onSurfaceVariant = Color(0xFF4E4639),
        outline = Color(0xFF7F7667),
        outlineVariant = Color(0xFFD1C5B4),
        scrim = Color(0xFF000000),
        inverseSurface = Color(0xFF34302A),
        inverseOnSurface = Color(0xFFF9EFE6),
        inversePrimary = Color(0xFFF2BE48),
        surfaceDim = Color(0xFFE2D9CE),
        surfaceBright = Color(0xFFFFFBF6),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFAF3EA),
        surfaceContainer = Color(0xFFF4EDE3), // Navigation bar background
        surfaceContainerHigh = Color(0xFFEEE7DD),
        surfaceContainerHighest = Color(0xFFE8E1D7),
    )
}
