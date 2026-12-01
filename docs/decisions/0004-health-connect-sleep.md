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
- **Foreground only.** Kladde reads when a day page is open: the night that ended that day. No
  background reads, so no `READ_HEALTH_DATA_IN_BACKGROUND` and no WorkManager job.
- **One night, one app.** `sleepFor` takes the sessions that ended on the day; when several apps
  recorded them (watch and phone), the app with the most time asleep wins instead of adding up.
- **Quality** is a 1–5 rating from the deep sleep share among the recorded stages: 1 below 8 %,
  2 from 8 %, 3 from 12 %, 4 from 16 %, 5 from 20 % (adults get about 13–23 %). Without stages
  there is no rating. A guide, not a diagnosis; the user can change it.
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
