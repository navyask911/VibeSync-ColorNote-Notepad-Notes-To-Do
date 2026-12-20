package com.vibesync.android.navigation

import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.vibesync.shared.LanguageCatalog
import com.vibesync.shared.StringCatalog
import com.vibesync.shared.data.SqlDatabase
import com.vibesync.shared.security.AndroidVaultManager
import com.vibesync.shared.security.VaultAutoLockTimeout
import java.util.concurrent.Executor
import javax.crypto.Cipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

interface VaultBiometricAuthenticator {
    fun authenticate(cipher: Cipher, title: String, onSuccess: (Cipher) -> Unit, onFailure: (String) -> Unit)
}

class AndroidVaultBiometricAuthenticator(
    private val activity: FragmentActivity,
    private val selectedLanguage: String
) : VaultBiometricAuthenticator {
    private val executor: Executor = ContextCompat.getMainExecutor(activity)

    override fun authenticate(
        cipher: Cipher,
        title: String,
        onSuccess: (Cipher) -> Unit,
        onFailure: (String) -> Unit
    ) {
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    result.cryptoObject?.cipher?.let(onSuccess)
                        ?: onFailure(StringCatalog.text("vault.biometricNoCipher", selectedLanguage))
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onFailure(errString.toString())
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(StringCatalog.text("vault.promptSubtitle", selectedLanguage))
            .setAllowedAuthenticators(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .setNegativeButtonText(StringCatalog.text("vault.promptNegative", selectedLanguage))
            .build()
        prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }
}

@Composable
fun VaultUnlockDialog(
    manager: AndroidVaultManager,
    database: SqlDatabase?,
    noteId: String?,
    onAuthenticated: () -> Unit,
    onDismiss: () -> Unit,
    selectedLanguage: String = LanguageCatalog.DEFAULT_LANGUAGE_TAG
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(StringCatalog.text(if (noteId == null) "vault.unlockAppTitle" else "vault.unlockNoteTitle", selectedLanguage)) },
        text = { VaultCredentialFields(manager, database, noteId, onAuthenticated, selectedLanguage) },
        confirmButton = {},
        dismissButton = { TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = onDismiss,
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("editor.cancel", selectedLanguage)) } }
    )
}

@Composable
fun VaultLockScreen(
    manager: AndroidVaultManager,
    database: SqlDatabase?,
    onAuthenticated: () -> Unit,
    modifier: Modifier = Modifier,
    selectedLanguage: String = LanguageCatalog.DEFAULT_LANGUAGE_TAG
) {
    Surface(modifier = modifier, color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxWidth().padding(32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(StringCatalog.text("vault.lockScreenTitle", selectedLanguage), style = MaterialTheme.typography.headlineSmall)
            Text(StringCatalog.text("vault.lockScreenDescription", selectedLanguage))
            VaultCredentialFields(manager, database, null, onAuthenticated, selectedLanguage)
        }
    }
}

