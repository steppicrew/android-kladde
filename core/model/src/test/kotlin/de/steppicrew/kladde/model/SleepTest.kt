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
        assertEquals(3, result.quality)
    }

    @Test
    fun `without stages the whole session is sleep and there is no quality`() {
        val night = SleepSession(at(day.minusDays(1), 22, 30), at(day, 6, 10), emptyList(), "phone")

        val result = sleepFor(day, zone, listOf(night))!!

        assertEquals(460 / 60.0, result.hours, 0.0)
        assertNull(result.quality)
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
    fun `quality goes from 1 below 8 percent deep sleep to 5 from 20 percent`() {
        assertEquals(listOf(1, 2, 3, 4, 5), listOf(0.05, 0.10, 0.14, 0.18, 0.25).map(::sleepQuality))
    }
}
