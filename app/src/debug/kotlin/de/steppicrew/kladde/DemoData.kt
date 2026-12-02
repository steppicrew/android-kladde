// Made-up example data: its times and dates are the point, not magic numbers.
@file:Suppress("MagicNumber")

package de.steppicrew.kladde

import android.util.Log
import de.steppicrew.kladde.model.CompletionStatus
import de.steppicrew.kladde.model.DataPoint
import de.steppicrew.kladde.model.ExternalSource
import de.steppicrew.kladde.model.NthWeekday
import de.steppicrew.kladde.model.RATING_MAX
import de.steppicrew.kladde.model.RATING_MIN
import de.steppicrew.kladde.model.RatingStyle
import de.steppicrew.kladde.model.Recurrence
import de.steppicrew.kladde.model.Routine
import de.steppicrew.kladde.model.RoutineCompletion
import de.steppicrew.kladde.model.RoutinePause
import de.steppicrew.kladde.model.Tracker
import de.steppicrew.kladde.model.TrackerRole
import de.steppicrew.kladde.model.TrackerSource
import de.steppicrew.kladde.model.TrackerType
import de.steppicrew.kladde.model.WEATHER_SKIES
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import java.time.MonthDay
import java.time.ZoneId

/**
 * Debug builds only: made-up routines and entries for the Play Store screenshots
 * (`scripts/play-screenshots.sh`, on an emulator). Refuses to touch an app that has data, so it
 * can never mix into or overwrite real data on a phone.
 */
object DemoData {
    private const val TAG = "Kladde"
    private const val BEER_COUNTER = "de.steppicrew.beercounter"

    /** How long ago the routines started; every day since is ticked off. */
    private const val DAYS = 14L

    fun fill(
        app: KladdeApp,
        german: Boolean,
    ) {
        Thread {
            if (runBlocking { app.routineRepository.observeAll().first() }.isNotEmpty() || app.trackerRepository.all().isNotEmpty()) {
                Log.w(TAG, "demo: refused, the app has data")
                return@Thread
            }
            Texts(german).fill(app)
            Log.i(TAG, "demo: filled")
        }.start()
    }

