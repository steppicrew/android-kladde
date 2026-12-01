package de.steppicrew.kladde

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/**
 * What Health Connect shows when the user asks why Kladde wants to read sleep: the privacy
 * policy's Health Connect part. Static text only, so it needs no unlocked vault.
 */
class HealthPermissionsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize().safeDrawingPadding()) {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(stringResource(R.string.privacy_health_title), style = MaterialTheme.typography.headlineSmall)
                        Text(stringResource(R.string.privacy_health_body), style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(R.string.privacy_no_network_body), style = MaterialTheme.typography.bodyMedium)
                        Text(stringResource(R.string.health_policy_link), style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = ::finish) { Text(stringResource(R.string.health_close)) }
                    }
                }
            }
        }
    }
}
