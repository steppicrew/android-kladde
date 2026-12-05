@file:Suppress("TooManyFunctions") // One mapping per table, the mirror of DataExport.

package de.steppicrew.kladde.data

import org.json.JSONException
import org.json.JSONObject
import java.time.Instant
import java.time.format.DateTimeParseException

/**
 * Reads an export (docs/export.md) back in, as a merge that only adds: every row whose key the
 * database doesn't have yet is added, every row it has stays as it is, so nothing on the phone is
 * changed or lost, and importing the same file twice adds nothing the second time. Into an empty
 * app this is a full restore.
 *
 * Trackers Kladde itself looks for by role (the day's rating, weather, sleep) are matched by role,
 * not ID: when the phone already made its own, the file's values go into that one.
 */
class DataImport(
    private val db: KladdeDatabase,
) {
    /** What [json] holds, or why it can't be read, without changing anything. */
    fun preview(json: ByteArray): ImportCheck = parse(json) { file -> ImportCheck.Ready(file.summary()) }

    /** Adds what is missing from [json], in one transaction. */
    fun merge(json: ByteArray): ImportCheck =
        parse(json) { file ->
            val (added, kept) = db.runInTransaction<Pair<Int, Int>> { add(file) }
            ImportCheck.Merged(file.summary(), added, kept)
        }

    // A broken field is the answer Damaged; the exception would only repeat file content.
    @Suppress("SwallowedException")
    private fun parse(
        json: ByteArray,
        then: (JSONObject) -> ImportCheck,
    ): ImportCheck {
        val file = runCatching { JSONObject(String(json, Charsets.UTF_8)) }.getOrNull()
        return when {
            file == null || file.optString("format") != DataExport.FORMAT -> ImportCheck.NotAnExport
            file.optInt("version") > DataExport.VERSION -> ImportCheck.TooNew
            else ->
                try {
                    then(file)
                } catch (e: JSONException) {
                    ImportCheck.Damaged
                } catch (e: DateTimeParseException) {
                    ImportCheck.Damaged
                }
        }
    }

    private fun JSONObject.summary() =
        ImportSummary(
            exportedAt = Instant.parse(getString("exportedAt")),
            entries = rows("dataPoints").count { !it.optBoolean("deleted") },
            days = rows("diaryDays").size,
            routines = rows("routines").size,
        )

    /** The rows added and the rows kept because the phone had them already. */
    private fun add(file: JSONObject): Pair<Int, Int> {
        val dao = db.export()
        val byRole = dao.roleTrackers().associateBy { it.role }
        val trackers = file.rows("trackers").map { it.tracker() }
        // A file tracker with a role the phone already has under another ID: use the phone's.
        val sameAs =
            trackers
                .mapNotNull { t -> byRole[t.role]?.takeIf { t.role != null && it.id != t.id }?.let { t.id to it.id } }
                .toMap()
        val tracker = { id: String -> sameAs[id] ?: id }
        val results =
            listOf(
                dao.addTrackers(trackers.filter { it.id !in sameAs }),
                dao.addDataPoints(file.rows("dataPoints").map { it.dataPoint().let { p -> p.copy(trackerId = tracker(p.trackerId)) } }),
                dao.addDiaryDays(file.rows("diaryDays").map { it.diaryDay() }),
                dao.addLabels(file.rows("labels").map { it.label().let { l -> l.copy(trackerId = tracker(l.trackerId)) } }),
                dao.addRoutines(file.rows("routines").map { it.routine() }),
                dao.addScheduleChanges(file.rows("routineScheduleChanges").map { it.scheduleChange() }),
                dao.addGroups(file.rows("routineGroups").map { RoutineGroupEntity(it.getString("routineId"), it.getString("name")) }),
                dao.addCompletions(file.rows("routineCompletions").map { it.completion() }),
                dao.addBlockRules(
                    file.rows("routineBlockRules").map { BlockRuleEntity(it.getString("routineId"), it.getString("notOnDaysWith")) },
                ),
                dao.addOverrides(file.rows("routineMoves").map { it.move() }),
                dao.addExtras(file.rows("routineExtraDays").map { RoutineExtraEntity(it.getString("routineId"), it.getString("date")) }),
                dao.addPauses(file.rows("routinePauses").map { it.pause() }),
            ).flatten()
        val added = results.count { it != -1L }
        return added to results.size - added + sameAs.size
    }
}

/** What an export file holds, shown before it is imported. */
data class ImportSummary(
    val exportedAt: Instant,
    val entries: Int,
    val days: Int,
    val routines: Int,
)

sealed interface ImportCheck {
    data class Ready(
        val summary: ImportSummary,
    ) : ImportCheck

    data class Merged(
        val summary: ImportSummary,
        val added: Int,
        val kept: Int,
    ) : ImportCheck

    /** Not Kladde's export format. */
    data object NotAnExport : ImportCheck

    /** Written by a newer Kladde, in a format this one doesn't know. */
    data object TooNew : ImportCheck

