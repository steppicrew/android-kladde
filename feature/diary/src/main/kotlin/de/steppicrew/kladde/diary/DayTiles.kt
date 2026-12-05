package de.steppicrew.kladde.diary

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.steppicrew.kladde.model.DataPoint
import de.steppicrew.kladde.model.RatingStyle
import de.steppicrew.kladde.model.SLEEP_ROLES
import de.steppicrew.kladde.model.Tracker
import de.steppicrew.kladde.model.TrackerRole
import de.steppicrew.kladde.model.TrackerType
import de.steppicrew.kladde.model.WEATHER_ROLES

/** What is open on the day page: the rating, the text, or one tile; null when nothing is. */
internal object Open {
    const val MOOD = "mood"
    const val TEXT = "text"
    const val WEATHER = "weather"
    const val SLEEP = "sleep"
}

/**
 * Fields shown as one tile and opened together: the weather (sky, lowest, highest), sleep (length,
 * quality), and every other field on its own. [key] is what [Open] holds while it is open.
 */
internal class TileGroup(
    val key: String,
    val fields: List<Tracker>,
)

/** The day's fields as tiles in the user's order, weather and sleep each as one. */
internal fun tileGroups(fields: List<Tracker>): List<TileGroup> {
    // In the fields' order, a group where its first field is; inside it, in the roles' order.
    val groups = LinkedHashMap<String, MutableList<Tracker>>()
    for (field in fields.filter { it.role != TrackerRole.DAY_RATING }) {
        val key =
            when (field.role) {
                in WEATHER_ROLES -> Open.WEATHER
                in SLEEP_ROLES -> Open.SLEEP
                else -> field.id
            }
        groups.getOrPut(key) { mutableListOf() } += field
    }
    return groups.map { (key, members) -> TileGroup(key, members.sortedBy { GROUPED_ROLES.indexOf(it.role) }) }
}

private val GROUPED_ROLES = WEATHER_ROLES + SLEEP_ROLES

/**
 * The top of the day: how it was as a large face on a card tinted by the mood, and the day's text
 * under it. Empty, the five faces are offered right away; chosen, a tap on the face opens them again.
 */
@Composable
internal fun MoodCard(
    rating: Tracker?,
    point: DataPoint?,
    open: String?,
    onOpen: (String?) -> Unit,
    onRate: (FieldValue?) -> Unit,
    text: @Composable () -> Unit,
) {
    val value = point?.value?.toInt()
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = moodColor(value)),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (rating != null) {
                val style = rating.ratingStyle
                if (value == null || open == Open.MOOD) {
                    Text(isolated(rating.name), style = MaterialTheme.typography.titleMedium)
                    Rating(style, value) { picked ->
                        // Tapping the chosen face again keeps it; "Entfernen" takes it away.
                        if (picked != null) onRate(FieldValue.Number(picked.toDouble()))
                        onOpen(null)
                    }
                    if (value != null) {
                        TextButton(onClick = {
                            onRate(null)
                            onOpen(null)
                        }) { Text(stringResource(R.string.diary_clear)) }
                    }
                } else {
                    Row(Modifier.clickable { onOpen(Open.MOOD) }, verticalAlignment = Alignment.CenterVertically) {
                        Text(symbols(style).getOrElse(value - 1) { "?" }, fontSize = HERO_EMOJI)
                        Column(Modifier.padding(start = 16.dp)) {
                            Text(isolated(rating.name), style = MaterialTheme.typography.labelLarge)
                            Text(ratingWord(style, value), style = MaterialTheme.typography.headlineSmall)
                        }
                    }
                }
            }
            text()
        }
    }
}

/** The word of a rating, "zufrieden" from "4 von 5: zufrieden". */
@Composable
private fun ratingWord(
    style: RatingStyle,
    value: Int,
): String {
    val names =
        stringArrayResource(
            when (style) {
                RatingStyle.NUMBERS -> R.array.diary_numbers
                RatingStyle.WEATHER -> R.array.diary_weather
                RatingStyle.FACES -> R.array.diary_faces
                RatingStyle.SLEEP -> R.array.diary_sleepy
            },
        )
    return names.getOrNull(value - 1)?.substringAfter(": ").orEmpty()
}

/** A soft tint by mood over the card colour: grey-blue for a bad day, warm yellow for a good one. */
@Composable
internal fun moodColor(
    value: Int?,
    base: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    alpha: Float = MOOD_ALPHA,
): Color {
    val tint = MOOD_TINTS.getOrNull((value ?: 0) - 1) ?: return base
    return tint.copy(alpha = alpha).compositeOver(base)
}

private val MOOD_TINTS =
    listOf(Color(0xFF78909C), Color(0xFF7986CB), Color(0xFFB0BEC5), Color(0xFFFFD54F), Color(0xFFFFB300))
private const val MOOD_ALPHA = 0.35f
private val HERO_EMOJI = 56.sp

/** The day's text as a quote on the mood card; a tap opens it, empty a prompt to write. */
@Composable
internal fun TextQuote(
    stored: String,
    onWrite: () -> Unit,
) {
    val empty = stored.isBlank()
    Text(
        if (empty) stringResource(R.string.diary_text_prompt) else stored,
        Modifier.fillMaxWidth().clickable(onClick = onWrite),
        style = MaterialTheme.typography.bodyLarge,
        fontStyle = if (empty) FontStyle.Italic else null,
        color = if (empty) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
    )
}

