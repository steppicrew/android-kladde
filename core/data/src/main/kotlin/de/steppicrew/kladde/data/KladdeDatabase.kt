package de.steppicrew.kladde.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

/** Room on SQLCipher once a vault exists, plain before (docs/crypto.md, "Database"). */
@Database(
    entities = [
        TrackerEntity::class,
        DataPointEntity::class,
        SubTypeLabelEntity::class,
        RoutineEntity::class,
        RoutineCompletionEntity::class,
        BlockRuleEntity::class,
        OccurrenceOverrideEntity::class,
        RoutinePauseEntity::class,
        RoutineExtraEntity::class,
        ScheduleVersionEntity::class,
        RoutineGroupEntity::class,
        DiaryDayEntity::class,
    ],
    version = 22,
    // Each step only adds: 2 sub_type_labels, 3 columns to it, 4 the routine tables, 5 block_rules,
    // 6 occurrence_overrides, 7 routine_pauses, 8 routine_extras, 9 routine_schedule_versions,
    // 10 routines.ignores_pauses, 11 occurrence_overrides.new_time and routine_completions.done_at,
    // 12 routines.time_zone, 13 routine_groups, 14 routine_pauses.groups.
    // 15 changes no table but turns the schedules around ([MIGRATION_14_15]); 16 adds routines.remind_before,
    // 17 routines.in_calendar and calendar_title, 18 the day page (trackers.on_day_page and role,
    // data_points.day, diary_days), 19 trackers.rating_style, diary_days.completed_at and
    // routines.day_page_offset, 20 data_points.import_system, import_app and import_value.
    // 21 changes no table: new looks for two ratings ([MIGRATION_20_21]); 22 adds trackers.day_order.
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
        AutoMigration(from = 7, to = 8),
        AutoMigration(from = 8, to = 9),
        AutoMigration(from = 9, to = 10),
        AutoMigration(from = 10, to = 11),
        AutoMigration(from = 11, to = 12),
        AutoMigration(from = 12, to = 13),
        AutoMigration(from = 13, to = 14),
        AutoMigration(from = 15, to = 16),
        AutoMigration(from = 16, to = 17),
        AutoMigration(from = 17, to = 18),
        AutoMigration(from = 18, to = 19),
        AutoMigration(from = 19, to = 20),
        AutoMigration(from = 21, to = 22),
    ],
)
@Suppress("TooManyFunctions") // Room wants one accessor per DAO.
abstract class KladdeDatabase : RoomDatabase() {
    internal abstract fun trackers(): TrackerDao

    internal abstract fun dataPoints(): DataPointDao

    internal abstract fun subTypeLabels(): SubTypeLabelDao

    internal abstract fun routines(): RoutineDao

    internal abstract fun blockRules(): BlockRuleDao

    internal abstract fun overrides(): OccurrenceOverrideDao

    internal abstract fun pauses(): RoutinePauseDao

    internal abstract fun extras(): RoutineExtraDao

    internal abstract fun scheduleVersions(): ScheduleVersionDao

    internal abstract fun groups(): RoutineGroupDao

    internal abstract fun diary(): DiaryDao

    internal abstract fun export(): ExportDao

    companion object {
        const val NAME = "kladde.db"

        /**
         * The database, encrypted with [key] (the vault's database key) or plain without one. A
         * plain file is encrypted first when a key is given ([DatabaseEncryption]).
         */
        fun open(
            context: Context,
            key: ByteArray? = null,
        ): KladdeDatabase {
            val builder = Room.databaseBuilder(context, KladdeDatabase::class.java, NAME).addMigrations(MIGRATION_14_15, MIGRATION_20_21)
            if (key != null) {
                DatabaseEncryption.migrate(context, NAME, key)
                DatabaseEncryption.loaded
                builder.openHelperFactory(SupportOpenHelperFactory(DatabaseEncryption.rawKey(key)))
            }
            return builder.build()
        }

        /** For tests. */
        fun inMemory(context: Context): KladdeDatabase =
            Room.inMemoryDatabaseBuilder(context, KladdeDatabase::class.java).allowMainThreadQueries().build()
    }
}

/**
 * Up to 14 a routine's row held its current schedule and routine_schedule_versions the earlier
 * ones; from 15 the row holds the first (base) schedule and the table the later changes. For a
 * routine with versions, the row becomes a version and the earliest version becomes the row.
 */
internal val MIGRATION_14_15 =
    object : Migration(14, 15) {
        override fun migrate(db: SupportSQLiteDatabase) {
            val changed = "id IN (SELECT routine_id FROM routine_schedule_versions)"
            db.execSQL(
                "INSERT INTO routine_schedule_versions (routine_id, valid_from, rrule, time) " +
                    "SELECT id, start_date, rrule, time FROM routines WHERE $changed",
            )
            val earliest =
                "FROM routine_schedule_versions v WHERE v.routine_id = routines.id ORDER BY v.valid_from LIMIT 1"
            db.execSQL(
                "UPDATE routines SET start_date = (SELECT valid_from $earliest), rrule = (SELECT rrule $earliest), " +
                    "time = (SELECT time $earliest) WHERE $changed",
            )
            db.execSQL(
                "DELETE FROM routine_schedule_versions WHERE valid_from = " +
                    "(SELECT MIN(v.valid_from) FROM routine_schedule_versions v WHERE v.routine_id = routine_schedule_versions.routine_id)",
            )
        }
    }

/**
 * The day's rating ("Wie war dein Tag?") was shown as weather, with no way to change it; the owner
 * wants faces. Sleep quality gets the "how rested" faces. Only the default looks change: the values
 * stay, and the day rating's look can now be chosen like any other.
 */
internal val MIGRATION_20_21 =
    object : Migration(20, 21) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("UPDATE trackers SET rating_style = 'FACES' WHERE role = 'DAY_RATING' AND rating_style IS NULL")
            db.execSQL("UPDATE trackers SET rating_style = 'SLEEP' WHERE role = 'SLEEP_QUALITY' AND rating_style = 'FACES'")
        }
    }
