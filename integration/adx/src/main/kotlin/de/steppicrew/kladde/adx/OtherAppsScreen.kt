package de.steppicrew.kladde.adx

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.steppicrew.adx.receiver.AdxConsent
import de.steppicrew.adx.receiver.AdxConsentState
import de.steppicrew.adx.receiver.AdxReceiver

/** An app known to send to Kladde over ADX; listed until it is connected. */
private class KnownApp(
    val packageName: String,
    val name: Int,
    val text: Int,
)

/** Add a new sender here once its Play version speaks ADX (or is about to, released together with Kladde). */
private val KNOWN_APPS =
    listOf(
        KnownApp("de.steppicrew.beercounter", R.string.adx_app_beercounter, R.string.adx_app_beercounter_text),
    )

/**
 * "Andere Apps": the apps connected over ADX, each with "Trennen", then apps that work with Kladde,
 * opened if installed or shown on Google Play. Kladde itself never goes online: Play opens the link.
 */
@Composable
fun OtherAppsScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    var consents by remember { mutableStateOf(AdxReceiver.consents(context).all().sortedBy { it.label }) }
    BackHandler(onBack = onDone)
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.adx_apps_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.adx_apps_text), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.adx_apps_connected), style = MaterialTheme.typography.titleMedium)
        if (consents.isEmpty()) Text(stringResource(R.string.adx_apps_none), style = MaterialTheme.typography.bodyMedium)
        consents.forEach { consent ->
            Connected(consent) {
                AdxReceiver.revoke(consent.packageName)
                consents = AdxReceiver.consents(context).all().sortedBy { it.label }
            }
        }
        val approved = consents.filter { it.state == AdxConsentState.APPROVED }.map { it.packageName }.toSet()
        val suggested = KNOWN_APPS.filter { it.packageName !in approved }
        if (suggested.isNotEmpty()) {
            Text(stringResource(R.string.adx_apps_more), style = MaterialTheme.typography.titleMedium)
            suggested.forEach { Suggested(context, it) }
        }
        TextButton(onClick = onDone) { Text(stringResource(R.string.adx_apps_close)) }
    }
}

@Composable
private fun Connected(
    consent: AdxConsent,
    onRevoke: () -> Unit,
) {
    var asking by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(isolated(consent.label), style = MaterialTheme.typography.bodyLarge)
            if (consent.state == AdxConsentState.REVOKED) {
                Text(stringResource(R.string.adx_apps_revoked), style = MaterialTheme.typography.bodySmall)
            }
        }
        if (consent.state == AdxConsentState.APPROVED) {
            TextButton(onClick = { asking = true }) { Text(stringResource(R.string.adx_apps_revoke)) }
        }
    }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            text = { Text(stringResource(R.string.adx_apps_revoke_question, isolated(consent.label))) },
            confirmButton = {
                TextButton(onClick = {
                    asking = false
                    onRevoke()
                }) { Text(stringResource(R.string.adx_apps_revoke)) }
            },
            dismissButton = { TextButton(onClick = { asking = false }) { Text(stringResource(R.string.adx_apps_cancel)) } },
        )
    }
}

@Composable
private fun Suggested(
    context: Context,
    app: KnownApp,
) {
    val launch = remember(app.packageName) { context.packageManager.getLaunchIntentForPackage(app.packageName) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(app.name), style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(app.text), style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(onClick = { launch?.let(context::startActivity) ?: openPlay(context, app.packageName) }) {
            Text(stringResource(if (launch != null) R.string.adx_apps_open else R.string.adx_apps_play))
        }
    }
}

/** The Play Store app if there is one, else the Play page in a browser. */
private fun openPlay(
    context: Context,
    packageName: String,
) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName")))
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$packageName")))
    }
}

/** An app's own name kept in its own direction inside right-to-left text. */
private fun isolated(text: String): String = "\u2068$text\u2069"