@Composable
private fun VaultCredentialFields(
    manager: AndroidVaultManager,
    database: SqlDatabase?,
    noteId: String?,
    onAuthenticated: () -> Unit,
    selectedLanguage: String
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val authenticator = remember(activity, selectedLanguage) { activity?.let { AndroidVaultBiometricAuthenticator(it, selectedLanguage) } }
    val scope = rememberCoroutineScope()
    var pin by remember(noteId) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!manager.hasMasterPin()) {
            Text(
                StringCatalog.text("vault.pinNotSetWarning", selectedLanguage),
                color = MaterialTheme.colorScheme.error
            )
        } else {
            OutlinedTextField(
                value = pin,
                onValueChange = { value ->
                    if (value.length <= 6 && value.all(Char::isDigit)) pin = value
                    message = null
                },
                label = { Text(StringCatalog.text("vault.masterPin", selectedLanguage)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("vault-master-pin")
            )
            Button(
            modifier = Modifier.vibeButtonTarget(),
                enabled = !busy && (pin.length == 4 || pin.length == 6),
                onClick = {
                    busy = true
                    message = null
                    scope.launch {
                        val pinOk = withContext(Dispatchers.Default) { manager.verifyMasterPin(pin) }
                        val noteKeyOk = noteId == null || withContext(Dispatchers.IO) {
                            database != null && manager.verifyNoteKey(database, noteId)
                        }
                        busy = false
                        if (pinOk && noteKeyOk) onAuthenticated() else {
                            pin = ""
                            message = StringCatalog.text("vault.pinVerificationFailed", selectedLanguage)
                        }
                    }
                },
            contentPadding = VibeFilledButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text(if (busy) "vault.checking" else "vault.unlockWithPin", selectedLanguage)) }
        }

        if (manager.isBiometricEnabled()) {
            if (manager.canUseBiometric() && authenticator != null) {
                TextButton(
            modifier = Modifier.vibeButtonTarget(),
                    enabled = !busy,
                    onClick = {
                        val cipher = runCatching { manager.prepareBiometricUnlockCipher() }.getOrElse {
                            message = StringCatalog.text("vault.biometricsUnavailable", selectedLanguage)
                            return@TextButton
                        }
                        busy = true
                        authenticator.authenticate(
                            cipher,
                            StringCatalog.text(if (noteId == null) "vault.unlockAppTitle" else "vault.unlockNoteTitle", selectedLanguage),
                            onSuccess = { authenticatedCipher ->
                                scope.launch {
                                    val biometricOk = withContext(Dispatchers.Default) {
                                        manager.completeBiometricUnlock(authenticatedCipher)
                                    }
                                    val noteKeyOk = noteId == null || withContext(Dispatchers.IO) {
                                        database != null && manager.verifyNoteKey(database, noteId)
                                    }
                                    busy = false
                                    if (biometricOk && noteKeyOk) onAuthenticated()
                                    else message = StringCatalog.text("vault.biometricVerificationFailed", selectedLanguage)
                                }
                            },
                            onFailure = { reason ->
                                busy = false
                                message = reason
                            }
                        )
                    },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("vault.useFingerprintFace", selectedLanguage)) }
            } else {
                Text(StringCatalog.text("vault.noBiometricEnrolled", selectedLanguage))
            }
        } else if (!manager.canUseBiometric()) {
            Text(StringCatalog.text("vault.noBiometricDevice", selectedLanguage))
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
fun VaultSettingsSection(
    manager: AndroidVaultManager,
    onEnableBiometrics: () -> Unit,
    modifier: Modifier = Modifier,
    selectedLanguage: String = LanguageCatalog.DEFAULT_LANGUAGE_TAG
) {
    val scope = rememberCoroutineScope()
    var showPinDialog by remember { mutableStateOf(false) }
    var changingPin by remember { mutableStateOf(false) }
    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var appLockEnabled by remember { mutableStateOf(manager.isAppLockEnabled()) }
    var timeout by remember { mutableStateOf(manager.autoLockTimeout()) }
    var timeoutMenu by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(StringCatalog.text("vault.sectionTitle", selectedLanguage), style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text(StringCatalog.text(if (manager.hasMasterPin()) "vault.masterPinConfigured" else "vault.masterPinNotConfigured", selectedLanguage))
                Text(StringCatalog.text("vault.pinFallbackDescription", selectedLanguage), style = MaterialTheme.typography.bodySmall)
            }
            TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = {
                changingPin = manager.hasMasterPin()
                currentPin = ""; newPin = ""; confirmPin = ""; message = null; showPinDialog = true
            },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text(if (manager.hasMasterPin()) "vault.changePin" else "vault.setPin", selectedLanguage)) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text(StringCatalog.text("vault.appLevelLock", selectedLanguage))
                Text(StringCatalog.text("vault.appLockDescription", selectedLanguage), style = MaterialTheme.typography.bodySmall)
            }
            Switch(
                checked = appLockEnabled,
                onCheckedChange = { enabled ->
                    runCatching { manager.setAppLockEnabled(enabled) }
                        .onSuccess { appLockEnabled = enabled }
                        .onFailure { message = StringCatalog.text("vault.setPinFirst", selectedLanguage) }
                }
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text(StringCatalog.text("vault.autoLockTimeout", selectedLanguage))
                Text(StringCatalog.text("vault.timeout.${timeout.name.lowercase()}", selectedLanguage), style = MaterialTheme.typography.bodySmall)
            }
            TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { timeoutMenu = true },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("vault.change", selectedLanguage)) }
            DropdownMenu(timeoutMenu, onDismissRequest = { timeoutMenu = false }) {
                VaultAutoLockTimeout.entries.forEach { option ->
                    DropdownMenuItem(text = { Text(StringCatalog.text("vault.timeout.${option.name.lowercase()}", selectedLanguage)) }, onClick = {
                        timeout = option
                        manager.setAutoLockTimeout(option)
                        timeoutMenu = false
                    })
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text(StringCatalog.text(if (manager.isBiometricEnabled()) "vault.biometricUnlockEnabled" else "vault.biometricUnlock", selectedLanguage))
                Text(StringCatalog.text("vault.biometricDescription", selectedLanguage), style = MaterialTheme.typography.bodySmall)
            }
            TextButton(
            modifier = Modifier.vibeButtonTarget(),enabled = manager.hasMasterPin() && manager.canUseBiometric(), onClick = onEnableBiometrics,
            contentPadding = VibeTextButtonContentPadding,
        ) {
                VibeButtonLabel(StringCatalog.text(if (manager.isBiometricEnabled()) "vault.reenroll" else "vault.enable", selectedLanguage))
            }
        }
        if (!manager.hasMasterPin()) {
            Text(StringCatalog.text("vault.pinBeforeBiometrics", selectedLanguage), style = MaterialTheme.typography.bodySmall)
        } else if (!manager.canUseBiometric()) {
            Text(StringCatalog.text("vault.noStrongBiometric", selectedLanguage), style = MaterialTheme.typography.bodySmall)
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }

    if (showPinDialog) {
        AlertDialog(
            onDismissRequest = { if (!busy) showPinDialog = false },
            title = { Text(StringCatalog.text(if (changingPin) "vault.changePinTitle" else "vault.setPinTitle", selectedLanguage)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (changingPin) {
                        OutlinedTextField(
                            value = currentPin,
                            onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) currentPin = it },
                            label = { Text(StringCatalog.text("vault.currentPin", selectedLanguage)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true
                        )
                    }
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) newPin = it },
                        label = { Text(StringCatalog.text("vault.newPin", selectedLanguage)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) confirmPin = it },
                        label = { Text(StringCatalog.text("vault.confirmPin", selectedLanguage)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true
                    )
                    message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
            modifier = Modifier.vibeButtonTarget(),enabled = !busy, onClick = {
                    if (newPin != confirmPin) {
                        message = StringCatalog.text("vault.pinMismatch", selectedLanguage)
                    } else {
                        busy = true
                        scope.launch {
                            val result = withContext(Dispatchers.Default) {
                                runCatching {
                                    if (changingPin) manager.changeMasterPin(currentPin, newPin)
                                    else { manager.setMasterPin(newPin); true }
                                }
                            }
                            busy = false
                            if (result.getOrDefault(false)) {
                                showPinDialog = false
                                message = null
                            } else {
                                message = StringCatalog.text("vault.pinVerificationFailed", selectedLanguage)
                            }
                        }
                    }
                },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text(if (busy) "vault.saving" else "vault.savePin", selectedLanguage)) }
            },
            dismissButton = { TextButton(
            modifier = Modifier.vibeButtonTarget(),enabled = !busy, onClick = { showPinDialog = false },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("editor.cancel", selectedLanguage)) } }
        )
    }
}

