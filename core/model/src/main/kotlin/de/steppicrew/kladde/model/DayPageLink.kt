package de.steppicrew.kladde.model

import java.time.LocalDate

/** Linked occurrences still to answer: due, past and unanswered, or paused (it can still be ticked). */
private val OPEN_FOR_DAY_PAGE = setOf(OccurrenceStatus.OPEN, OccurrenceStatus.MISSED)

/**
 * The occurrences that completing the day page of [day] answers: those of routines linked to the
 * day page ([Routine.dayPageOffset]) that ask for [day], so on [day] plus the offset, and are
 * still open. Ticking them off is what keeps their reminder from coming.
 */
fun RoutinePlan.answeredByDayPage(
    day: LocalDate,
    today: LocalDate,
): List<Occurrence> =
    routines
        .mapNotNull { routine -> routine.dayPageOffset?.let { routine to day.plusDays(it.toLong()) } }
        .flatMap { (routine, date) -> day(date, today).filter { it.routine.id == routine.id && it.status in OPEN_FOR_DAY_PAGE } }

/** The day whose page [this] occurrence of a linked routine asks for, or null for a routine without a link. */
val Occurrence.dayPage: LocalDate? get() = routine.dayPageOffset?.let { date.minusDays(it.toLong()) }
