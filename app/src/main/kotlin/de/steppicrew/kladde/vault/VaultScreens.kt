package de.steppicrew.kladde.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import de.steppicrew.kladde.R
import de.steppicrew.kladde.crypto.UnlockFailure
import de.steppicrew.kladde.crypto.Vault
import kotlinx.coroutines.launch

/**
 * First start with encryption: a passphrase, then the recovery key, shown once. [create] makes the
 * vault and returns the recovery key text; [onFinished] restarts the app, which encrypts the data.
 */
@Composable
fun SetupScreen(
    create: suspend (CharArray) -> String,
    onFinished: () -> Unit,
) {
    var recoveryKey by remember { mutableStateOf<String?>(null) }
    val shown = recoveryKey
    if (shown == null) {
        NewPassphrase(
            title = stringResource(R.string.vault_setup_title),
            text = stringResource(R.string.vault_setup_text),
            action = stringResource(R.string.vault_create),
        ) { recoveryKey = create(it) }
    } else {
        RecoveryKeyShown(shown, stringResource(R.string.vault_done), onFinished)
    }
}

/**
 * Opening a vault: with [deviceUnlock] (the gate) fingerprint or screen lock first, else the
 * passphrase; the recovery key as the last way in ([NewPassphraseScreen] follows it).
 */
@Composable
fun UnlockScreen(
    vault: AppVault,
    /** True when the device slot is lost (not just the gate): says why the passphrase is needed. */
    locked: Boolean,
    /** Asks for fingerprint / screen lock; null when locked for real or the phone has no screen lock. */
    deviceUnlock: (() -> Unit)?,
    onOpened: () -> Unit,
) {
    var useRecoveryKey by remember { mutableStateOf(false) }
    Screen(
        stringResource(R.string.vault_unlock_title),
        if (locked) stringResource(R.string.vault_locked_text) else null,
    ) {
        if (deviceUnlock != null) {
            Button(onClick = deviceUnlock, Modifier.fillMaxWidth()) { Text(stringResource(R.string.vault_device_unlock)) }
        }
        if (useRecoveryKey) {
            SecretEntry(stringResource(R.string.vault_recovery_key), visible = true) { text ->
                vault.recover(String(text)).also { if (it == null) onOpened() }
            }
            TextButton(onClick = { useRecoveryKey = false }) { Text(stringResource(R.string.vault_use_passphrase)) }
        } else {
            SecretEntry(stringResource(R.string.vault_passphrase), visible = false) { text ->
                vault.unlock(text).also { if (it == null) onOpened() }
            }
            TextButton(onClick = { useRecoveryKey = true }) { Text(stringResource(R.string.vault_use_recovery)) }
        }
    }
}

/** After the recovery key opened the vault: the forgotten passphrase is replaced before anything else. */
@Composable
fun NewPassphraseScreen(vault: AppVault) {
    NewPassphrase(
        title = stringResource(R.string.vault_new_passphrase_title),
        text = null,
        action = stringResource(R.string.vault_save),
    ) { vault.changePassphrase(it) }
}

/** One secret and an unlock button; [submit] returns why it failed, or null when it opened. */
@Composable
internal fun SecretEntry(
    label: String,
    visible: Boolean,
    action: String = stringResource(R.string.vault_unlock),
    submit: suspend (CharArray) -> UnlockFailure?,
) {
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<UnlockFailure?>(null) }
    SecretField(label, text, visible, failure?.let { failureText(it) }) {
        text = it
        failure = null
    }
    Button(
        onClick = {
            busy = true
            scope.launch {
                val chars = text.toCharArray()
                failure = submit(chars)
                chars.fill(' ')
                busy = false
            }
        },
        Modifier.fillMaxWidth(),
        enabled = text.isNotBlank() && !busy,
    ) { Text(if (busy) stringResource(R.string.vault_working) else action) }
}

@Composable
private fun failureText(failure: UnlockFailure): String =
    stringResource(
        when (failure) {
            UnlockFailure.WRONG_PASSPHRASE -> R.string.vault_wrong_passphrase
            UnlockFailure.MISTYPED_RECOVERY_KEY -> R.string.vault_mistyped_recovery
            UnlockFailure.WRONG_RECOVERY_KEY -> R.string.vault_wrong_recovery
            UnlockFailure.NO_SUCH_SLOT, UnlockFailure.OUT_OF_MEMORY -> R.string.vault_failed
        },
    )

/** A passphrase typed twice; [save] runs once both match and are long enough. */
@Composable
private fun NewPassphrase(
    title: String,
    text: String?,
    action: String,
    save: suspend (CharArray) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val short = first.length < Vault.MIN_PASSPHRASE
    val mismatch = second.isNotEmpty() && second != first
    Screen(title, text) {
        SecretField(
            stringResource(R.string.vault_passphrase),
            first,
            visible = false,
            error = if (short && first.isNotEmpty()) stringResource(R.string.vault_passphrase_short, Vault.MIN_PASSPHRASE) else null,
        ) { first = it }
        SecretField(
            stringResource(R.string.vault_passphrase_repeat),
            second,
            visible = false,
            error = if (mismatch) stringResource(R.string.vault_passphrase_mismatch) else null,
        ) { second = it }
        Button(
            onClick = {
                busy = true
                scope.launch {
                    val chars = first.toCharArray()
                    save(chars)
                    chars.fill(' ')
                    busy = false
                }
            },
            Modifier.fillMaxWidth(),
            enabled = !short && second == first && !busy,
        ) { Text(if (busy) stringResource(R.string.vault_working) else action) }
    }
}

/**
 * A text field for a secret. A hidden one ([visible] false: passphrases, passwords) has an eye to
 * show what was typed; a visible one is the recovery key, typed in capitals.
 */
@Composable
internal fun SecretField(
    label: String,
    value: String,
    visible: Boolean,
    error: String?,
    onChange: (String) -> Unit,
) {
    var shown by remember { mutableStateOf(false) }
    OutlinedTextField(
        value,
        onChange,
        Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        visualTransformation = if (visible || shown) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon =
            if (visible) {
                null
            } else {
                {
                    IconButton(onClick = { shown = !shown }) {
                        Icon(
                            painterResource(if (shown) R.drawable.ic_kladde_hide else R.drawable.ic_kladde_show),
                            stringResource(if (shown) R.string.secret_hide else R.string.secret_show),
                        )
                    }
                }
            },
        keyboardOptions =
            KeyboardOptions(
                capitalization = if (visible) KeyboardCapitalization.Characters else KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = if (visible) KeyboardType.Ascii else KeyboardType.Password,
            ),
    )
}

@Composable
internal fun Screen(
    title: String,
    text: String?,
    content: @Composable () -> Unit,
) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        if (text != null) Text(text, style = MaterialTheme.typography.bodyMedium)
        content()
    }
}
