package de.steppicrew.kladde.diary

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.steppicrew.kladde.data.TrackerRepository
import de.steppicrew.kladde.model.Ids
import de.steppicrew.kladde.model.SLEEP_ROLES
import de.steppicrew.kladde.model.Tracker
import de.steppicrew.kladde.model.TrackerRole
import de.steppicrew.kladde.model.TrackerType
import de.steppicrew.kladde.model.WEATHER_ROLES
import de.steppicrew.kladde.model.WEATHER_SKIES
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Instant

/** "Felder verwalten", from the menu: the day page's fields, weather and sleep. */
@Composable
fun ManageFields(
    stores: DiaryStores,
    onDone: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val io = { block: () -> Unit -> scope.launch(Dispatchers.IO) { block() } }
    val fields by stores.trackers.observeDayFields().collectAsStateWithLifecycle(emptyList())
    val weatherNames = WEATHER_ROLES.associateWith { stringResource(weatherName(it)) }
    FieldsScreen(
        fields,
        sleep = {
            SleepSection(
                stores.sleep,
                stores.trackers,
                onPage = fields.map { it.role }.containsAll(SLEEP_ROLES),
            ) { block -> scope.launch { block() } }
        },
        onSave = { tracker -> io { stores.trackers.save(tracker) } },
        onOrder = { ids -> io { stores.trackers.orderDayFields(ids) } },
        onAddWeather =
            {
                io { stores.trackers.addWeather(weatherNames) }
                Unit
            }.takeUnless { fields.map { it.role }.containsAll(WEATHER_ROLES) },
    ) { onDone() }
}

/** The weather fields, named [names]: made where missing, asked again where the user had stopped them. */
private fun TrackerRepository.addWeather(names: Map<TrackerRole, String>) {
    for (role in WEATHER_ROLES) {
        val sky = role == TrackerRole.WEATHER_SKY
        val tracker =
            ensureRole(role) {
                Tracker(
                    Ids.newId(),
                    names.getValue(role),
                    if (sky) TrackerType.CHOICE else TrackerType.NUMBER,
                    CELSIUS.takeUnless { sky },
                    Instant.now(),
                    subTypes = if (sky) WEATHER_SKIES else emptyList(),
                    onDayPage = true,
                )
            }
        if (!tracker.onDayPage) save(tracker.copy(onDayPage = true))
    }
}

private fun weatherName(role: TrackerRole) =
    when (role) {
        TrackerRole.WEATHER_LOW -> R.string.diary_weather_low
        TrackerRole.WEATHER_HIGH -> R.string.diary_weather_high
        else -> R.string.diary_weather_sky
    }

private const val CELSIUS = "°C"
