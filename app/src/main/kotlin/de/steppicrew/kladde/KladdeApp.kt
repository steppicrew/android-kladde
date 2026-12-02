package de.steppicrew.kladde

import android.app.Application
import de.steppicrew.adx.receiver.AdxReceiver
import de.steppicrew.kladde.adx.KladdeAdxHost
import de.steppicrew.kladde.adx.KladdeAdxStore
import de.steppicrew.kladde.adx.LabelNotifications
import de.steppicrew.kladde.crypto.Sodium
import de.steppicrew.kladde.data.DataExport
import de.steppicrew.kladde.data.DataImport
import de.steppicrew.kladde.data.DataPointRepository
import de.steppicrew.kladde.data.DiaryRepository
import de.steppicrew.kladde.data.KladdeDatabase
import de.steppicrew.kladde.data.RoutineExtraRepository
import de.steppicrew.kladde.data.RoutineHistoryRepository
import de.steppicrew.kladde.data.RoutinePauseRepository
import de.steppicrew.kladde.data.RoutineRepository
import de.steppicrew.kladde.data.SubTypeLabelRepository
import de.steppicrew.kladde.data.TrackerRepository
import de.steppicrew.kladde.diary.DiaryStores
import de.steppicrew.kladde.diary.HealthConnectSleep
import de.steppicrew.kladde.model.CompletionStatus
import de.steppicrew.kladde.model.RoutineCompletion
import de.steppicrew.kladde.model.answeredByDayPage
import de.steppicrew.kladde.routines.CalendarMirror
import de.steppicrew.kladde.routines.Reminders
import de.steppicrew.kladde.routines.RoutinesHost
import de.steppicrew.kladde.vault.AndroidSodium
import de.steppicrew.kladde.vault.AppVault
import de.steppicrew.kladde.vault.Gate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Wires the app by hand until DI is set up. */
class KladdeApp :
    Application(),
    KladdeAdxHost,
    RoutinesHost {
    /** libsodium, shared by the vault and the export. */
    val sodium: Sodium by lazy { AndroidSodium() }
    val vault by lazy { AppVault(this, sodium) }
    val gate by lazy { Gate(this) }

    /** Encrypted once a vault exists; opening it while locked throws (receivers check first). */
    private val database by lazy {
        val key = vault.databaseKey()
        try {
            KladdeDatabase.open(this, key)
        } finally {
            key?.fill(0)
        }
    }
    override val vaultLock get() = vault
    override val trackerRepository by lazy { TrackerRepository(database) }
    val dataPointRepository by lazy { DataPointRepository(database) }
    override val subTypeLabelRepository by lazy { SubTypeLabelRepository(database) }
    override val routineRepository by lazy { RoutineRepository(database) }
    override val routinePauseRepository by lazy { RoutinePauseRepository(database) }
    override val routineExtraRepository by lazy { RoutineExtraRepository(database) }
    val routineHistoryRepository by lazy { RoutineHistoryRepository(database) }
    val dataExport by lazy { DataExport(database) }
    val dataImport by lazy { DataImport(database) }
    val diaryStores by lazy {
        DiaryStores(
            trackerRepository,
            dataPointRepository,
            DiaryRepository(database),
            onCompleted = ::answerDayPage,
            sleep = HealthConnectSleep(this),
        )
    }

    /** Ticks off the routines linked to [day]'s page, so their reminders stay away. */
    private suspend fun answerDayPage(day: LocalDate) {
        val today = LocalDate.now()
        for (occurrence in reminders.plan(today).answeredByDayPage(day, today)) {
            routineRepository.complete(
                RoutineCompletion(
                    occurrence.routine.id,
                    occurrence.originalDate,
                    CompletionStatus.DONE,
                    Instant.now(),
                    ZoneId.systemDefault(),
                ),
            )
        }
    }

    override val reminders by lazy { Reminders(this, routineRepository, routinePauseRepository, routineExtraRepository) }
    override val calendarMirror by lazy { CalendarMirror(this, reminders) }

    /** Lives as long as the process: keeps the reminder alarms in step with the routines. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        val labelNotifications = LabelNotifications(this)
        AdxReceiver.init(
            this,
            DeferredAdxStore(vault) {
                KladdeAdxStore(vault, trackerRepository, dataPointRepository, subTypeLabelRepository, listener = labelNotifications)
            },
        )
        DayShortcut.publish(this)
        // Locked only after a lost device slot: the alarms and calendar follow once the user unlocks.
        scope.launch {
            vault.state.first { it != AppVault.State.LOCKED }
            reminders.watch(scope)
            calendarMirror.watch(scope)
        }
    }
}
