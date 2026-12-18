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

class AndroidVaultBiometricAuthenticator(private val activity: FragmentActivity) : VaultBiometricAuthenticator {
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
                        ?: onFailure("Biometric authentication did not return its protected key operation.")
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onFailure(errString.toString())
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle("Authenticate to unlock local notes")
            .setAllowedAuthenticators(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .setNegativeButtonText("Use master PIN")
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
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (noteId == null) "Unlock VibeSync" else "Unlock locked note") },
        text = { VaultCredentialFields(manager, database, noteId, onAuthenticated) },
        confirmButton = {},
        dismissButton = { TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = onDismiss,
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel("Cancel") } }
    )
}

@Composable
fun VaultLockScreen(
    manager: AndroidVaultManager,
    database: SqlDatabase?,
    onAuthenticated: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(modifier = modifier, color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxWidth().padding(32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("VibeSync Notes is locked", style = MaterialTheme.typography.headlineSmall)
            Text("Use fingerprint or face unlock, or enter your 4- or 6-digit master PIN.")
            VaultCredentialFields(manager, database, null, onAuthenticated)
        }
    }
}

@Composable
private fun VaultCredentialFields(
    manager: AndroidVaultManager,
    database: SqlDatabase?,
    noteId: String?,
    onAuthenticated: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val authenticator = remember(activity) { activity?.let(::AndroidVaultBiometricAuthenticator) }
    val scope = rememberCoroutineScope()
    var pin by remember(noteId) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!manager.hasMasterPin()) {
            Text(
                "A master PIN has not been set. Open Settings and create a 4- or 6-digit PIN before locking notes or enabling app lock.",
                color = MaterialTheme.colorScheme.error
            )
        } else {
            OutlinedTextField(
                value = pin,
                onValueChange = { value ->
                    if (value.length <= 6 && value.all(Char::isDigit)) pin = value
                    message = null
                },
                label = { Text("Master PIN") },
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
                            message = "PIN or note-key verification failed. Check the PIN and try again."
                        }
                    }
                },
            contentPadding = VibeFilledButtonContentPadding,
        ) { VibeButtonLabel(if (busy) "Checking…" else "Unlock with PIN") }
        }

        if (manager.isBiometricEnabled()) {
            if (manager.canUseBiometric() && authenticator != null) {
                TextButton(
            modifier = Modifier.vibeButtonTarget(),
                    enabled = !busy,
                    onClick = {
                        val cipher = runCatching { manager.prepareBiometricUnlockCipher() }.getOrElse {
                            message = "Biometrics are unavailable. Use the master PIN."
                            return@TextButton
                        }
                        busy = true
                        authenticator.authenticate(
                            cipher,
                            if (noteId == null) "Unlock VibeSync" else "Unlock note",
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
                                    else message = "Biometric or note-key verification failed. Use your PIN."
                                }
                            },
                            onFailure = { reason ->
                                busy = false
                                message = reason
                            }
                        )
                    },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel("Use fingerprint or face") }
            } else {
                Text("No compatible biometric is enrolled. PIN unlock is ready.")
            }
        } else if (!manager.canUseBiometric()) {
            Text("This device has no compatible biometric enrollment. You can still unlock with your PIN.")
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
fun VaultSettingsSection(
    manager: AndroidVaultManager,
    onEnableBiometrics: () -> Unit,
    modifier: Modifier = Modifier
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
        Text("Vault security", style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text(if (manager.hasMasterPin()) "Master PIN configured" else "Master PIN not configured")
                Text("Use a 4- or 6-digit PIN as the biometric fallback.", style = MaterialTheme.typography.bodySmall)
            }
            TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = {
                changingPin = manager.hasMasterPin()
                currentPin = ""; newPin = ""; confirmPin = ""; message = null; showPinDialog = true
            },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(if (manager.hasMasterPin()) "Change PIN" else "Set PIN") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("App-level lock")
                Text("Require authentication when launching or returning after the selected timeout.", style = MaterialTheme.typography.bodySmall)
            }
            Switch(
                checked = appLockEnabled,
                onCheckedChange = { enabled ->
                    runCatching { manager.setAppLockEnabled(enabled) }
                        .onSuccess { appLockEnabled = enabled }
                        .onFailure { message = it.message ?: "Set a master PIN first." }
                }
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("Auto-lock timeout")
                Text(timeout.label, style = MaterialTheme.typography.bodySmall)
            }
            TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = { timeoutMenu = true },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel("Change") }
            DropdownMenu(timeoutMenu, onDismissRequest = { timeoutMenu = false }) {
                VaultAutoLockTimeout.entries.forEach { option ->
                    DropdownMenuItem(text = { Text(option.label) }, onClick = {
                        timeout = option
                        manager.setAutoLockTimeout(option)
                        timeoutMenu = false
                    })
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text(if (manager.isBiometricEnabled()) "Biometric unlock enabled" else "Biometric unlock")
                Text("Uses Android BiometricPrompt and a Keystore-bound AES-GCM key.", style = MaterialTheme.typography.bodySmall)
            }
            TextButton(
            modifier = Modifier.vibeButtonTarget(),enabled = manager.hasMasterPin() && manager.canUseBiometric(), onClick = onEnableBiometrics,
            contentPadding = VibeTextButtonContentPadding,
        ) {
                VibeButtonLabel(if (manager.isBiometricEnabled()) "Re-enrol" else "Enable")
            }
        }
        if (!manager.hasMasterPin()) {
            Text("Set a master PIN before enabling biometric unlock.", style = MaterialTheme.typography.bodySmall)
        } else if (!manager.canUseBiometric()) {
            Text("No enrolled strong biometric is available. The master PIN remains available.", style = MaterialTheme.typography.bodySmall)
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }

    if (showPinDialog) {
        AlertDialog(
            onDismissRequest = { if (!busy) showPinDialog = false },
            title = { Text(if (changingPin) "Change master PIN" else "Set master PIN") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (changingPin) {
                        OutlinedTextField(
                            value = currentPin,
                            onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) currentPin = it },
                            label = { Text("Current PIN") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true
                        )
                    }
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) newPin = it },
                        label = { Text("New 4- or 6-digit PIN") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) confirmPin = it },
                        label = { Text("Confirm PIN") },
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
                        message = "PIN entries do not match."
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
                                message = result.exceptionOrNull()?.message
                                    ?: "PIN verification failed. Check the current PIN and try again."
                            }
                        }
                    }
                },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(if (busy) "Saving…" else "Save PIN") }
            },
            dismissButton = { TextButton(
            modifier = Modifier.vibeButtonTarget(),enabled = !busy, onClick = { showPinDialog = false },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel("Cancel") } }
        )
    }
}

