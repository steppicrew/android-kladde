package de.steppicrew.kladde.data

import de.steppicrew.kladde.model.BlockRule
import de.steppicrew.kladde.model.DataPoint
import de.steppicrew.kladde.model.DayState
import de.steppicrew.kladde.model.DiaryDay
import de.steppicrew.kladde.model.ExternalSource
import de.steppicrew.kladde.model.OccurrenceOverride
import de.steppicrew.kladde.model.Routine
import de.steppicrew.kladde.model.RoutineCompletion
import de.steppicrew.kladde.model.RoutineExtra
import de.steppicrew.kladde.model.RoutinePause
import de.steppicrew.kladde.model.SubTypeLabel
import de.steppicrew.kladde.model.SubTypeLabelStatus
import de.steppicrew.kladde.model.Tracker
import de.steppicrew.kladde.model.TrackerRole
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/** Blocking calls run on the caller's thread; never call them from the main thread. */
class TrackerRepository(
    private val db: KladdeDatabase,
) {
    fun observeAll(): Flow<List<Tracker>> = db.trackers().observeAll().map { list -> list.map { it.toModel() } }

    fun all(): List<Tracker> = db.trackers().all().map { it.toModel() }

    fun find(id: String): Tracker? = db.trackers().find(id)?.toModel()

    fun findBySource(
        packageName: String,
        stream: String,
    ): Tracker? = db.trackers().findBySource(packageName, stream)?.toModel()

    fun save(tracker: Tracker) = db.trackers().save(tracker.toEntity())

    fun observeDayFields(): Flow<List<Tracker>> = db.trackers().observeDayFields().map { list -> list.map { it.toModel() } }

    /** Puts the day page's fields in the order of [ids]. */
    fun orderDayFields(ids: List<String>) =
        db.runInTransaction {
            ids.forEachIndexed { order, id -> db.trackers().setDayOrder(id, order) }
        }

    /** The tracker with [role], made from [create] the first time it is asked for. */
    fun ensureRole(
        role: TrackerRole,
        create: () -> Tracker,
    ): Tracker =
        db.runInTransaction<Tracker> {
            db.trackers().findByRole(role.name)?.toModel() ?: create().copy(role = role).also { save(it) }
        }
}

class DiaryRepository(
    private val db: KladdeDatabase,
) {
    fun observe(date: LocalDate): Flow<DiaryDay?> = db.diary().observe(date.toString()).map { it?.toModel() }

    fun observeRecent(limit: Int): Flow<List<DiaryDay>> = db.diary().observeRecent(limit).map { list -> list.map { it.toModel() } }

    /** The day pages from [from] to [to] that were written or completed. */
    fun observeRange(
        from: LocalDate,
        to: LocalDate,
    ): Flow<List<DiaryDay>> = db.diary().observeRange(from.toString(), to.toString()).map { list -> list.map { it.toModel() } }

    /** Saves the day's text, keeping whether the day is completed; a blank, open day is removed. */
    fun saveText(
        date: LocalDate,
        text: String,
        now: Instant,
    ) = change(date, now) { it.copy(text = text) }

    /** Calls the day done ([completed]) or opens it again, keeping its text. */
    fun setCompleted(
        date: LocalDate,
        completed: Boolean,
        now: Instant,
    ) = change(date, now) { it.copy(completedAt = if (completed) now else null) }

    private fun change(
        date: LocalDate,
        now: Instant,
        edit: (DiaryDay) -> DiaryDay,
    ) = db.runInTransaction {
        val stored = db.diary().find(date.toString())?.toModel() ?: DiaryDay(date, "", now)
        val day = edit(stored).copy(updatedAt = now)
        if (day.text.isBlank() && !day.isCompleted) db.diary().delete(date.toString()) else db.diary().save(day.toEntity())
    }

    /** How far each day from [from] to [to] is filled in; days with nothing are left out. */
    fun observeStates(
        from: LocalDate,
        to: LocalDate,
    ): Flow<Map<LocalDate, DayState>> =
        combine(
            db.diary().observeRange(from.toString(), to.toString()),
            db.dataPoints().observeDaysWithValues(from.toString(), to.toString()),
        ) { days, withValues ->
            val started = withValues.map(LocalDate::parse).associateWith { DayState.STARTED }
            started + days.associate { LocalDate.parse(it.date) to if (it.completedAt != null) DayState.COMPLETED else DayState.STARTED }
        }
}

