package de.steppicrew.kladde.diary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.steppicrew.kladde.model.CompletionStatus
import de.steppicrew.kladde.model.DataPoint
import de.steppicrew.kladde.model.DayEntries
import de.steppicrew.kladde.model.DiaryDay
import de.steppicrew.kladde.model.EventGroup
import de.steppicrew.kladde.model.RatingStyle
import de.steppicrew.kladde.model.RoutineCompletion
import de.steppicrew.kladde.model.SubTypeLabel
import de.steppicrew.kladde.model.Tracker
import de.steppicrew.kladde.model.TrackerRole
import de.steppicrew.kladde.model.TrackerType
import de.steppicrew.kladde.model.entriesByDay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** How many days the entries list shows at first, and how many more each "Mehr anzeigen" adds. */
private const val DAYS_SHOWN = 14

/**
 * The entries tab: one card per day, latest first. A card sums up the day page (rating, fields,
 * the start of the text) and lists what else happened by time: entries of other apps, repeats
 * counted, and routines done or skipped. Tapping a card opens that day's page ([onOpenDay]).
 */
@Composable
fun EntriesScreen(
    stores: DiaryStores,
    /** Routines done or skipped on the days from the first to the second date. */
    completions: (LocalDate, LocalDate) -> Flow<List<RoutineCompletion>>,
    /** Routine titles by id. */
    routineTitles: Map<String, String>,
    labels: List<SubTypeLabel>,
    onOpenDay: (LocalDate) -> Unit,
) {
    val today = remember { LocalDate.now() }
    var days by rememberSaveable { mutableIntStateOf(DAYS_SHOWN) }
    val from = today.minusDays(days - 1L)
    val trackers by stores.trackers.observeAll().collectAsStateWithLifecycle(emptyList())
    val fields by stores.trackers.observeDayFields().collectAsStateWithLifecycle(emptyList())
    val entries by remember(from, fields) {
        combine(stores.points.observeBetween(from, today), stores.diary.observeRange(from, today), completions(from, today)) {
            points,
            diary,
            done,
            ->
            entriesByDay(from..today, points, diary, done, fields.map { it.id })
        }
    }.collectAsStateWithLifecycle(null)
    val shown = entries ?: return
    val byId = trackers.associateBy { it.id }
    val names = labels.associate { (it.trackerId to it.key) to it.shownName }
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (shown.isEmpty()) item { Text(stringResource(R.string.diary_entries_empty), Modifier.padding(vertical = 12.dp)) }
        items(shown, key = { it.date.toString() }) { day ->
            DayCard(day, today, byId, names, routineTitles) { onOpenDay(day.date) }
        }
        item {
            TextButton(onClick = { days += DAYS_SHOWN }, Modifier.padding(bottom = 16.dp)) {
                Text(stringResource(R.string.diary_entries_more))
            }
        }
    }
}

@Composable
private fun DayCard(
    day: DayEntries,
    today: LocalDate,
    trackers: Map<String, Tracker>,
    /** Display names of sub-types, by tracker id and sub-type. */
    names: Map<Pair<String, String>, String>,
    routineTitles: Map<String, String>,
    onClick: () -> Unit,
) {
    val mood =
        day.fields
            .firstOrNull { trackers[it.trackerId]?.role == TrackerRole.DAY_RATING }
            ?.value
            ?.toInt()
    // Tinted by the day's mood, like the day page's mood card.
    val colors = CardDefaults.cardColors()
    Card(
        onClick = onClick,
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = moodColor(mood, colors.containerColor)),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Header(day, today, trackers)
            summary(day.fields, trackers).takeIf { it.isNotEmpty() }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            day.diary?.text?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it.trim(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // Entries and routines done in one list by time; skipped routines have no time and go last.
            val timed: List<Pair<Instant, Any>> =
                day.events.map { it.first to it } +
                    day.routines.map { (if (it.status == CompletionStatus.DONE) it.doneAt else Instant.MAX) to it }
            timed.sortedBy { it.first }.forEach { (_, line) ->
                when (line) {
                    is EventGroup -> EventLine(line, trackers[line.trackerId], names)
                    is RoutineCompletion -> RoutineLine(line, routineTitles[line.routineId] ?: "?")
                }
            }
        }
    }
}

