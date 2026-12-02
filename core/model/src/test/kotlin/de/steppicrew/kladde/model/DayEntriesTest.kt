package de.steppicrew.kladde.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class DayEntriesTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private val tokyo = ZoneId.of("Asia/Tokyo")
    private val monday = LocalDate.of(2026, 11, 30)
    private val tuesday = monday.plusDays(1)

    private fun at(
        day: LocalDate,
        hour: Int,
        zone: ZoneId = berlin,
    ): Instant = day.atTime(hour, 0).atZone(zone).toInstant()

    private fun event(
        id: String,
        tracker: String,
        at: Instant,
        sub: String? = null,
        zone: ZoneId = berlin,
    ) = DataPoint(id, tracker, at, zone, value = 1.0, subType = sub)

    private fun field(
        id: String,
        tracker: String,
        day: LocalDate,
    ) = DataPoint(id, tracker, at(day.plusDays(1), 9), berlin, value = 3.0, day = day)

    private fun entries(
        points: List<DataPoint> = emptyList(),
        diary: List<DiaryDay> = emptyList(),
        done: List<RoutineCompletion> = emptyList(),
        order: List<String> = emptyList(),
    ) = entriesByDay(monday..tuesday, points, diary, done, order)

    @Test
    fun `days come latest first, and days with nothing are left out`() {
        val days = entries(points = listOf(event("a", "beer", at(monday, 20)), event("b", "beer", at(tuesday, 20))))

        assertEquals(listOf(tuesday, monday), days.map { it.date })
        assertEquals(emptyList<DayEntries>(), entries())
    }

    @Test
    fun `a day value belongs to its day, not to when it was set`() {
        // Set on Tuesday morning for Monday.
        val day = entries(points = listOf(field("f", "mood", monday))).single()

        assertEquals(monday, day.date)
        assertEquals(listOf("f"), day.fields.map { it.id })
        assertEquals(emptyList<EventGroup>(), day.events)
    }

    @Test
    fun `an event belongs to the local day of the zone it was recorded in`() {
        // 01:00 on Tuesday in Tokyo is still Monday in Berlin: it counts on Tuesday.
        val late = event("t", "beer", at(tuesday, 1, tokyo), zone = tokyo)

        assertEquals(tuesday, entries(points = listOf(late)).single().date)
    }

    @Test
    fun `repeats of one tracker and sub-type make one group, in time order`() {
        val points =
            listOf(
                event("3", "beer", at(monday, 22), "pils"),
                event("1", "beer", at(monday, 19), "pils"),
                event("w", "beer", at(monday, 20), "wine"),
                event("2", "beer", at(monday, 21), "pils"),
            )

        val groups = entries(points = points).single().events

        assertEquals(listOf("pils", "wine"), groups.map { it.subType })
        assertEquals(listOf("1", "2", "3"), groups[0].points.map { it.id })
        assertEquals(at(monday, 19), groups[0].first)
        assertEquals(at(monday, 22), groups[0].last)
    }

    @Test
    fun `fields follow the day page's order, unknown ones last`() {
        val points = listOf(field("x", "other", monday), field("s", "sleep", monday), field("r", "rating", monday))

        val fields = entries(points = points, order = listOf("rating", "sleep")).single().fields

        assertEquals(listOf("r", "s", "x"), fields.map { it.id })
    }

    @Test
    fun `done routines by time, skipped ones last`() {
        val done =
            listOf(
                RoutineCompletion("skip", monday, CompletionStatus.SKIPPED, at(monday, 8), berlin),
                RoutineCompletion("late", monday, CompletionStatus.DONE, at(monday, 18), berlin),
                RoutineCompletion("early", monday, CompletionStatus.DONE, at(monday, 7), berlin),
            )

        assertEquals(listOf("early", "late", "skip"), entries(done = done).single().routines.map { it.routineId })
    }

    @Test
    fun `a diary day counts with text or completed, not as an empty row`() {
        val written = DiaryDay(monday, "Schön", Instant.EPOCH)
        val completed = DiaryDay(tuesday, "", Instant.EPOCH, completedAt = Instant.EPOCH)
        val empty = DiaryDay(monday.minusDays(1), " ", Instant.EPOCH)

        val days = entries(diary = listOf(written, completed, empty))

        assertEquals(listOf(tuesday, monday), days.map { it.date })
        assertNull(days.single { it.date == monday }.diary?.completedAt)
    }

    @Test
    fun `entries outside the range are left out`() {
        val points = listOf(event("old", "beer", at(monday.minusDays(1), 12)), event("new", "beer", at(tuesday.plusDays(1), 12)))

        assertEquals(emptyList<DayEntries>(), entries(points = points))
    }
}