class DataPointRepository(
    private val db: KladdeDatabase,
) {
    fun observeRecent(limit: Int): Flow<List<DataPoint>> = db.dataPoints().observeRecent(limit).map { list -> list.map { it.toModel() } }

    /**
     * Everything that may belong to the days [from] to [to]: their day values, and other entries
     * with a day to spare on both sides, as an entry's day depends on the zone it was recorded in.
     */
    fun observeBetween(
        from: LocalDate,
        to: LocalDate,
    ): Flow<List<DataPoint>> =
        db
            .dataPoints()
            .observeBetween(
                from.toString(),
                to.toString(),
                from
                    .minusDays(1)
                    .atStartOfDay(ZoneOffset.UTC)
                    .toInstant()
                    .toEpochMilli(),
                to
                    .plusDays(2)
                    .atStartOfDay(ZoneOffset.UTC)
                    .toInstant()
                    .toEpochMilli(),
            ).map { list -> list.map { it.toModel() } }

    /** The day page's values of [day]. */
    fun observeDay(day: LocalDate): Flow<List<DataPoint>> =
        db.dataPoints().observeDay(day.toString()).map { list -> list.map { it.toModel() } }

    /**
     * Sets the value of [point]'s tracker on its [DataPoint.day] by hand, in place of the one there
     * was (which keeps its id and where it was taken over from, so the change shows); [clear]
     * removes it. A cleared value that was taken over stays as a tombstone, so it isn't taken over
     * again.
     */
    fun setDayValue(
        point: DataPoint,
        clear: Boolean = false,
    ) {
        val day = requireNotNull(point.day) { "not a day value" }.toString()
        db.runInTransaction {
            val existing = db.dataPoints().findDay(point.trackerId, day)
            when {
                clear && existing?.importSystem != null -> db.dataPoints().save(existing.copy(deleted = true))
                clear -> existing?.let { db.dataPoints().delete(it.id) }
                else -> {
                    val imported = point.imported ?: existing?.toModel()?.imported
                    db.dataPoints().save(point.copy(id = existing?.id ?: point.id, imported = imported).toEntity())
                }
            }
        }
    }

    /**
     * Takes over [point] (with [DataPoint.imported] set) as its tracker's value on its day, unless
     * the user has a say there: a value entered or changed by hand, or one cleared. A value taken
     * over before and left alone follows the source. True if it was stored.
     */
    fun importDayValue(point: DataPoint): Boolean {
        requireNotNull(point.imported) { "not taken over" }
        val day = requireNotNull(point.day) { "not a day value" }.toString()
        return db.runInTransaction<Boolean> {
            val existing = db.dataPoints().findDay(point.trackerId, day)
            val follows = existing == null || (!existing.deleted && existing.toModel().let { it.imported != null && !it.isEdited })
            if (follows && existing?.toModel()?.let { it.value == point.value && it.imported == point.imported } != true) {
                db.dataPoints().save(point.copy(id = existing?.id ?: point.id).toEntity())
                true
            } else {
                false
            }
        }
    }

    /** The rev stored for another app's entry, including a tombstone's, or null if it was never seen. */
    fun externalRev(
        packageName: String,
        stream: String,
        externalId: String,
    ): Long? = db.dataPoints().findBySource(packageName, stream, externalId)?.sourceRev

    /**
     * Stores another app's entry in place of what is stored for the same source key.
     * The stored point keeps its own id; [point]'s id is used only for a new one.
     */
    fun upsertExternal(point: DataPoint) {
        val source = requireNotNull(point.source) { "not an external data point" }
        db.runInTransaction {
            val existing = db.dataPoints().findBySource(source.packageName, source.stream, source.externalId)
            db.dataPoints().save(point.copy(id = existing?.id ?: point.id).toEntity())
        }
    }

    /** Turns another app's entry into a tombstone that keeps [source]'s rev; values are cleared. */
    fun deleteExternal(
        newId: String,
        trackerId: String,
        source: ExternalSource,
    ) {
        db.runInTransaction {
            val existing = db.dataPoints().findBySource(source.packageName, source.stream, source.externalId)
            db.dataPoints().save(
                DataPointEntity(
                    id = existing?.id ?: newId,
                    trackerId = existing?.trackerId ?: trackerId,
                    at = existing?.at ?: 0L,
                    zone = existing?.zone ?: "UTC",
                    value = null,
                    high = null,
                    end = null,
                    unit = null,
                    subType = null,
                    note = null,
                    sourcePackage = source.packageName,
                    sourceStream = source.stream,
                    sourceId = source.externalId,
                    sourceRev = source.rev,
                    sourceRaw = null,
                    deleted = true,
                ),
            )
        }
    }
}