@Composable
fun VaultBiometricSetupDialog(
    manager: AndroidVaultManager,
    onDismiss: () -> Unit,
    onConfigured: () -> Unit,
    selectedLanguage: String = LanguageCatalog.DEFAULT_LANGUAGE_TAG
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val authenticator = remember(activity, selectedLanguage) { activity?.let { AndroidVaultBiometricAuthenticator(it, selectedLanguage) } }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(StringCatalog.text("vault.enableBiometricTitle", selectedLanguage)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(StringCatalog.text("vault.enableBiometricDescription", selectedLanguage))
                message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
            modifier = Modifier.vibeButtonTarget(),enabled = !busy && manager.hasMasterPin() && manager.canUseBiometric() && authenticator != null, onClick = {
                val cipher = runCatching { manager.prepareBiometricEnrollmentCipher() }.getOrElse {
                    message = StringCatalog.text("vault.prepareBiometricFailed", selectedLanguage)
                    return@TextButton
                }
                busy = true
                authenticator?.authenticate(
                    cipher,
                    StringCatalog.text("vault.enableBiometricTitle", selectedLanguage),
                    onSuccess = { authenticatedCipher ->
                        if (manager.completeBiometricEnrollment(authenticatedCipher)) {
                            busy = false
                            onConfigured()
                        } else {
                            busy = false
                            message = StringCatalog.text("vault.storeBiometricFailed", selectedLanguage)
                        }
                    },
                    onFailure = { reason -> busy = false; message = reason }
                )
            },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text(if (busy) "vault.waiting" else "vault.confirm", selectedLanguage)) }
        },
        dismissButton = { TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = onDismiss,
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(StringCatalog.text("editor.cancel", selectedLanguage)) } }
    )
}
