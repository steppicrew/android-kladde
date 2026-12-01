package de.steppicrew.kladde.routines

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import de.steppicrew.kladde.model.Recurrence
import de.steppicrew.kladde.model.Routine
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Every routine once, by name, with the schedule in effect on [today] (or its first one, if it
 * starts later) and what is switched on for it; tapping one opens its form.
 */
@Composable
internal fun AllRoutines(
    routines: List<Routine>,
    today: LocalDate,
    onOpen: (String) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize()) {
        Text(
            stringResource(R.string.routines_all),
            Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp),
            style = MaterialTheme.typography.headlineSmall,
        )
        if (routines.isEmpty()) Text(stringResource(R.string.routines_empty), Modifier.padding(24.dp))
        LazyColumn(Modifier.weight(1f).padding(horizontal = 24.dp)) {
            items(routines.sortedBy { it.title.lowercase() }, key = { it.id }) { routine ->
                Column(Modifier.fillMaxWidth().clickable { onOpen(routine.id) }.padding(vertical = 12.dp)) {
                    Text(routine.title, style = MaterialTheme.typography.bodyLarge)
                    Text(routineSummary(routine, today), style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider()
            }
        }
        Column(Modifier.padding(horizontal = 24.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onBack) { Text(stringResource(R.string.routines_back)) }
        }
    }
}

/** "Mo, Mi · 18:30 · Erinnerung · Kalender · Arbeit" */
@Composable
private fun routineSummary(
    routine: Routine,
    today: LocalDate,
): String {
    val schedule = routine.schedules.lastOrNull { !it.validFrom.isAfter(today) } ?: routine.schedules.first()
    val card = ScheduleDraft.of(schedule)
    return listOfNotNull(
        repeatText(card),
        schedule.time?.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)),
        stringResource(R.string.routines_all_reminder).takeIf { routine.remindBefore != null && schedule.time != null },
        stringResource(R.string.routines_all_calendar).takeIf { routine.inCalendar },
        routine.groups
            .sorted()
            .joinToString(", ")
            .ifEmpty { null },
    ).joinToString(" · ")
}

@Suppress("MagicNumber") // Sample data.
@Preview
@Composable
private fun AllRoutinesPreview() {
    val day = LocalDate.of(2026, 12, 1)
    MaterialTheme {
        AllRoutines(
            listOf(
                Routine("a", "Rückengymnastik", Recurrence.Daily, day, LocalTime.of(18, 30), true, Instant.EPOCH, inCalendar = true),
                Routine("b", "Aufgaben", Recurrence.Daily, day, null, true, Instant.EPOCH, groups = setOf("Arbeit")),
            ),
            day,
            onOpen = {},
        ) {}
    }
}
