package com.vibesync.android.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vibesync.shared.LanguageCatalog
import com.vibesync.shared.StringCatalog

/**
 * Local-first first-run introduction. Creating the first note is the primary action;
 * supported ColorNote backups and text exports remain available as a secondary local import.
 */
@Composable
fun FirstLaunchWelcomeScreen(
    onContinue: () -> Unit,
    onImportFromColorNote: () -> Unit,
    modifier: Modifier = Modifier,
    selectedLanguage: String = LanguageCatalog.DEFAULT_LANGUAGE_TAG
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "VibeSync Notes",
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(18.dp))
            Text(
                StringCatalog.text("welcome.privacyTagline", selectedLanguage),
                modifier = Modifier.testTag("welcome-privacy-tagline"),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(18.dp))
            Text(
                StringCatalog.text("welcome.description", selectedLanguage),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(28.dp))
            Button(
                onClick = onContinue,
                modifier = (Modifier.fillMaxWidth().testTag("welcome-continue")).vibeButtonTarget(),
                contentPadding = VibeFilledButtonContentPadding
            ) {
                VibeButtonLabel(StringCatalog.text("welcome.continue", selectedLanguage))
            }
            Spacer(Modifier.height(14.dp))
            Text(
                StringCatalog.text("welcome.importDescription", selectedLanguage),
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(
                onClick = onImportFromColorNote,
                modifier = Modifier.testTag("welcome-import-notes").vibeButtonTarget(),
                contentPadding = VibeTextButtonContentPadding
            ) {
                VibeButtonLabel(StringCatalog.text("welcome.importHeading", selectedLanguage))
            }
        }
    }
}