/** Labels of sub types and what the user made of them; see docs/decisions/0002. */
class SubTypeLabelRepository(
    private val db: KladdeDatabase,
) {
    fun find(id: String): SubTypeLabel? = db.subTypeLabels().find(id)?.toModel()

    fun findByKey(
        trackerId: String,
        key: String,
    ): SubTypeLabel? = db.subTypeLabels().findByKey(trackerId, key)?.toModel()

    /** Stores [label] over its earlier version; for what the sending app says about it. */
    fun update(label: SubTypeLabel) = db.subTypeLabels().save(label.toEntity())

    fun observeOpen(): Flow<List<SubTypeLabel>> = db.subTypeLabels().observeOpen().map { list -> list.map { it.toModel() } }

    fun observeAll(): Flow<List<SubTypeLabel>> = db.subTypeLabels().observeAll().map { list -> list.map { it.toModel() } }

    fun all(): List<SubTypeLabel> = db.subTypeLabels().all().map { it.toModel() }

    /** Stores [label] unless its tracker already has a record for its key; returns it when it was new. */
    fun recordIfNew(label: SubTypeLabel): SubTypeLabel? = label.takeIf { db.subTypeLabels().insert(it.toEntity()) != -1L }

    /** Leaves the label as it is; its entries just count. */
    fun ignore(id: String) = change(id) { it.copy(status = SubTypeLabelStatus.IGNORED) }

    fun specify(
        id: String,
        displayName: String?,
        defaults: Map<String, Double>,
    ) = change(id) {
        it.copy(status = SubTypeLabelStatus.SPECIFIED, displayName = displayName?.trim()?.ifEmpty { null }, defaults = defaults)
    }

    private fun change(
        id: String,
        update: (SubTypeLabel) -> SubTypeLabel,
    ) = db.runInTransaction {
        db.subTypeLabels().find(id)?.let { db.subTypeLabels().save(update(it.toModel()).toEntity()) }
    }
}

