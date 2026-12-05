package de.steppicrew.kladde.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), KladdeDatabase::class.java)

    @Test
    fun `1 to 2 keeps trackers and entries and adds an empty label table`() {
        helper.createDatabase(DB, 1).use { db ->
            db.execSQL(
                "INSERT INTO trackers (id, name, type, unit, created_at, sub_types, scale_min, scale_max, source_package, source_stream) " +
                    "VALUES ('t1', 'Beer', 'COUNTER', 'count', 0, 'Pils', NULL, NULL, 'beer.app', 'drinks.beer')",
            )
            db.execSQL(
                "INSERT INTO data_points (id, tracker_id, at, zone, value, high, `end`, unit, sub_type, note, " +
                    "source_package, source_stream, source_id, source_rev, source_raw, deleted) " +
                    "VALUES ('p1', 't1', 0, 'UTC', 1.0, NULL, NULL, 'count', 'Pils', NULL, 'beer.app', 'drinks.beer', 'e1', 1, '{}', 0)",
            )
        }

        helper.runMigrationsAndValidate(DB, 2, true).use { db ->
            assertEquals(1, db.count("trackers"))
            assertEquals(1, db.count("data_points"))
            assertEquals(0, db.count("sub_type_labels"))
        }
    }

    @Test
    fun `2 to 3 keeps label records and gives them empty sender columns`() {
        helper.createDatabase(DB, 2).use { db ->
            db.execSQL(
                "INSERT INTO sub_type_labels " +
                    "(id, tracker_id, label_key, status, created_at, display_name, defaults, attr_keys, source_package) " +
                    "VALUES ('l1', 't1', 'Pils', 'SPECIFIED', 0, NULL, '{\"intake.abv_pct\":5.0}', '', 'beer.app')",
            )
        }

        helper.runMigrationsAndValidate(DB, 3, true).use { db ->
            db.query("SELECT status, defaults, sender_label, sender_defaults, source_stream FROM sub_type_labels").use { cursor ->
                cursor.moveToFirst()
                assertEquals("SPECIFIED", cursor.getString(0))
                assertEquals("{\"intake.abv_pct\":5.0}", cursor.getString(1))
                assertEquals(null, cursor.getString(2))
                assertEquals("{}", cursor.getString(3))
                assertEquals(null, cursor.getString(4))
            }
        }
    }

    @Test
    fun `3 to 4 keeps trackers and adds empty routine tables`() {
        helper.createDatabase(DB, 3).use { db ->
            db.execSQL(
                "INSERT INTO trackers (id, name, type, unit, created_at, sub_types, scale_min, scale_max, source_package, source_stream) " +
                    "VALUES ('t1', 'Beer', 'COUNTER', NULL, 0, '', NULL, NULL, NULL, NULL)",
            )
        }

        helper.runMigrationsAndValidate(DB, 4, true).use { db ->
            assertEquals(1, db.count("trackers"))
            assertEquals(0, db.count("routines"))
            assertEquals(0, db.count("routine_completions"))
        }
    }

    @Test
    fun `4 to 5 keeps routines and adds an empty block_rules table`() {
        helper.createDatabase(DB, 4).use { db ->
            db.execSQL(
                "INSERT INTO routines (id, title, rrule, start_date, time, checkable, created_at) " +
                    "VALUES ('r1', 'Sport', 'FREQ=DAILY', '2026-11-25', '18:00', 1, 0)",
            )
        }

        helper.runMigrationsAndValidate(DB, 5, true).use { db ->
            assertEquals(1, db.count("routines"))
            assertEquals(0, db.count("block_rules"))
        }
    }

    @Test
    fun `5 to 6 keeps block rules and adds an empty occurrence_overrides table`() {
        helper.createDatabase(DB, 5).use { db ->
            db.execSQL("INSERT INTO block_rules (routine_id, blocker_id) VALUES ('r1', 'r2')")
        }

        helper.runMigrationsAndValidate(DB, 6, true).use { db ->
            assertEquals(1, db.count("block_rules"))
            assertEquals(0, db.count("occurrence_overrides"))
        }
    }

    @Test
    fun `6 to 7 keeps single-day changes and adds an empty routine_pauses table`() {
        helper.createDatabase(DB, 6).use { db ->
            db.execSQL("INSERT INTO occurrence_overrides (routine_id, original_date, new_date) VALUES ('r1', '2026-11-25', NULL)")
        }

        helper.runMigrationsAndValidate(DB, 7, true).use { db ->
            assertEquals(1, db.count("occurrence_overrides"))
            assertEquals(0, db.count("routine_pauses"))
        }
    }

    @Test
    fun `7 to 8 keeps pauses and adds an empty routine_extras table`() {
        helper.createDatabase(DB, 7).use { db ->
            db.execSQL(
                "INSERT INTO routine_pauses (id, from_date, until_date, routine_ids, note) VALUES ('p1', '2026-12-01', NULL, '', 'Urlaub')",
            )
        }

        helper.runMigrationsAndValidate(DB, 8, true).use { db ->
            assertEquals(1, db.count("routine_pauses"))
            assertEquals(0, db.count("routine_extras"))
        }
    }

    @Test
    fun `8 to 9 keeps extras and adds an empty routine_schedule_versions table`() {
        helper.createDatabase(DB, 8).use { db ->
            db.execSQL("INSERT INTO routine_extras (routine_id, date) VALUES ('r1', '2026-11-27')")
        }

        helper.runMigrationsAndValidate(DB, 9, true).use { db ->
            assertEquals(1, db.count("routine_extras"))
            assertEquals(0, db.count("routine_schedule_versions"))
        }
    }

    @Test
    fun `9 to 10 keeps routines, which are paused as before`() {
        helper.createDatabase(DB, 9).use { db ->
            db.execSQL(
                "INSERT INTO routines (id, title, rrule, start_date, time, checkable, created_at) " +
                    "VALUES ('r1', 'Sport', 'FREQ=DAILY', '2026-11-25', '18:00', 1, 0)",
            )
        }

        helper.runMigrationsAndValidate(DB, 10, true).use { db ->
            db.query("SELECT ignores_pauses FROM routines").use { cursor ->
                cursor.moveToFirst()
                assertEquals(0, cursor.getInt(0))
            }
        }
    }

    @Test
    fun `10 to 11 keeps moves and answers, with no new time and no separate done time`() {
        helper.createDatabase(DB, 10).use { db ->
            db.execSQL("INSERT INTO occurrence_overrides (routine_id, original_date, new_date) VALUES ('r1', '2026-11-25', '2026-11-26')")
            db.execSQL(
                "INSERT INTO routine_completions (routine_id, date, status, recorded_at, zone) " +
                    "VALUES ('r1', '2026-11-24', 'DONE', 5, 'Europe/Berlin')",
            )
        }

        helper.runMigrationsAndValidate(DB, 11, true).use { db ->
            db.query("SELECT new_time FROM occurrence_overrides").use { cursor ->
                cursor.moveToFirst()
                assertEquals(null, cursor.getString(0))
            }
            db.query("SELECT done_at FROM routine_completions").use { cursor ->
                cursor.moveToFirst()
                assertEquals(true, cursor.isNull(0))
            }
        }
    }

    @Test
    fun `11 to 12 keeps routines with floating time`() {
        helper.createDatabase(DB, 11).use { db ->
            db.execSQL(
                "INSERT INTO routines (id, title, rrule, start_date, time, checkable, created_at, ignores_pauses) " +
                    "VALUES ('r1', 'Sport', 'FREQ=DAILY', '2026-11-25', '18:00', 1, 0, 0)",
            )
        }

        helper.runMigrationsAndValidate(DB, 12, true).use { db ->
            db.query("SELECT time_zone FROM routines").use { cursor ->
                cursor.moveToFirst()
                assertEquals(true, cursor.isNull(0))
            }
        }
    }

    @Test
    fun `12 to 13 keeps routines, with no groups`() {
        helper.createDatabase(DB, 12).use { db ->
            db.execSQL(
                "INSERT INTO routines (id, title, rrule, start_date, time, checkable, created_at, ignores_pauses) " +
                    "VALUES ('r1', 'Sport', 'FREQ=DAILY', '2026-11-25', '18:00', 1, 0, 0)",
            )
        }

        helper.runMigrationsAndValidate(DB, 13, true).use { db ->
            assertEquals(1, db.count("routines"))
            assertEquals(0, db.count("routine_groups"))
        }
    }

    @Test
    fun `13 to 14 keeps pauses, with no groups`() {
        helper.createDatabase(DB, 13).use { db ->
            db.execSQL(
                "INSERT INTO routine_pauses (id, from_date, until_date, routine_ids, note) VALUES ('p1', '2026-12-01', NULL, '', 'Urlaub')",
            )
        }

        helper.runMigrationsAndValidate(DB, 14, true).use { db ->
            db.query("SELECT groups FROM routine_pauses").use { cursor ->
                cursor.moveToFirst()
                assertEquals("", cursor.getString(0))
            }
        }
    }

    @Test
    fun `14 to 15 turns the schedules around, the base in the row and changes after it`() {
        helper.createDatabase(DB, 14).use { db ->
            val insert = "INSERT INTO routines (id, title, rrule, start_date, time, checkable, created_at, ignores_pauses) VALUES "
            db.execSQL(insert + "('e', 'Eileen', 'FREQ=WEEKLY;BYDAY=WE,TH', '2026-11-26', NULL, 0, 0, 0)")
            db.execSQL(insert + "('s', 'Sport', 'FREQ=DAILY', '2026-11-20', '07:00', 1, 0, 0)")
            db.execSQL(insert + "('r', 'Rüdersdorf', 'FREQ=WEEKLY;BYDAY=WE', '2026-11-01', NULL, 0, 0, 0)")
            val version = "INSERT INTO routine_schedule_versions (routine_id, valid_from, rrule, time) VALUES "
            db.execSQL(version + "('e', '2026-11-25', 'FREQ=WEEKLY;BYDAY=TH', NULL)")
            db.execSQL(version + "('s', '2026-11-01', 'FREQ=DAILY', '06:00'), ('s', '2026-11-10', 'FREQ=WEEKLY;BYDAY=MO', '06:30')")
        }

        helper.runMigrationsAndValidate(DB, 15, true, MIGRATION_14_15).use { db ->
            assertEquals(
                listOf(
                    "e|2026-11-25|FREQ=WEEKLY;BYDAY=TH|null",
                    "r|2026-11-01|FREQ=WEEKLY;BYDAY=WE|null",
                    "s|2026-11-01|FREQ=DAILY|06:00",
                ),
                db.rows("SELECT id, start_date, rrule, time FROM routines ORDER BY id"),
            )
            assertEquals(
                listOf(
                    "e|2026-11-26|FREQ=WEEKLY;BYDAY=WE,TH|null",
                    "s|2026-11-10|FREQ=WEEKLY;BYDAY=MO|06:30",
                    "s|2026-11-20|FREQ=DAILY|07:00",
                ),
                db.rows("SELECT routine_id, valid_from, rrule, time FROM routine_schedule_versions ORDER BY routine_id, valid_from"),
            )
        }
    }

    @Test
    fun `15 to 16 keeps routines, with no reminder`() {
        helper.createDatabase(DB, 15).use { db ->
            db.execSQL(
                "INSERT INTO routines (id, title, rrule, start_date, time, checkable, created_at, ignores_pauses) " +
                    "VALUES ('r1', 'Sport', 'FREQ=DAILY', '2026-11-25', '18:00', 1, 0, 0)",
            )
        }

        helper.runMigrationsAndValidate(DB, 16, true).use { db ->
            assertEquals(listOf("Sport|null"), db.rows("SELECT title, remind_before FROM routines"))
        }
    }

    @Test
    fun `16 to 17 keeps routines, not in the calendar`() {
        helper.createDatabase(DB, 16).use { db ->
            db.execSQL(
                "INSERT INTO routines (id, title, rrule, start_date, time, checkable, created_at, ignores_pauses, remind_before) " +
                    "VALUES ('r1', 'Sport', 'FREQ=DAILY', '2026-11-25', '18:00', 1, 0, 0, 15)",
            )
        }

        helper.runMigrationsAndValidate(DB, 17, true).use { db ->
            assertEquals(listOf("Sport|15|0|null"), db.rows("SELECT title, remind_before, in_calendar, calendar_title FROM routines"))
        }
    }

    @Test
    fun `17 to 18 keeps trackers and entries, none on the day page`() {
        helper.createDatabase(DB, 17).use { db ->
            db.execSQL(
                "INSERT INTO trackers (id, name, type, unit, created_at, sub_types, scale_min, scale_max, source_package, source_stream) " +
                    "VALUES ('t1', 'Beer', 'COUNTER', 'count', 0, '', NULL, NULL, NULL, NULL)",
            )
            db.execSQL(
                "INSERT INTO data_points (id, tracker_id, at, zone, value, high, end, unit, sub_type, note, " +
                    "source_package, source_stream, " +
                    "source_id, source_rev, source_raw, deleted) VALUES ('p1', 't1', 0, 'UTC', 1.0, NULL, NULL, 'count', NULL, NULL, " +
                    "NULL, NULL, NULL, NULL, NULL, 0)",
            )
        }

        helper.runMigrationsAndValidate(DB, 18, true).use { db ->
            assertEquals(listOf("Beer|0|null"), db.rows("SELECT name, on_day_page, role FROM trackers"))
            assertEquals(listOf("p1|null"), db.rows("SELECT id, day FROM data_points"))
            assertEquals(listOf("0"), db.rows("SELECT COUNT(*) FROM diary_days"))
        }
    }

    @Test
    fun `18 to 19 keeps days and routines, the days open, the routines not linked to the day page`() {
        helper.createDatabase(DB, 18).use { db ->
            db.execSQL("INSERT INTO diary_days (date, text, updated_at) VALUES ('2026-12-01', 'Gut', 0)")
            db.execSQL(
                "INSERT INTO routines (id, title, rrule, start_date, time, checkable, created_at, ignores_pauses) " +
                    "VALUES ('r1', 'Tagebuch', 'FREQ=DAILY', '2026-12-01', '21:30', 1, 0, 0)",
            )
        }

        helper.runMigrationsAndValidate(DB, 19, true).use { db ->
            assertEquals(listOf("Gut|null"), db.rows("SELECT text, completed_at FROM diary_days"))
            assertEquals(listOf("Tagebuch|null"), db.rows("SELECT title, day_page_offset FROM routines"))
        }
    }

    @Test
    fun `19 to 20 keeps data points, none of them taken over`() {
        helper.createDatabase(DB, 19).use { db ->
            db.execSQL(
                "INSERT INTO data_points (id, tracker_id, at, zone, value, deleted, day) " +
                    "VALUES ('p1', 't1', 0, 'UTC', 7.5, 0, '2026-12-01')",
            )
        }

        helper.runMigrationsAndValidate(DB, 20, true).use { db ->
            assertEquals(listOf("7.5|null|null"), db.rows("SELECT value, import_system, import_value FROM data_points"))
        }
    }

    @Test
    fun `20 to 21 shows the day rating as faces and sleep quality as how rested, others unchanged`() {
        helper.createDatabase(DB, 20).use { db ->
            for ((id, role, style) in listOf(
                Triple("day", "'DAY_RATING'", "NULL"),
                Triple("sleep", "'SLEEP_QUALITY'", "'FACES'"),
                Triple("own", "NULL", "NULL"),
            )) {
                db.execSQL(
                    "INSERT INTO trackers (id, name, type, created_at, sub_types, on_day_page, role, rating_style) " +
                        "VALUES ('$id', '$id', 'SCALE', 0, '', 1, $role, $style)",
                )
            }
        }

        helper.runMigrationsAndValidate(DB, 21, true, MIGRATION_20_21).use { db ->
            assertEquals(
                listOf("day|FACES", "own|null", "sleep|SLEEP"),
                db.rows("SELECT id, rating_style FROM trackers ORDER BY id"),
            )
        }
    }

    @Test
    fun `21 to 22 keeps trackers, none of them ordered yet`() {
        helper.createDatabase(DB, 21).use { db ->
            db.execSQL(
                "INSERT INTO trackers (id, name, type, created_at, sub_types, on_day_page) VALUES ('t1', 'Kaffee', 'NUMBER', 0, '', 1)",
            )
        }

        helper.runMigrationsAndValidate(DB, 22, true).use { db ->
            assertEquals(listOf("Kaffee|null"), db.rows("SELECT name, day_order FROM trackers"))
        }
    }

    private fun androidx.sqlite.db.SupportSQLiteDatabase.rows(sql: String): List<String> =
        query(sql).use { cursor ->
            generateSequence {
                if (cursor.moveToNext()) {
                    (0 until cursor.columnCount).joinToString(
                        "|",
                    ) { cursor.getString(it) ?: "null" }
                } else {
                    null
                }
            }.toList()
        }

    private fun androidx.sqlite.db.SupportSQLiteDatabase.count(table: String): Int =
        query("SELECT COUNT(*) FROM $table").use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }

    private companion object {
        const val DB = "migration-test.db"
    }
}
