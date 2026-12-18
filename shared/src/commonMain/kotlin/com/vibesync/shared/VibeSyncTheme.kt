package com.vibesync.shared

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

@Composable
fun ApplyVibeSyncTheme(
    theme: VibeTheme = VibeTheme.PRIVACY_CLARITY,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ThemeCatalog.tokensFor(theme).colorScheme,
        typography = VibeSyncTypography,
        content = content
    )
}
