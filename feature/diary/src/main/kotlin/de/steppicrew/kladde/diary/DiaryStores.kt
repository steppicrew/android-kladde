package de.steppicrew.kladde.diary

import de.steppicrew.kladde.data.DataPointRepository
import de.steppicrew.kladde.data.DiaryRepository
import de.steppicrew.kladde.data.TrackerRepository

/** Where the day page reads and writes. */
class DiaryStores(
    val trackers: TrackerRepository,
    val points: DataPointRepository,
    val diary: DiaryRepository,
)
