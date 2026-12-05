package de.steppicrew.kladde.diary

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.steppicrew.kladde.model.DAY_FIELD_TYPES
import de.steppicrew.kladde.model.Ids
import de.steppicrew.kladde.model.RATING_MAX
import de.steppicrew.kladde.model.RATING_MIN
import de.steppicrew.kladde.model.RatingStyle
import de.steppicrew.kladde.model.Tracker
import de.steppicrew.kladde.model.TrackerRole
import de.steppicrew.kladde.model.TrackerType
import java.time.Instant

/**
 * The user's own fields on the day page: add one, rename it, or stop asking for it. A field's
 * type is fixed once it exists, so its values keep their meaning; values are never deleted here.
 */
@Composable
internal fun FieldsScreen(
    fields: List<Tracker>,
    /** The sleep section ([SleepSection]). */
    sleep: @Composable () -> Unit,
    onSave: (Tracker) -> Unit,
    /** The fields' new order on the day page, as tracker ids. */
    onOrder: (List<String>) -> Unit,
    /** Adds the day's weather fields that are missing; null while all of them are on the page. */
    onAddWeather: (() -> Unit)?,
    onBack: () -> Unit,
) {
    // Null: the list; "" a new field; else the id of the field being changed.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val current = editing
    if (current != null) {
        FieldEditor(fields.firstOrNull { it.id == current }, onSave = {
            onSave(it)
            editing = null
        }) { editing = null }
        return
    }
    BackHandler(onBack = onBack)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.diary_fields), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.diary_fields_hint), style = MaterialTheme.typography.bodyMedium)
        FieldList(fields, onOrder) { editing = it }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { editing = "" }) { Text(stringResource(R.string.diary_field_add)) }
            OutlinedButton(onClick = onBack) { Text(stringResource(R.string.diary_back)) }
        }
        if (onAddWeather != null) {
            TextButton(onClick = onAddWeather) { Text(stringResource(R.string.diary_weather_add)) }
            Text(stringResource(R.string.diary_weather_add_hint), style = MaterialTheme.typography.bodySmall)
        }
        HorizontalDivider()
        sleep()
    }
}

/**
 * The fields in their order on the day page: the day's rating on top, then each tile, weather and
 * sleep with their fields under them, moved up or down as a whole.
 */
@Composable
private fun FieldList(
    fields: List<Tracker>,
    onOrder: (List<String>) -> Unit,
    onEdit: (String) -> Unit,
) {
    val rating = fields.firstOrNull { it.role == TrackerRole.DAY_RATING }
    val groups = tileGroups(fields)
    rating?.let {
        FieldRow(it, Modifier.fillMaxWidth()) { onEdit(it.id) }
        HorizontalDivider()
    }
    groups.forEachIndexed { index, group ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val title = groupTitle(group.key)
                if (title != null) Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
                for (field in group.fields) {
                    FieldRow(field, Modifier.fillMaxWidth().padding(start = if (title != null) 16.dp else 0.dp)) { onEdit(field.id) }
                }
            }

            fun move(by: Int) = onOrder(listOfNotNull(rating?.id) + moved(groups, index, by).flatMap { g -> g.fields.map { it.id } })
            IconButton(onClick = { move(-1) }, enabled = index > 0) {
                Icon(painterResource(R.drawable.ic_kladde_move_up), stringResource(R.string.diary_field_up))
            }
            IconButton(onClick = { move(1) }, enabled = index < groups.lastIndex) {
                Icon(painterResource(R.drawable.ic_kladde_move_down), stringResource(R.string.diary_field_down))
            }
        }
        HorizontalDivider()
    }
}

/** [list] with the item at [index] moved [by] places. */
private fun <T> moved(
    list: List<T>,
    index: Int,
    by: Int,
): List<T> = list.toMutableList().apply { add(index + by, removeAt(index)) }

private fun groupTitle(key: String) =
    when (key) {
        Open.WEATHER -> R.string.diary_weather_sky
        Open.SLEEP -> R.string.diary_sleep
        else -> null
    }

