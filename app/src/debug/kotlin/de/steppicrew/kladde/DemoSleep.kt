package de.steppicrew.kladde

import android.content.Context
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.metadata.Metadata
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
}
