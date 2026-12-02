package de.steppicrew.kladde

import android.content.Context
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import de.steppicrew.kladde.diary.stageKind
import de.steppicrew.kladde.model.HISTORY_DAYS
import de.steppicrew.kladde.model.SleepSession
import de.steppicrew.kladde.model.SleepStage
import de.steppicrew.kladde.model.nightReport
import kotlinx.coroutines.runBlocking
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId

/**
 * Debug builds only (`cmd sleep:demo`): writes a made-up night ending this morning into Health
 * Connect, as a sleep app would, to try the import on the emulator. Needs WRITE_SLEEP, declared in
 * the debug manifest only and granted with `pm grant`.
 */
@Suppress("MagicNumber") // Made-up times, read as they stand.
object DemoSleep {
    fun write(context: Context) =
        runBlocking {
            val zone = ZoneId.systemDefault()
            val start =
                LocalDate
                    .now()
                    .minusDays(1)
                    .atTime(23, 0)
                    .atZone(zone)
                    .toInstant()
            val offset = zone.rules.getOffset(start)
            // 7 h 30 min: 1 h light, 1 h 30 deep, 30 min awake, 4 h 30 REM / light.
            val stages =
                listOf(
                    60L to SleepSessionRecord.STAGE_TYPE_LIGHT,
                    90L to SleepSessionRecord.STAGE_TYPE_DEEP,
                    30L to SleepSessionRecord.STAGE_TYPE_AWAKE,
                    150L to SleepSessionRecord.STAGE_TYPE_REM,
                    120L to SleepSessionRecord.STAGE_TYPE_LIGHT,
                ).runningFold(start to null as SleepSessionRecord.Stage?) { (at, _), (minutes, type) ->
                    val end = at + Duration.ofMinutes(minutes)
                    end to SleepSessionRecord.Stage(at, end, type)
                }.mapNotNull { it.second }
            val record =
                SleepSessionRecord(
                    startTime = start,
                    startZoneOffset = offset,
                    endTime = stages.last().endTime,
                    endZoneOffset = offset,
                    metadata = Metadata.manualEntry(),
                    stages = stages,
                )
            runCatching { HealthConnectClient.getOrCreate(context).insertRecords(listOf(record)) }
                .onSuccess { Log.i("Kladde", "sleep:demo written") }
                .onFailure { Log.w("Kladde", "sleep:demo failed (${it.javaClass.simpleName})") }
        }

    /**
     * `cmd sleep:show`: logs the nights that ended in the last three days as Health Connect has
     * them (app, minutes per stage) and what Kladde makes of them, to check the import.
     */
    fun show(context: Context) =
        runBlocking {
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now()
            val from = today.minusDays(HISTORY_DAYS + 4).atStartOfDay(zone).toInstant()
            val records =
                runCatching {
                    HealthConnectClient
                        .getOrCreate(context)
                        .readRecords(ReadRecordsRequest(SleepSessionRecord::class, TimeRangeFilter.after(from)))
                        .records
                }.onFailure { Log.w("Kladde", "sleep:show failed (${it.javaClass.simpleName})") }.getOrNull() ?: return@runBlocking
            for (record in records.filter { it.endTime > today.minusDays(3).atStartOfDay(zone).toInstant() }) {
                val minutes =
                    record.stages
                        .groupBy { it.stage }
                        .mapValues { (_, stages) -> stages.sumOf { Duration.between(it.startTime, it.endTime).toMinutes() } }
                Log.i(
                    "Kladde",
                    "sleep:show ${record.metadata.dataOrigin.packageName} ${record.startTime}..${record.endTime} " +
                        "stages(min) " + minutes.entries.joinToString { "${STAGE_NAMES[it.key] ?: it.key}=${it.value}" },
                )
            }
            for (day in (0L..2L).map(today::minusDays)) {
                val sessions =
                    records.map { record ->
                        SleepSession(
                            record.startTime,
                            record.endTime,
                            record.stages.map { SleepStage(it.startTime, it.endTime, stageKind(it.stage)) },
                            record.metadata.dataOrigin.packageName,
                        )
                    }
                nightReport(day, zone, sessions)?.let { (night, rating) ->
                    Log.i(
                        "Kladde",
                        "sleep:show $day asleep=${night.asleep.toMinutes()} min deep=${night.deepShare} rem=${night.remShare} " +
                            "awake=${night.awake?.toMinutes()} min usual=${rating.usual?.toMinutes()} min -> $rating = ${rating.rating}",
                    )
                }
            }
        }

    private val STAGE_NAMES =
        mapOf(
            SleepSessionRecord.STAGE_TYPE_AWAKE to "awake",
            SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED to "awake_in_bed",
            SleepSessionRecord.STAGE_TYPE_OUT_OF_BED to "out_of_bed",
            SleepSessionRecord.STAGE_TYPE_SLEEPING to "sleeping",
            SleepSessionRecord.STAGE_TYPE_LIGHT to "light",
            SleepSessionRecord.STAGE_TYPE_DEEP to "deep",
            SleepSessionRecord.STAGE_TYPE_REM to "rem",
            SleepSessionRecord.STAGE_TYPE_UNKNOWN to "unknown",
        )
}
