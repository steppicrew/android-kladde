package de.steppicrew.kladde.data

import androidx.test.core.app.ApplicationProvider
import de.steppicrew.kladde.model.DataPoint
import de.steppicrew.kladde.model.DiaryDay
import de.steppicrew.kladde.model.Tracker
import de.steppicrew.kladde.model.TrackerRole
import de.steppicrew.kladde.model.TrackerType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DayPageRepositoryTest {
    private val db = KladdeDatabase.inMemory(ApplicationProvider.getApplicationContext())
    private val trackers = TrackerRepository(db)
    private val points = DataPointRepository(db)
    private val diary = DiaryRepository(db)
    private val day = LocalDate.of(2026, 12, 1)

    @After
    fun close() = db.close()

    private fun coffee(
        id: String,
        value: Double,
        on: LocalDate = day,
    ) = DataPoint(id, "coffee", Instant.parse("2026-12-01T20:00:00Z"), ZoneId.of("Europe/Berlin"), value = value, day = on)

    private fun dayValues(date: LocalDate = day) = runBlocking { points.observeDay(date).first() }

    @Test
    fun `a day value replaces the one before and keeps its id, other days stay`() {
        points.setDayValue(coffee("p1", 2.0))
        points.setDayValue(coffee("p2", 3.0))
        points.setDayValue(coffee("p3", 1.0, day.plusDays(1)))

        assertEquals(listOf("p1" to 3.0), dayValues().map { it.id to it.value })
        assertEquals(1, dayValues(day.plusDays(1)).size)
    }

    @Test
    fun `clearing a day value removes it`() {
        points.setDayValue(coffee("p1", 2.0))
        points.setDayValue(coffee("p2", 0.0), clear = true)

        assertEquals(emptyList<DataPoint>(), dayValues())
    }

    @Test
    fun `a role's tracker is made once, and the day's rating comes first among the fields`() {
        val own = Tracker("coffee", "Kaffee", TrackerType.NUMBER, null, Instant.EPOCH, onDayPage = true)
        trackers.save(own)
        val rating = {
            Tracker(
                "r",
                "Wie war dein Tag?",
                TrackerType.SCALE,
                null,
                Instant.EPOCH.plusSeconds(1),
                scaleMin = 1,
                scaleMax = 5,
                onDayPage = true,
            )
        }

        val first = trackers.ensureRole(TrackerRole.DAY_RATING, rating)
        val again = trackers.ensureRole(TrackerRole.DAY_RATING) { error("made twice") }

        assertEquals(first, again)
        assertEquals(listOf("r", "coffee"), runBlocking { trackers.observeDayFields().first() }.map { it.id })
    }

    @Test
    fun `the day's text is saved, and a blank one removes it`() {
        diary.save(DiaryDay(day, "Sonnig, viel geschafft", Instant.EPOCH))
        assertEquals("Sonnig, viel geschafft", runBlocking { diary.observe(day).first() }?.text)

        diary.save(DiaryDay(day, " ", Instant.EPOCH))
        assertNull(runBlocking { diary.observe(day).first() })
    }
}
