package de.steppicrew.kladde.diary

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.steppicrew.kladde.model.DataPoint
import de.steppicrew.kladde.model.Tracker

/**
 * A count on the day page ("Kaffee"): − and + right on the tile, nothing to open. It never goes
 * below 0; a day without a value shows a faint 0. The unit is shown beside the name.
 */
@Composable
internal fun CountTile(
    tracker: Tracker,
    point: DataPoint?,
    modifier: Modifier,
    onChange: (FieldValue) -> Unit,
) {
    val count = point?.value ?: 0.0
    // The unit goes beside the name: between − and + there is room for the number only.
    val shown = point?.value?.let { formatNumber(it, currentLocale()) }
    val unit = point?.unit ?: tracker.unit
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(12.dp)) {
            Text(
                listOfNotNull(isolated(tracker.name), unit?.let(::isolated)).joinToString(" · "),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(onClick = { onChange(FieldValue.Number((count - 1).coerceAtLeast(0.0))) }, enabled = count > 0) {
                    Icon(painterResource(R.drawable.ic_kladde_count_less), stringResource(R.string.diary_count_less, tracker.name))
                }
                Text(
                    shown ?: "0",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                    color = if (shown == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                FilledTonalIconButton(onClick = { onChange(FieldValue.Number(count + 1)) }) {
                    Icon(painterResource(R.drawable.ic_kladde_count_more), stringResource(R.string.diary_count_more, tracker.name))
                }
            }
        }
    }
}
