package de.steppicrew.kladde.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
internal interface TrackerDao {
    @Query("SELECT * FROM trackers ORDER BY name")
    fun observeAll(): Flow<List<TrackerEntity>>

    @Query("SELECT * FROM trackers ORDER BY name")
    fun all(): List<TrackerEntity>

    @Query("SELECT * FROM trackers WHERE id = :id")
    fun find(id: String): TrackerEntity?

    @Query("SELECT * FROM trackers WHERE source_package = :packageName AND source_stream = :stream ORDER BY created_at LIMIT 1")
    fun findBySource(
        packageName: String,
        stream: String,
    ): TrackerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun save(tracker: TrackerEntity)

    /**
     * The day page's fields in the user's order; fields never ordered after them, Kladde's own
     * (the day's rating, weather, sleep) first, then the user's as they were added.
     */
    @Query("SELECT * FROM trackers WHERE on_day_page = 1 ORDER BY day_order IS NULL, day_order, role IS NULL, created_at")
    fun observeDayFields(): Flow<List<TrackerEntity>>

    @Query("UPDATE trackers SET day_order = :order WHERE id = :id")
    fun setDayOrder(
        id: String,
        order: Int,
    )

    @Query("SELECT * FROM trackers WHERE role = :role LIMIT 1")
    fun findByRole(role: String): TrackerEntity?
}

@Dao
internal interface DiaryDao {
    @Query("SELECT * FROM diary_days WHERE date = :date")
    fun observe(date: String): Flow<DiaryDayEntity?>

    @Query("SELECT * FROM diary_days ORDER BY date DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<DiaryDayEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun save(day: DiaryDayEntity)

    @Query("DELETE FROM diary_days WHERE date = :date")
    fun delete(date: String)

    @Query("SELECT * FROM diary_days WHERE date = :date")
    fun find(date: String): DiaryDayEntity?

    @Query("SELECT * FROM diary_days WHERE date BETWEEN :from AND :to")
    fun observeRange(
        from: String,
        to: String,
    ): Flow<List<DiaryDayEntity>>
}

@Dao
internal interface SubTypeLabelDao {
    /** Returns -1 when the tracker already has a record for the label. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insert(label: SubTypeLabelEntity): Long

    @Query("SELECT * FROM sub_type_labels WHERE id = :id")
    fun find(id: String): SubTypeLabelEntity?

    @Query("SELECT * FROM sub_type_labels WHERE tracker_id = :trackerId AND label_key = :key")
    fun findByKey(
        trackerId: String,
        key: String,
    ): SubTypeLabelEntity?

    @Query("SELECT * FROM sub_type_labels WHERE status = 'OPEN' ORDER BY created_at")
    fun observeOpen(): Flow<List<SubTypeLabelEntity>>

    @Query("SELECT * FROM sub_type_labels")
    fun observeAll(): Flow<List<SubTypeLabelEntity>>

    @Query("SELECT * FROM sub_type_labels")
    fun all(): List<SubTypeLabelEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun save(label: SubTypeLabelEntity)
}

@Dao
internal interface DataPointDao {
    @Query("SELECT * FROM data_points WHERE deleted = 0 ORDER BY at DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<DataPointEntity>>

    @Query("SELECT * FROM data_points WHERE source_package = :packageName AND source_stream = :stream AND source_id = :sourceId")
    fun findBySource(
        packageName: String,
        stream: String,
        sourceId: String,
    ): DataPointEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun save(point: DataPointEntity)

    @Query("SELECT * FROM data_points WHERE day = :day AND deleted = 0")
    fun observeDay(day: String): Flow<List<DataPointEntity>>

    /** Day values of the days [fromDay] to [toDay], and other entries from [fromAt] to [toAt] (epoch ms). */
    @Query(
        "SELECT * FROM data_points WHERE deleted = 0 AND " +
            "((day BETWEEN :fromDay AND :toDay) OR (day IS NULL AND at BETWEEN :fromAt AND :toAt))",
    )
    fun observeBetween(
        fromDay: String,
        toDay: String,
        fromAt: Long,
        toAt: Long,
    ): Flow<List<DataPointEntity>>

    /** The days from [from] to [to] that have any day value. */
    @Query("SELECT DISTINCT day FROM data_points WHERE day BETWEEN :from AND :to AND deleted = 0")
    fun observeDaysWithValues(
        from: String,
        to: String,
    ): Flow<List<String>>

    @Query("SELECT * FROM data_points WHERE tracker_id = :trackerId AND day = :day")
    fun findDay(
        trackerId: String,
        day: String,
    ): DataPointEntity?

    @Query("DELETE FROM data_points WHERE id = :id")
    fun delete(id: String)
}

@Dao
internal interface RoutineDao {
    @Query("SELECT * FROM routines ORDER BY title")
    fun observeAll(): Flow<List<RoutineEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun save(routine: RoutineEntity)

    @Query("DELETE FROM routines WHERE id = :id")
    fun delete(id: String)

    @Query("SELECT * FROM routine_completions WHERE date BETWEEN :from AND :to")
    fun observeCompletions(
        from: String,
        to: String,
    ): Flow<List<RoutineCompletionEntity>>

    @Query(
        "SELECT * FROM routine_completions WHERE status = 'DONE' ORDER BY COALESCE(done_at, recorded_at) DESC LIMIT :limit",
    )
    fun observeRecentDone(limit: Int): Flow<List<RoutineCompletionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun saveCompletion(completion: RoutineCompletionEntity)

