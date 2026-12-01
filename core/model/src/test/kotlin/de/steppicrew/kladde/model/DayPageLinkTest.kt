package de.steppicrew.kladde.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class DayPageLinkTest {
    // 2026-12-01 is a Tuesday.
    private val tuesday = LocalDate.of(2026, 12, 1)

    private fun routine(
        id: String,
        offset: Int?,
        checkable: Boolean = true,
    ) = Routine(id, id, Recurrence.Daily, tuesday.minusWeeks(1), LocalTime.of(9, 0), checkable, Instant.EPOCH, dayPageOffset = offset)

    @Test
    fun `completing a day answers the same day's and the next day's linked routines, not others`() {
        val plan = RoutinePlan(listOf(routine("evening", 0), routine("morning", 1), routine("sport", null)), emptyList())

        val answered = plan.answeredByDayPage(tuesday, tuesday)

        assertEquals(listOf("evening" to tuesday, "morning" to tuesday.plusDays(1)), answered.map { it.routine.id to it.date })
    }

    @Test
    fun `an occurrence already answered, or one that just happens, is left alone`() {
        val done = RoutineCompletion("evening", tuesday, CompletionStatus.SKIPPED, Instant.EPOCH, ZoneId.of("UTC"))
        val plan = RoutinePlan(listOf(routine("evening", 0), routine("event", 0, checkable = false)), listOf(done))

        assertEquals(emptyList<Occurrence>(), plan.answeredByDayPage(tuesday, tuesday))
    }

    @Test
    fun `a past day's linked occurrence, missed so far, is answered`() {
        val plan = RoutinePlan(listOf(routine("evening", 0)), emptyList())

        assertEquals(OccurrenceStatus.MISSED, plan.answeredByDayPage(tuesday.minusDays(2), tuesday).single().status)
    }

    @Test
    fun `a linked occurrence asks for its own day minus the offset`() {
        val plan = RoutinePlan(listOf(routine("morning", 1), routine("sport", null)), emptyList())
        val (morning, sport) = plan.day(tuesday, tuesday)

        assertEquals(tuesday.minusDays(1), morning.dayPage)
        assertNull(sport.dayPage)
    }
}
