package de.steppicrew.kladde.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class CalendarEventTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private val tokyo = ZoneId.of("Asia/Tokyo")

    // 2026-11-25 is a Wednesday.
    private val wednesday = LocalDate.of(2026, 11, 25)

    private fun routine(
        title: String = "Sport",
        time: LocalTime? = LocalTime.of(18, 0),
        inCalendar: Boolean = true,
        calendarTitle: String? = null,
        timeZone: ZoneId? = null,
    ) = Routine(
        title.lowercase(),
        title,
        Recurrence.Daily,
        wednesday.minusWeeks(1),
        time,
        true,
        Instant.EPOCH,
        timeZone = timeZone,
        inCalendar = inCalendar,
        calendarTitle = calendarTitle,
    )

    private fun events(
        plan: RoutinePlan,
        days: Long = 0,
        here: ZoneId = berlin,
    ) = plan.calendarEvents(wednesday, wednesday.plusDays(days), wednesday, here)

    @Test
    fun `only routines copied into the calendar get events, one per day`() {
        val plan = RoutinePlan(listOf(routine(), routine("Lesen", inCalendar = false)), emptyList())

        val events = events(plan, days = 2)

        assertEquals(listOf("sport/2026-11-25", "sport/2026-11-26", "sport/2026-11-27"), events.map { it.key })
        assertEquals(ZonedDateTime.of(wednesday.atTime(18, 0), berlin).toInstant(), events.first().start)
    }

    @Test
    fun `the calendar title replaces the name, unless it is blank`() {
        assertEquals("Termin", events(RoutinePlan(listOf(routine(calendarTitle = " Termin ")), emptyList())).single().title)
        assertEquals("Sport", events(RoutinePlan(listOf(routine(calendarTitle = " ")), emptyList())).single().title)
    }

    @Test
    fun `a routine without a time is an all-day event`() {
        val event = events(RoutinePlan(listOf(routine(time = null)), emptyList())).single()

        assertNull(event.start)
        assertEquals(wednesday, event.date)
    }

    @Test
    fun `floating time is written in the device's zone, a bound routine in its own`() {
        val floating = events(RoutinePlan(listOf(routine()), emptyList()), here = tokyo).single()
        val bound = events(RoutinePlan(listOf(routine(timeZone = berlin)), emptyList()), here = tokyo).single()

        assertEquals(ZonedDateTime.of(wednesday.atTime(18, 0), tokyo).toInstant(), floating.start)
        assertEquals(tokyo, floating.zone)
        assertEquals(ZonedDateTime.of(wednesday.atTime(18, 0), berlin).toInstant(), bound.start)
        assertEquals(berlin, bound.zone)
    }

    @Test
    fun `cancelled, paused and blocked days have no event, a moved one keeps its key on its new day`() {
        val sport = routine()
        val ruedersdorf = routine("Rüdersdorf", inCalendar = false)
        val plan =
            RoutinePlan(
                listOf(sport, ruedersdorf),
                emptyList(),
                rules = listOf(BlockRule("sport", "rüdersdorf")),
                overrides =
                    listOf(
                        // Wednesday → Saturday at 9:00, Friday cancelled.
                        OccurrenceOverride("sport", wednesday, wednesday.plusDays(3), LocalTime.of(9, 0)),
                        OccurrenceOverride("sport", wednesday.plusDays(2), null),
                        // Rüdersdorf only on Thursday: it blocks Sport there.
                        OccurrenceOverride("rüdersdorf", wednesday, null),
                        OccurrenceOverride("rüdersdorf", wednesday.plusDays(2), null),
                        OccurrenceOverride("rüdersdorf", wednesday.plusDays(3), null),
                        OccurrenceOverride("rüdersdorf", wednesday.plusDays(4), null),
                    ),
                pauses = listOf(RoutinePause("p", wednesday.plusDays(4), wednesday.plusDays(4))),
            )

        val events = events(plan, days = 4)

        // Saturday has both: the moved one at 9:00 and its own at 18:00.
        val saturday = wednesday.plusDays(3)
        assertEquals(listOf("sport/2026-11-25" to saturday, "sport/2026-11-28" to saturday), events.map { it.key to it.date })
        assertEquals(ZonedDateTime.of(saturday.atTime(9, 0), berlin).toInstant(), events.first().start)
    }

    @Test
    fun `a routine ticked off keeps its event`() {
        val plan =
            RoutinePlan(
                listOf(routine()),
                listOf(RoutineCompletion("sport", wednesday, CompletionStatus.SKIPPED, Instant.EPOCH, berlin)),
            )

        assertTrue(events(plan).isNotEmpty())
    }
}