@Composable
fun VaultBiometricSetupDialog(manager: AndroidVaultManager, onDismiss: () -> Unit, onConfigured: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val authenticator = remember(activity) { activity?.let(::AndroidVaultBiometricAuthenticator) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Enable biometric unlock") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Set a master PIN first, then confirm your fingerprint or face to bind biometric unlock to an Android Keystore AES key.")
                message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
            modifier = Modifier.vibeButtonTarget(),enabled = !busy && manager.hasMasterPin() && manager.canUseBiometric() && authenticator != null, onClick = {
                val cipher = runCatching { manager.prepareBiometricEnrollmentCipher() }.getOrElse {
                    message = it.message ?: "Unable to prepare biometric protection."
                    return@TextButton
                }
                busy = true
                authenticator?.authenticate(
                    cipher,
                    "Enable biometric unlock",
                    onSuccess = { authenticatedCipher ->
                        if (manager.completeBiometricEnrollment(authenticatedCipher)) {
                            busy = false
                            onConfigured()
                        } else {
                            busy = false
                            message = "Unable to store the biometric binding. PIN unlock remains available."
                        }
                    },
                    onFailure = { reason -> busy = false; message = reason }
                )
            },
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel(if (busy) "Waiting…" else "Confirm") }
        },
        dismissButton = { TextButton(
            modifier = Modifier.vibeButtonTarget(),onClick = onDismiss,
            contentPadding = VibeTextButtonContentPadding,
        ) { VibeButtonLabel("Cancel") } }
    )
}
