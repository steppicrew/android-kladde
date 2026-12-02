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
import de.steppicrew.kladde.model.Tracker
import de.steppicrew.kladde.model.TrackerType
import org.json.JSONArray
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
class DataExportTest {
    private val db = KladdeDatabase.inMemory(ApplicationProvider.getApplicationContext())
    private val zone = ZoneId.of("Europe/Berlin")
    private val day = LocalDate.of(2026, 12, 2)
    private val at = Instant.parse("2026-12-02T19:10:00Z")

    @After
    fun close() = db.close()

    private fun export() = JSONObject(String(DataExport(db).json(Instant.parse("2026-12-03T08:00:00Z"), "Kladde test"), Charsets.UTF_8))

    private fun JSONObject.rows(name: String): List<JSONObject> = getJSONArray(name).let { a -> (0 until a.length()).map(a::getJSONObject) }

    @Test
    fun `an empty database exports the header and empty lists`() {
        val json = export()

        assertEquals("kladde-export", json.getString("format"))
        assertEquals(1, json.getInt("version"))
        assertEquals("2026-12-03T08:00:00Z", json.getString("exportedAt"))
        assertEquals("Kladde test", json.getString("app"))
        assertEquals(0, json.getJSONArray("trackers").length())
    }

    @Test
    fun `every table is exported, so a new one can't be forgotten`() {
        val tables =
            db.openHelper.readableDatabase
                .query("SELECT name FROM sqlite_master WHERE type = 'table'")
                .use { cursor ->
                    generateSequence { if (cursor.moveToNext()) cursor.getString(0) else null }.toList()
                }.filterNot { it.startsWith("sqlite_") || it.startsWith("android_") || it == "room_master_table" }

        val exported =
            mapOf(
                "trackers" to "trackers",
                "data_points" to "dataPoints",
                "diary_days" to "diaryDays",
                "sub_type_labels" to "labels",
                "routines" to "routines",
                "routine_schedule_versions" to "routineScheduleChanges",
                "routine_groups" to "routineGroups",
                "routine_completions" to "routineCompletions",
                "block_rules" to "routineBlockRules",
                "occurrence_overrides" to "routineMoves",
                "routine_extras" to "routineExtraDays",
                "routine_pauses" to "routinePauses",
            )
        assertEquals(tables.sorted(), exported.keys.sorted())
        val json = export()
        exported.values.forEach { assertTrue(it, json.has(it)) }
    }

    @Test
    fun `entries keep everything, with readable times and lists`() {
        TrackerRepository(db).save(Tracker("t", "Getränke", TrackerType.COUNTER, "count", Instant.EPOCH, listOf("Pils", "Weizen")))
        val points = DataPointRepository(db)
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
        points.setDayValue(
            DataPoint("s", "sleep", at, zone, value = 6.9, unit = "h", day = day, imported = ImportedFrom("health_connect", "garmin", 6.9)),
        )
        DiaryRepository(db).saveText(day, "Ein schöner Tag", at)

        val json = export()

        val tracker = json.rows("trackers").single()
        assertEquals(JSONArray(listOf("Pils", "Weizen")).toString(), tracker.getJSONArray("subTypes").toString())
        assertEquals("1970-01-01T00:00:00Z", tracker.getString("createdAt"))
        assertTrue(tracker.isNull("source"))
        val beer = json.rows("dataPoints").single { it.getString("id") == "p" }
        assertEquals("2026-12-02T19:10:00Z", beer.getString("at"))
        assertEquals("Europe/Berlin", beer.getString("zone"))
        assertEquals(4.9, beer.getJSONObject("source").getJSONObject("raw").getDouble("abv"), 0.0)
        assertEquals(3, beer.getJSONObject("source").getInt("rev"))
        val sleep = json.rows("dataPoints").single { it.getString("id") == "s" }
        assertEquals("2026-12-02", sleep.getString("day"))
        assertEquals("garmin", sleep.getJSONObject("imported").getString("app"))
        assertEquals("Ein schöner Tag", json.rows("diaryDays").single().getString("text"))
    }

    @Test
    fun `routines come with their schedules, groups, completions, moves, extra days and pauses`() {
        val routines = RoutineRepository(db)
        val sport = Routine("r", "Sport", Recurrence.Daily, day, LocalTime.of(18, 0), true, Instant.EPOCH, groups = setOf("Privat"))
        routines.save(sport, blockers = setOf("choir"))
        routines.complete(RoutineCompletion("r", day, CompletionStatus.DONE, at, zone))
        routines.change("r", day.plusDays(1), day.plusDays(2), null)
        RoutineExtraRepository(db).add(RoutineExtra("r", day.plusDays(9)))
        RoutinePauseRepository(db).save(RoutinePause("pause", day.plusDays(20), null, setOf("r"), "Urlaub"))

        val json = export()

        assertEquals(
            "FREQ=DAILY",
            json
                .rows("routines")
                .single()
                .getString("rrule")
                .removePrefix("RRULE:"),
        )
        assertEquals("Privat", json.rows("routineGroups").single().getString("name"))
        assertEquals("DONE", json.rows("routineCompletions").single().getString("status"))
        assertEquals("choir", json.rows("routineBlockRules").single().getString("notOnDaysWith"))
        assertEquals("2026-12-04", json.rows("routineMoves").single().getString("newDate"))
        assertEquals("2026-12-11", json.rows("routineExtraDays").single().getString("date"))
        val pause = json.rows("routinePauses").single()
        assertTrue(pause.isNull("until"))
        assertEquals("r", pause.getJSONArray("routineIds").getString(0))
    }
}
