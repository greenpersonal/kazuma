package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Colors for Aqua theme, based on her royal blue dress, pale aqua hair and green bow
 *
 * Key colors:
 * Primary #4E60AC
 * Secondary #D9F8FD
 * Tertiary #76E1CA
 * Neutral #4E60AC
 */
internal object AquaColorScheme : BaseColorScheme() {

    override val darkScheme = darkColorScheme(
        primary = Color(0xFFA6DDF3),
        onPrimary = Color(0xFF003545),
        primaryContainer = Color(0xFF43549F),
        onPrimaryContainer = Color(0xFFF1F2FF),
        secondary = Color(0xFFA6DDF3), // Unread badge
        onSecondary = Color(0xFF003545), // Unread badge text
        secondaryContainer = Color(0xFF43549F), // Navigation bar selector pill & progress indicator (remaining)
        onSecondaryContainer = Color(0xFFF1F2FF), // Navigation bar selector icon
        tertiary = Color(0xFF76E1CA), // Downloaded badge
        onTertiary = Color(0xFF00382E), // Downloaded badge text
        tertiaryContainer = Color(0xFF005144),
        onTertiaryContainer = Color(0xFF93F8E0),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        background = Color(0xFF141723),
        onBackground = Color(0xFFE1E2EE),
        surface = Color(0xFF141723),
        onSurface = Color(0xFFE1E2EE),
        surfaceVariant = Color(0xFF20243A), // Navigation bar background (ThemePrefWidget)
        onSurfaceVariant = Color(0xFFC3C6D6),
        outline = Color(0xFF8D90A0),
        outlineVariant = Color(0xFF434759),
        scrim = Color(0xFF000000),
        inverseSurface = Color(0xFFE1E2EE),
        inverseOnSurface = Color(0xFF2D3040),
        inversePrimary = Color(0xFF43549F),
        surfaceDim = Color(0xFF141723),
        surfaceBright = Color(0xFF3A3D4D),
        surfaceContainerLowest = Color(0xFF0F111B),
        surfaceContainerLow = Color(0xFF1A1D2C),
        surfaceContainer = Color(0xFF20243A), // Navigation bar background
        surfaceContainerHigh = Color(0xFF292E46),
        surfaceContainerHighest = Color(0xFF333853),
    )

    override val lightScheme = lightColorScheme(
        primary = Color(0xFF43549F),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFDDE1FF),
        onPrimaryContainer = Color(0xFF00124B),
        secondary = Color(0xFF43549F), // Unread badge
        onSecondary = Color(0xFFFFFFFF), // Unread badge text
        secondaryContainer = Color(0xFFC3ECF7), // Navigation bar selector pill & progress indicator (remaining)
        onSecondaryContainer = Color(0xFF001F27), // Navigation bar selector icon
        tertiary = Color(0xFF006B5B), // Downloaded badge
        onTertiary = Color(0xFFFFFFFF), // Downloaded badge text
        tertiaryContainer = Color(0xFF8DF5DD),
        onTertiaryContainer = Color(0xFF00201A),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        background = Color(0xFFF8FAFE),
        onBackground = Color(0xFF191B23),
        surface = Color(0xFFF8FAFE),
        onSurface = Color(0xFF191B23),
        surfaceVariant = Color(0xFFE4E9F3), // Navigation bar background (ThemePrefWidget)
        onSurfaceVariant = Color(0xFF444751),
        outline = Color(0xFF747783),
        outlineVariant = Color(0xFFC4C7D3),
        scrim = Color(0xFF000000),
        inverseSurface = Color(0xFF2D3040),
        inverseOnSurface = Color(0xFFEFF0FA),
        inversePrimary = Color(0xFFA6DDF3),
        surfaceDim = Color(0xFFD8DAE1),
        surfaceBright = Color(0xFFF8FAFE),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF1F5FB),
        surfaceContainer = Color(0xFFEBEFF7), // Navigation bar background
        surfaceContainerHigh = Color(0xFFE5E9F2),
        surfaceContainerHighest = Color(0xFFDFE3ED),
    )
}
