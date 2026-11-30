package de.steppicrew.kladde.routines

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.util.Log
import de.steppicrew.kladde.model.CalendarEvent
import de.steppicrew.kladde.model.calendarEvents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Copies the routines the user chose ([de.steppicrew.kladde.model.Routine.inCalendar]) into a
 * calendar of Kladde's own on this phone, one way: a local calendar that no account syncs, read
 * only in calendar apps. It holds the events from a week ago to [AHEAD] ahead and is written
 * again after every change; with no routine chosen it is removed. Without the calendar
 * permission nothing happens.
 */
class CalendarMirror(
    context: Context,
    private val reminders: Reminders,
) {
    private val context = context.applicationContext
    private val resolver = this.context.contentResolver

    /** The account calendar apps list it under: the app's name, which tells debug and release apart. */
    private val account =
        this.context.applicationInfo
            .loadLabel(this.context.packageManager)
            .toString()
    private val lock = Mutex()

    /** Whether the user allowed Kladde to read and write calendars. */
    val isAllowed: Boolean
        get() =
            PERMISSIONS.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** Writes the calendar again whenever something about routines changes, as long as [scope] lives. */
    fun watch(scope: CoroutineScope) = reminders.onChange(scope) { sync() }

    /** Makes the calendar match the routines as stored now. */
    suspend fun sync() =
        lock.withLock {
            if (!isAllowed) {
                Log.i(TAG, "calendar: not allowed")
                return@withLock
            }
            withContext(Dispatchers.IO) {
                try {
                    write()
                } catch (e: SecurityException) {
                    // The permission was taken back just now.
                    Log.w(TAG, "calendar: not allowed", e)
                }
            }
        }

    private suspend fun write() {
        val here = ZoneId.systemDefault()
        val today = LocalDate.now(here)
        val plan = reminders.plan(today)
        val calendar = calendarId()
        if (plan.routines.none { it.inCalendar }) {
            if (calendar != null) resolver.delete(asSyncAdapter(Calendars.CONTENT_URI), "${Calendars._ID} = ?", arrayOf("$calendar"))
            return
        }
        val id = calendar ?: createCalendar(here)
        val wanted = plan.calendarEvents(today.minus(BEHIND), today.plus(AHEAD), today, here).associateBy { it.key }
        val stored = storedEvents(id)
        val ops = ArrayList<ContentProviderOperation>()
        for ((key, row) in stored) {
            val event = wanted[key]
            when {
                event == null -> ops += ContentProviderOperation.newDelete(eventUri(row.id)).build()
                values(id, event).signature() != row.signature ->
                    ops += ContentProviderOperation.newUpdate(eventUri(row.id)).withValues(values(id, event)).build()
            }
        }
        for ((key, event) in wanted) {
            if (key in stored) continue
            val values = values(id, event).apply { put(Events.SYNC_DATA1, key) }
            ops += ContentProviderOperation.newInsert(asSyncAdapter(Events.CONTENT_URI)).withValues(values).build()
        }
        ops.chunked(BATCH).forEach { resolver.applyBatch(CalendarContract.AUTHORITY, ArrayList(it)) }
        Log.i(TAG, "calendar: ${wanted.size} events, ${ops.size} changes")
    }

    private fun calendarId(): Long? =
        resolver
            .query(
                asSyncAdapter(Calendars.CONTENT_URI),
                arrayOf(Calendars._ID),
                "${Calendars.ACCOUNT_NAME} = ? AND ${Calendars.ACCOUNT_TYPE} = ?",
                arrayOf(account, CalendarContract.ACCOUNT_TYPE_LOCAL),
                null,
            )?.use { if (it.moveToFirst()) it.getLong(0) else null }

    private fun createCalendar(here: ZoneId): Long {
        val name = account
        val values =
            ContentValues().apply {
                put(Calendars.ACCOUNT_NAME, account)
                put(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
                put(Calendars.NAME, name)
                put(Calendars.CALENDAR_DISPLAY_NAME, name)
                put(Calendars.CALENDAR_COLOR, COLOR)
                // Kladde is where routines are changed: calendar apps may only show them.
                put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_READ)
                put(Calendars.OWNER_ACCOUNT, account)
                put(Calendars.VISIBLE, 1)
                put(Calendars.SYNC_EVENTS, 1)
                put(Calendars.CALENDAR_TIME_ZONE, here.id)
            }
        val uri = checkNotNull(resolver.insert(asSyncAdapter(Calendars.CONTENT_URI), values)) { "calendar not created" }
        return uri.lastPathSegment!!.toLong()
    }

    /** The events in the calendar by key, with what they were written with. */
    private fun storedEvents(calendar: Long): Map<String, StoredEvent> =
        resolver
            .query(
                asSyncAdapter(Events.CONTENT_URI),
                arrayOf(Events._ID, Events.SYNC_DATA1) + COMPARED,
                "${Events.CALENDAR_ID} = ?",
                arrayOf("$calendar"),
                null,
            )?.use { cursor ->
                buildMap {
                    while (cursor.moveToNext()) {
                        val signature = COMPARED.indices.map { cursor.getString(it + 2) }
                        // A second event with the same key (it shouldn't happen) is deleted as one not wanted.
                        val key = cursor.getString(1) ?: "?${cursor.getLong(0)}"
                        put(if (containsKey(key)) "?${cursor.getLong(0)}" else key, StoredEvent(cursor.getLong(0), signature))
                    }
                }
            }.orEmpty()

    private fun values(
        calendar: Long,
        event: CalendarEvent,
    ): ContentValues {
        val start = event.start
        // An all-day event runs from midnight UTC to the next, as the calendar provider wants it.
        val from = start?.toEpochMilli() ?: utcMidnight(event.date)
        val until = start?.plus(LENGTH)?.toEpochMilli() ?: utcMidnight(event.date.plusDays(1))
        return ContentValues().apply {
            put(Events.CALENDAR_ID, calendar)
            put(Events.TITLE, event.title)
            put(Events.DTSTART, from)
            put(Events.DTEND, until)
            put(Events.ALL_DAY, if (start == null) 1 else 0)
            put(Events.EVENT_TIMEZONE, if (start == null) "UTC" else event.zone.id)
            // Kladde reminds itself, with Erledigt / Auslassen: no second alarm from the calendar.
            put(Events.HAS_ALARM, 0)
        }
    }

    private fun eventUri(id: Long): Uri = asSyncAdapter(ContentUris.withAppendedId(Events.CONTENT_URI, id))

    /** Writing as the calendar's sync adapter: a local calendar has no other, and rows are really deleted. */
    private fun asSyncAdapter(uri: Uri): Uri =
        uri
            .buildUpon()
            .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
            .appendQueryParameter(Calendars.ACCOUNT_NAME, account)
            .appendQueryParameter(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            .build()

    private class StoredEvent(
        val id: Long,
        val signature: List<String?>,
    )

    companion object {
        /** What the calendar needs, asked for when a routine is first copied into it. */
        val PERMISSIONS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

        private const val TAG = "Kladde"

        /** How far back and ahead the calendar holds events. */
        private val BEHIND = java.time.Period.ofWeeks(1)
        private val AHEAD = java.time.Period.ofWeeks(8)

        /** Routines have no length: a timed event is shown as half an hour. */
        private val LENGTH: Duration = Duration.ofMinutes(30)

        /** Operations per batch, well below the provider's limit. */
        private const val BATCH = 100

        /** The cover colour of the app icon (art/icon.svg). */
        private const val COLOR = 0xFF2F5D62.toInt()
    }
}

/** The columns an event is written with besides its calendar and key, compared to tell whether it changed. */
private val COMPARED = arrayOf(Events.TITLE, Events.DTSTART, Events.DTEND, Events.ALL_DAY, Events.EVENT_TIMEZONE, Events.HAS_ALARM)

private const val MILLIS = 1000L

/** What tells whether a stored event needs writing again, as text like the provider returns it. */
private fun ContentValues.signature(): List<String?> = COMPARED.map { getAsString(it) }

private fun utcMidnight(date: LocalDate): Long = date.atStartOfDay(ZoneOffset.UTC).toEpochSecond() * MILLIS
