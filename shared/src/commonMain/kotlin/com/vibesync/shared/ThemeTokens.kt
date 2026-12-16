package com.vibesync.shared

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

enum class VibeTheme {
    PRIVACY_CLARITY,
    CYBER_SECURE,
    SAFETY_WARMTH
}

data class VibeThemeTokens(
    val id: VibeTheme,
    val displayName: String,
    val colorScheme: ColorScheme
)

object ThemeCatalog {
    val themes: List<VibeThemeTokens> = listOf(
        VibeThemeTokens(
            id = VibeTheme.PRIVACY_CLARITY,
            displayName = "Privacy Clarity",
            colorScheme = lightColorScheme(
                primary = Color(0xFF285B79),
                onPrimary = Color(0xFFFFFFFF),
                secondary = Color(0xFF426A80),
                background = Color(0xFFF5F8FA),
                surface = Color(0xFFFFFFFF),
                onSurface = Color(0xFF17232C)
            )
        ),
        VibeThemeTokens(
            id = VibeTheme.CYBER_SECURE,
            displayName = "Cyber Secure",
            colorScheme = darkColorScheme(
                primary = Color(0xFF86C8F4),
                onPrimary = Color(0xFF062235),
                secondary = Color(0xFF9AB7CA),
                background = Color(0xFF0D1720),
                surface = Color(0xFF15232E),
                onSurface = Color(0xFFE4EDF3)
            )
        ),
        VibeThemeTokens(
            id = VibeTheme.SAFETY_WARMTH,
            displayName = "Safety Warmth",
            colorScheme = lightColorScheme(
                primary = Color(0xFF8C4D32),
                onPrimary = Color(0xFFFFFFFF),
                secondary = Color(0xFF79594D),
                background = Color(0xFFFFF8F2),
                surface = Color(0xFFFFFCF8),
                onSurface = Color(0xFF2B201B)
            )
        )
    )

    fun tokensFor(theme: VibeTheme): VibeThemeTokens =
        themes.first { it.id == theme }
}

enum class StickyNoteColor(
    val displayName: String,
    val background: Color,
    val foreground: Color
) {
    YELLOW("Yellow", Color(0xFFFFF0A6), Color(0xFF352A00)),
    ORANGE("Orange", Color(0xFFFFD2A8), Color(0xFF3B210D)),
    RED("Red", Color(0xFFFFC7C5), Color(0xFF451B1B)),
    PINK("Pink", Color(0xFFFFD7E7), Color(0xFF3C1F2B)),
    PURPLE("Purple", Color(0xFFE5D7FF), Color(0xFF2F2147)),
    BLUE("Blue", Color(0xFFD0E7FF), Color(0xFF142B42)),
    TEAL("Teal", Color(0xFFC7EEE7), Color(0xFF15352F)),
    GREEN("Green", Color(0xFFD7EEC8), Color(0xFF1E3217)),
    GRAY("Gray", Color(0xFFE0E3E6), Color(0xFF24282B))
}

object StickyNotePalette {
    val colors: List<StickyNoteColor> = StickyNoteColor.entries
}
