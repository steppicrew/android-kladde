package de.steppicrew.kladde.diary

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.activity.result.contract.ActivityResultContract
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import de.steppicrew.kladde.model.HISTORY_DAYS
import de.steppicrew.kladde.model.NightReport
import de.steppicrew.kladde.model.SleepSession
import de.steppicrew.kladde.model.SleepStage
import de.steppicrew.kladde.model.SleepStageKind
import de.steppicrew.kladde.model.nightReport
import java.time.LocalDate
import java.time.ZoneId

/**
 * Sleep from Health Connect, Android's store of health data on the device: read only, and only
 * with the user's permission. Nothing here touches the network.
 */
class HealthConnectSleep(
    private val context: Context,
) {
    /** Health Connect is on the device and up to date. */
    val isAvailable: Boolean get() = HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE

    /** All Kladde asks for: reading sleep. */
    val permissions: Set<String> = setOf(HealthPermission.getReadPermission(SleepSessionRecord::class))

    fun permissionContract(): ActivityResultContract<Set<String>, Set<String>> =
        PermissionController.createRequestPermissionResultContract()

    /** Health Connect's own screen, where the user can see and take back the permission. */
    val settingsIntent: Intent get() = Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)

    suspend fun isAllowed(): Boolean =
        isAvailable &&
            runCatching { client().permissionController.getGrantedPermissions().containsAll(permissions) }.getOrDefault(false)

    /**
     * The night that ended on [day] in [zone] with its rating, which compares it with the nights of
     * the [HISTORY_DAYS] days before; null if Health Connect has none (or can't be read).
     */
    suspend fun night(
        day: LocalDate,
        zone: ZoneId,
    ): NightReport? {
        // Nights start the evening before; long ones may start earlier still.
        val from = day.minusDays(HISTORY_DAYS + 2).atStartOfDay(zone).toInstant()
        val until = day.plusDays(1).atStartOfDay(zone).toInstant()
        val sessions =
            runCatching {
                readAll(TimeRangeFilter.between(from, until))
            }.onFailure { Log.w(TAG, "health connect: sleep not read (${it.javaClass.simpleName})") }
                .getOrNull() ?: return null
        return nightReport(day, zone, sessions)
    }

    /** All sessions in [range], page by page: a month of nights may not fit one page. */
    private suspend fun readAll(range: TimeRangeFilter): List<SleepSession> {
        val sessions = mutableListOf<SleepSession>()
        var page: String? = null
        do {
            val response = client().readRecords(ReadRecordsRequest(SleepSessionRecord::class, range, pageToken = page))
            sessions += response.records.map(::session)
            page = response.pageToken
        } while (page != null)
        return sessions
    }

    private fun client() = HealthConnectClient.getOrCreate(context)

    private companion object {
        const val TAG = "Kladde"

        fun session(record: SleepSessionRecord) =
            SleepSession(
                record.startTime,
                record.endTime,
                record.stages.map { SleepStage(it.startTime, it.endTime, stageKind(it.stage)) },
                record.metadata.dataOrigin.packageName,
            )
    }
}

/** A Health Connect sleep stage as Kladde tells them apart. */
fun stageKind(stage: Int) =
    when (stage) {
        SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED -> SleepStageKind.AWAKE
        SleepSessionRecord.STAGE_TYPE_OUT_OF_BED -> SleepStageKind.OUT_OF_BED
        SleepSessionRecord.STAGE_TYPE_SLEEPING -> SleepStageKind.ASLEEP
        SleepSessionRecord.STAGE_TYPE_LIGHT -> SleepStageKind.LIGHT
        SleepSessionRecord.STAGE_TYPE_DEEP -> SleepStageKind.DEEP
        SleepSessionRecord.STAGE_TYPE_REM -> SleepStageKind.REM
        else -> SleepStageKind.UNKNOWN
    }
