# Checklist: first production release

Agreed with the owner on 2026-12-01. The developer account is an older one, so Google's
"12 testers for 14 days" rule does not apply. Tick items off here as they are done.

## Must have

- [ ] **Merge and use it:** fold the fixups, merge `feat/calendar-mirror` into `main` (DB 18–21:
      diary, completed days, linked reminders, weather, Health Connect, rating looks), and use it
      on the owner's phone for about a week.
- [ ] **Export:** a full JSON export of everything (documented, versioned schema) through the
      share sheet / SAF, with a plaintext warning. Without it, a lost phone or a forgotten
      passphrase plus a lost recovery key loses everything, and the "no lock-in" promise isn't
      kept. Privacy policy: add an export section in the same commit.
- [ ] **Name:** decide on "Kladde" (or the runner-up) after the Play Store, trademark
      (DPMA / EUIPO / TMview, classes 9 and 42) and domain checks. Rename before production, not
      after.
- [ ] **Store listing:** new screenshots (Tag tab, routines, calendar, Health Connect) from the
      emulator with demo data; texts checked against the shipped build (`title.txt`,
      `short-description.txt`, `full-description.txt`, all languages).
- [ ] **Play Console declarations**, in the release that ships the behaviour:
  - [ ] *App access* → **Ja**, with reviewer instructions: no account; create a vault with any
        passphrase; fingerprint optional; the passphrase always unlocks.
  - [ ] *Health Connect* declaration for reading sleep, texts in
        [play/health-connect-declaration.md](play/health-connect-declaration.md). Google reviews it
        by hand; or ship the first release without Health Connect.
  - [ ] *Data safety* stays **Nein** (nothing leaves the device): re-check against the build.
- [ ] **Version:** a real `versionName`/`versionCode` and release notes (de, en and every listing
      language).
- [ ] **Closed or internal test** of the exact release build (R8 on, release signing) on the
      owner's phone and the emulator before promoting to production.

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
