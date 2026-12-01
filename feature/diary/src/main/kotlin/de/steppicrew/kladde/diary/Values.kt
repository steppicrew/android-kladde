package de.steppicrew.kladde.diary

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import de.steppicrew.kladde.model.DataPoint
import de.steppicrew.kladde.model.RatingStyle
import de.steppicrew.kladde.model.Tracker
import de.steppicrew.kladde.model.TrackerRole
import de.steppicrew.kladde.model.TrackerType
import de.steppicrew.kladde.model.WEATHER_SKIES
import java.text.NumberFormat
import java.util.Locale

/** A rating from 1 to 5 as weather, worst first: kept as the number, shown as the sky. */
internal val WEATHER = listOf("⛈️", "🌧️", "☁️", "⛅", "☀️")

/** The same as faces, worst first. */
internal val FACES = listOf("😫", "🙁", "😐", "🙂", "😄")

/** How rested, worst first: for sleep quality. */
internal val SLEEPY = listOf("😵", "🥱", "😐", "🙂", "😌")

/** What a rating of 1 to 5 looks like in [style], worst first. */
internal fun symbols(style: RatingStyle): List<String> =
    when (style) {
        RatingStyle.NUMBERS -> (1..WEATHER.size).map { it.toString() }
        RatingStyle.WEATHER -> WEATHER
        RatingStyle.FACES -> FACES
        RatingStyle.SLEEP -> SLEEPY
    }

/** The kinds of sky ([WEATHER_SKIES]) as shown, in the same order. */
internal val SKY_SYMBOLS = listOf("☀️", "⛅", "☁️", "🌫️", "🌧️", "🌨️", "⛈️")

/** How [code], one of [WEATHER_SKIES], looks; an unknown code (from a newer version) as it is. */
internal fun skySymbol(code: String): String = SKY_SYMBOLS.getOrNull(WEATHER_SKIES.indexOf(code)) ?: code

/** "2,5" or "2.5" as typed; null for anything that isn't a number. */
internal fun parseNumber(text: String): Double? =
    text
        .trim()
        .replace(',', '.')
        .toDoubleOrNull()
        ?.takeIf { it.isFinite() }

/** 2.0 as "2", 2.5 as "2,5" in German and "2.5" in English; up to two places, no grouping. */
fun formatNumber(
    value: Double,
    locale: Locale,
): String =
    NumberFormat
        .getNumberInstance(locale)
        .apply {
            maximumFractionDigits = 2
            isGroupingUsed = false
        }.format(value)

/** Hours as h:mm, 7.5 as "7:30", rounded to the minute. */
internal fun formatHours(hours: Double): String {
    val minutes = Math.round(hours * MINUTES_PER_HOUR)
    return "%d:%02d".format(Locale.ROOT, minutes / MINUTES_PER_HOUR, minutes % MINUTES_PER_HOUR)
}

/** "7:30" as 7.5 hours, or a plain number of hours ("7,5"); null for anything else. */
internal fun parseHours(text: String): Double? {
    val match = HOURS_MINUTES.matchEntire(text.trim()) ?: return parseNumber(text)
    val (hours, minutes) = match.destructured
    return (hours.toLong() + minutes.toLong() / MINUTES_PER_HOUR.toDouble()).takeIf { minutes.toLong() < MINUTES_PER_HOUR }
}

private val HOURS_MINUTES = Regex("""(\d{1,2}):(\d{2})""")
private const val MINUTES_PER_HOUR = 60L

/** The locale texts and numbers are shown in, following a change of the phone's language. */
@Composable
fun currentLocale(): Locale = LocalConfiguration.current.locales[0]

/** A value as the entries list shows it: weather for a rating, Ja / Nein, the text, or number and unit. */
@Composable
fun valueText(
    tracker: Tracker?,
    point: DataPoint,
): String =
    when (tracker?.type) {
        TrackerType.SCALE ->
            point.value?.let { symbols(tracker.ratingStyle).getOrNull(it.toInt() - 1) }
                ?: point.value?.let { formatNumber(it, currentLocale()) }.orEmpty()
        TrackerType.BOOLEAN -> stringResource(if (point.value == 1.0) R.string.diary_yes else R.string.diary_no)
        TrackerType.SHORT_TEXT -> point.note.orEmpty()
        TrackerType.CHOICE -> point.subType?.let { if (tracker.role == TrackerRole.WEATHER_SKY) skySymbol(it) else it }.orEmpty()
        else -> {
            val locale = currentLocale()
            val shown = point.value?.let { if (tracker?.role == TrackerRole.SLEEP_DURATION) formatHours(it) else formatNumber(it, locale) }
            listOfNotNull(shown, point.unit).joinToString(" ")
        }
    }

/** What a field's input hands back: a number, a text, or null to clear the day's value. */
internal sealed interface FieldValue {
    data class Number(
        val value: Double,
    ) : FieldValue

    data class Text(
        val text: String,
    ) : FieldValue

    /** One of a choice's options, kept as [DataPoint.subType]. */
    data class Choice(
        val option: String,
    ) : FieldValue
}
