package de.steppicrew.kladde.data

import androidx.test.core.app.ApplicationProvider
import de.steppicrew.kladde.model.DataPoint
import de.steppicrew.kladde.model.DayState
import de.steppicrew.kladde.model.ImportedFrom
import de.steppicrew.kladde.model.Tracker
import de.steppicrew.kladde.model.TrackerRole
import de.steppicrew.kladde.model.TrackerType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    fun `the day's text is saved, and a blank one removes the day while it is open`() {
        diary.saveText(day, "Sonnig, viel geschafft", Instant.EPOCH)
        assertEquals("Sonnig, viel geschafft", runBlocking { diary.observe(day).first() }?.text)

        diary.saveText(day, " ", Instant.EPOCH)
        assertNull(runBlocking { diary.observe(day).first() })
    }

    @Test
    fun `a day can be completed without text, keeps its text, and is opened again`() {
        diary.setCompleted(day, true, Instant.EPOCH)
        assertEquals(true, runBlocking { diary.observe(day).first() }?.isCompleted)

        diary.saveText(day, "Kurz", Instant.EPOCH.plusSeconds(1))
        assertEquals(true to "Kurz", runBlocking { diary.observe(day).first() }?.let { it.isCompleted to it.text })

        diary.setCompleted(day, false, Instant.EPOCH.plusSeconds(2))
        diary.saveText(day, "", Instant.EPOCH.plusSeconds(3))
        assertNull(runBlocking { diary.observe(day).first() })
    }

    @Test
    fun `a day is completed, started by a value or by text, or not listed`() {
        points.setDayValue(coffee("p1", 2.0, day.minusDays(2)))
        diary.saveText(day.minusDays(1), "Text", Instant.EPOCH)
        diary.setCompleted(day, true, Instant.EPOCH)
        points.setDayValue(coffee("p2", 1.0, day))

        val states = runBlocking { diary.observeStates(day.minusDays(3), day).first() }

        assertEquals(
            mapOf(day.minusDays(2) to DayState.STARTED, day.minusDays(1) to DayState.STARTED, day to DayState.COMPLETED),
            states,
        )
    }

    private fun imported(
        id: String,
        value: Double,
    ) = coffee(id, value, day).copy(imported = ImportedFrom(ImportedFrom.HEALTH_CONNECT, "watch", value))

    private fun stored() = runBlocking { points.observeDay(day).first() }.singleOrNull()

    @Test
    fun `a value taken over follows its source until it is changed by hand, then stays`() {
        assertTrue(points.importDayValue(imported("h1", 7.0)))
        assertTrue(points.importDayValue(imported("h2", 7.5)))
        assertEquals(7.5, stored()?.value)

        points.setDayValue(coffee("p1", 8.0, day))
        assertEquals(true to "watch", stored()?.let { it.isEdited to it.imported?.app })

        assertFalse(points.importDayValue(imported("h3", 6.0)))
        assertEquals(8.0, stored()?.value)
    }

    @Test
    fun `a value entered by hand is never overwritten by a taken over one`() {
        points.setDayValue(coffee("p1", 2.0, day))

        assertFalse(points.importDayValue(imported("h1", 7.0)))
        assertEquals(null to 2.0, stored()?.let { it.imported to it.value })
    }

    @Test
    fun `a value taken over and cleared does not come back, and can be entered again`() {
        points.importDayValue(imported("h1", 7.0))
        points.setDayValue(imported("x", 0.0), clear = true)
        assertNull(stored())

        assertFalse(points.importDayValue(imported("h2", 7.0)))
        assertNull(stored())

        points.setDayValue(coffee("p1", 6.5, day))
        assertEquals(6.5, stored()?.value)
    }

    @Test
    fun `taking over the same value again changes nothing`() {
        assertTrue(points.importDayValue(imported("h1", 7.0)))
        assertFalse(points.importDayValue(imported("h2", 7.0)))
    }
}