    @Query("DELETE FROM routine_completions WHERE routine_id = :routineId AND date = :date")
    fun deleteCompletion(
        routineId: String,
        date: String,
    )

    @Query("DELETE FROM routine_completions WHERE routine_id = :routineId")
    fun deleteCompletions(routineId: String)
}

@Dao
internal interface BlockRuleDao {
    @Query("SELECT * FROM block_rules")
    fun observeRules(): Flow<List<BlockRuleEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun insertRules(rules: List<BlockRuleEntity>)

    @Query("DELETE FROM block_rules WHERE routine_id = :routineId")
    fun deleteRulesOf(routineId: String)

    @Query("DELETE FROM block_rules WHERE routine_id = :id OR blocker_id = :id")
    fun deleteRulesWith(id: String)
}

@Dao
internal interface OccurrenceOverrideDao {
    @Query("SELECT * FROM occurrence_overrides")
    fun observeAll(): Flow<List<OccurrenceOverrideEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun save(change: OccurrenceOverrideEntity)

    @Query("DELETE FROM occurrence_overrides WHERE routine_id = :routineId AND original_date = :originalDate")
    fun delete(
        routineId: String,
        originalDate: String,
    )

    @Query("DELETE FROM occurrence_overrides WHERE routine_id = :routineId")
    fun deleteAllOf(routineId: String)
}

@Dao
internal interface RoutinePauseDao {
    @Query("SELECT * FROM routine_pauses ORDER BY from_date")
    fun observeAll(): Flow<List<RoutinePauseEntity>>

    @Query("SELECT * FROM routine_pauses")
    fun all(): List<RoutinePauseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun save(pause: RoutinePauseEntity)

    @Query("DELETE FROM routine_pauses WHERE id = :id")
    fun delete(id: String)
}

@Dao
internal interface RoutineExtraDao {
    @Query("SELECT * FROM routine_extras")
    fun observeAll(): Flow<List<RoutineExtraEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun add(extra: RoutineExtraEntity)

    @Query("DELETE FROM routine_extras WHERE routine_id = :routineId AND date = :date")
    fun remove(
        routineId: String,
        date: String,
    )

    @Query("DELETE FROM routine_extras WHERE routine_id = :routineId")
    fun removeAllOf(routineId: String)
}

@Dao
internal interface ScheduleVersionDao {
    @Query("SELECT * FROM routine_schedule_versions ORDER BY valid_from")
    fun observeAll(): Flow<List<ScheduleVersionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(versions: List<ScheduleVersionEntity>)

    @Query("DELETE FROM routine_schedule_versions WHERE routine_id = :routineId")
    fun deleteAllOf(routineId: String)
}

@Dao
internal interface RoutineGroupDao {
    @Query("SELECT * FROM routine_groups")
    fun observeAll(): Flow<List<RoutineGroupEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(groups: List<RoutineGroupEntity>)

    @Query("DELETE FROM routine_groups WHERE routine_id = :routineId")
    fun deleteAllOf(routineId: String)
}

/** Every row of every table, tombstones included, for the export (docs/export.md). */
@Dao
@Suppress("TooManyFunctions") // One read per table.
internal interface ExportDao {
    @Query("SELECT * FROM trackers ORDER BY created_at, id")
    fun trackers(): List<TrackerEntity>

    @Query("SELECT * FROM data_points ORDER BY at, id")
    fun dataPoints(): List<DataPointEntity>

    @Query("SELECT * FROM diary_days ORDER BY date")
    fun diaryDays(): List<DiaryDayEntity>

    @Query("SELECT * FROM sub_type_labels ORDER BY created_at, id")
    fun labels(): List<SubTypeLabelEntity>

    @Query("SELECT * FROM routines ORDER BY created_at, id")
    fun routines(): List<RoutineEntity>

    @Query("SELECT * FROM routine_schedule_versions ORDER BY routine_id, valid_from")
    fun scheduleChanges(): List<ScheduleVersionEntity>

    @Query("SELECT * FROM routine_groups ORDER BY routine_id, name")
    fun groups(): List<RoutineGroupEntity>

    @Query("SELECT * FROM routine_completions ORDER BY date, routine_id")
    fun completions(): List<RoutineCompletionEntity>

    @Query("SELECT * FROM block_rules ORDER BY routine_id, blocker_id")
    fun blockRules(): List<BlockRuleEntity>

    @Query("SELECT * FROM occurrence_overrides ORDER BY routine_id, original_date")
    fun overrides(): List<OccurrenceOverrideEntity>

    @Query("SELECT * FROM routine_extras ORDER BY routine_id, date")
    fun extras(): List<RoutineExtraEntity>

    @Query("SELECT * FROM routine_pauses ORDER BY from_date, id")
    fun pauses(): List<RoutinePauseEntity>

    // Import: rows already there (same key) stay as they are; -1 marks one that was kept.

    @Query("SELECT * FROM trackers WHERE role IS NOT NULL")
    fun roleTrackers(): List<TrackerEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun addTrackers(rows: List<TrackerEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun addDataPoints(rows: List<DataPointEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun addDiaryDays(rows: List<DiaryDayEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun addLabels(rows: List<SubTypeLabelEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun addRoutines(rows: List<RoutineEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun addScheduleChanges(rows: List<ScheduleVersionEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun addGroups(rows: List<RoutineGroupEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun addCompletions(rows: List<RoutineCompletionEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun addBlockRules(rows: List<BlockRuleEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun addOverrides(rows: List<OccurrenceOverrideEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun addExtras(rows: List<RoutineExtraEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun addPauses(rows: List<RoutinePauseEntity>): List<Long>
}
