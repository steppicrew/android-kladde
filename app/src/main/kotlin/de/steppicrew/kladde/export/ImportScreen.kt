package de.steppicrew.kladde.export

import android.content.Context
import android.net.Uri
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import de.steppicrew.kladde.R
import de.steppicrew.kladde.crypto.ExportEncryption
import de.steppicrew.kladde.crypto.ExportOpen
import de.steppicrew.kladde.crypto.Sodium
import de.steppicrew.kladde.data.DataImport
import de.steppicrew.kladde.data.ImportCheck
import de.steppicrew.kladde.data.ImportSummary
import de.steppicrew.kladde.vault.Screen
import de.steppicrew.kladde.vault.SecretField
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "Daten importieren": reads an export file the user picks (Storage Access Framework) and adds what
 * Kladde doesn't have yet ([DataImport], docs/export.md). A locked file asks for its password; the
 * user sees what the file holds before anything is added. The plaintext stays in memory only.
 */
@Composable
fun ImportScreen(
    import: DataImport,
    sodium: Sodium,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val flow = remember { ImportFlow(context, import, sodium, scope) }
    var password by remember { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(flow::picked) }
    BackHandler(onBack = onDone)
    Screen(stringResource(R.string.import_title), stringResource(R.string.import_text)) {
        OutlinedButton(onClick = { pick.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth(), enabled = !flow.busy) {
            Text(stringResource(R.string.import_pick))
        }
        val found = flow.summary
        when {
            found != null -> {
                Text(foundText(context, found), style = MaterialTheme.typography.bodyLarge)
                Action(R.string.import_do, flow.busy) { flow.merge(onDone) }
            }
            flow.sealed != null -> {
                Text(stringResource(R.string.import_password_text), style = MaterialTheme.typography.bodyMedium)
                SecretField(stringResource(R.string.export_password), password, visible = false, error = null) { password = it }
                Action(R.string.import_open, flow.busy || password.isEmpty()) { flow.unlock(password.toCharArray()) }
            }
        }
        flow.problem?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
        TextButton(onClick = onDone) { Text(stringResource(R.string.health_close)) }
    }
}

@Composable
private fun Action(
    label: Int,
    disabled: Boolean,
    onClick: () -> Unit,
) {
    Button(onClick, Modifier.fillMaxWidth(), enabled = !disabled) { Text(stringResource(label)) }
}

/** The steps of an import: file picked, unlocked if needed, previewed, merged. */
private class ImportFlow(
    private val context: Context,
    private val import: DataImport,
    private val sodium: Sodium,
    private val scope: CoroutineScope,
) {
    /** The picked file's text while it waits for its password. */
    var sealed by mutableStateOf<String?>(null)
        private set
    var summary by mutableStateOf<ImportSummary?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var problem by mutableStateOf<Int?>(null)
        private set
    private var plain: ByteArray? = null

    fun picked(uri: Uri) =
        work {
            sealed = null
            summary = null
            plain = null
            val bytes = read(context, uri)
            val text = bytes?.toString(Charsets.UTF_8).orEmpty()
            when {
                bytes == null -> problem = R.string.import_failed
                ExportEncryption.isSealed(text) -> sealed = text
                else -> preview(bytes)
            }
        }

    fun unlock(password: CharArray) =
        work {
            val opened = ExportEncryption(sodium).open(sealed.orEmpty(), password)
            password.fill(' ')
            when (opened) {
                is ExportOpen.Opened -> preview(opened.plain)
                ExportOpen.WrongPassword -> problem = R.string.import_wrong_password
                ExportOpen.NotAnExport -> problem = R.string.import_not_export
                ExportOpen.OutOfMemory -> problem = R.string.import_out_of_memory
            }
        }

    fun merge(onDone: () -> Unit) =
        work {
            val result = plain?.let(import::merge)
            if (result is ImportCheck.Merged) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, context.getString(R.string.import_done, result.added, result.kept), Toast.LENGTH_LONG).show()
                    onDone()
                }
            } else {
                problem = result?.let(::problemText) ?: R.string.import_failed
            }
        }

    private fun preview(bytes: ByteArray) =
        when (val result = import.preview(bytes)) {
            is ImportCheck.Ready -> {
                plain = bytes
                summary = result.summary
                sealed = null
            }
            else -> problem = problemText(result)
        }

    /** Runs [block] off the main thread, with the screen showing it is busy. */
    private fun work(block: suspend () -> Unit) {
        busy = true
        problem = null
        scope.launch {
            withContext(Dispatchers.IO) { block() }
            busy = false
        }
    }
}

private fun problemText(result: ImportCheck): Int =
    when (result) {
        ImportCheck.TooNew -> R.string.import_too_new
        ImportCheck.Damaged -> R.string.import_damaged
        else -> R.string.import_not_export
    }

/** "Exported on 2 Dec 2026, 18:39 · Entries: 16 · Diary days: 2 · Routines: 6". */
private fun foundText(
    context: Context,
    summary: ImportSummary,
): String {
    val flags = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME
    val date = DateUtils.formatDateTime(context, summary.exportedAt.toEpochMilli(), flags)
    return context.getString(R.string.import_found, date, summary.entries, summary.days, summary.routines)
}

/** The file's bytes, or null if it can't be read; an export is small (well under a megabyte a year). */
private fun read(
    context: Context,
    uri: Uri,
): ByteArray? = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
