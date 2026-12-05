package de.steppicrew.kladde.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class OverdueTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private val tokyo = ZoneId.of("Asia/Tokyo")
    private val day = LocalDate.of(2026, 12, 5)
    private val workout = Routine("w", "Workout", Recurrence.Daily, day, LocalTime.of(18, 0), true, Instant.EPOCH)

    private fun open(routine: Routine = workout) = Occurrence(routine, day, OccurrenceStatus.OPEN)

    private fun at(
        hour: Int,
        minute: Int = 0,
        zone: ZoneId = berlin,
    ) = ZonedDateTime.of(day, LocalTime.of(hour, minute), zone)

    @Test
    fun `open after its time is overdue, before or at it not`() {
        assertTrue(open().isOverdue(at(18, 1)))
        assertFalse(open().isOverdue(at(18, 0)))
        assertFalse(open().isOverdue(at(17, 59)))
    }

    @Test
    fun `done, skipped, paused or cancelled is never overdue`() {
        for (status in OccurrenceStatus.entries.filter { it != OccurrenceStatus.OPEN }) {
            assertFalse(status.name, Occurrence(workout, day, status).isOverdue(at(23)))
        }
    }

    @Test
    fun `without a time it is not overdue on its day`() {
        assertFalse(open(workout.copy(time = null)).isOverdue(at(23, 59)))
    }

    @Test
    fun `a routine bound to a zone is due by that zone's clock`() {
        // 18:00 in Berlin is 02:00 the next morning in Tokyo.
        val bound = open(workout.copy(timeZone = berlin))
        assertFalse(bound.isOverdue(ZonedDateTime.of(day.plusDays(1), LocalTime.of(1, 59), tokyo)))
        assertTrue(bound.isOverdue(ZonedDateTime.of(day.plusDays(1), LocalTime.of(2, 1), tokyo)))
    }

    @Test
    fun `a floating routine is due by the clock where the user is`() {
        assertTrue(open().isOverdue(at(18, 1, tokyo)))
    }
}
