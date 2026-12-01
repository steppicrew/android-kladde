package de.steppicrew.kladde.vault

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import de.steppicrew.kladde.R

/**
 * A new recovery key in place of the old one: the passphrase first, then the key, shown once.
 * [onDone] leaves, also without a new key.
 */
@Composable
fun NewRecoveryKeyScreen(
    vault: AppVault,
    onDone: () -> Unit,
) {
    var recoveryKey by remember { mutableStateOf<String?>(null) }
    val shown = recoveryKey
    BackHandler(onBack = onDone)
    if (shown != null) {
        RecoveryKeyShown(shown, onFinished = onDone)
        return
    }
    Screen(stringResource(R.string.vault_new_recovery_title), stringResource(R.string.vault_new_recovery_text)) {
        SecretEntry(
            stringResource(R.string.vault_passphrase),
            visible = false,
            action = stringResource(R.string.vault_new_recovery_create),
        ) {
            vault.newRecoveryKey(it) { text -> recoveryKey = text }
        }
        TextButton(onClick = onDone) { Text(stringResource(R.string.vault_cancel)) }
    }
}

/** The recovery key, shown once, to write down or copy into a password manager. */
@Composable
internal fun RecoveryKeyShown(
    recoveryKey: String,
    /** The button's text: the setup restarts Kladde, a new key only goes back. */
    done: String = stringResource(R.string.vault_finished),
    onFinished: () -> Unit,
) {
    val context = LocalContext.current
    var written by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    // Leaving the screen any other way than "Fertig" (Back, a new key) clears the clipboard too.
    DisposableEffect(Unit) { onDispose { RecoveryKeyClip.clear(context) } }
    Screen(stringResource(R.string.vault_recovery_title), stringResource(R.string.vault_recovery_text)) {
        // Four groups per line, as it is written down.
        Text(
            recoveryKey.split(' ').chunked(GROUPS_PER_LINE).joinToString("\n") { it.joinToString(" ") },
            style = MaterialTheme.typography.titleMedium,
            fontFamily = FontFamily.Monospace,
        )
        OutlinedButton(onClick = {
            RecoveryKeyClip.copy(context, recoveryKey)
            copied = true
        }) { Text(stringResource(if (copied) R.string.vault_recovery_copied else R.string.vault_recovery_copy)) }
        if (copied) Text(stringResource(R.string.vault_recovery_copied_hint), style = MaterialTheme.typography.bodySmall)
        // The whole row ticks the box, not only the box itself.
        Row(Modifier.toggleable(written, role = Role.Checkbox) { written = it }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(written, onCheckedChange = null)
            Text(stringResource(R.string.vault_recovery_written))
        }
        Button(
            onClick = {
                // The setup restarts the process right away, before any onDispose.
                RecoveryKeyClip.clear(context)
                onFinished()
            },
            Modifier.fillMaxWidth(),
            enabled = written,
        ) { Text(done) }
    }
}

private const val GROUPS_PER_LINE = 4

@Preview
@Composable
private fun RecoveryKeyPreview() {
    MaterialTheme { RecoveryKeyShown("EAQS EIZE EUTC OKBJ FIVS YLJO F4YD CMRT GQ2T MNZY HE5D WPB5 HY7Q EDYB") {} }
}
