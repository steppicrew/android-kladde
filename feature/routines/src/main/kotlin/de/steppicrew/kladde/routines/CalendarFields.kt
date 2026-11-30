package de.steppicrew.kladde.routines

import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/**
 * "Im Kalender zeigen" and the title it has there. Turning it on asks for the calendar permission
 * when it isn't granted; refused, the switch stays off.
 */
@Composable
internal fun CalendarFields(
    draft: RoutineDraft,
    onChange: (RoutineDraft) -> Unit,
) {
    val context = LocalContext.current
    var refused by rememberSaveable { mutableStateOf(false) }
    val ask =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            val granted = result.values.all { it }
            refused = !granted
            if (granted) onChange(draft.copy(inCalendar = true))
        }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SwitchRow(R.string.routines_calendar, R.string.routines_calendar_hint, draft.inCalendar) { on ->
            val allowed = CalendarMirror.PERMISSIONS.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
            if (on && !allowed) {
                ask.launch(CalendarMirror.PERMISSIONS)
            } else {
                refused = false
                onChange(draft.copy(inCalendar = on))
            }
        }
        // Refused just now, or taken back since the switch was turned on.
        val allowed = CalendarMirror.PERMISSIONS.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        if (refused || (draft.inCalendar && !allowed)) {
            Text(
                stringResource(R.string.routines_calendar_refused),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
            TextButton(onClick = { ask.launch(CalendarMirror.PERMISSIONS) }) { Text(stringResource(R.string.routines_calendar_allow)) }
        }
        if (draft.inCalendar) {
            OutlinedTextField(
                value = draft.calendarTitle,
                onValueChange = { onChange(draft.copy(calendarTitle = it)) },
                label = { Text(stringResource(R.string.routines_calendar_title)) },
                placeholder = { Text(draft.title) },
                supportingText = { Text(stringResource(R.string.routines_calendar_title_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
