package de.steppicrew.kladde.data

import androidx.test.core.app.ApplicationProvider
import de.steppicrew.kladde.model.CompletionStatus
import de.steppicrew.kladde.model.DataPoint
import de.steppicrew.kladde.model.ExternalSource
import de.steppicrew.kladde.model.ImportedFrom
import de.steppicrew.kladde.model.Recurrence
import de.steppicrew.kladde.model.Routine
import de.steppicrew.kladde.model.RoutineCompletion
import de.steppicrew.kladde.model.RoutineExtra
import de.steppicrew.kladde.model.RoutinePause
import de.steppicrew.kladde.model.SubTypeLabel
import de.steppicrew.kladde.model.SubTypeLabelStatus
import de.steppicrew.kladde.model.Tracker
import de.steppicrew.kladde.model.TrackerRole
import de.steppicrew.kladde.model.TrackerType
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DataImportTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val old = KladdeDatabase.inMemory(context)
    private val new = KladdeDatabase.inMemory(context)
    private val zone = ZoneId.of("Europe/Berlin")
    private val day = LocalDate.of(2026, 12, 2)
    private val at = Instant.parse("2026-12-02T19:10:00Z")
    private val exportedAt = Instant.parse("2026-12-03T08:00:00Z")

    @After
    fun close() {
        old.close()
        new.close()
    }

    private fun KladdeDatabase.file() = DataExport(this).json(exportedAt, "Kladde test")

    private fun rating(id: String) =
        Tracker(
            id,
            "Wie war dein Tag?",
            TrackerType.SCALE,
            null,
            Instant.EPOCH,
            scaleMin = 1,
            scaleMax = 5,
            onDayPage = true,
            dayOrder = 0,
            role = TrackerRole.DAY_RATING,
        )

    /** One of everything, on the old phone. */
    private fun fillOld() {
        TrackerRepository(old).save(Tracker("t", "Getränke", TrackerType.COUNTER, null, Instant.EPOCH, listOf("Pils", "Weizen")))
        TrackerRepository(old).save(rating("old-rating"))
        val points = DataPointRepository(old)
        points.upsertExternal(
            DataPoint(
                "p",
                "t",
                at,
                zone,
                value = 1.0,
                subType = "Pils",
                source = ExternalSource("beer.app", "drinks", "e1", 3, """{"abv":4.9}"""),
            ),
        )
        points.setDayValue(DataPoint("r", "old-rating", at, zone, value = 4.0, day = day, imported = ImportedFrom("x", null, 4.0)))
        DiaryRepository(old).saveText(day, "Ein schöner Tag", at)
        DiaryRepository(old).setCompleted(day, true, at)
        SubTypeLabelRepository(old).recordIfNew(
            SubTypeLabel("l", "t", "Weizen", SubTypeLabelStatus.OPEN, at, defaults = mapOf("ml" to 500.0), attrKeys = listOf("ml")),
        )
        val routines = RoutineRepository(old)
        routines.save(
            Routine("r", "Sport", Recurrence.Daily, day, LocalTime.of(18, 0), true, Instant.EPOCH, groups = setOf("Privat")),
            blockers = setOf("choir"),
        )
        routines.complete(RoutineCompletion("r", day, CompletionStatus.DONE, at, zone, at))
        routines.change("r", day.plusDays(1), null)
        RoutineExtraRepository(old).add(RoutineExtra("r", day.plusDays(9)))
        RoutinePauseRepository(old).save(RoutinePause("pause", day.plusDays(20), null, setOf("r"), "Urlaub"))
    }

    @Test
    fun `an export imported into an empty app exports the same again`() {
        fillOld()
        val file = old.file()

        val result = DataImport(new).merge(file)

        assertTrue(result.toString(), result is ImportCheck.Merged)
        assertEquals(JSONObject(String(file)).toString(2), JSONObject(String(new.file())).toString(2))
    }

    @Test
    fun `importing twice adds nothing the second time`() {
        fillOld()
        val file = old.file()
        val first = DataImport(new).merge(file) as ImportCheck.Merged

        val second = DataImport(new).merge(file) as ImportCheck.Merged

        assertEquals(0, second.added)
        assertEquals(first.added, second.kept)
    }

    @Test
    fun `the phone's own rows stay, the day rating goes into the phone's field`() {
        fillOld()
        TrackerRepository(new).save(rating("new-rating"))
        DiaryRepository(new).saveText(day, "Neuer Text", at)

        DataImport(new).merge(old.file())

        val json = JSONObject(String(new.file()))
        val trackers = json.getJSONArray("trackers")
        assertEquals(listOf("new-rating", "t"), (0 until trackers.length()).map { trackers.getJSONObject(it).getString("id") }.sorted())
        val points = json.getJSONArray("dataPoints")
        val value = (0 until points.length()).map(points::getJSONObject).single { it.getString("id") == "r" }
        assertEquals("new-rating", value.getString("trackerId"))
        assertEquals("Neuer Text", json.getJSONArray("diaryDays").getJSONObject(0).getString("text"))
    }

    @Test
    fun `the preview counts without changing anything`() {
        fillOld()

        val preview = DataImport(new).preview(old.file()) as ImportCheck.Ready

        assertEquals(ImportSummary(exportedAt, entries = 2, days = 1, routines = 1), preview.summary)
        assertEquals(0, JSONObject(String(new.file())).getJSONArray("trackers").length())
    }

    @Test
    fun `other files are refused`() {
        assertEquals(ImportCheck.NotAnExport, DataImport(new).merge("""{"format":"something"}""".toByteArray()))
        assertEquals(ImportCheck.NotAnExport, DataImport(new).merge("not json".toByteArray()))
        assertEquals(ImportCheck.TooNew, DataImport(new).merge("""{"format":"kladde-export","version":2}""".toByteArray()))
        assertEquals(
            ImportCheck.Damaged,
            DataImport(new).merge("""{"format":"kladde-export","version":1,"exportedAt":"gestern"}""".toByteArray()),
        )
    }
}
