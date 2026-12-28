package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Colors for Megumin theme, based on her red dress, gold trim and plum cape
 *
 * Key colors:
 * Primary #D24246
 * Secondary #D24246
 * Tertiary #FCCA5E
 * Neutral #784B57
 */
internal object MeguminColorScheme : BaseColorScheme() {

    override val darkScheme = darkColorScheme(
        primary = Color(0xFFFF8B87),
        onPrimary = Color(0xFF4A0009),
        primaryContainer = Color(0xFF9C2A32),
        onPrimaryContainer = Color(0xFFFFEDEB),
        secondary = Color(0xFFFF8B87), // Unread badge
        onSecondary = Color(0xFF4A0009), // Unread badge text
        secondaryContainer = Color(0xFF9C2A32), // Navigation bar selector pill & progress indicator (remaining)
        onSecondaryContainer = Color(0xFFFFEDEB), // Navigation bar selector icon
        tertiary = Color(0xFFFCCA5E), // Downloaded badge
        onTertiary = Color(0xFF402D00), // Downloaded badge text
        tertiaryContainer = Color(0xFF5C4300),
        onTertiaryContainer = Color(0xFFFFDF9A),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        background = Color(0xFF1E1619),
        onBackground = Color(0xFFF0DEDF),
        surface = Color(0xFF1E1619),
        onSurface = Color(0xFFF0DEDF),
        surfaceVariant = Color(0xFF2B2024), // Navigation bar background (ThemePrefWidget)
        onSurfaceVariant = Color(0xFFD7C1C4),
        outline = Color(0xFF9F8C8F),
        outlineVariant = Color(0xFF524347),
        scrim = Color(0xFF000000),
        inverseSurface = Color(0xFFF0DEDF),
        inverseOnSurface = Color(0xFF3A2C30),
        inversePrimary = Color(0xFFB02A33),
        surfaceDim = Color(0xFF1E1619),
        surfaceBright = Color(0xFF463A3E),
        surfaceContainerLowest = Color(0xFF181013),
        surfaceContainerLow = Color(0xFF251C1F),
        surfaceContainer = Color(0xFF2B2024), // Navigation bar background
        surfaceContainerHigh = Color(0xFF362A2E),
        surfaceContainerHighest = Color(0xFF42343A),
    )

    override val lightScheme = lightColorScheme(
        primary = Color(0xFFB02A33),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFDAD8),
        onPrimaryContainer = Color(0xFF410007),
        secondary = Color(0xFFB02A33), // Unread badge
        onSecondary = Color(0xFFFFFFFF), // Unread badge text
        secondaryContainer = Color(0xFFFFDAD8), // Navigation bar selector pill & progress indicator (remaining)
        onSecondaryContainer = Color(0xFF410007), // Navigation bar selector icon
        tertiary = Color(0xFF775A0B), // Downloaded badge
        onTertiary = Color(0xFFFFFFFF), // Downloaded badge text
        tertiaryContainer = Color(0xFFFFDF9A),
        onTertiaryContainer = Color(0xFF251A00),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        background = Color(0xFFFFF8F7),
        onBackground = Color(0xFF231919),
        surface = Color(0xFFFFF8F7),
        onSurface = Color(0xFF231919),
        surfaceVariant = Color(0xFFF3E6E6), // Navigation bar background (ThemePrefWidget)
        onSurfaceVariant = Color(0xFF534344),
        outline = Color(0xFF857374),
        outlineVariant = Color(0xFFD8C2C2),
        scrim = Color(0xFF000000),
        inverseSurface = Color(0xFF3A2C30),
        inverseOnSurface = Color(0xFFFFEDEC),
        inversePrimary = Color(0xFFFFB3B0),
        surfaceDim = Color(0xFFE8D6D6),
        surfaceBright = Color(0xFFFFF8F7),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFDF0F0),
        surfaceContainer = Color(0xFFF7EAEA), // Navigation bar background
        surfaceContainerHigh = Color(0xFFF1E4E4),
        surfaceContainerHighest = Color(0xFFEBDEDF),
    )
}
