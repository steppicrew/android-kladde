package de.steppicrew.kladde.data

import androidx.test.core.app.ApplicationProvider
import de.steppicrew.kladde.model.DataPoint
import de.steppicrew.kladde.model.ExternalSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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
class DataPointRepositoryTest {
    private val db = KladdeDatabase.inMemory(ApplicationProvider.getApplicationContext())
    private val points = DataPointRepository(db)

    @After
    fun close() = db.close()

    private fun beer(
        id: String,
        rev: Long,
        sub: String,
    ) = DataPoint(
        id = id,
        trackerId = "t1",
        at = Instant.parse("2026-11-25T18:00:00Z"),
        zone = ZoneId.of("Europe/Berlin"),
        value = 1.0,
        unit = "count",
        subType = sub,
        source = ExternalSource("beer.app", "drinks.beer", "e1", rev, "{}"),
    )

    private fun recent() = runBlocking { points.observeRecent(10).first() }

    @Test
    fun `an unseen entry has no rev`() {
        assertNull(points.externalRev("beer.app", "drinks.beer", "e1"))
    }

    @Test
    fun `an upsert replaces the entry with the same source key and keeps its id`() {
        points.upsertExternal(beer("p1", 1, "Pils"))
        points.upsertExternal(beer("p2", 2, "Weizen"))

        val stored = recent().single()
        assertEquals("p1", stored.id)
        assertEquals("Weizen", stored.subType)
        assertEquals(2L, points.externalRev("beer.app", "drinks.beer", "e1"))
    }

    @Test
    fun `a delete leaves a hidden tombstone with its rev`() {
        points.upsertExternal(beer("p1", 1, "Pils"))
        points.deleteExternal("p2", "t1", ExternalSource("beer.app", "drinks.beer", "e1", 3))

        assertTrue(recent().isEmpty())
        assertEquals(3L, points.externalRev("beer.app", "drinks.beer", "e1"))
    }

    @Test
    fun `a delete of an unseen entry still leaves a tombstone`() {
        points.deleteExternal("p9", "t1", ExternalSource("beer.app", "drinks.beer", "e1", 5))

        assertEquals(5L, points.externalRev("beer.app", "drinks.beer", "e1"))
    }

    @Test
    fun `entries between two days are their day values and other entries with a day to spare`() {
        val zone = ZoneId.of("Europe/Berlin")
        val from = LocalDate.of(2026, 11, 20)
        val to = LocalDate.of(2026, 11, 25)

        fun event(
            id: String,
            at: String,
        ) = points.upsertExternal(
            beer(id, 1, "Pils").copy(at = Instant.parse(at), source = ExternalSource("beer.app", "drinks.beer", id, 1, "{}")),
        )
        event("before", "2026-11-18T12:00:00Z")
        event("spare", "2026-11-19T23:30:00Z")
        event("inside", "2026-11-22T12:00:00Z")
        event("after", "2026-11-28T12:00:00Z")
        listOf(from.minusDays(1), from, to).forEach { day ->
            points.setDayValue(DataPoint("d$day", "mood", Instant.parse("2026-11-26T08:00:00Z"), zone, value = 3.0, day = day))
        }

        val found = runBlocking { points.observeBetween(from, to).first() }.map { it.id }.toSet()

        assertEquals(setOf("spare", "inside", "d$from", "d$to"), found)
    }
}
