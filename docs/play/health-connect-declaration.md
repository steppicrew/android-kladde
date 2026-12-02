# Play Console: Health Connect declaration (drafts)

For the release that ships `android.permission.health.READ_SLEEP` (ADR 0004). Answers in English
for Google's reviewers; the Play Console default language is en-US.

**When:** the form ("App content" → "Health apps" / Health Connect permissions) shows up once an
app bundle that declares Health Connect permissions is uploaded to a track. A draft release is
enough to get to it. The release can't go out until the declaration is submitted, and Google
reviews it by hand. So: upload the bundle, fill in the form, then send the release for review.
Check the console's current wording; Google changes these forms now and then.

Before submitting: the privacy policy with its Health Connect section must be live
(https://steppicrew.github.io/android-kladde/, published from `main`).

## Data types requested

| Data type | Access | Why |
|---|---|---|
| Sleep (`SleepSessionRecord`) | Read | Sleep duration and a sleep quality rating on the user's day page |

No write access, no background access, no other data types.

## App category / primary use

Wellness / personal journal: a private diary with personal data tracking (mood, sleep, drinks,
routines). Sleep is shown next to the day's diary entry and other day values.

## Feature description (how the app uses the data)

> Kladde is a private diary and personal tracker. On its day page the user can record how the
> day went, a sleep duration and a sleep quality rating. If the user turns on "Take sleep from
> Health Connect", Kladde reads the sleep session that ended on the day the user has open, and
> fills in the sleep duration (time asleep, without awake stages) and a 1–5 sleep quality rating
> derived from the night's length compared with the user's usual sleep (the median of the 30
> nights before, read at the same time and not stored), deep sleep, REM and time awake. The user sees which app recorded the night and can change
> or clear both values; changed values are kept and marked as changed by hand.

## Justification for Sleep (read)

> Sleep is the only data type Kladde reads. It is needed to show the user's own sleep next to
> their diary entry for that day, so they can see how sleep relates to their day. Kladde reads
> only while the user has a day open in the app: the night that ended on that day, and the nights
> of the 30 days before to work out the user's usual sleep length (only their length is used; they
> are not stored). Never in the background.

## Data handling

> Data read from Health Connect is stored only on the device, in Kladde's database, which is
> encrypted with a key protected by the user's passphrase. The app has no internet permission:
> Kladde never transfers the data off the device itself, never shares it with third parties, and
> never uses it for advertising, profiling or any purpose other than showing it to the user in the
> app. Only when the user asks for it, "Export data" writes all of the user's own data, sleep
> included, into one file at a place the user picks (password-protected by default), so the user
> can keep a backup or move to a new phone. The user can revoke the permission in Health Connect
> at any time.

## Limited Use

Confirm: the app complies with the Health Connect Permissions policy and its Limited Use
requirements (use only to provide the user-facing feature; no transfer, no ads, no sale, no
human reading except with the user's consent, for security, or to comply with law).

## Privacy policy

URL: https://steppicrew.github.io/android-kladde/ (section "Health Connect"; German page
`index.de.html`). Shown in the app as the permission rationale when Health Connect links to it.

## If a demo video is asked for (about 1 minute, emulator, demo data)

1. Open Kladde (made-up demo data, emulator `Kladde_API36`), go to the "Day" tab.
2. "Manage fields" → "Take sleep from Health Connect" → Health Connect asks to read Sleep only →
   Allow.
3. Back on the day page: Sleep "7:00 h" and Sleep quality filled in, "From Health Connect (app)".
4. Change the sleep value by hand → "changed by hand" shows.
5. In Health Connect, open Kladde's entry → "privacy policy" opens Kladde's explanation screen.

The `sleep:demo` debug command writes the made-up night (debug build only; for a video of the
release build, record a night with a sleep app on the emulator instead).
