package de.steppicrew.kladde.diary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.steppicrew.kladde.model.DataPoint
import de.steppicrew.kladde.model.DiaryDay
import de.steppicrew.kladde.model.Ids
import de.steppicrew.kladde.model.RATING_MAX
import de.steppicrew.kladde.model.RATING_MIN
import de.steppicrew.kladde.model.Tracker
import de.steppicrew.kladde.model.TrackerRole
import de.steppicrew.kladde.model.TrackerType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * The day page: how the day was (weather and text) and the user's own fields, for today or any
 * day before. Everything is saved as it is changed.
 */
@Composable
fun DayScreen(stores: DiaryStores) {
    val today = rememberToday()
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val date = picked?.let(LocalDate::parse) ?: today
    var managing by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val io = { block: () -> Unit -> scope.launch(Dispatchers.IO) { block() } }
    val ratingName = stringResource(R.string.diary_rating_field)
    LaunchedEffect(Unit) {
        io {
            stores.trackers.ensureRole(TrackerRole.DAY_RATING) {
                Tracker(
                    Ids.newId(),
                    ratingName,
                    TrackerType.SCALE,
                    null,
                    Instant.now(),
                    scaleMin = RATING_MIN,
                    scaleMax = RATING_MAX,
                    onDayPage = true,
                )
            }
        }
    }
    val fields by stores.trackers.observeDayFields().collectAsStateWithLifecycle(emptyList())
    if (managing) {
        FieldsScreen(fields.filter { it.role == null }, onSave = { tracker -> io { stores.trackers.save(tracker) } }) { managing = false }
        return
    }
    val values by remember(date) { stores.points.observeDay(date) }.collectAsStateWithLifecycle(emptyList())
    val text by remember(date) { stores.diary.observe(date) }.collectAsStateWithLifecycle(null)
    val byTracker = values.associateBy { it.trackerId }
    val set = {
        tracker: Tracker,
        value: FieldValue?,
        ->
        io { stores.points.setDayValue(dayPoint(tracker, date, value), clear = value == null) }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        DayBar(date, today) { picked = it.takeIf { day -> day != today }?.toString() }
        val rating = fields.firstOrNull { it.role == TrackerRole.DAY_RATING }
        if (rating != null) DayField(rating, byTracker[rating.id], date.toString()) { set(rating, it) }
        TypedField(
            "$date/text",
            text?.text.orEmpty(),
            KeyboardType.Text,
            unit = null,
            label = stringResource(R.string.diary_text),
            singleLine = false,
        ) { typed -> io { stores.diary.save(DiaryDay(date, typed, Instant.now())) } }
        for (field in fields.filter { it.role == null }) {
            DayField(field, byTracker[field.id], date.toString()) { set(field, it) }
        }
        if (fields.none { it.role == null }) Text(stringResource(R.string.diary_no_fields), style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = { managing = true }) { Text(stringResource(R.string.diary_manage_fields)) }
    }
}

/** The value [value] of [tracker] on [date], set now; its id is only used for a new one. */
private fun dayPoint(
    tracker: Tracker,
    date: LocalDate,
    value: FieldValue?,
) = DataPoint(
    id = Ids.newId(),
    trackerId = tracker.id,
    at = Instant.now(),
    zone = ZoneId.systemDefault(),
    value = (value as? FieldValue.Number)?.value,
    unit = tracker.unit.takeIf { tracker.type == TrackerType.NUMBER },
    note = (value as? FieldValue.Text)?.text,
    day = date,
)

/** "<  Heute, 1. Dez. 2026  >": no step past today. */
@Composable
private fun DayBar(
    date: LocalDate,
    today: LocalDate,
    onPick: (LocalDate) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onPick(date.minusDays(1)) }) {
            Icon(painterResource(R.drawable.ic_kladde_day_left), stringResource(R.string.diary_day_before))
        }
        val shown = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
        Text(
            if (date == today) stringResource(R.string.diary_today, shown) else shown,
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        IconButton(onClick = { onPick(date.plusDays(1)) }, enabled = date < today) {
            Icon(painterResource(R.drawable.ic_kladde_day_right), stringResource(R.string.diary_day_after))
        }
    }
}

@Composable
private fun rememberToday(): LocalDate {
    val today by produceState(LocalDate.now()) {
        while (true) {
            delay(MINUTE_MS)
            value = LocalDate.now()
        }
    }
    return today
}

private const val MINUTE_MS = 60_000L
