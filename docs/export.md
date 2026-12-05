# Export file (format 1)

"Daten exportieren" in the menu beside the tabs writes everything in Kladde into one file, saved
where the user picks (Storage Access Framework; Kladde itself sends it nowhere). "Daten
importieren" reads it back (see "Import" below). Built 2026-12-02, ADR 0005.

Two kinds of file:

| File | When | Contents |
|---|---|---|
| `kladde-YYYY-MM-DD.kladde` | password on (default) | the export, encrypted (see [crypto.md](crypto.md), "Export file") |
| `kladde-YYYY-MM-DD.json` | password off, after a plaintext warning | the export as plain JSON |

On a computer, `scripts/decrypt-export.py FILE > export.json` opens an encrypted file (needs
PyNaCl; password from `KLADDE_EXPORT_PASSWORD` or asked for).

## The JSON (`DataExport` in `core/data`)

UTF-8, one object. Every table in full, deleted entries (tombstones) included, so nothing is lost.
Every field is always present; absent values are `null`. Times are ISO-8601 instants in UTC
(`2026-12-02T19:10:00Z`) with the zone ID beside them where the local day matters; days are
`YYYY-MM-DD`, wall-clock times `HH:MM`.

```json
{
  "format": "kladde-export",
  "version": 1,
  "exportedAt": "2026-12-02T17:06:10.316Z",
  "app": "Kladde 0.1.0",
  "trackers": [], "dataPoints": [], "diaryDays": [], "labels": [],
  "routines": [], "routineScheduleChanges": [], "routineGroups": [], "routineCompletions": [],
  "routineBlockRules": [], "routineMoves": [], "routineExtraDays": [], "routinePauses": []
}
```

| Key | One entry per | Fields |
|---|---|---|
| `trackers` | tracker or day field | `id`, `name`, `type` (`NUMBER`, `COUNTER`, `SCALE`, …), `unit`, `createdAt`, `subTypes` (list), `scaleMin`, `scaleMax`, `source` (`package`, `stream`: the ADX sender that made it), `onDayPage`, `role` (e.g. `DAY_RATING`, `WEATHER_SKY`, `SLEEP_HOURS`), `ratingStyle`, `dayOrder` (place on the day page, null if never ordered) |
| `dataPoints` | value or event | `id`, `trackerId`, `at`, `zone`, `day` (set for day-page values), `value`, `high`, `end`, `unit`, `subType` (for the weather sky: `sunny`, `partly_cloudy`, `cloudy`, `fog`, `rain`, `snow`, `storm`), `note`, `deleted`, `source` (`package`, `stream`, `id`, `rev`, `raw`: the sender's full op), `imported` (`system`, `app`, `value`: what Health Connect gave before any change by hand) |
| `diaryDays` | day with text or completed | `date`, `text` (Markdown), `updatedAt`, `completedAt` |
| `labels` | entry type another app sent | `id`, `trackerId`, `key`, `status`, `createdAt`, `displayName`, `defaults`, `attrKeys`, `source`, `senderLabel`, `senderDefaults` |
| `routines` | routine | `id`, `title`, `rrule` (RFC 5545 subset; `X-KLADDE-SPAN=MMDD/MMDD` for yearly spans across months), `startDate`, `time`, `timeZone` (null = floating), `checkable`, `createdAt`, `ignoresPauses`, `remindMinutesBefore`, `inCalendar`, `calendarTitle`, `dayPageOffset` |
| `routineScheduleChanges` | later schedule | `routineId`, `validFrom`, `rrule` (empty = not planned), `time` |
| `routineGroups` | routine in a group | `routineId`, `name` |
| `routineCompletions` | ticked occurrence | `routineId`, `date` (the planned day), `status` (`DONE`, `SKIPPED`), `recordedAt`, `zone`, `doneAt` |
| `routineBlockRules` | condition | `routineId`, `notOnDaysWith` (routine ID) |
| `routineMoves` | moved or cancelled occurrence | `routineId`, `originalDate`, `newDate` (null = cancelled), `newTime` |
| `routineExtraDays` | extra one-off day | `routineId`, `date` |
| `routinePauses` | pause | `id`, `from`, `until` (null = open), `routineIds` (empty with no `groups` = all routines), `groups`, `note` |

## Import (`DataImport` in `core/data`)

A merge that only adds: a row whose key the database doesn't have yet is added, a row it has
stays as it is (the phone wins). Nothing is changed or deleted, and the same file twice adds
nothing the second time; into an empty app it is a full restore. Before anything is added the
screen shows when the file was exported and what it holds. An encrypted file asks for its
password first.

- Keys: the IDs, `date` for diary days, and `(routineId, …)` for the routine tables. A day value
  for a field and day the phone already has stays the phone's (one value per field and day).
- Trackers with a `role` (day rating, weather, sleep) are matched by role: when the phone already
  made its own, the file's values go into that one instead of a second field.
- Not in the file, so not restored: which apps may send through ADX (they ask again), Health
  Connect and calendar permissions, reminder sound and the routines view.
- A newer `version` than the app knows is refused ("update the app first").

Rules:

- A new table or column goes into the export in the same change; `DataExportTest` fails when a
  table is missing.
- Adding a field keeps version 1 (readers ignore unknown fields). Renaming, removing or changing
  the meaning of a field bumps `version`, and an import keeps reading the old one.
