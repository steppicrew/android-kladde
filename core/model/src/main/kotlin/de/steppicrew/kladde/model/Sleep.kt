package de.steppicrew.kladde.model

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What a sleep stage was, as Health Connect and most sleep trackers tell them apart. */
enum class SleepStageKind {
    AWAKE,
    OUT_OF_BED,
    ASLEEP,
    LIGHT,
    DEEP,
    REM,
    UNKNOWN,
}

data class SleepStage(
    val start: Instant,
    val end: Instant,
    val kind: SleepStageKind,
)

/** One recorded sleep, with its stages if the recording app knows them, and the app that wrote it. */
data class SleepSession(
    val start: Instant,
    val end: Instant,
    val stages: List<SleepStage>,
    val app: String,
)

/**
 * The sleep that ended on [day], from one app ([app]): how long it was asleep and, if the stages
 * were recorded, the shares of deep sleep and REM in it and the time awake in between.
 */
data class SleepNight(
    val day: LocalDate,
    val asleep: Duration,
    val deepShare: Double?,
    val app: String,
    val remShare: Double? = null,
    val awake: Duration? = null,
) {
    /** The time asleep in hours, to the minute, as the sleep duration field keeps it. */
    val hours: Double get() = asleep.toMinutes() / MINUTES_PER_HOUR

    /**
     * The quality rating of this night, given the [usual] time asleep (null while there isn't
     * enough history): one rating per factor, as far as the sleep app recorded them.
     */
    fun rating(usual: Duration?): SleepRating =
        SleepRating(
            duration = usual?.let { durationRating(asleep, it) },
            deep = deepShare?.let { 1 + DEEP_STEPS.count { step -> it >= step } },
            rem = remShare?.let { 1 + REM_STEPS.count { step -> it >= step } },
            awake = awake?.let { 1 + AWAKE_STEPS.count { step -> it.toMinutes() <= step } },
            usual = usual,
        )
}

/**
 * How a night's quality rating came about: each factor from 1 (poor) to 5 (good), null where it
 * can't be told; [usual] is the time asleep the duration was compared with.
 *
 * The limits are a rough guide from what sleep research reports for adults (deep sleep about 13 to
 * 23 %, REM about 20 to 25 %), not a diagnosis; the user can change the rating.
 */
data class SleepRating(
    val duration: Int?,
    val deep: Int?,
    val rem: Int?,
    val awake: Int?,
    val usual: Duration?,
) {
    private val factors: List<Int> get() = listOfNotNull(duration, deep, rem, awake)

    /** The average of the factors, halves rounded up; null without any. */
    val rating: Int?
        get() = factors.takeIf { it.isNotEmpty() }?.let { (2 * it.sum() + it.size) / (2 * it.size) }
}

/** A night and its rating, with the user's usual sleep from the nights before. */
data class NightReport(
    val night: SleepNight,
    val rating: SleepRating,
)

/** Stages that count as asleep. */
private val NOT_ASLEEP = setOf(SleepStageKind.AWAKE, SleepStageKind.OUT_OF_BED)

/** Stages that tell sleep apart, so a share of deep sleep means something. */
private val STAGED = setOf(SleepStageKind.LIGHT, SleepStageKind.DEEP, SleepStageKind.REM)

/**
 * The sleep that ended on [day] in [zone]. Where several apps recorded it (a watch and the phone),
 * their times would add up twice, so the app with the most time asleep is taken.
 */
fun sleepFor(
    day: LocalDate,
    zone: ZoneId,
    sessions: List<SleepSession>,
): SleepNight? =
    sessions
        .filter { it.end.atZone(zone).toLocalDate() == day && it.end > it.start }
        .groupBy { it.app }
        .map { (app, own) -> night(day, app, own) }
        .maxByOrNull { it.asleep }

private fun night(
    day: LocalDate,
    app: String,
    sessions: List<SleepSession>,
): SleepNight {
    var asleep = Duration.ZERO
    var staged = Duration.ZERO
    var deep = Duration.ZERO
    var rem = Duration.ZERO
    var awake = Duration.ZERO
    var anyStages = false
    for (session in sessions) {
        if (session.stages.isEmpty()) {
            asleep += Duration.between(session.start, session.end)
            continue
        }
        anyStages = true
        for (stage in session.stages) {
            val length = Duration.between(stage.start, stage.end)
            if (stage.kind in NOT_ASLEEP) {
                awake += length
                continue
            }
            asleep += length
            if (stage.kind in STAGED) staged += length
            if (stage.kind == SleepStageKind.DEEP) deep += length
            if (stage.kind == SleepStageKind.REM) rem += length
        }
    }
    val share = { part: Duration -> if (staged.isZero) null else part.toMillis().toDouble() / staged.toMillis() }
    return SleepNight(day, asleep, share(deep), app, share(rem), awake.takeIf { anyStages })
}

/**
 * The night that ended on [day] with its rating. The duration is compared with the median time
 * asleep of the [HISTORY_DAYS] nights before, once at least [MIN_NIGHTS] of them were recorded.
 */
fun nightReport(
    day: LocalDate,
    zone: ZoneId,
    sessions: List<SleepSession>,
): NightReport? {
    val night = sleepFor(day, zone, sessions) ?: return null
    val history = (1L..HISTORY_DAYS).mapNotNull { sleepFor(day.minusDays(it), zone, sessions) }
    return NightReport(night, night.rating(usualSleep(history)))
}

/** The median time asleep of [nights], or null with fewer than [MIN_NIGHTS]. */
fun usualSleep(nights: List<SleepNight>): Duration? {
    if (nights.size < MIN_NIGHTS) return null
    val sorted = nights.map { it.asleep }.sorted()
    val middle = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]).dividedBy(2)
}

/** 5 up to a quarter of an hour short of the usual sleep (or longer), one step less per half hour more. */
private fun durationRating(
    asleep: Duration,
    usual: Duration,
): Int {
    val short = (usual - asleep).toMinutes().coerceAtLeast(0)
    return 1 + DURATION_STEPS.count { short <= it }
}

/** How many nights before a day give the usual sleep, and how many of them it needs. */
const val HISTORY_DAYS = 30L
const val MIN_NIGHTS = 7

/** Deep sleep share from which the factor goes up a step: 2 from 5 %, … 5 from 16 %. */
private val DEEP_STEPS = listOf(0.05, 0.08, 0.12, 0.16)

/** REM share from which the factor goes up a step: 2 from 9 %, … 5 from 21 %. */
private val REM_STEPS = listOf(0.09, 0.13, 0.17, 0.21)

/** Minutes awake up to which the factor goes up a step: 2 up to 60, … 5 up to 10. */
private val AWAKE_STEPS = listOf(60L, 35L, 20L, 10L)

/** Minutes short of the usual sleep up to which the factor goes up a step: 2 up to 105, … 5 up to 15. */
private val DURATION_STEPS = listOf(105L, 75L, 45L, 15L)
private const val MINUTES_PER_HOUR = 60.0
