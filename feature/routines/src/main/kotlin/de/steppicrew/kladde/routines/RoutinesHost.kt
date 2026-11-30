package de.steppicrew.kladde.routines

import de.steppicrew.kladde.data.RoutineExtraRepository
import de.steppicrew.kladde.data.RoutinePauseRepository
import de.steppicrew.kladde.data.RoutineRepository
import de.steppicrew.kladde.model.VaultLock

/** What the app gives the routine receivers, which have no screen to be handed it. */
interface RoutinesHost {
    /** Locked: the database can't be opened, so receivers leave it alone. */
    val vaultLock: VaultLock
    val routineRepository: RoutineRepository
    val routinePauseRepository: RoutinePauseRepository
    val routineExtraRepository: RoutineExtraRepository
    val reminders: Reminders
    val calendarMirror: CalendarMirror
}
