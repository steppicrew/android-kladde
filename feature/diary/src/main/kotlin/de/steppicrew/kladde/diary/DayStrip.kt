package de.steppicrew.kladde.diary

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.steppicrew.kladde.model.DayState
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle

/**
 * The last weeks, newest on the right: completed (✓), started (●) or nothing yet (○), so the days
 * still to fill in stand out. Tapping a day opens it.
 */
@Composable
internal fun DayStrip(
    today: LocalDate,
    selected: LocalDate,
    states: Map<LocalDate, DayState>,
    onPick: (LocalDate) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val days = generateSequence(today) { it.minusDays(1) }.take(STRIP_DAYS).toList()
    LazyRow(reverseLayout = true) {
        items(days, key = { it.toString() }) { day ->
            val state = states[day] ?: DayState.EMPTY
            val stateName =
                stringResource(
                    when (state) {
                        DayState.COMPLETED -> R.string.diary_state_completed
                        DayState.STARTED -> R.string.diary_state_started
                        DayState.EMPTY -> R.string.diary_state_empty
                    },
                )
            val description = "${day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))}: $stateName"
            Column(
                Modifier
                    .width(44.dp)
                    .background(
                        if (day ==
                            selected
                        ) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            Color.Transparent
                        },
                        RoundedCornerShape(8.dp),
                    ).clickable { onPick(day) }
                    .semantics(mergeDescendants = true) { contentDescription = description }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(day.dayOfWeek.getDisplayName(TextStyle.SHORT, locale), style = MaterialTheme.typography.labelSmall)
                Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.bodyMedium)
                Text(
                    when (state) {
                        DayState.COMPLETED -> "✓"
                        DayState.STARTED -> "●"
                        DayState.EMPTY -> "○"
                    },
                    color =
                        if (state ==
                            DayState.COMPLETED
                        ) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** Days the strip shows, today included. */
internal const val STRIP_DAYS = 28
