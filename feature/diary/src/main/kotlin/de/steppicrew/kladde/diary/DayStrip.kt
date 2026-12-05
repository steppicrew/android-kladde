package de.steppicrew.kladde.diary

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.steppicrew.kladde.model.DayState
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit

/**
 * A year back and a year ahead, scrolled so the chosen day is in the middle: completed (✓), started (●)
 * or nothing yet (○) up to today, nothing marked after it, and a faint tint by the day's mood. Today
 * stands out. Tapping a day opens it.
 */
@Composable
internal fun DayStrip(
    today: LocalDate,
    selected: LocalDate,
    states: Map<LocalDate, DayState>,
    /** Each rated day's rating (1–5), for a faint mood tint behind it. */
    moods: Map<LocalDate, Int>,
    onPick: (LocalDate) -> Unit,
) {
    val first = today.minusDays(STRIP_DAYS.toLong())
    val count = STRIP_DAYS * 2 + 1
    val list =
        rememberLazyListState(initialFirstVisibleItemIndex = (ChronoUnit.DAYS.between(first, selected) - CENTER).toInt().coerceAtLeast(0))
    LaunchedEffect(selected) {
        val half = list.layoutInfo.visibleItemsInfo.size / 2L
        val index = ChronoUnit.DAYS.between(first, selected) - (half.takeIf { it > 0 } ?: CENTER)
        list.animateScrollToItem(index.toInt().coerceIn(0, count - 1))
    }
    LazyRow(state = list) {
        items(count, key = { first.plusDays(it.toLong()).toString() }) { i ->
            val day = first.plusDays(i.toLong())
            StripDay(day, today, day == selected, if (day > today) null else states[day] ?: DayState.EMPTY, moods[day]) { onPick(day) }
        }
    }
}

/** One day in the strip: weekday, date, and its state up to today. */
@Composable
private fun StripDay(
    day: LocalDate,
    today: LocalDate,
    selected: Boolean,
    state: DayState?,
    mood: Int?,
    onClick: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val stateName = state?.let { stringResource(stateLabel(it)) }
    val description = listOfNotNull(day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)), stateName).joinToString(": ")
    val isToday = day == today
    Column(
        Modifier
            .width(44.dp)
            .background(
                when {
                    selected -> MaterialTheme.colorScheme.secondaryContainer
                    mood != null -> moodColor(mood, Color.Transparent, STRIP_MOOD_ALPHA)
                    else -> Color.Transparent
                },
                RoundedCornerShape(8.dp),
            ).then(if (isToday) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)) else Modifier)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val accent = if (isToday) MaterialTheme.colorScheme.primary else Color.Unspecified
        Text(day.dayOfWeek.getDisplayName(TextStyle.SHORT, locale), style = MaterialTheme.typography.labelSmall, color = accent)
        Text(
            day.dayOfMonth.toString(),
            style = MaterialTheme.typography.bodyMedium,
            color = accent,
            fontWeight = if (isToday) FontWeight.Bold else null,
        )
        Text(
            stateMark(state),
            color = if (state == DayState.COMPLETED) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

private fun stateLabel(state: DayState) =
    when (state) {
        DayState.COMPLETED -> R.string.diary_state_completed
        DayState.STARTED -> R.string.diary_state_started
        DayState.EMPTY -> R.string.diary_state_empty
    }

/** ✓ completed, ● started, ○ nothing yet; blank for a day still to come. */
private fun stateMark(state: DayState?) =
    when (state) {
        DayState.COMPLETED -> "✓"
        DayState.STARTED -> "●"
        DayState.EMPTY -> "○"
        null -> " "
    }

/** The strip's mood tint: fainter than the mood card's, so the selected day still stands out. */
private const val STRIP_MOOD_ALPHA = 0.3f

/** Days the strip reaches back and ahead of today. */
internal const val STRIP_DAYS = 366

/** About half the days in sight on a phone, to start with the chosen day in the middle. */
private const val CENTER = 4L

/** Each day's rating in the strip's reach, by day, for its mood tint. */
@Composable
internal fun rememberMoods(
    stores: DiaryStores,
    today: LocalDate,
    ratingId: String?,
): Map<LocalDate, Int> {
    val points by remember(today) {
        stores.points.observeBetween(today.minusDays(STRIP_DAYS.toLong()), today)
    }.collectAsStateWithLifecycle(emptyList())
    return remember(points, ratingId) {
        points
            .filter { it.trackerId == ratingId }
            .mapNotNull { point -> point.day?.let { day -> point.value?.let { day to it.toInt() } } }
            .toMap()
    }
}