/** A field's name and type; a tap opens it. */
@Composable
private fun FieldRow(
    field: Tracker,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Column(modifier.clickable(onClick = onClick).padding(vertical = 12.dp)) {
        Text(field.name, style = MaterialTheme.typography.bodyLarge)
        Text(listOfNotNull(typeName(field.type), field.unit).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FieldEditor(
    field: Tracker?,
    onSave: (Tracker) -> Unit,
    onCancel: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(field?.name.orEmpty()) }
    var type by rememberSaveable { mutableStateOf(field?.type ?: TrackerType.SCALE) }
    var unit by rememberSaveable { mutableStateOf(field?.unit.orEmpty()) }
    var style by rememberSaveable { mutableStateOf(field?.ratingStyle ?: RatingStyle.WEATHER) }
    BackHandler(onBack = onCancel)
    Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(if (field == null) R.string.diary_field_new else R.string.diary_field_change),
            style = MaterialTheme.typography.headlineSmall,
        )
        OutlinedTextField(name, {
            name = it
        }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.diary_field_name)) }, singleLine = true)
        TypeChoice(field, type) { type = it }
        if (type == TrackerType.SCALE) {
            // Only the look changes: the values stay 1 to 5.
            Text(stringResource(R.string.diary_field_look), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (choice in RatingStyle.entries) {
                    val sample = symbols(choice)
                    FilterChip(style == choice, onClick = { style = choice }, label = { Text("${sample.first()} … ${sample.last()}") })
                }
            }
        }
        if (type in WITH_UNIT) {
            OutlinedTextField(unit, {
                unit = it
            }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.diary_field_unit)) }, singleLine = true)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = {
                val base = field ?: Tracker(Ids.newId(), name, type, null, Instant.now(), onDayPage = true)
                val rating = type == TrackerType.SCALE
                onSave(
                    base.copy(
                        name = name.trim(),
                        unit = unit.trim().takeIf { it.isNotEmpty() && type in WITH_UNIT },
                        type = type,
                        scaleMin = RATING_MIN.takeIf { rating },
                        scaleMax = RATING_MAX.takeIf { rating },
                        ratingStyle = style,
                    ),
                )
            }, enabled = name.isNotBlank()) { Text(stringResource(R.string.diary_save)) }
            OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.diary_cancel)) }
        }
        if (field != null) {
            TextButton(onClick = { onSave(field.copy(onDayPage = false)) }) { Text(stringResource(R.string.diary_field_remove)) }
            Text(stringResource(R.string.diary_field_remove_hint), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/**
 * A new field's type, any of them; an existing one keeps its type, except that a number and a
 * count both keep one number a day, so either can become the other.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TypeChoice(
    field: Tracker?,
    type: TrackerType,
    onPick: (TrackerType) -> Unit,
) {
    val choices =
        when {
            field == null -> DAY_FIELD_TYPES
            field.type in WITH_UNIT -> WITH_UNIT
            else -> emptyList()
        }
    if (choices.isEmpty()) {
        Text(typeName(type), style = MaterialTheme.typography.bodyMedium)
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (choice in choices) FilterChip(type == choice, onClick = { onPick(choice) }, label = { Text(typeName(choice)) })
    }
}

/** The types that carry a unit: a number, a count. */
internal val WITH_UNIT = listOf(TrackerType.NUMBER, TrackerType.COUNTER)

@Composable
private fun typeName(type: TrackerType): String =
    stringResource(
        when (type) {
            TrackerType.SCALE -> R.string.diary_type_rating
            TrackerType.BOOLEAN -> R.string.diary_type_yes_no
            TrackerType.SHORT_TEXT -> R.string.diary_type_text
            TrackerType.CHOICE -> R.string.diary_type_sky
            TrackerType.COUNTER -> R.string.diary_type_count
            else -> R.string.diary_type_number
        },
    )
