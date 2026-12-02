package de.steppicrew.kladde.export

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.steppicrew.kladde.R
import de.steppicrew.kladde.crypto.ExportEncryption
import de.steppicrew.kladde.crypto.Sodium
import de.steppicrew.kladde.crypto.Vault
import de.steppicrew.kladde.data.DataExport
import de.steppicrew.kladde.vault.Screen
import de.steppicrew.kladde.vault.SecretField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate

/**
 * "Daten exportieren": everything as one JSON file (docs/export.md), locked with a password of its
 * own unless the user turns that off, saved where the user picks (Storage Access Framework). The
 * plaintext never touches shared storage or a cache file: it goes straight into the chosen file,
 * encrypted if asked.
 */
@Composable
fun ExportScreen(
    export: DataExport,
    sodium: Sodium,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var encrypt by remember { mutableStateOf(true) }
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val short = first.length < Vault.MIN_PASSPHRASE
    val ready = !busy && (!encrypt || (!short && first == second))
    val write = { uri: Uri? ->
        if (uri != null) {
            busy = true
            failed = false
            val password = first.takeIf { encrypt }?.toCharArray()
            scope.launch {
                val saved = withContext(Dispatchers.IO) { save(context, uri, export, password?.let { ExportEncryption(sodium) to it }) }
                password?.fill(' ')
                busy = false
                if (saved) {
                    Toast.makeText(context, R.string.export_saved, Toast.LENGTH_SHORT).show()
                    onDone()
                } else {
                    failed = true
                }
            }
        }
    }
    val savePlain = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(JSON), write)
    val saveSealed = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BINARY), write)
    BackHandler(onBack = onDone)
    Screen(stringResource(R.string.export_title), stringResource(R.string.export_text)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.export_encrypt), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(encrypt, { encrypt = it })
        }
        if (encrypt) {
            Passwords(first, second, short, { first = it }) { second = it }
        } else {
            Text(
                stringResource(R.string.export_plain_warning),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Button(
            onClick = {
                val name = "kladde-${LocalDate.now()}"
                if (encrypt) saveSealed.launch("$name.kladde") else savePlain.launch("$name.json")
            },
            Modifier.fillMaxWidth(),
            enabled = ready,
        ) { Text(stringResource(if (busy) R.string.vault_working else R.string.export_save)) }
        if (failed) Text(stringResource(R.string.export_failed), color = MaterialTheme.colorScheme.error)
        TextButton(onClick = onDone) { Text(stringResource(R.string.health_close)) }
    }
}

/** The password typed twice, with what is wrong with it and what it is for. */
@Composable
private fun Passwords(
    first: String,
    second: String,
    short: Boolean,
    onFirst: (String) -> Unit,
    onSecond: (String) -> Unit,
) {
    SecretField(
        stringResource(R.string.export_password),
        first,
        visible = false,
        error = if (short && first.isNotEmpty()) stringResource(R.string.vault_passphrase_short, Vault.MIN_PASSPHRASE) else null,
        onChange = onFirst,
    )
    SecretField(
        stringResource(R.string.export_password_repeat),
        second,
        visible = false,
        error = if (second.isNotEmpty() && second != first) stringResource(R.string.vault_passphrase_mismatch) else null,
        onChange = onSecond,
    )
    Text(stringResource(R.string.export_encrypt_hint), style = MaterialTheme.typography.bodySmall)
}

/** Writes the export into [uri], sealed with the password if one is given; false if it failed. */
private fun save(
    context: Context,
    uri: Uri,
    export: DataExport,
    sealing: Pair<ExportEncryption, CharArray>?,
): Boolean =
    runCatching {
        val plain = export.json(Instant.now(), appName(context))
        try {
            // Without a password the file is the plaintext itself, so it is wiped only after writing.
            val bytes = sealing?.let { (encryption, password) -> encryption.seal(plain, password).toByteArray(Charsets.UTF_8) } ?: plain
            checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
        } finally {
            plain.fill(0)
        }
    }.isSuccess

/** "Kladde 0.1.0", as the export's `app`. */
private fun appName(context: Context): String {
    val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
    return listOfNotNull("Kladde", version).joinToString(" ")
}

private const val JSON = "application/json"

/** The sealed file is JSON too, but not the export itself; a neutral type keeps ".kladde". */
private const val BINARY = "application/octet-stream"
