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
 * were recorded, the share of deep sleep in it.
 */
data class SleepNight(
    val day: LocalDate,
    val asleep: Duration,
    val deepShare: Double?,
    val app: String,
) {
    /** The time asleep in hours, to two places, as the sleep duration field keeps it. */
    val hours: Double get() = Math.round(asleep.toMinutes() / MINUTES_PER_HOUR * HUNDRED) / HUNDRED

    /** A rating of 1 to 5 from [deepShare]; null without stages. */
    val quality: Int? get() = deepShare?.let(::sleepQuality)
}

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
    for (session in sessions) {
        if (session.stages.isEmpty()) {
            asleep += Duration.between(session.start, session.end)
            continue
        }
        for (stage in session.stages.filter { it.kind !in NOT_ASLEEP }) {
            val length = Duration.between(stage.start, stage.end)
            asleep += length
            if (stage.kind in STAGED) staged += length
            if (stage.kind == SleepStageKind.DEEP) deep += length
        }
    }
    val share = if (staged.isZero) null else deep.toMillis().toDouble() / staged.toMillis()
    return SleepNight(day, asleep, share, app)
}

/**
 * Sleep quality from the share of deep sleep among the recorded stages. Adults get about 13 to
 * 23 % deep sleep; below 8 % is poor, 20 % and more very good. A rough guide, not a diagnosis:
 * the user can change the rating.
 */
fun sleepQuality(deepShare: Double): Int = 1 + QUALITY_STEPS.count { deepShare >= it }

/** The deep sleep shares from which the rating goes up a step: 2 from 8 %, … 5 from 20 %. */
private val QUALITY_STEPS = listOf(0.08, 0.12, 0.16, 0.20)
private const val MINUTES_PER_HOUR = 60.0
private const val HUNDRED = 100.0