class RoutineRepository(
    private val db: KladdeDatabase,
) {
    /** A routine whose stored rule this version can't read is left out, not dropped. */
    fun observeAll(): Flow<List<Routine>> =
        combine(db.routines().observeAll(), db.scheduleVersions().observeAll(), db.groups().observeAll()) { routines, versions, groups ->
            val byRoutine = versions.groupBy { it.routineId }
            val groupsOf = groups.groupBy({ it.routineId }, { it.name })
            routines.mapNotNull { it.toModel(byRoutine[it.id].orEmpty(), groupsOf[it.id].orEmpty().toSet()) }
        }

    fun observeCompletions(
        from: LocalDate,
        to: LocalDate,
    ): Flow<List<RoutineCompletion>> =
        db.routines().observeCompletions(from.toString(), to.toString()).map { list ->
            list.map { it.toModel() }
        }

    fun observeRules(): Flow<List<BlockRule>> =
        db.blockRules().observeRules().map { list -> list.map { BlockRule(it.routineId, it.blockerId) } }

    /** Saves [routine] and, in place of its earlier ones, the routines it gives way to. */
    fun save(
        routine: Routine,
        blockers: Set<String> = emptySet(),
    ) = db.runInTransaction {
        db.routines().save(routine.toEntity())
        db.scheduleVersions().deleteAllOf(routine.id)
        db.scheduleVersions().insert(routine.versionEntities())
        db.blockRules().deleteRulesOf(routine.id)
        db.blockRules().insertRules(blockers.map { BlockRuleEntity(routine.id, it) })
        db.groups().deleteAllOf(routine.id)
        db.groups().insert(routine.groups.map { RoutineGroupEntity(routine.id, it) })
    }

    fun observeOverrides(): Flow<List<OccurrenceOverride>> =
        db.overrides().observeAll().map { list ->
            list.map {
                OccurrenceOverride(
                    it.routineId,
                    LocalDate.parse(it.originalDate),
                    it.newDate?.let(LocalDate::parse),
                    it.newTime?.let(LocalTime::parse),
                )
            }
        }

    /**
     * Moves the occurrence planned for [originalDate] to [newDate], or cancels it when that is
     * null; moving it back to its planned day takes the change back.
     */
    fun change(
        routineId: String,
        originalDate: LocalDate,
        newDate: LocalDate?,
        newTime: LocalTime? = null,
    ) = if (newDate == originalDate && newTime == null) {
        restore(routineId, originalDate)
    } else {
        db.overrides().save(OccurrenceOverrideEntity(routineId, originalDate.toString(), newDate?.toString(), newTime?.toString()))
    }

    /** Takes back a move or a cancel: the occurrence is on its planned day again. */
    fun restore(
        routineId: String,
        originalDate: LocalDate,
    ) = db.overrides().delete(routineId, originalDate.toString())

    /**
     * Deletes the routine, what was ticked off for it, its single-day changes and every rule it is
     * part of. It leaves the pauses naming it; one that named only it (no other routine, no group)
     * is deleted, as an empty one would mean all routines.
     */
    fun delete(id: String) =
        db.runInTransaction {
            for (pause in db
                .pauses()
                .all()
                .map { it.toModel() }
                .filter { id in it.routineIds }) {
                val rest = pause.copy(routineIds = pause.routineIds - id)
                if (rest.isForAll) db.pauses().delete(pause.id) else db.pauses().save(rest.toEntity())
            }
            db.routines().deleteCompletions(id)
            db.overrides().deleteAllOf(id)
            db.extras().removeAllOf(id)
            db.blockRules().deleteRulesWith(id)
            db.scheduleVersions().deleteAllOf(id)
            db.groups().deleteAllOf(id)
            db.routines().delete(id)
        }

    /** Records done or skipped for one occurrence, in place of an earlier answer. */
    fun complete(completion: RoutineCompletion) = db.routines().saveCompletion(completion.toEntity())

    /** Takes an answer back: the occurrence is open (or missed) again. */
    fun reopen(
        routineId: String,
        date: LocalDate,
    ) = db.routines().deleteCompletion(routineId, date.toString())
}

/** Pauses such as vacations; see [RoutineRepository.delete] for what deleting a routine does to them. */
class RoutinePauseRepository(
    private val db: KladdeDatabase,
) {
    fun observeAll(): Flow<List<RoutinePause>> = db.pauses().observeAll().map { list -> list.map { it.toModel() } }

    fun save(pause: RoutinePause) = db.pauses().save(pause.toEntity())

    fun delete(id: String) = db.pauses().delete(id)
}

/** Extra occurrences on days a routine's schedule doesn't have; [RoutineRepository.delete] removes a routine's. */
class RoutineExtraRepository(
    private val db: KladdeDatabase,
) {
    fun observeAll(): Flow<List<RoutineExtra>> =
        db.extras().observeAll().map { list -> list.map { RoutineExtra(it.routineId, LocalDate.parse(it.date)) } }

    fun add(extra: RoutineExtra) = db.extras().add(RoutineExtraEntity(extra.routineId, extra.date.toString()))

    fun remove(extra: RoutineExtra) = db.extras().remove(extra.routineId, extra.date.toString())

    /** Moves an extra to [newDate], keeping what was ticked off for it under the old day. */
    fun move(
        extra: RoutineExtra,
        newDate: LocalDate,
    ) = db.runInTransaction {
        remove(extra)
        add(extra.copy(date = newDate))
    }
}

/** What was done with routines, for the entries list next to the data points. */
class RoutineHistoryRepository(
    private val db: KladdeDatabase,
) {
    /** The [limit] latest things done, latest first, by when they were done. */
    fun observeRecentDone(limit: Int): Flow<List<RoutineCompletion>> =
        db.routines().observeRecentDone(limit).map { list -> list.map { it.toModel() } }
}
