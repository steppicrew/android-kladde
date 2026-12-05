package de.steppicrew.kladde.model

import java.time.Instant

enum class TrackerType {
    NUMBER,
    MULTI_NUMBER,
    COUNTER,
    DURATION,
    SCALE,
    BOOLEAN,
    SHORT_TEXT,
    CHOICE,
    RANGE,
}

/** A user-defined tracker. [unit] is stored explicitly; a tracker without one has no unit. */
data class Tracker(
    val id: String,
    val name: String,
    val type: TrackerType,
    val unit: String?,
    val createdAt: Instant,
    /** Presets such as "Pils", "Weizen" for a beer counter, in the order they were added. */
    val subTypes: List<String> = emptyList(),
    val scaleMin: Long? = null,
    val scaleMax: Long? = null,
    /** Set when another app proposed this tracker and the user created it from that proposal. */
    val source: TrackerSource? = null,
    /** Asked on the day page, one value per day ([DataPoint.day]). */
    val onDayPage: Boolean = false,
    /** What Kladde itself uses the tracker for; null for the user's own. */
    val role: TrackerRole? = null,
    /** How a rating ([TrackerType.SCALE]) is shown; the value is 1 to 5 whatever the look. */
    val ratingStyle: RatingStyle = RatingStyle.WEATHER,
    /** Its place on the day page, set when the user orders the fields; null comes after, as added. */
    val dayOrder: Int? = null,
) {
    /** This tracker with [subType] added at the end, or unchanged when it is null or known. */
    fun withSubType(subType: String?): Tracker = if (subType == null || subType in subTypes) this else copy(subTypes = subTypes + subType)
}

/** Trackers Kladde looks for by what they mean, not by name, which the user may change. */
enum class TrackerRole {
    /** "Wie war dein Tag?", 1 to 5. */
    DAY_RATING,

    /** The day's sky, a [TrackerType.CHOICE] of [WEATHER_SKIES] kept in [DataPoint.subType]. */
    WEATHER_SKY,

    /** The day's lowest temperature, a number with its unit. */
    WEATHER_LOW,

    /** The day's highest temperature, a number with its unit. */
    WEATHER_HIGH,

    /** Hours asleep in the night that ended on the day; can come from Health Connect. */
    SLEEP_DURATION,

    /** Sleep quality of that night, 1 to 5; from Health Connect, derived from the deep sleep share. */
    SLEEP_QUALITY,
}

/** The roles of the sleep fields, in the order they are shown. */
val SLEEP_ROLES = listOf(TrackerRole.SLEEP_DURATION, TrackerRole.SLEEP_QUALITY)

/** The roles of the day's weather fields, in the order they are shown. */
val WEATHER_ROLES = listOf(TrackerRole.WEATHER_SKY, TrackerRole.WEATHER_LOW, TrackerRole.WEATHER_HIGH)

/**
 * The kinds of sky, as stored: fixed codes, never shown or translated, so correlations and other
 * apps (a weather app sending through ADX) can rely on them.
 */
val WEATHER_SKIES = listOf("sunny", "partly_cloudy", "cloudy", "fog", "rain", "snow", "storm")

/** How a 1-to-5 rating looks on the day page. */
enum class RatingStyle {
    NUMBERS,
    WEATHER,
    FACES,

    /** How rested: wrecked to refreshed, for sleep quality. */
    SLEEP,
}

/** What the user can pick for a field of their own on the day page. */
val DAY_FIELD_TYPES = listOf(TrackerType.SCALE, TrackerType.NUMBER, TrackerType.COUNTER, TrackerType.BOOLEAN, TrackerType.SHORT_TEXT)

/** The range of a rating on the day page. */
const val RATING_MIN = 1L
const val RATING_MAX = 5L

/** The app and stream a tracker was created for. */
data class TrackerSource(
    val packageName: String,
    val stream: String,
)
