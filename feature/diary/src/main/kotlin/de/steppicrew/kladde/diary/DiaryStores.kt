package de.steppicrew.kladde.diary

import de.steppicrew.kladde.data.DataPointRepository
import de.steppicrew.kladde.data.DiaryRepository
import de.steppicrew.kladde.data.TrackerRepository
import java.time.LocalDate

/** Where the day page reads and writes. */
class DiaryStores(
    val trackers: TrackerRepository,
    val points: DataPointRepository,
    val diary: DiaryRepository,
    /** Called after the user completed [LocalDate]'s page: ticks off the routines linked to it. */
    val onCompleted: suspend (LocalDate) -> Unit = {},
    /** Sleep from Health Connect, if the user allows it. */
    val sleep: HealthConnectSleep? = null,
)