    /** Kladde's format, but a field is missing or wrong. */
    data object Damaged : ImportCheck
}

private fun JSONObject.rows(name: String): List<JSONObject> =
    optJSONArray(name)?.let { a -> (0 until a.length()).map(a::getJSONObject) } ?: emptyList()

private fun JSONObject.text(name: String): String? = if (isNull(name)) null else getString(name)

private fun JSONObject.long(name: String): Long? = if (isNull(name)) null else getLong(name)

private fun JSONObject.int(name: String): Int? = if (isNull(name)) null else getInt(name)

private fun JSONObject.double(name: String): Double? = if (isNull(name)) null else getDouble(name)

private fun JSONObject.millis(name: String): Long = Instant.parse(getString(name)).toEpochMilli()

private fun JSONObject.millisOrNull(name: String): Long? = text(name)?.let { Instant.parse(it).toEpochMilli() }

private fun JSONObject.list(name: String): String =
    optJSONArray(name)?.let { a -> (0 until a.length()).joinToString(SUB_TYPE_SEPARATOR) { a.getString(it) } } ?: ""

private fun JSONObject.obj(name: String): JSONObject? = if (isNull(name)) null else getJSONObject(name)

/** A column holding JSON as text: written as JSON when it parsed, else as text. */
private fun JSONObject.jsonText(name: String): String? = opt(name)?.takeUnless { it == JSONObject.NULL }?.toString()

private fun JSONObject.tracker(): TrackerEntity {
    val source = obj("source")
    return TrackerEntity(
        id = getString("id"),
        name = getString("name"),
        type = getString("type"),
        unit = text("unit"),
        createdAt = millis("createdAt"),
        subTypes = list("subTypes"),
        scaleMin = long("scaleMin"),
        scaleMax = long("scaleMax"),
        sourcePackage = source?.text("package"),
        sourceStream = source?.text("stream"),
        onDayPage = optBoolean("onDayPage"),
        role = text("role"),
        ratingStyle = text("ratingStyle"),
        dayOrder = long("dayOrder")?.toInt(),
    )
}

private fun JSONObject.dataPoint(): DataPointEntity {
    val source = obj("source")
    val imported = obj("imported")
    return DataPointEntity(
        id = getString("id"),
        trackerId = getString("trackerId"),
        at = millis("at"),
        zone = getString("zone"),
        value = double("value"),
        high = double("high"),
        end = millisOrNull("end"),
        unit = text("unit"),
        subType = text("subType"),
        note = text("note"),
        sourcePackage = source?.text("package"),
        sourceStream = source?.text("stream"),
        sourceId = source?.text("id"),
        sourceRev = source?.long("rev"),
        sourceRaw = source?.jsonText("raw"),
        deleted = optBoolean("deleted"),
        day = text("day"),
        importSystem = imported?.text("system"),
        importApp = imported?.text("app"),
        importValue = imported?.double("value"),
    )
}

private fun JSONObject.diaryDay() = DiaryDayEntity(getString("date"), text("text") ?: "", millis("updatedAt"), millisOrNull("completedAt"))

private fun JSONObject.label(): SubTypeLabelEntity {
    val source = obj("source")
    return SubTypeLabelEntity(
        id = getString("id"),
        trackerId = getString("trackerId"),
        key = getString("key"),
        status = getString("status"),
        createdAt = millis("createdAt"),
        displayName = text("displayName"),
        defaults = jsonText("defaults") ?: "{}",
        attrKeys = list("attrKeys"),
        sourcePackage = source?.text("package"),
        sourceStream = source?.text("stream"),
        senderLabel = text("senderLabel"),
        senderDefaults = jsonText("senderDefaults") ?: "{}",
    )
}

private fun JSONObject.routine() =
    RoutineEntity(
        id = getString("id"),
        title = getString("title"),
        rrule = getString("rrule"),
        startDate = getString("startDate"),
        time = text("time"),
        checkable = getBoolean("checkable"),
        createdAt = millis("createdAt"),
        ignoresPauses = optBoolean("ignoresPauses"),
        timeZone = text("timeZone"),
        remindBefore = int("remindMinutesBefore"),
        inCalendar = optBoolean("inCalendar"),
        calendarTitle = text("calendarTitle"),
        dayPageOffset = int("dayPageOffset"),
    )

private fun JSONObject.scheduleChange() =
    ScheduleVersionEntity(getString("routineId"), getString("validFrom"), getString("rrule"), text("time"))

private fun JSONObject.completion() =
    RoutineCompletionEntity(
        getString("routineId"),
        getString("date"),
        getString("status"),
        millis("recordedAt"),
        getString("zone"),
        millisOrNull("doneAt"),
    )

private fun JSONObject.move() =
    OccurrenceOverrideEntity(getString("routineId"), getString("originalDate"), text("newDate"), text("newTime"))

private fun JSONObject.pause() =
    RoutinePauseEntity(getString("id"), getString("from"), text("until"), list("routineIds"), text("note") ?: "", list("groups"))