/** The tiles, two to a row; the open one is marked, and its inputs follow under all of them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Tiles(
    groups: List<TileGroup>,
    values: Map<String, DataPoint>,
    open: String?,
    onOpen: (String?) -> Unit,
    /** A count's − or + ([CountTile]), saved right away. */
    onCount: (Tracker, FieldValue) -> Unit,
) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        maxItemsInEachRow = 2,
    ) {
        for (group in groups) {
            val counter = group.fields.singleOrNull()?.takeIf { it.type == TrackerType.COUNTER }
            if (counter != null) {
                CountTile(counter, values[counter.id], Modifier.weight(1f)) { onCount(counter, it) }
                continue
            }
            val (label, emoji, value) = tileContent(group, values)
            Tile(label, emoji, value, group.key == open, Modifier.weight(1f)) { onOpen(group.key.takeIf { it != open }) }
        }
        // An odd tile out keeps its half width.
        if (groups.size % 2 == 1) {
            androidx.compose.foundation.layout
                .Spacer(Modifier.weight(1f))
        }
    }
}

/** One tile: a small label, then a large emoji and value; "–" while empty. */
@Composable
private fun Tile(
    label: String,
    emoji: String?,
    value: String?,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = modifier,
        colors =
            CardDefaults.cardColors(
                containerColor =
                    if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
            ),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Row(verticalAlignment = Alignment.CenterVertically) {
                emoji?.let {
                    Text(it, fontSize = TILE_EMOJI)
                    androidx.compose.foundation.layout
                        .Spacer(Modifier.width(8.dp))
                }
                Text(value ?: EMPTY_VALUE, style = MaterialTheme.typography.titleLarge, maxLines = 1)
            }
        }
    }
}

private val TILE_EMOJI = 32.sp
private const val EMPTY_VALUE = "–"

/** A tile's label, emoji and value text, from its fields' values. */
@Composable
private fun tileContent(
    group: TileGroup,
    values: Map<String, DataPoint>,
): Triple<String, String?, String?> {
    val of = { role: TrackerRole -> group.fields.firstOrNull { it.role == role }?.let { values[it.id] } }
    val label = isolated(group.fields.first().name)
    return when (group.key) {
        Open.WEATHER -> Triple(label, of(TrackerRole.WEATHER_SKY)?.subType?.let(::skySymbol) ?: WEATHER_EMPTY, temperatures(of))
        Open.SLEEP -> {
            val hours = of(TrackerRole.SLEEP_DURATION)?.value?.let { "${formatHours(it)} h" }
            val quality = of(TrackerRole.SLEEP_QUALITY)?.value?.toInt()?.let { symbols(RatingStyle.SLEEP).getOrNull(it - 1) }
            Triple(label, quality ?: SLEEP_EMPTY, hours)
        }
        else -> {
            val tracker = group.fields.first()
            val shown = values[tracker.id]?.takeIf { it.hasValue() }?.let { valueText(tracker, it) }
            val pictured = tracker.type == TrackerType.SCALE || tracker.type == TrackerType.CHOICE
            Triple(label, shown?.takeIf { pictured }, shown.takeUnless { pictured })
        }
    }
}

/** "1 – 7 °C", or one of them, or null while neither is there. */
@Composable
private fun temperatures(of: (TrackerRole) -> DataPoint?): String? {
    val locale = currentLocale()
    val shown =
        listOfNotNull(TrackerRole.WEATHER_LOW, TrackerRole.WEATHER_HIGH).mapNotNull {
            of(it)?.value?.let { v ->
                formatNumber(v, locale)
            }
        }
    return shown.joinToString(" – ").takeIf { it.isNotEmpty() }?.let { "$it °C" }
}

private const val WEATHER_EMPTY = "🌡️"
private const val SLEEP_EMPTY = "😴"

/**
 * The inputs of the open tile, all its fields at once. A tile of one pick (a rating, Ja / Nein)
 * closes when picked; otherwise "Fertig" closes it, as does tapping beside it.
 */
@Composable
internal fun TilePanel(
    group: TileGroup,
    values: Map<String, DataPoint>,
    dayKey: String,
    note: @Composable (Tracker) -> String?,
    onChange: (Tracker, FieldValue?) -> Unit,
    onClose: () -> Unit,
) {
    val single = group.fields.size == 1
    Card(
        Modifier.fillMaxWidth().shownWhenOpened(group.key),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (tracker in group.fields) {
                val point = values[tracker.id]
                Text(isolated(tracker.name), style = MaterialTheme.typography.titleSmall)
                FieldInput(tracker, point, dayKey, closeOnPick = single, onClose = onClose) { onChange(tracker, it) }
                sourceText(point)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                note(tracker)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (single && tracker.type in PICKED && point?.hasValue() == true) {
                    TextButton(onClick = {
                        onChange(tracker, null)
                        onClose()
                    }) { Text(stringResource(R.string.diary_clear)) }
                }
            }
            if (!single || group.fields.first().type !in PICKED) {
                TextButton(onClick = onClose, Modifier.align(Alignment.End)) { Text(stringResource(R.string.diary_done)) }
            }
        }
    }
}
