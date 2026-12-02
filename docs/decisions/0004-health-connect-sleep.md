# 0004 — Sleep from Health Connect

- Status: accepted
- Date: 2026-12-01

## Context

The owner wants sleep duration and sleep quality on the day page, taken over from Health Connect
when chosen, editable, with the source kept (plan step 3 in CLAUDE.md, "Diary and day page").

## Decisions (agreed with the owner, 2026-12-01)

- **Opt-in, read only, sleep only.** Kladde asks for `android.permission.health.READ_SLEEP` and
  nothing else, from "Felder verwalten" → "Schlaf aus Health Connect übernehmen". No write
  permission in a release (the debug build has `WRITE_SLEEP` for the `sleep:demo` command only).
- **Foreground only.** Kladde reads when a day page is open: the night that ended that day, and
  the nights of the 30 days before for the usual sleep length (only their length is used, none of
  them is kept). Health Connect lets an app read 30 days back from its first grant, so this works
  from the start without `READ_HEALTH_DATA_HISTORY`. No background reads, so no `READ_HEALTH_DATA_IN_BACKGROUND` and no WorkManager job.
- **One night, one app.** `sleepFor` takes the sessions that ended on the day; when several apps
  recorded them (watch and phone), the app with the most time asleep wins instead of adding up.
- **Quality** (changed 2026-12-02, owner: Garmin said "Ausreichend", Kladde showed the worst face
  from deep sleep alone) is the average of up to four factors, each 1–5, halves rounded up
  (`SleepNight.rating`): **length** against the usual sleep, the median time asleep of the 30 nights
  before once there are 7 (5 up to 15 min short, one step less per further 30 min; longer is 5),
  **deep** share of the staged sleep (2 from 5 %, 3 from 8 %, 4 from 12 %, 5 from 16 %), **REM**
  share (2 from 9 %, 3 from 13 %, 4 from 17 %, 5 from 21 %) and **time awake** (5 up to 10 min,
  4 up to 20, 3 up to 35, 2 up to 60). Factors that aren't recorded are left out; without stages
  and history there is no rating. The day page shows the factors under the field. A guide, not a
  diagnosis; the user can change it. Garmin's own sleep score isn't in Health Connect.
- **Source kept** per value (DB 20: `data_points.import_system`, `import_app`, `import_value`).
  A value taken over follows Health Connect until the user changes it (then it stays and shows
  "von Hand geändert") or clears it (a tombstone keeps it from coming back).
- **Library:** `androidx.health.connect:connect-client` 1.1.0, Apache-2.0 (AOSP), and its
  dependencies (AndroidX, Guava, protobuf, coroutines) all Apache-2.0. It talks to Health Connect
  on the device over IPC; no network. Fine for an F-Droid build as a library, though Health
  Connect itself is a Google component on Android 13 and older.

## Consequences

- Privacy policy: a "Health Connect" section (en/de), also shown in the app as the permission
  rationale (`HealthPermissionsActivity`, Android 13 action and Android 14+ alias).
- **Play Console:** a release with `READ_SLEEP` needs the Health Connect declaration (Health apps
  declaration + the data type and why) and the policy section live before it is published.
- Later data types (steps, weight, blood pressure, heart rate) go the same way: one read
  permission each, asked when the user turns that type on.