/** The date, the day's rating and ✓ for a completed day. */
@Composable
private fun Header(
    day: DayEntries,
    today: LocalDate,
    trackers: Map<String, Tracker>,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val date =
            if (day.date == today) {
                stringResource(R.string.diary_today, day.date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)))
            } else {
                day.date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))
            }
        Text(date, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        val rating = day.fields.firstOrNull { trackers[it.trackerId]?.role == TrackerRole.DAY_RATING }
        rating?.let { Text(valueText(trackers[it.trackerId], it), style = MaterialTheme.typography.titleLarge) }
        if (day.diary?.isCompleted == true) {
            Text("✓", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/**
 * The day page's fields in one line, such as `☀️ 4 – 11 °C · 😴 7:30 🙂 · Kaffee 3`: weather and
 * sleep first, then the user's own fields; the day's rating is in the header.
 */
@Composable
private fun summary(
    fields: List<DataPoint>,
    trackers: Map<String, Tracker>,
): String {
    val byRole = fields.filter { trackers[it.trackerId]?.role != null }.associateBy { trackers.getValue(it.trackerId).role }
    val locale = currentLocale()
    val parts = mutableListOf<String>()
    val low = byRole[TrackerRole.WEATHER_LOW]?.takeIf { it.value != null }
    val high = byRole[TrackerRole.WEATHER_HIGH]?.takeIf { it.value != null }
    val temperature =
        if (low != null && high != null) {
            listOfNotNull(
                "${formatNumber(low.value!!, locale)} – ${formatNumber(high.value!!, locale)}",
                high.unit ?: low.unit,
            ).joinToString(" ")
        } else {
            (low ?: high)?.let { valueText(trackers[it.trackerId], it) }
        }
    listOfNotNull(
        byRole[TrackerRole.WEATHER_SKY]?.subType?.let(::skySymbol),
        temperature,
    ).joinToString(" ").takeIf { it.isNotEmpty() }?.let {
        parts += it
    }
    val sleep =
        listOfNotNull(
            byRole[TrackerRole.SLEEP_DURATION]?.value?.let(::formatHours),
            byRole[TrackerRole.SLEEP_QUALITY]?.let { valueText(trackers[it.trackerId], it) }?.takeIf { it.isNotEmpty() },
        )
    if (sleep.isNotEmpty()) parts += (listOf("😴") + sleep).joinToString(" ")
    fields
        .filter { trackers[it.trackerId]?.role == null }
        .forEach { point ->
            val tracker = trackers[point.trackerId]
            val value = valueText(tracker, point)
            if (value.isEmpty()) return@forEach
            val name = isolated(tracker?.name ?: "?")
            parts +=
                if (tracker?.type == TrackerType.SHORT_TEXT || tracker?.type == TrackerType.BOOLEAN) "$name: $value" else "$name $value"
        }
    return parts.joinToString(" · ")
}

/** One tracker and sub-type of the day: `19:10–22:40  Bier Pils ×3`, or its values when they differ. */
@Composable
private fun EventLine(
    group: EventGroup,
    tracker: Tracker?,
    names: Map<Pair<String, String>, String>,
) {
    val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    val zone = group.points.first().zone
    val span =
        listOf(group.first, group.last).distinct().joinToString("–") { it.atZone(zone).format(time) }
    val sub = group.subType?.takeIf { tracker?.type != TrackerType.CHOICE }?.let { names[group.trackerId to it] ?: it }
    val values = group.points.map { valueText(tracker, it) }.filter { it.isNotEmpty() }
    val count = group.points.size
    val value =
        when {
            values.distinct().size > 1 -> values.joinToString(", ")
            count > 1 -> "×$count"
            tracker?.type == TrackerType.COUNTER -> null
            else -> values.firstOrNull()
        }
    TimedLine(span, listOfNotNull(isolated(tracker?.name ?: "?"), sub?.let(::isolated), value).joinToString(" "))
}

/** A routine done (`✓ 07:10 Sport`) or skipped (greyed). */
@Composable
private fun RoutineLine(
    completion: RoutineCompletion,
    title: String,
) {
    if (completion.status == CompletionStatus.DONE) {
        val time = completion.doneAt.atZone(completion.zone).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
        val description = stringResource(R.string.diary_entries_done, time, title)
        TimedLine(time, "✓ ${isolated(title)}", Modifier.semantics(mergeDescendants = true) { contentDescription = description })
    } else {
        val description = stringResource(R.string.diary_entries_skipped, title)
        TimedLine(
            "",
            "– ${isolated(title)}",
            Modifier.semantics(mergeDescendants = true) { contentDescription = description },
            dimmed = true,
        )
    }
}

@Composable
private fun TimedLine(
    time: String,
    text: String,
    modifier: Modifier = Modifier,
    dimmed: Boolean = false,
) {
    val color = if (dimmed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            time,
            Modifier.weight(TIME_WEIGHT),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

/** The time column's share of a line: room for "19:10–22:40". */
private const val TIME_WEIGHT = 0.35f

@Suppress("MagicNumber")
@Preview
@Composable
private fun DayCardPreview() {
    val zone = ZoneId.of("Europe/Berlin")
    val date = LocalDate.of(2026, 12, 1)
    val at = { hour: Int -> date.atTime(hour, 10).atZone(zone).toInstant() }
    val rating =
        Tracker(
            "r",
            "How was your day?",
            TrackerType.SCALE,
            null,
            Instant.EPOCH,
            role = TrackerRole.DAY_RATING,
            ratingStyle = RatingStyle.FACES,
        )
    val sky = Tracker("s", "Weather", TrackerType.CHOICE, null, Instant.EPOCH, role = TrackerRole.WEATHER_SKY)
    val beer = Tracker("b", "Drinks", TrackerType.COUNTER, null, Instant.EPOCH)
    val day =
        DayEntries(
            date,
            DiaryDay(date, "A long walk by the lake, then pizza with friends.", Instant.EPOCH, completedAt = Instant.EPOCH),
            listOf(
                DataPoint("1", "r", at(21), zone, value = 4.0, day = date),
                DataPoint("2", "s", at(21), zone, subType = "sunny", day = date),
            ),
            listOf(EventGroup("b", "pils", (19..21).map { DataPoint("b$it", "b", at(it), zone, value = 1.0, subType = "pils") })),
            listOf(RoutineCompletion("w", date, CompletionStatus.DONE, at(7), zone)),
        )
    MaterialTheme {
        DayCard(
            day,
            date.plusDays(1),
            listOf(rating, sky, beer).associateBy { it.id },
            mapOf(("b" to "pils") to "Pils"),
            mapOf(
                "w" to "Workout",
            ),
        ) {}
    }
}
