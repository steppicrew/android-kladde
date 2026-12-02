# Checklist: first production release

Agreed with the owner on 2026-12-01. The developer account is an older one, so Google's
"12 testers for 14 days" rule does not apply. Tick items off here as they are done.

## Must have

- [ ] **Merge and use it:** fold the fixups, merge `feat/calendar-mirror` into `main` (DB 18–21:
      diary, completed days, linked reminders, weather, Health Connect, rating looks), and use it
      on the owner's phone for about a week.
- [x] **Export:** a full JSON export of everything (`docs/export.md`, ADR 0005) through SAF,
      password-protected by default, a plaintext warning without; privacy policy and listing
      updated (2026-12-02). Import (a merge that only adds) the same day.
- [x] **Name:** "Kladde", checked by the owner (Play Store, trademarks, domain) on 2026-12-02.
- [x] **Store listing** (published 2026-12-02, 17 languages, new screenshots in de/en): new screenshots (Tag tab, routines, calendar, Health Connect) from the
      emulator with demo data; texts checked against the shipped build (`title.txt`,
      `short-description.txt`, `full-description.txt`, all languages).
- [ ] **Play Console declarations**, in the release that ships the behaviour:
  - [ ] *App access* → **Ja**, with reviewer instructions: no account; create a vault with any
        passphrase; fingerprint optional; the passphrase always unlocks.
  - [x] *Health Connect* declaration for reading sleep (submitted 2026-12-02), texts in
        [play/health-connect-declaration.md](play/health-connect-declaration.md). Google reviews it
        by hand; or ship the first release without Health Connect.
  - [ ] *Data safety* stays **Nein** (nothing leaves the device): re-check against the build.
- [x] **Version:** 1.0.0 (versionCode 2; code 1 was the internal test of 2026-11-28), release
      notes in every listing language under `app/src/main/play/release-notes/` (2026-12-02).
- [x] **Closed or internal test** (1.0.0 on the internal track, promoted to production by the
      owner on 2026-12-02, now in Google's review) of the exact release build (release signing; R8 was off for
      1.0.0 and is on from the next release, tested on the emulator 2026-12-02) on the owner's phone and the
      emulator before promoting to production.

## Should have

- [ ] Add and edit trackers by hand (today only ADX senders and day fields create them).
- [ ] A screen to see and revoke ADX senders (`AdxReceiver.revoke` exists).
- [ ] App names instead of package names in the entries list and the Health Connect source line.
- [x] Translations into the app-kerf languages, app, privacy policy and listing (2026-12-02,
      machine-translated; Arabic checked right-to-left on the emulator).
- [ ] A native speaker checks them, at least the privacy policy.
- [ ] Publish the 15 new listing languages **texts only** first (move each `graphics/` aside), then
      the graphics: the plugin fails uploading images to a listing that doesn't exist yet.
- [ ] A licence for the repo (open question in CLAUDE.md), and one for ADX.

## Not needed for the first release

Sync, auto-lock (A2/A3), pending completions while locked, ADX option A, correlations, PDF
reports, the weather app.

## After 1.0.0

- [x] 1.0.1 (versionCode 3, 2026-12-02): R8 (app ~36 → ~7 MB), no second passphrase prompt after
      setup. Release build tested on the emulator before upload.
