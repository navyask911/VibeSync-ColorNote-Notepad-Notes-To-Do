package com.vibesync.shared

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily

@Composable
fun ApplyVibeSyncTheme(
    theme: VibeTheme = VibeTheme.PRIVACY_CLARITY,
    customPrimary: Color? = null,
    fontScale: Float = 1f,
    customFontFamily: FontFamily? = null,
    content: @Composable () -> Unit
) {
    val baseScheme = ThemeCatalog.tokensFor(theme).colorScheme
    val scheme = customPrimary?.let { baseScheme.copy(primary = it, secondary = it) } ?: baseScheme
    val scale = fontScale.coerceIn(0.75f, 1.6f)
    val family = customFontFamily
    val baseTypography = MaterialTheme.typography
    val typography = baseTypography.copy(
        displayLarge = baseTypography.displayLarge.copy(fontSize = baseTypography.displayLarge.fontSize * scale, fontFamily = family ?: baseTypography.displayLarge.fontFamily),
        displayMedium = baseTypography.displayMedium.copy(fontSize = baseTypography.displayMedium.fontSize * scale, fontFamily = family ?: baseTypography.displayMedium.fontFamily),
        displaySmall = baseTypography.displaySmall.copy(fontSize = baseTypography.displaySmall.fontSize * scale, fontFamily = family ?: baseTypography.displaySmall.fontFamily),
        headlineLarge = baseTypography.headlineLarge.copy(fontSize = baseTypography.headlineLarge.fontSize * scale, fontFamily = family ?: baseTypography.headlineLarge.fontFamily),
        headlineMedium = baseTypography.headlineMedium.copy(fontSize = baseTypography.headlineMedium.fontSize * scale, fontFamily = family ?: baseTypography.headlineMedium.fontFamily),
        headlineSmall = baseTypography.headlineSmall.copy(fontSize = baseTypography.headlineSmall.fontSize * scale, fontFamily = family ?: baseTypography.headlineSmall.fontFamily),
        titleLarge = baseTypography.titleLarge.copy(fontSize = baseTypography.titleLarge.fontSize * scale, fontFamily = family ?: baseTypography.titleLarge.fontFamily),
        titleMedium = baseTypography.titleMedium.copy(fontSize = baseTypography.titleMedium.fontSize * scale, fontFamily = family ?: baseTypography.titleMedium.fontFamily),
        titleSmall = baseTypography.titleSmall.copy(fontSize = baseTypography.titleSmall.fontSize * scale, fontFamily = family ?: baseTypography.titleSmall.fontFamily),
        bodyLarge = baseTypography.bodyLarge.copy(fontSize = baseTypography.bodyLarge.fontSize * scale, fontFamily = family ?: baseTypography.bodyLarge.fontFamily),
        bodyMedium = baseTypography.bodyMedium.copy(fontSize = baseTypography.bodyMedium.fontSize * scale, fontFamily = family ?: baseTypography.bodyMedium.fontFamily),
        bodySmall = baseTypography.bodySmall.copy(fontSize = baseTypography.bodySmall.fontSize * scale, fontFamily = family ?: baseTypography.bodySmall.fontFamily),
        labelLarge = baseTypography.labelLarge.copy(fontSize = baseTypography.labelLarge.fontSize * scale, fontFamily = family ?: baseTypography.labelLarge.fontFamily),
        labelMedium = baseTypography.labelMedium.copy(fontSize = baseTypography.labelMedium.fontSize * scale, fontFamily = family ?: baseTypography.labelMedium.fontFamily),
        labelSmall = baseTypography.labelSmall.copy(fontSize = baseTypography.labelSmall.fontSize * scale, fontFamily = family ?: baseTypography.labelSmall.fontFamily)
    )
    MaterialTheme(
        colorScheme = scheme,
        typography = typography,
        content = content
    )
}
