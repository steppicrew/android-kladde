package de.steppicrew.kladde.diary

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.steppicrew.kladde.model.DataPoint
import de.steppicrew.kladde.model.Ids
import de.steppicrew.kladde.model.RATING_MAX
import de.steppicrew.kladde.model.RATING_MIN
import de.steppicrew.kladde.model.RatingStyle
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
fun DayScreen(
    stores: DiaryStores,
    /** A day asked for from outside (a reminder, the shortcut); [onRequestHandled] once it is shown. */
    requested: LocalDate? = null,
    onRequestHandled: () -> Unit = {},
    /** The day's routines (feature/routines), shown under the date; on a future day the only content. */
    routines: @Composable (LocalDate) -> Unit = {},
    /** "Felder verwalten" (in the menu), offered while the page has no fields of the user's own. */
    onManageFields: () -> Unit = {},
) {
    val today = rememberToday()
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(requested) {
        if (requested != null) {
            picked = requested.takeIf { it != today }?.toString()
            onRequestHandled()
        }
    }
    val date = picked?.let(LocalDate::parse) ?: today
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
                    ratingStyle = RatingStyle.FACES,
                )
            }
        }
    }
    // Null until loaded, so the "no fields yet" hint doesn't flash up on opening.
    val fields by stores.trackers.observeDayFields().collectAsStateWithLifecycle(null)
    DayContent(stores, date, today, fields, routines, onManageFields) { day ->
        picked = day.takeIf { it != today }?.toString()
    }
}

/** The page of [date]: the strip, the day's weather and text, the user's fields and completing it. */
@Composable
private fun DayContent(
    stores: DiaryStores,
    date: LocalDate,
    today: LocalDate,
    loaded: List<Tracker>?,
    routines: @Composable (LocalDate) -> Unit,
    onManageFields: () -> Unit,
    onPick: (LocalDate) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val io = { block: () -> Unit -> scope.launch(Dispatchers.IO) { block() } }
    val values by remember(date) { stores.points.observeDay(date) }.collectAsStateWithLifecycle(emptyList())
    val text by remember(date) { stores.diary.observe(date) }.collectAsStateWithLifecycle(null)
    val byTracker = values.associateBy { it.trackerId }
    val fields = loaded.orEmpty()
    val sleep = SleepImport(stores.sleep, stores.points, date, fields)
    val set = { tracker: Tracker, value: FieldValue? -> io { stores.points.setDayValue(dayPoint(tracker, date, value), value == null) } }
    // One thing open at a time; opening another, or tapping beside it, closes it.
    var open by rememberSaveable(date) { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    val close = {
        focus.clearFocus()
        open = null
    }
    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = close)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DayHead(stores, today, date, fields, onPick)
        routines(date)
        // A day still to come has only its plan: nothing to rate or write yet.
        if (date > today) return@Column
        val rating = fields.firstOrNull { it.role == TrackerRole.DAY_RATING }
        MoodCard(rating, rating?.let { byTracker[it.id] }, open, { open = it }, { value -> rating?.let { set(it, value) } }) {
            val stored = text?.text.orEmpty()
            if (open == Open.TEXT) {
                DayText(date, stored, onDone = close) { typed -> io { stores.diary.saveText(date, typed, Instant.now()) } }
            } else {
                TextQuote(stored) { open = Open.TEXT }
            }
        }
        FieldTiles(
            loaded?.let(::tileGroups),
            byTracker,
            date.toString(),
            open,
            { tracker -> sleep?.takeIf { tracker.role == TrackerRole.SLEEP_QUALITY }?.let { ratingText(it.rating) } },
            onManageFields,
            { tracker, value -> set(tracker, value) },
            { key ->
                focus.clearFocus()
                open = key
            },
            close,
        )
        Completion(text?.isCompleted == true) { completed ->
            scope.launch(Dispatchers.IO) {
                stores.diary.setCompleted(date, completed, Instant.now())
                if (completed) stores.onCompleted(date)
            }
        }
    }
}

/** The fields as tiles, and under them the inputs of the open one; a hint while there are none. */
@Composable
private fun FieldTiles(
    /** Null while the fields are still loading: nothing shown yet. */
    groups: List<TileGroup>?,
    values: Map<String, DataPoint>,
    dayKey: String,
    open: String?,
    note: @Composable (Tracker) -> String?,
    onManage: () -> Unit,
    onChange: (Tracker, FieldValue?) -> Unit,
    onOpen: (String?) -> Unit,
    onClose: () -> Unit,
) {
    if (groups == null) return
    if (groups.isEmpty()) {
        Text(stringResource(R.string.diary_no_fields), style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = onManage) { Text(stringResource(R.string.diary_manage_fields)) }
        return
    }
    Tiles(groups, values, open, onOpen, onChange)
    groups.firstOrNull { it.key == open }?.let { TilePanel(it, values, dayKey, note, onChange, onClose) }
}

/** Writing the day's text: the field, focused; leaving it or "Fertig" saves and closes. */
@Composable
private fun DayText(
    date: LocalDate,
    stored: String,
    onDone: () -> Unit,
    onSave: (String) -> Unit,
) {
    Column(Modifier.shownWhenOpened(date)) {
        TypedField(
            "$date/text",
            stored,
            KeyboardType.Text,
            unit = null,
            label = stringResource(R.string.diary_text),
            singleLine = false,
            onDone = onDone,
            onSave = onSave,
        )
        TextButton(onClick = onDone, Modifier.align(Alignment.End)) { Text(stringResource(R.string.diary_done)) }
    }
}

/** Above the day: the strip (states and moods of the days around) and the date with its arrows. */
@Composable
private fun DayHead(
    stores: DiaryStores,
    today: LocalDate,
    date: LocalDate,
    fields: List<Tracker>,
    onPick: (LocalDate) -> Unit,
) {
    val states by remember(today) {
        stores.diary.observeStates(today.minusDays(STRIP_DAYS.toLong()), today)
    }.collectAsStateWithLifecycle(emptyMap())
    val moods = rememberMoods(stores, today, fields.firstOrNull { it.role == TrackerRole.DAY_RATING }?.id)
    DayStrip(today, date, states, moods, onPick)
    DayBar(date, today, onPick)
}

/** "Tag abschließen", or that it is done with a way to open it again. */
@Composable
private fun Completion(
    completed: Boolean,
    onChange: (Boolean) -> Unit,
) {
    if (completed) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.diary_completed), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            TextButton(onClick = { onChange(false) }) { Text(stringResource(R.string.diary_reopen)) }
        }
    } else {
        Button(onClick = { onChange(true) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.diary_complete)) }
        Text(stringResource(R.string.diary_complete_hint), style = MaterialTheme.typography.bodySmall)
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
    unit = tracker.unit.takeIf { tracker.type in WITH_UNIT },
    note = (value as? FieldValue.Text)?.text,
    subType = (value as? FieldValue.Choice)?.option,
    day = date,
)

/** "<  Heute, 1. Dez. 2026  >"; on another day "Heute" beside the date goes back to today. */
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
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            val shown = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
            Text(
                if (date == today) stringResource(R.string.diary_today, shown) else shown,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            if (date != today) {
                // A real button, apart from the date, so it doesn't read as part of it.
                FilledTonalButton(
                    onClick = { onPick(today) },
                    Modifier.padding(start = 12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                ) { Text(stringResource(R.string.diary_go_today)) }
            }
        }
        IconButton(onClick = { onPick(date.plusDays(1)) }) {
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
