# 0005 — Export file with an optional password, and import

- Status: accepted
- Date: 2026-12-02

## Context

Before the first production release Kladde needs an export (release checklist): without one, a
lost phone, or a forgotten passphrase plus a lost recovery key, loses everything, and the
"no lock-in" promise isn't kept. The owner asked for "an export with an optional password for
encryption" (2026-12-02). Kladde has no internet permission, so the file can only leave through
the system: the user picks where it goes.

## Decisions

- **One JSON file of everything** (`docs/export.md`, format `kladde-export` 1): every table in
  full, tombstones included, readable names, ISO-8601 times, real lists. Read in one transaction.
  CSV per tracker and PDF reports come later and are separate.
- **Password on by default**, switchable off. Without it the screen warns that the file is
  readable by whoever gets it, health data included. The password is the export's own, typed
  twice, at least 8 characters; Kladde doesn't keep it.
- **Own crypto envelope, not a zip/7z/age file:** Argon2id + XChaCha20-Poly1305 from libsodium,
  the same constructions and cost as the vault (`docs/crypto.md`, "Export file"), so no new
  dependency and nothing hand-made. Not tied to the vault key, so the file opens anywhere with
  only its password. `scripts/decrypt-export.py` (PyNaCl) opens it on a computer.
  - Rejected: password-protected zip (ZipCrypto is broken; AES zip needs a new library and many
    tools can't open it), `age` (needs a Kotlin implementation as a dependency), OpenPGP
    (heavy library, many options to get wrong).
- **Saved through the Storage Access Framework** (`CreateDocument`), written straight into the
  chosen file: no copy in the app's cache or shared storage, no share sheet (which would hand
  the plaintext to another app's cache).
- **Import (owner, 2026-12-02): a merge that only adds.** Rows the phone lacks are added, rows it
  has stay; nothing is changed or deleted, so importing can never lose data and is safe to repeat.
  Into an empty app that is a full restore. Role trackers (day rating, weather, sleep) are matched
  by role, so a new phone's own day rating field gets the old values instead of a twin.
  - Rejected: "replace everything" (one wrong tap deletes the phone's data) and "newest wins"
    (most tables have no change time, and two phones' edits would silently overwrite each other;
    that belongs to sync).
- **Privacy policy:** a new "Export and import" section; the listing's "your data can't leave your phone"
  became "it can't send your data anywhere", since the user now can take it out.
- Play *Data safety* stays **Nein**: a user-initiated export to a place the user picks is not
  collection.

## Consequences

- A new table or column must go into the export; `DataExportTest` compares the export against
  `sqlite_master`.
- Changing a field's meaning bumps the export version; the import has to read old versions.
- Argon2id needs 64 MiB for a moment; on failure the save reports an error.
