package com.vibesync.android.navigation

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.vibesync.android.monetization.SubscriptionRepository
import kotlinx.coroutines.launch

@Composable
fun PremiumUpgradeDialog(
    repository: SubscriptionRepository,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val entitlement by repository.status.collectAsState()
    val product by repository.product.collectAsState()
    val message by repository.message.collectAsState()

    LaunchedEffect(repository) {
        repository.refreshProductListing()
    }

    val displayedPrice = product?.let { "${it.formattedPrice} / year" }
        ?: "Google Play will show the localized annual price before purchase"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("VibeSync Notes Premium") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    displayedPrice,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.testTag("premium-localized-price")
                )
                Text("India reference price: ₹299/year. Google Play supplies the localized annual price and final terms for your storefront.")
                Text("Premium includes:")
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("✓ 100% Ad-Free — Premium-first startup makes no Google Ads or ad-network requests")
                    Text("✓ Unlimited custom hex color themes and typography")
                    Text("✓ Individual note AES Vault lock and 90-day local version history")
                    Text("✓ Formatted PDF export and automated scheduled local backups")
                }
                Text("The Free plan includes notes, checklists, layouts, links, offline voice input, reminders, widgets and Trash.")
                Text("The annual subscription renews automatically unless cancelled through Google Play before the next billing period. Manage or cancel it in Google Play subscriptions. No cloud note account is created.")
                Text("Subscription product: vibesync_premium_annual", style = MaterialTheme.typography.labelSmall)
                message?.let { Text(it, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodySmall) }
                if (entitlement.isPremium) {
                    Text("Premium is active on this Play account.", color = MaterialTheme.colorScheme.primary)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = activity != null && !entitlement.isPremium && product != null,
                modifier = (Modifier.testTag("premium-purchase")).vibeButtonTarget(),
                onClick = {
                    val host = activity ?: return@Button
                    scope.launch { repository.startPurchase(host) }
                },
            contentPadding = VibeFilledButtonContentPadding,
        ) { VibeButtonLabel(if (entitlement.isPremium) "Premium active" else "Continue with Google Play") }
        },
        dismissButton = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    modifier = (Modifier.testTag("restore-purchases")).vibeButtonTarget(),
                    onClick = { scope.launch { repository.restorePurchases() } },
            contentPadding = VibeFilledButtonContentPadding,
        ) { VibeButtonLabel("Restore purchases") }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/account/subscriptions"))
                            )
                        }
                    },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel("Subscription terms") }
                    TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = onDismiss,
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel("Not now") }
                }
            }
        }
    )
}
