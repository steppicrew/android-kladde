package de.steppicrew.kladde.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** An occurrence as an event in the phone's calendar ([Routine.inCalendar]). */
data class CalendarEvent(
    /** The routine and the day it was planned for: a moved occurrence keeps its event. */
    val key: String,
    val title: String,
    /** The day it takes place. */
    val date: LocalDate,
    /** When it starts, for a routine with a time; null for an all-day event on [date]. */
    val start: Instant?,
    /** The zone its time belongs to: the routine's own, or the device's for floating time. */
    val zone: ZoneId,
)

/** Occurrences that don't take place get no event; done, skipped and missed ones keep theirs. */
private val NOT_IN_CALENDAR = setOf(OccurrenceStatus.CANCELLED, OccurrenceStatus.PAUSED, OccurrenceStatus.BLOCKED)

/**
 * The calendar events of the routines copied into the calendar, for the days from [from] to
 * [until] (both included), for someone in [here]. A floating routine's events are written in
 * [here], so they have to be written again when the device's zone changes.
 */
fun RoutinePlan.calendarEvents(
    from: LocalDate,
    until: LocalDate,
    today: LocalDate,
    here: ZoneId,
): List<CalendarEvent> {
    if (routines.none { it.inCalendar }) return emptyList()
    val events = ArrayList<CalendarEvent>()
    var date = from
    while (!date.isAfter(until)) {
        for (occurrence in day(date, today)) {
            val routine = occurrence.routine
            if (!routine.inCalendar || occurrence.status in NOT_IN_CALENDAR) continue
            val zone = routine.timeZone ?: here
            events +=
                CalendarEvent(
                    "${routine.id}/${occurrence.originalDate}",
                    routine.calendarName,
                    date,
                    occurrence.time?.let { date.atTime(it).atZone(zone).toInstant() },
                    zone,
                )
        }
        date = date.plusDays(1)
    }
    return events
}
