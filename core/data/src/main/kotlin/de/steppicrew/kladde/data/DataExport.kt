@file:Suppress("TooManyFunctions") // One mapping per table keeps the format readable in one place.

package de.steppicrew.kladde.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/**
 * Everything in the database as one JSON document, Kladde's export format 1 (docs/export.md):
 * every table in full, tombstones included, with readable names, ISO-8601 times and real lists, so
 * nothing is lost and no other app is needed to read it.
 */
class DataExport(
    private val db: KladdeDatabase,
) {
    /** The export as UTF-8 JSON, read in one transaction so it is consistent. */
    fun json(
        exportedAt: Instant,
        /** Which app wrote it, such as "Kladde 0.2.0". */
        app: String,
    ): ByteArray =
        db
            .runInTransaction<JSONObject> {
                val dao = db.export()
                JSONObject()
                    .put("format", FORMAT)
                    .put("version", VERSION)
                    .put("exportedAt", exportedAt.toString())
                    .put("app", app)
                    .put("trackers", dao.trackers().array { it.json() })
                    .put("dataPoints", dao.dataPoints().array { it.json() })
                    .put("diaryDays", dao.diaryDays().array { it.json() })
                    .put("labels", dao.labels().array { it.json() })
                    .put("routines", dao.routines().array { it.json() })
                    .put("routineScheduleChanges", dao.scheduleChanges().array { it.json() })
                    .put("routineGroups", dao.groups().array { it.json() })
                    .put("routineCompletions", dao.completions().array { it.json() })
                    .put("routineBlockRules", dao.blockRules().array { it.json() })
                    .put("routineMoves", dao.overrides().array { it.json() })
                    .put("routineExtraDays", dao.extras().array { it.json() })
                    .put("routinePauses", dao.pauses().array { it.json() })
            }.toString(INDENT)
            .toByteArray(Charsets.UTF_8)

    companion object {
        const val FORMAT = "kladde-export"
        const val VERSION = 1
        private const val INDENT = 1
    }
}

private fun <T> List<T>.array(row: (T) -> JSONObject) = JSONArray().also { array -> forEach { array.put(row(it)) } }

/** A JSON object whose nulls stay in it as `null`, so every field of the format is always there. */
private fun obj(vararg fields: Pair<String, Any?>) =
    JSONObject().also { json -> fields.forEach { (k, v) -> json.put(k, v ?: JSONObject.NULL) } }

private fun Long.instant() = Instant.ofEpochMilli(this).toString()

private fun String.list() = JSONArray(if (isEmpty()) emptyList() else split(SUB_TYPE_SEPARATOR))

/** A column holding JSON as text, as JSON again; kept as text if it doesn't parse. */
private fun String.jsonOrText(): Any = runCatching { JSONObject(this) }.getOrDefault(this)

private fun TrackerEntity.json() =
    obj(
        "id" to id,
        "name" to name,
        "type" to type,
        "unit" to unit,
        "createdAt" to createdAt.instant(),
        "subTypes" to subTypes.list(),
        "scaleMin" to scaleMin,
        "scaleMax" to scaleMax,
        "source" to sourcePackage?.let { obj("package" to it, "stream" to sourceStream) },
        "onDayPage" to onDayPage,
        "role" to role,
        "ratingStyle" to ratingStyle,
        "dayOrder" to dayOrder,
    )

private fun DataPointEntity.json() =
    obj(
        "id" to id,
        "trackerId" to trackerId,
        "at" to at.instant(),
        "zone" to zone,
        "day" to day,
        "value" to value,
        "high" to high,
        "end" to end?.instant(),
        "unit" to unit,
        "subType" to subType,
        "note" to note,
        "deleted" to deleted,
        "source" to
            sourcePackage?.let {
                obj("package" to it, "stream" to sourceStream, "id" to sourceId, "rev" to sourceRev, "raw" to sourceRaw?.jsonOrText())
            },
        "imported" to importSystem?.let { obj("system" to it, "app" to importApp, "value" to importValue) },
    )

private fun DiaryDayEntity.json() =
    obj("date" to date, "text" to text, "updatedAt" to updatedAt.instant(), "completedAt" to completedAt?.instant())

private fun SubTypeLabelEntity.json() =
    obj(
        "id" to id,
        "trackerId" to trackerId,
        "key" to key,
        "status" to status,
        "createdAt" to createdAt.instant(),
        "displayName" to displayName,
        "defaults" to defaults.jsonOrText(),
        "attrKeys" to attrKeys.list(),
        "source" to sourcePackage?.let { obj("package" to it, "stream" to sourceStream) },
        "senderLabel" to senderLabel,
        "senderDefaults" to senderDefaults.jsonOrText(),
    )

private fun RoutineEntity.json() =
    obj(
        "id" to id,
        "title" to title,
        "rrule" to rrule,
        "startDate" to startDate,
        "time" to time,
        "timeZone" to timeZone,
        "checkable" to checkable,
        "createdAt" to createdAt.instant(),
        "ignoresPauses" to ignoresPauses,
        "remindMinutesBefore" to remindBefore,
        "inCalendar" to inCalendar,
        "calendarTitle" to calendarTitle,
        "dayPageOffset" to dayPageOffset,
    )

private fun ScheduleVersionEntity.json() = obj("routineId" to routineId, "validFrom" to validFrom, "rrule" to rrule, "time" to time)

private fun RoutineGroupEntity.json() = obj("routineId" to routineId, "name" to name)

private fun RoutineCompletionEntity.json() =
    obj(
        "routineId" to routineId,
        "date" to date,
        "status" to status,
        "recordedAt" to recordedAt.instant(),
        "zone" to zone,
        "doneAt" to doneAt?.instant(),
    )

private fun BlockRuleEntity.json() = obj("routineId" to routineId, "notOnDaysWith" to blockerId)

private fun OccurrenceOverrideEntity.json() =
    obj("routineId" to routineId, "originalDate" to originalDate, "newDate" to newDate, "newTime" to newTime)

private fun RoutineExtraEntity.json() = obj("routineId" to routineId, "date" to date)

private fun RoutinePauseEntity.json() =
    obj(
        "id" to id,
        "from" to fromDate,
        "until" to untilDate,
        "routineIds" to routineIds.list(),
        "groups" to groups.list(),
        "note" to note,
    )
