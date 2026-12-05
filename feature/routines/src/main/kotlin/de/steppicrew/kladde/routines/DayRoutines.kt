package de.steppicrew.kladde.routines

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.steppicrew.kladde.data.RoutineExtraRepository
import de.steppicrew.kladde.data.RoutinePauseRepository
import de.steppicrew.kladde.data.RoutineRepository
import de.steppicrew.kladde.model.Occurrence
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * The routines of [date] on the day page: ticked off there like in the routines tab, and a tap opens
 * the same menu (move, cancel, change). Routines answered by the day page itself are left out: completing
 * the page ticks them off. Nothing is shown while there are no routines at all.
 */
@Composable
fun DayRoutines(
    date: LocalDate,
    repository: RoutineRepository,
    pauseRepository: RoutinePauseRepository,
    extraRepository: RoutineExtraRepository,
    /** "Routine ändern" in the menu: the routine's form, a schedule change applying from [from]. */
    onEdit: (routineId: String, from: LocalDate) -> Unit,
) {
    val today = rememberToday()
    val routines by repository.observeAll().collectAsStateWithLifecycle(null)
    val all = routines ?: return
    if (all.isEmpty()) return
    val rules by repository.observeRules().collectAsStateWithLifecycle(emptyList())
    val overrides by repository.observeOverrides().collectAsStateWithLifecycle(emptyList())
    val pauses by pauseRepository.observeAll().collectAsStateWithLifecycle(emptyList())
    val extras by extraRepository.observeAll().collectAsStateWithLifecycle(emptyList())
    val plan = rememberPlan(repository, date..date, all, rules, overrides, pauses, extras)
    val occurrences = remember(plan, date, today) { plan.day(date, today).filter { it.routine.dayPageOffset == null } }
    val scope = rememberCoroutineScope()
    val io = { block: () -> Unit -> scope.launch(Dispatchers.IO) { block() } }
    var menuFor by remember { mutableStateOf<Occurrence?>(null) }
    Column {
        Text(stringResource(R.string.routines_day_title), style = MaterialTheme.typography.titleMedium)
        if (occurrences.isEmpty()) {
            Text(stringResource(R.string.routines_day_free), style = MaterialTheme.typography.bodySmall)
        }
        for (occurrence in occurrences) {
            OccurrenceRow(
                occurrence,
                rowActions(occurrence, today),
                onAction = { tapped, action -> io { repository.act(tapped, action) } },
                onDoneAt = { tapped, time -> io { repository.doneAt(tapped, time) } },
                onOpen = { menuFor = it },
            )
        }
    }
    menuFor?.let { occurrence ->
        val onChange = { onEdit(occurrence.routine.id, occurrence.originalDate) }
        ChangeOccurrence(occurrence, repository, extraRepository, { block -> io(block) }, onChange) { menuFor = null }
    }
}
