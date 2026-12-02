package de.steppicrew.kladde.diary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.steppicrew.kladde.model.DataPoint
import de.steppicrew.kladde.model.RatingStyle
import de.steppicrew.kladde.model.Tracker
import de.steppicrew.kladde.model.TrackerRole
import de.steppicrew.kladde.model.TrackerType
import de.steppicrew.kladde.model.WEATHER_SKIES
import kotlinx.coroutines.delay

/** One field of the day page, by its type; [onChange] gets null when the value is taken away. */
@Composable
internal fun DayField(
    tracker: Tracker,
    point: DataPoint?,
    /** Tells the days apart, so typed text never carries over to another day. */
    dayKey: String,
    /** A line under the field, such as how a sleep rating came about. */
    note: String? = null,
    onChange: (FieldValue?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(isolated(tracker.name), style = MaterialTheme.typography.titleSmall)
        when (tracker.type) {
            TrackerType.SCALE ->
                Rating(
                    tracker.ratingStyle,
                    point?.value?.toInt(),
                ) { onChange(it?.let { FieldValue.Number(it.toDouble()) }) }
            TrackerType.CHOICE -> Sky(point?.subType) { onChange(it?.let(FieldValue::Choice)) }
            TrackerType.BOOLEAN -> YesNo(point?.value?.let { it == 1.0 }) { onChange(it?.let { FieldValue.Number(if (it) 1.0 else 0.0) }) }
            TrackerType.SHORT_TEXT ->
                TypedField("$dayKey/${tracker.id}", point?.note.orEmpty(), KeyboardType.Text, null) { text ->
                    onChange(text.takeIf { it.isNotBlank() }?.let { FieldValue.Text(it.trim()) })
                }
            else -> NumberField(tracker, point, dayKey, onChange)
        }
        sourceText(point)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** A number with its unit; sleep as h:mm ("7:30"), which also takes plain hours ("7,5"). */
@Composable
private fun NumberField(
    tracker: Tracker,
    point: DataPoint?,
    dayKey: String,
    onChange: (FieldValue?) -> Unit,
) {
    val hours = tracker.role == TrackerRole.SLEEP_DURATION
    val locale = currentLocale()
    TypedField(
        "$dayKey/${tracker.id}",
        point?.value?.let { if (hours) formatHours(it) else formatNumber(it, locale) }.orEmpty(),
        // A colon is on no number pad.
        if (hours) KeyboardType.Text else KeyboardType.Decimal,
        tracker.unit,
        placeholder = HOURS_EXAMPLE.takeIf { hours },
    ) { text ->
        onChange((if (hours) parseHours(text) else parseNumber(text))?.let { FieldValue.Number(it) })
    }
}

private const val HOURS_EXAMPLE = "7:30"

/** A rating of 1 to 5 in [style], worst first; tapping the chosen one again takes it away. */
@Composable
internal fun Rating(
    style: RatingStyle,
    rating: Int?,
    onChange: (Int?) -> Unit,
) {
    val names =
        stringArrayResource(
            when (style) {
                RatingStyle.NUMBERS -> R.array.diary_numbers
                RatingStyle.WEATHER -> R.array.diary_weather
                RatingStyle.FACES -> R.array.diary_faces
                RatingStyle.SLEEP -> R.array.diary_sleepy
            },
        )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        symbols(style).forEachIndexed { i, sky ->
            val value = i + 1
            FilterChip(
                selected = rating == value,
                onClick = { onChange(if (rating == value) null else value) },
                label = { Text(sky, style = MaterialTheme.typography.headlineSmall) },
                modifier = Modifier.semantics { contentDescription = names[i] },
            )
        }
    }
}

/** The kinds of sky; tapping the chosen one again takes it away. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Sky(
    code: String?,
    onChange: (String?) -> Unit,
) {
    val names = stringArrayResource(R.array.diary_sky)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WEATHER_SKIES.forEachIndexed { i, sky ->
            FilterChip(
                selected = code == sky,
                onClick = { onChange(if (code == sky) null else sky) },
                label = { Text(SKY_SYMBOLS[i], style = MaterialTheme.typography.headlineSmall) },
                modifier = Modifier.semantics { contentDescription = names[i] },
            )
        }
    }
}

@Composable
private fun YesNo(
    value: Boolean?,
    onChange: (Boolean?) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(value == true, onClick = {
            onChange(
                if (value ==
                    true
                ) {
                    null
                } else {
                    true
                },
            )
        }, label = { Text(stringResource(R.string.diary_yes)) })
        FilterChip(value == false, onClick = {
            onChange(
                if (value ==
                    false
                ) {
                    null
                } else {
                    false
                },
            )
        }, label = { Text(stringResource(R.string.diary_no)) })
    }
}

/**
 * A text or number field that saves a moment after typing stops. Until something is typed it
 * shows [stored]; what is typed stays per [key] (day and field).
 */
@Composable
internal fun TypedField(
    key: String,
    stored: String,
    keyboard: KeyboardType,
    unit: String?,
    label: String? = null,
    singleLine: Boolean = true,
    placeholder: String? = null,
    onSave: (String) -> Unit,
) {
    var typed by rememberSaveable(key) { mutableStateOf<String?>(null) }
    LaunchedEffect(key, typed) {
        val text = typed ?: return@LaunchedEffect
        delay(SAVE_AFTER_MS)
        onSave(text)
    }
    OutlinedTextField(
        value = typed ?: stored,
        onValueChange = { typed = it },
        modifier = Modifier.fillMaxWidth(),
        label = label?.let { { Text(it) } },
        placeholder = placeholder?.let { { Text(it) } },
        suffix = unit?.let { { Text(it) } },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 3,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
    )
}

private const val SAVE_AFTER_MS = 600L

/**
 * Wraps a name the user typed in Unicode direction isolates: it keeps its own direction (an English
 * "How was your day?" in an Arabic layout ends with its "?"), and the line keeps the layout's alignment.
 */
internal fun isolated(text: String): String = "\u2068$text\u2069"