    private class Texts(
        german: Boolean,
    ) {
        val sport = if (german) "Sport" else "Workout"
        val choir = if (german) "Chorprobe" else "Choir practice"
        val pressure = if (german) "Blutdruck messen" else "Check blood pressure"
        val reading = if (german) "Lesen" else "Reading"
        val bins = if (german) "Mülltonnen raus" else "Put the bins out"
        val drinks = if (german) "Getränke" else "Drinks"
        val holiday = if (german) "Weihnachten" else "Christmas"
        val beer = if (german) "Pils" else "Lager"
        val water = if (german) "Wasser" else "Water"
        val dayRating = if (german) "Wie war dein Tag?" else "How was your day?"
        val sky = if (german) "Wetter" else "Weather"
        val low = if (german) "Tiefstwert" else "Low"
        val high = if (german) "Höchstwert" else "High"
        val sleepHours = if (german) "Schlaf" else "Sleep"
        val sleepQuality = if (german) "Schlafqualität" else "Sleep quality"
        val coffee = if (german) "Kaffee" else "Coffee"
        val cups = if (german) "Tassen" else "cups"
        val diaryTexts =
            if (german) {
                listOf(
                    "Erster Schnee in der Nacht. Mit dem Rad zur Arbeit, mittags Spaziergang im Park.",
                    "Morgens Nebel über dem Feld, mittags Sonne. Mit Jana im Café am Markt, endlich das Buch zu Ende gelesen.",
                    "Langer Tag im Büro, die Präsentation lief gut. Abends noch eine Runde gelaufen.",
                    "Regen den ganzen Tag. Suppe gekocht, früh ins Bett.",
                    "Ausflug zum See, kalt, aber klar. Die Kinder haben Steine gesammelt.",
                )
            } else {
                listOf(
                    "First snow in the night. Cycled to work, a walk in the park at lunch.",
                    "Fog over the fields in the morning, sun at noon. Met Jana at the café by the market, finally finished the book.",
                    "Long day at the office, the presentation went well. A short run in the evening.",
                    "Rain all day. Made soup, early to bed.",
                    "Trip to the lake, cold but clear. The kids collected stones.",
                )
            }

        private val zone = ZoneId.systemDefault()
        private val today = LocalDate.now()
        private val created = Instant.now()

        fun fill(app: KladdeApp) {
            routines(app)
            ticks(app)
            drinks(app)
            days(app)
        }

        private fun routines(app: KladdeApp) {
            val start = today.minusDays(DAYS)
            val created = Instant.now()

            fun routine(
                id: String,
                title: String,
                recurrence: Recurrence,
                time: LocalTime?,
                checkable: Boolean = true,
            ) = Routine(id, title, recurrence, start, time, checkable, created, remindBefore = Duration.ZERO)

            val routines =
                listOf(
                    routine("sport", sport, Recurrence.Daily, LocalTime.of(18, 0)),
                    routine("choir", choir, Recurrence.Weekly(setOf(DayOfWeek.WEDNESDAY)), LocalTime.of(19, 30), checkable = false),
                    routine("pressure", pressure, Recurrence.Daily, LocalTime.of(8, 0)),
                    routine("reading", reading, Recurrence.Daily, LocalTime.of(21, 30)).copy(remindBefore = null),
                    routine(
                        "bins",
                        bins,
                        Recurrence.MonthlyByWeekday(setOf(NthWeekday(1, DayOfWeek.MONDAY), NthWeekday(3, DayOfWeek.MONDAY))),
                        null,
                    ),
                    routine(
                        "aoc",
                        "Advent of Code",
                        Recurrence.Yearly(MonthDay.of(Month.DECEMBER, 1), MonthDay.of(Month.DECEMBER, 12)),
                        LocalTime.of(6, 0),
                    ).copy(timeZone = ZoneId.of("Europe/Berlin")),
                )
            routines.forEach { app.routineRepository.save(it, if (it.id == "sport") setOf("choir") else emptySet()) }
            app.routinePauseRepository.save(
                RoutinePause("holiday", LocalDate.of(today.year, 12, 24), LocalDate.of(today.year, 12, 26), note = holiday),
            )
        }

        private fun ticks(app: KladdeApp) {
            // Every day since the start ticked off, a workout skipped now and then.
            for (daysAgo in 1L..DAYS) {
                val day = today.minusDays(daysAgo)

                fun done(
                    id: String,
                    time: LocalTime,
                    status: CompletionStatus = CompletionStatus.DONE,
                ) {
                    val at = day.atTime(time).atZone(zone).toInstant()
                    app.routineRepository.complete(RoutineCompletion(id, day, status, at, zone, at))
                }
                done("pressure", LocalTime.of(8, 5))
                if (day.dayOfWeek != DayOfWeek.WEDNESDAY) {
                    done("sport", LocalTime.of(18, 40), if (daysAgo % 6 == 3L) CompletionStatus.SKIPPED else CompletionStatus.DONE)
                }
                done("reading", LocalTime.of(22, 10))
                if (day.dayOfWeek == DayOfWeek.MONDAY && (day.dayOfMonth - 1) / 7 in setOf(0, 2)) {
                    done("bins", LocalTime.of(7, 30))
                }
            }
        }

        private fun days(app: KladdeApp) {
            // The day page: rating, weather, sleep and coffee for the last days, some written and done.
            fun field(
                role: TrackerRole?,
                name: String,
                type: TrackerType,
                unit: String? = null,
                order: Long,
                style: RatingStyle = RatingStyle.WEATHER,
                rating: Boolean = false,
            ) = Tracker(
                role?.name?.lowercase() ?: "coffee",
                name,
                type,
                unit,
                created.plusSeconds(order),
                subTypes = if (role == TrackerRole.WEATHER_SKY) WEATHER_SKIES else emptyList(),
                scaleMin = RATING_MIN.takeIf { rating },
                scaleMax = RATING_MAX.takeIf { rating },
                onDayPage = true,
                role = role,
                ratingStyle = style,
            ).also(app.trackerRepository::save)
            val rate = field(TrackerRole.DAY_RATING, dayRating, TrackerType.SCALE, order = 0, style = RatingStyle.FACES, rating = true)
            val skyField = field(TrackerRole.WEATHER_SKY, sky, TrackerType.CHOICE, order = 1)
            val lowField = field(TrackerRole.WEATHER_LOW, low, TrackerType.NUMBER, "°C", order = 2)
            val highField = field(TrackerRole.WEATHER_HIGH, high, TrackerType.NUMBER, "°C", order = 3)
            val hours = field(TrackerRole.SLEEP_DURATION, sleepHours, TrackerType.NUMBER, "h", order = 4)
            val quality =
                field(TrackerRole.SLEEP_QUALITY, sleepQuality, TrackerType.SCALE, order = 5, style = RatingStyle.SLEEP, rating = true)
            val coffeeField = field(null, coffee, TrackerType.NUMBER, cups, order = 6)
            val skies = listOf("partly_cloudy", "sunny", "rain", "cloudy", "fog", "sunny", "partly_cloudy", "rain", "cloudy", "sunny")
            for (daysAgo in 0L..9L) {
                val day = today.minusDays(daysAgo)
                val at = day.atTime(LocalTime.of(21, 45)).atZone(zone).toInstant()
                val i = daysAgo.toInt()

                fun value(
                    tracker: Tracker,
                    value: Double? = null,
                    subType: String? = null,
                ) = app.dataPointRepository.setDayValue(
                    DataPoint(
                        "$daysAgo-${tracker.id}",
                        tracker.id,
                        at,
                        zone,
                        value = value,
                        unit = tracker.unit,
                        subType = subType,
                        day = day,
                    ),
                )
                value(hours, listOf(7.5, 6.75, 8.0, 7.25, 5.5, 7.0, 7.75, 6.5, 8.25, 7.0)[i])
                value(quality, listOf(4.0, 3.0, 5.0, 4.0, 2.0, 3.0, 4.0, 3.0, 5.0, 4.0)[i])
                value(skyField, subType = skies[i])
                value(lowField, listOf(1.0, -2.0, 3.0, 2.0, -1.0, -3.0, 0.0, 4.0, 2.0, -2.0)[i])
                value(highField, listOf(7.0, 5.0, 8.0, 6.0, 4.0, 3.0, 6.0, 9.0, 7.0, 5.0)[i])
                value(rate, listOf(4.0, 4.0, 5.0, 2.0, 3.0, 4.0, 5.0, 3.0, 4.0, 4.0)[i])
                value(coffeeField, listOf(2.0, 2.0, 3.0, 2.0, 2.0, 3.0, 2.0, 3.0, 2.0, 2.0)[i])
                diaryTexts.getOrNull(i)?.let { app.diaryStores.diary.saveText(day, it, at) }
                // Today is still open.
                if (daysAgo > 0) app.diaryStores.diary.setCompleted(day, true, at)
            }
        }

        private fun drinks(app: KladdeApp) {
            // A few drinks from Beer Counter, as they arrive through ADX.
            val tracker =
                Tracker(
                    "drinks",
                    drinks,
                    TrackerType.COUNTER,
                    null,
                    created,
                    listOf(beer, water),
                    source = TrackerSource(BEER_COUNTER, "drinks"),
                )
            app.trackerRepository.save(tracker)
            listOf(1L to beer, 1L to water, 2L to beer, 3L to water).forEachIndexed { index, (daysAgo, sub) ->
                val at =
                    today
                        .minusDays(daysAgo)
                        .atTime(LocalTime.of(19 + index % 2, 15 * index % 60))
                        .atZone(zone)
                        .toInstant()
                app.dataPointRepository.upsertExternal(
                    DataPoint(
                        "drink-$index",
                        tracker.id,
                        at,
                        zone,
                        value = 1.0,
                        subType = sub,
                        source = ExternalSource(BEER_COUNTER, "drinks", "demo-$index", 1),
                    ),
                )
            }
        }
    }
}
