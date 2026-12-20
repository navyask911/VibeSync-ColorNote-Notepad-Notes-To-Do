package com.vibesync.android.navigation

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vibesync.shared.LanguageCatalog
import com.vibesync.shared.StringCatalog

private const val PDF_SUITE_URL =
    "https://play.google.com/store/apps/details?id=com.vibesync.toolkit.pdf"
private const val KIDS_DRAWING_URL =
    "https://play.google.com/store/apps/details?id=com.navya.kids_drawing_studio"
private const val DEVELOPER_OPTIONS_URL =
    "https://play.google.com/store/apps/details?id=com.utility.devoptions"
private const val SAFEMOBILE_URL =
    "https://play.google.com/store/apps/details?id=com.vibesync.antivirus"
private const val MORE_APPS_URL =
    "https://play.google.com/store/apps/dev?id=5527226793772508078&hl=en"
private const val WEBSITE_URL = "https://vibesyncro.com/"

private data class AboutAppCard(
    val id: String,
    val nameKey: String,
    val descriptionKey: String,
    val url: String,
    val testTag: String
)

private val aboutAppCards = listOf(
    AboutAppCard("pdf", "app_pdf_name", "app_pdf_desc", PDF_SUITE_URL, "about-app-pdf"),
    AboutAppCard("kids", "app_kids_name", "app_kids_desc", KIDS_DRAWING_URL, "about-app-kids"),
    AboutAppCard("developer", "app_dev_name", "app_dev_desc", DEVELOPER_OPTIONS_URL, "about-app-dev"),
    AboutAppCard("antivirus", "app_av_name", "app_av_desc", SAFEMOBILE_URL, "about-app-av")
)

/**
 * About content for the Android shell. The shell supplies the standard top app bar and Back
 * action; this screen keeps its content in a compact, vertically scrolling LazyColumn.
 */
@Composable
fun AboutScreen(
    modifier: Modifier = Modifier,
    selectedLanguage: String = LanguageCatalog.DEFAULT_LANGUAGE_TAG,
    onLaunchIntent: ((Intent) -> Unit)? = null
) {
    val context = LocalContext.current

    fun openUrl(url: String) {
        val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        try {
            if (onLaunchIntent == null) {
                context.startActivity(viewIntent)
            } else {
                onLaunchIntent(viewIntent)
            }
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                context,
                StringCatalog.text("about.linkOpenFailure", selectedLanguage),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("about-screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "mission") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    StringCatalog.text("about_us_mission_heading", selectedLanguage),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    "VibeSync Notes",
                    modifier = Modifier.testTag("about-app-name"),
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    StringCatalog.text("about_us_mission", selectedLanguage),
                    modifier = Modifier.testTag("about-mission-copy"),
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }

        item(key = "ecosystem-heading") {
            Text(
                StringCatalog.text("about_us_ecosystem", selectedLanguage),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.testTag("about-ecosystem-heading")
            )
        }

        items(aboutAppCards, key = { it.id }) { app ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { openUrl(app.url) }
                    .testTag(app.testTag),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        StringCatalog.text(app.nameKey, selectedLanguage),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        StringCatalog.text(app.descriptionKey, selectedLanguage),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item(key = "more-apps") {
            OutlinedButton(
                onClick = { openUrl(MORE_APPS_URL) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("about-more-apps")
            ) {
                Text(
                    StringCatalog.text("about_us_more_apps", selectedLanguage),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        item(key = "website") {
            Button(
                onClick = { openUrl(WEBSITE_URL) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("about-website")
            ) {
                Text(
                    StringCatalog.text("about_us_website", selectedLanguage),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

