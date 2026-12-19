package com.vibesync.shared

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color


/**
 * Shared Material 3 type scale for all VibeSyncro themes.
 * Theme variants change color only; the shared Material 3 typography uses the serif family.
 */
val VibeSyncTypography = Typography(
    displayLarge = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal, fontSize = 36.sp, lineHeight = 44.sp),
    displayMedium = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal, fontSize = 32.sp, lineHeight = 40.sp),
    displaySmall = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium, fontSize = 28.sp, lineHeight = 36.sp),
    headlineLarge = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium, fontSize = 28.sp, lineHeight = 36.sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium, fontSize = 24.sp, lineHeight = 32.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium, fontSize = 20.sp, lineHeight = 26.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp)
)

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
            displayName = StringCatalog.text("theme.privacy_clarity", LanguageCatalog.DEFAULT_LANGUAGE_TAG),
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
            displayName = StringCatalog.text("theme.cyber_secure", LanguageCatalog.DEFAULT_LANGUAGE_TAG),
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
            displayName = StringCatalog.text("theme.safety_warmth", LanguageCatalog.DEFAULT_LANGUAGE_TAG),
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
    YELLOW(StringCatalog.text("color.yellow", LanguageCatalog.DEFAULT_LANGUAGE_TAG), Color(0xFFFFF0A6), Color(0xFF352A00)),
    ORANGE(StringCatalog.text("color.orange", LanguageCatalog.DEFAULT_LANGUAGE_TAG), Color(0xFFFFD2A8), Color(0xFF3B210D)),
    RED(StringCatalog.text("color.red", LanguageCatalog.DEFAULT_LANGUAGE_TAG), Color(0xFFFFC7C5), Color(0xFF451B1B)),
    PINK(StringCatalog.text("color.pink", LanguageCatalog.DEFAULT_LANGUAGE_TAG), Color(0xFFFFD7E7), Color(0xFF3C1F2B)),
    PURPLE(StringCatalog.text("color.purple", LanguageCatalog.DEFAULT_LANGUAGE_TAG), Color(0xFFE5D7FF), Color(0xFF2F2147)),
    BLUE(StringCatalog.text("color.blue", LanguageCatalog.DEFAULT_LANGUAGE_TAG), Color(0xFFD0E7FF), Color(0xFF142B42)),
    TEAL(StringCatalog.text("color.teal", LanguageCatalog.DEFAULT_LANGUAGE_TAG), Color(0xFFC7EEE7), Color(0xFF15352F)),
    GREEN(StringCatalog.text("color.green", LanguageCatalog.DEFAULT_LANGUAGE_TAG), Color(0xFFD7EEC8), Color(0xFF1E3217)),
    GRAY(StringCatalog.text("color.gray", LanguageCatalog.DEFAULT_LANGUAGE_TAG), Color(0xFFE0E3E6), Color(0xFF24282B))
}

object StickyNotePalette {
    val colors: List<StickyNoteColor> = StickyNoteColor.entries
}
