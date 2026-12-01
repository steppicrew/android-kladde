package de.steppicrew.kladde.diary

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.steppicrew.kladde.data.DataPointRepository
import de.steppicrew.kladde.data.TrackerRepository
import de.steppicrew.kladde.model.DataPoint
import de.steppicrew.kladde.model.Ids
import de.steppicrew.kladde.model.ImportedFrom
import de.steppicrew.kladde.model.RATING_MAX
import de.steppicrew.kladde.model.RATING_MIN
import de.steppicrew.kladde.model.RatingStyle
import de.steppicrew.kladde.model.SLEEP_ROLES
import de.steppicrew.kladde.model.Tracker
import de.steppicrew.kladde.model.TrackerRole
import de.steppicrew.kladde.model.TrackerType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * "Schlaf" under the fields: add the two sleep fields, by hand or taken over from Health Connect
 * (which asks for the permission), or open Health Connect to see or take back the permission.
 */
@Composable
internal fun SleepSection(
    sleep: HealthConnectSleep?,
    trackers: TrackerRepository,
    onPage: Boolean,
    io: (suspend () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val names = SLEEP_ROLES.associateWith { stringResource(sleepName(it)) }
    var asked by remember { mutableIntStateOf(0) }
    val allowed by produceState(false, sleep, asked) { value = sleep?.isAllowed() == true }
    val launcher =
        sleep?.let { source ->
            rememberLauncherForActivityResult(source.permissionContract()) { asked++ }
        }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.diary_sleep), style = MaterialTheme.typography.titleSmall)
        if (!onPage) TextButton(onClick = { io { trackers.addSleep(names) } }) { Text(stringResource(R.string.diary_sleep_add)) }
        when {
            sleep == null || !sleep.isAvailable ->
                Text(
                    stringResource(R.string.diary_sleep_unavailable),
                    style = MaterialTheme.typography.bodySmall,
                )
            allowed -> {
                Text(stringResource(R.string.diary_sleep_allowed), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { runCatching { context.startActivity(sleep.settingsIntent) } }) {
                    Text(stringResource(R.string.diary_sleep_settings))
                }
            }
            else -> {
                TextButton(onClick = {
                    io { trackers.addSleep(names) }
                    launcher?.launch(sleep.permissions)
                }) { Text(stringResource(R.string.diary_sleep_connect)) }
                Text(stringResource(R.string.diary_sleep_connect_hint), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/**
 * Takes over the sleep that ended on [date] from Health Connect into the sleep fields, when they
 * are on the page and the user allowed it. A value entered, changed or cleared by hand stays.
 */
@Composable
internal fun SleepImport(
    sleep: HealthConnectSleep?,
    points: DataPointRepository,
    date: LocalDate,
    fields: List<Tracker>,
) {
    val duration = fields.firstOrNull { it.role == TrackerRole.SLEEP_DURATION }
    val quality = fields.firstOrNull { it.role == TrackerRole.SLEEP_QUALITY }
    LaunchedEffect(sleep, date, duration?.id, quality?.id) {
        val wanted = duration != null || quality != null
        if (sleep == null || !wanted || !sleep.isAllowed()) return@LaunchedEffect
        val zone = ZoneId.systemDefault()
        val night = sleep.night(date, zone) ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            duration?.let { points.importDayValue(taken(it, date, zone, night.hours, night.app)) }
            val rating = night.quality
            if (quality != null && rating != null) points.importDayValue(taken(quality, date, zone, rating.toDouble(), night.app))
        }
    }
}

private fun taken(
    tracker: Tracker,
    date: LocalDate,
    zone: ZoneId,
    value: Double,
    app: String,
) = DataPoint(
    id = Ids.newId(),
    trackerId = tracker.id,
    at = Instant.now(),
    zone = zone,
    value = value,
    unit = tracker.unit,
    day = date,
    imported = ImportedFrom(ImportedFrom.HEALTH_CONNECT, app, value),
)

/** Where a value was taken over from, e.g. "Aus Health Connect (Fitbit), von Hand geändert"; null if entered here. */
@Composable
internal fun sourceText(point: DataPoint?): String? {
    val imported = point?.imported ?: return null
    val app = appLabel(LocalContext.current, imported.app)
    return stringResource(if (point.isEdited) R.string.diary_source_health_connect_edited else R.string.diary_source_health_connect, app)
}

/** The app's name if Kladde may see it, else its package name. */
@Suppress("DEPRECATION") // The flags overload needs API 33; this one works on every version.
private fun appLabel(
    context: Context,
    packageName: String?,
): String {
    val name = packageName ?: return "?"
    return runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(name, 0)).toString()
    }.getOrDefault(name)
}

/** The sleep fields, named [names]: made where missing, asked again where the user had stopped them. */
private suspend fun TrackerRepository.addSleep(names: Map<TrackerRole, String>) =
    withContext(Dispatchers.IO) {
        for (role in SLEEP_ROLES) {
            val rating = role == TrackerRole.SLEEP_QUALITY
            val tracker =
                ensureRole(role) {
                    Tracker(
                        Ids.newId(),
                        names.getValue(role),
                        if (rating) TrackerType.SCALE else TrackerType.NUMBER,
                        HOURS.takeUnless { rating },
                        Instant.now(),
                        scaleMin = RATING_MIN.takeIf { rating },
                        scaleMax = RATING_MAX.takeIf { rating },
                        onDayPage = true,
                        ratingStyle = RatingStyle.FACES,
                    )
                }
            if (!tracker.onDayPage) save(tracker.copy(onDayPage = true))
        }
    }

private fun sleepName(role: TrackerRole) =
    if (role ==
        TrackerRole.SLEEP_QUALITY
    ) {
        R.string.diary_sleep_quality
    } else {
        R.string.diary_sleep_duration
    }

private const val HOURS = "h"
