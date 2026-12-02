package de.steppicrew.kladde.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class SleepTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val day = LocalDate.of(2026, 12, 2)

    private fun at(
        date: LocalDate,
        hour: Int,
        minute: Int = 0,
    ) = LocalDateTime.of(date, java.time.LocalTime.of(hour, minute)).atZone(zone).toInstant()

    private fun stage(
        from: Pair<Int, Int>,
        to: Pair<Int, Int>,
        kind: SleepStageKind,
        fromDay: LocalDate = day,
        toDay: LocalDate = day,
    ) = SleepStage(at(fromDay, from.first, from.second), at(toDay, to.first, to.second), kind)

    @Test
    fun `the night ending on the day counts, awake time does not, and the deep share is taken from the stages`() {
        val before = day.minusDays(1)
        val night =
            SleepSession(
                at(before, 23),
                at(day, 7),
                listOf(
                    stage(23 to 0, 1 to 0, SleepStageKind.LIGHT, fromDay = before),
                    stage(1 to 0, 2 to 0, SleepStageKind.DEEP),
                    stage(2 to 0, 2 to 30, SleepStageKind.AWAKE),
                    stage(2 to 30, 7 to 0, SleepStageKind.REM),
                ),
                "watch",
            )

        val result = sleepFor(day, zone, listOf(night))!!

        assertEquals(Duration.ofMinutes(450), result.asleep)
        assertEquals(7.5, result.hours, 0.0)
        assertEquals(60.0 / 450, result.deepShare!!, 1e-9)
        assertEquals(270.0 / 450, result.remShare!!, 1e-9)
        assertEquals(Duration.ofMinutes(30), result.awake)
    }

    @Test
    fun `without stages the whole session is sleep and only the duration can be rated`() {
        val night = SleepSession(at(day.minusDays(1), 22, 30), at(day, 6, 10), emptyList(), "phone")

        val result = sleepFor(day, zone, listOf(night))!!

        assertEquals(460 / 60.0, result.hours, 0.0)
        assertNull(result.rating(null).rating)
        assertEquals(5, result.rating(Duration.ofMinutes(460)).rating)
    }

    @Test
    fun `two apps recording the same night are not added up, the longer one is taken`() {
        val watch = SleepSession(at(day.minusDays(1), 23), at(day, 7), emptyList(), "watch")
        val phone = SleepSession(at(day.minusDays(1), 23, 30), at(day, 6, 30), emptyList(), "phone")

        assertEquals("watch", sleepFor(day, zone, listOf(phone, watch))!!.app)
    }

    @Test
    fun `sleep ending on another day is not this day's`() {
        val tonight = SleepSession(at(day, 23), at(day.plusDays(1), 7), emptyList(), "watch")

        assertNull(sleepFor(day, zone, listOf(tonight)))
    }

    @Test
    fun `last night from Garmin rates 2 to 3 - short on deep sleep, REM and rest, normal length`() {
        // 6 h 54 asleep: 28 min deep, 5 h 37 light, 49 min REM; 53 min awake.
        val night = SleepNight(day, Duration.ofMinutes(414), 28.0 / 414, "garmin", 49.0 / 414, Duration.ofMinutes(53))

        val rated = night.rating(Duration.ofMinutes(420))

        assertEquals(SleepRating(duration = 5, deep = 2, rem = 2, awake = 2, usual = Duration.ofMinutes(420)), rated)
        // (5 + 2 + 2 + 2) / 4 = 2.75
        assertEquals(3, rated.rating)
        assertEquals(2, night.rating(null).rating)
    }

    @Test
    fun `each factor goes from 1 to 5 at its limits`() {
        val rate = { deep: Double, rem: Double, awake: Long, asleep: Long ->
            SleepNight(day, Duration.ofMinutes(asleep), deep, "w", rem, Duration.ofMinutes(awake)).rating(Duration.ofMinutes(480))
        }
        assertEquals(listOf(1, 2, 3, 4, 5), listOf(0.04, 0.05, 0.08, 0.12, 0.16).map { rate(it, 0.2, 0, 480).deep })
        assertEquals(listOf(1, 2, 3, 4, 5), listOf(0.08, 0.09, 0.13, 0.17, 0.21).map { rate(0.1, it, 0, 480).rem })
        assertEquals(listOf(1, 2, 3, 4, 5), listOf(61L, 60L, 35L, 20L, 10L).map { rate(0.1, 0.2, it, 480).awake })
        assertEquals(listOf(1, 2, 3, 4, 5, 5), listOf(374L, 375L, 405L, 435L, 465L, 600L).map { rate(0.1, 0.2, 0, it).duration })
    }

    @Test
    fun `halves round up`() {
        assertEquals(3, SleepRating(2, 3, null, null, null).rating)
        assertEquals(2, SleepRating(2, 2, 3, null, null).rating)
        assertNull(SleepRating(null, null, null, null, null).rating)
    }

    @Test
    fun `the usual sleep is the median of the nights before, once there are seven`() {
        val nights = { minutes: List<Long> -> minutes.map { SleepNight(day, Duration.ofMinutes(it), null, "w") } }

        assertNull(usualSleep(nights(listOf(400, 410, 420, 430, 440, 450))))
        assertEquals(Duration.ofMinutes(430), usualSleep(nights(listOf(300, 410, 420, 430, 440, 450, 600))))
        assertEquals(Duration.ofMinutes(425), usualSleep(nights(listOf(300, 410, 420, 430, 440, 450, 600, 400))))
    }

    @Test
    fun `a night report compares with the nights of the 30 days before, not with itself or later ones`() {
        val session = { end: LocalDate, minutes: Long ->
            SleepSession(at(end, 7).minus(Duration.ofMinutes(minutes)), at(end, 7), emptyList(), "w")
        }
        val before = (1L..7L).map { session(day.minusDays(it), 480) }
        val tooOld = session(day.minusDays(31), 100)
        val later = session(day.plusDays(1), 100)

        val report = nightReport(day, zone, before + tooOld + later + session(day, 360))!!

        assertEquals(Duration.ofMinutes(480), report.rating.usual)
        assertEquals(1, report.rating.duration)
        assertNull(nightReport(day, zone, before.drop(1) + session(day, 360))!!.rating.usual)
    }
}
