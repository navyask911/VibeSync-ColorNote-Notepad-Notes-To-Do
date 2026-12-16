package com.vibesync.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun VibeSyncApp() {
    var selectedTheme by remember { mutableStateOf(VibeTheme.PRIVACY_CLARITY) }
    var selectedLanguage by remember {
        mutableStateOf(LanguageCatalog.DEFAULT_LANGUAGE_TAG)
    }

    VibeSyncTheme(theme = selectedTheme) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = StringCatalog.text("app.title", selectedLanguage),
                    style = MaterialTheme.typography.headlineMedium
                )
                Text(
                    text = StringCatalog.text("app.subtitle", selectedLanguage),
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = StringCatalog.text("status.foundation", selectedLanguage),
                    style = MaterialTheme.typography.titleMedium
                )
                ThemePicker(
                    selected = selectedTheme,
                    onSelected = { selectedTheme = it }
                )
                LanguagePicker(
                    selectedTag = selectedLanguage,
                    onSelected = { selectedLanguage = it }
                )
                Text(
                    text = "Translations not yet supplied for every language; English is used as the fallback.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun VibeSyncTheme(
    theme: VibeTheme,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ThemeCatalog.tokensFor(theme).colorScheme,
        content = content
    )
}

@Composable
private fun ThemePicker(
    selected: VibeTheme,
    onSelected: (VibeTheme) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(StringCatalog.text("settings.theme", LanguageCatalog.DEFAULT_LANGUAGE_TAG))
        TextButton(onClick = { expanded = true }) {
            Text(ThemeCatalog.tokensFor(selected).displayName)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            ThemeCatalog.themes.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.displayName) },
                    onClick = {
                        onSelected(option.id)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun LanguagePicker(
    selectedTag: String,
    onSelected: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(StringCatalog.text("settings.language", selectedTag))
        TextButton(onClick = { expanded = true }) {
            Text(LanguageCatalog.find(selectedTag).englishName)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            LanguageCatalog.supported.forEach { language ->
                DropdownMenuItem(
                    text = { Text(language.englishName) },
                    onClick = {
                        onSelected(language.tag)
                        expanded = false
                    }
                )
            }
        }
    }
}
