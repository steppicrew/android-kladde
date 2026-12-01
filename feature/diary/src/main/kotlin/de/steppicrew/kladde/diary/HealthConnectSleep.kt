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
import de.steppicrew.kladde.model.SleepNight
import de.steppicrew.kladde.model.SleepSession
import de.steppicrew.kladde.model.SleepStage
import de.steppicrew.kladde.model.SleepStageKind
import de.steppicrew.kladde.model.sleepFor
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

    /** The night that ended on [day] in [zone], or null if Health Connect has none (or can't be read). */
    suspend fun night(
        day: LocalDate,
        zone: ZoneId,
    ): SleepNight? {
        // Nights start the evening before; long ones may start earlier still.
        val from = day.minusDays(2).atStartOfDay(zone).toInstant()
        val until = day.plusDays(1).atStartOfDay(zone).toInstant()
        val sessions =
            runCatching {
                client()
                    .readRecords(ReadRecordsRequest(SleepSessionRecord::class, TimeRangeFilter.between(from, until)))
                    .records
                    .map(::session)
            }.onFailure { Log.w(TAG, "health connect: sleep not read (${it.javaClass.simpleName})") }
                .getOrNull() ?: return null
        return sleepFor(day, zone, sessions)
    }

    private fun client() = HealthConnectClient.getOrCreate(context)

    private companion object {
        const val TAG = "Kladde"

        fun session(record: SleepSessionRecord) =
            SleepSession(
                record.startTime,
                record.endTime,
                record.stages.map { SleepStage(it.startTime, it.endTime, kind(it.stage)) },
                record.metadata.dataOrigin.packageName,
            )

        fun kind(stage: Int) =
            when (stage) {
                SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED -> SleepStageKind.AWAKE
                SleepSessionRecord.STAGE_TYPE_OUT_OF_BED -> SleepStageKind.OUT_OF_BED
                SleepSessionRecord.STAGE_TYPE_SLEEPING -> SleepStageKind.ASLEEP
                SleepSessionRecord.STAGE_TYPE_LIGHT -> SleepStageKind.LIGHT
                SleepSessionRecord.STAGE_TYPE_DEEP -> SleepStageKind.DEEP
                SleepSessionRecord.STAGE_TYPE_REM -> SleepStageKind.REM
                else -> SleepStageKind.UNKNOWN
            }
    }
}
