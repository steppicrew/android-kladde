# Kladde crypto specification

Status: format version 1, **built** (2026-11-29: `core/crypto`, `app/…/vault`, SQLCipher in `core/data`). Decisions: [ADR 0003](decisions/0003-encryption-at-rest.md).
Read this before touching `core/crypto`, `core/data`'s database setup or `core/sync`.

## Goals and limits

- User data on the device is encrypted at rest with a key the app controls, not only by
  Android's file-based encryption.
- The design is the one later sync needs: one vault key (VK) per vault, wrapped by several
  key slots; only wrapped keys and ciphertext ever leave the device.
- Not a goal of the first step (see ADR 0003, "unlock once per phone start"): keeping data
  unreadable while the phone is unlocked and Kladde's process runs, or against an attacker
  with root on the running phone. That is the later "auto-lock" step.

## Primitives

All from libsodium (via Lazysodium), never hand-made. Android Keystore wraps the device slot.

| Purpose | Construction |
|---|---|
| Random bytes | `randombytes_buf` |
| Passphrase → KEK | `crypto_pwhash`, `ALG_ARGON2ID13`, 16-byte salt, 32-byte output |
| Key wrapping, payloads | `crypto_aead_xchacha20poly1305_ietf` (24-byte random nonce) |
| Subkeys from VK or the recovery key | `crypto_kdf_derive_from_key` (BLAKE2b) |
| Vault key pair, writes while locked | `crypto_box_keypair`, `crypto_box_seal` (X25519) |
| Recovery key check characters | `crypto_generichash` (BLAKE2b), 32 bytes, first 20 bits |
| Device slot | Android Keystore AES-256-GCM key, non-exportable, StrongBox if present |

## Keys

| Key | What | Where |
|---|---|---|
| **VK** | 32 random bytes; root of all user-data keys | In memory only, while unlocked |
| **KEK_pass** | Argon2id(passphrase, salt, ops, mem) | Derived on unlock, dropped right after |
| **Recovery key (RK)** | 32 random bytes, shown once | Only on the user's paper |
| **KEK_rec** | `kdf(RK, id 1, ctx "KLrecov1")` | Derived on recovery, dropped right after |
| **Device key** | Keystore AES-256-GCM, alias `kladde-vault-v1` | Android Keystore (TEE/StrongBox) |
| **DB key** | `kdf(VK, id 1, ctx "KLdbkey1")`, 32 bytes | In memory, given to SQLCipher |
| **Vault key pair** | X25519; secret key encrypted with `kdf(VK, id 2, ctx "KLboxsk1")` | Header (public key plain) |

Subkey contexts are exactly 8 bytes (libsodium's `crypto_kdf_CONTEXTBYTES`). A new purpose gets a
new context; an existing one never changes meaning.

## Vault header (format 1)

One JSON file, `noBackupFilesDir/vault/header.json`, UTF-8, binary fields as unpadded base64url.
Written atomically (temp file + rename). Everything in it is either public or encrypted.

```json
{
  "format": 1,
  "vaultId": "<uuid v4>",
  "createdAt": "<ISO-8601 instant>",
  "slots": [
    { "type": "passphrase", "kdf": "argon2id13", "salt": "…", "ops": 3, "mem": 67108864,
      "wrapped": { "nonce": "…", "cipher": "…" } },
    { "type": "recovery", "wrapped": { "nonce": "…", "cipher": "…" } }
  ],
  "boxPublicKey": "…",
  "boxSecretKey": { "nonce": "…", "cipher": "…" }
}
```

The **device slot** is not in the header (it means nothing on another device):
`noBackupFilesDir/vault/device.json` = `{ "format": 1, "vaultId", "keystoreAlias", "iv", "cipher" }`
(`DeviceSlot`): AES-256-GCM with a 12-byte IV the Keystore picks and AD `slot/device`.
`cipher` (in every `{nonce, cipher}`) is the ciphertext with its 16-byte tag appended.
Sync (later) uploads the header only.

### Associated data

Every AEAD call binds its ciphertext to its place, so a wrapped key or record can't be moved
into another slot, vault or format:

```
AD = "kladde/1/" + <purpose> + "/" + vaultId
purpose: slot/passphrase | slot/recovery | slot/device | boxsk | record/<type>/<objectId>
```

Records (pending completions, sync ops) use the same scheme with their type and object ID.

## Slots

- **Passphrase:** `wrapped = AEAD(KEK_pass, nonce, VK, AD slot/passphrase)`. The passphrase is
  normalized to Unicode NFC, then UTF-8, so the same text typed on another keyboard or platform
  gives the same bytes. Argon2id starts at
  `ops 3, mem 64 MiB` (above OWASP's minimum, below libsodium's MODERATE, which needs 256 MiB and
  risks being killed on small phones); the parameters live in the slot, so stronger ones can be
  set later and are rewritten on the next unlock. Minimum passphrase length 8; the setup screen
  suggests a short sentence. A wrong passphrase is a normal `Result` failure (AEAD fails), never an
  exception, never logged.
- **Recovery:** RK is shown as 52 base32 characters (RFC 4648 alphabet, no padding) in groups of
  four, plus one group of four check characters = first 20 bits of `generichash(RK)`, so typos are
  caught before any decryption. Reading it accepts lower case, any spacing or dashes, and `0`/`1`/`8`
  for `O`/`I`/`B`. Nothing about RK is stored; a wrong but well-formed key fails at the AEAD.
- **Device:** VK wrapped with the Keystore key. In format 1 the key needs **no** user
  authentication (ADR 0003, A1): it is usable once the phone was unlocked after boot, as the file
  lives in credential-encrypted storage, so a process restarted by an alarm gets VK back. Opening
  Kladde asks for fingerprint / screen lock (platform `BiometricPrompt`, Android 11+, only with a
  screen lock) or the passphrase as a gate, once per phone start (`Settings.Global.BOOT_COUNT`,
  `Gate`). The auto-lock step makes the key auth-bound (A2/A3); the format is the same either way.
  If the slot can't be opened (device reset, Keystore cleared; an auth-bound key would also be
  invalidated by a new fingerprint or a removed screen lock), the app asks for the passphrase or
  recovery key and makes a new device slot; after the recovery key it asks for a new passphrase.
  Biometrics are never the only way in.

Changing the passphrase rewraps VK into a new passphrase slot; a new recovery key (after typing
the passphrase, e.g. when the old one was lost or seen by someone) is 32 new random bytes whose
slot replaces the recovery slot, so the old recovery key stops working. VK itself never changes in
format 1, so nothing else has to be re-encrypted. (Rotating VK after a compromise is a later
format.)

## Database

- Room on **SQLCipher for Android** (`net.zetetic:sqlcipher-android`), via its
  `SupportOpenHelperFactory`. The key is passed as a **raw key** (`x'<64 hex>'`), so SQLCipher's
  own PBKDF2 is skipped: the key is already strong. SQLCipher 4 defaults otherwise
  (AES-256-CBC + HMAC-SHA512 per page, 4096-byte pages).
- **Migration of the existing plain `kladde.db`** on the first start after setup (setup restarts the
  process, as the plain database is open), before Room opens it (`DatabaseEncryption`): `ATTACH 'kladde.enc.db' AS enc KEY "x'…'"`, `SELECT sqlcipher_export('enc')`, copy
  `user_version`, `DETACH`; open the new file and compare row counts per table; only then delete
  the plain file and rename. Interrupted at any point → the plain file is still there and the
  step runs again. Deleting doesn't wipe flash, so pieces of the old plaintext may stay on the chip
  until overwritten; Android's file-based encryption still covers them.
- The database file stays in app-private storage, no backup (`allowBackup="false"`).

## Outside the vault (readable without VK)

Kept as small as possible and listed here so nothing joins silently:

- ADX consent store (sender packages, stream → tracker mapping), see CLAUDE.md.
- Reminder alarms held by Android (`AlarmManager`): routine IDs only. Notification texts are
  shown in plaintext by design (routine title, owner's choice).
- SharedPreferences: view choice, reminder sound, hint flags — no user content.
- The vault header and device slot (public or encrypted).

## Export file

A password-protected export (`ExportEncryption` in `core/crypto`, ADR 0005; the JSON inside is
[export.md](export.md)). Deliberately **not** tied to the vault: no VK, no slot, so the file opens
on a new phone or a computer with only its password.

```json
{"format":"kladde-export-encrypted","version":1,"kdf":"argon2id13",
 "salt":"…","ops":3,"mem":67108864,"nonce":"…","cipher":"…"}
```

- Password: NFC-normalised, UTF-8, at least 8 characters (the UI asks for it twice).
- Key: `crypto_pwhash` Argon2id13, 16-byte random salt, the vault's default cost (`ops` 3,
  `mem` 64 MiB, stored in the file), 32-byte output.
- Payload: `crypto_aead_xchacha20poly1305_ietf` over the export JSON, 24-byte random nonce, AD
  `"kladde/1/export"` (UTF-8). `cipher` includes the 16-byte tag.
- Binary fields are base64url without padding.
- Opening: unknown `format`/`version`/`kdf` or a bad salt → not an export; failed decryption →
  wrong password (or a changed file; the two can't be told apart).
- Frozen vector in `ExportEncryptionTest` (fixed salt and nonce, `ops` 1, `mem` 8 KiB), checked
  against `scripts/decrypt-export.py` (PyNaCl).

## Later steps (same format)

- **Auto-lock:** drop VK after N minutes in the background. Then reminders need their own small
  store outside the database, and Erledigt/Auslassen from a notification and ADX entries while
  locked become `crypto_box_seal` records to `boxPublicKey` (writeable, not readable, while
  locked), merged exactly once on unlock.
- **Sync:** op-log segments as AEAD records under `kdf(VK, …)` subkeys; the header is the only
  shared key material.

## Tests

- Known-answer: libsodium's own Argon2id vectors (`test/default/pwhash_argon2id.c`) and the
  XChaCha20-Poly1305 vector of `draft-irtf-cfrg-xchacha-03` A.3.1 through our binding
  (`SodiumVectorsTest`); format 1 frozen with fixed "random" bytes (`FormatVectorTest`: header,
  recovery key text, DB key), the recovery text and DB key cross-checked with Python's base32 and
  BLAKE2b; the export file likewise (`ExportEncryptionTest`, cross-checked with PyNaCl).
- Round trip: create → unlock with each slot → same VK; change passphrase; new device slot.
- Tamper: any changed byte of nonce, ciphertext, AD, vault ID or slot type fails; a slot copied
  into another vault fails; wrong passphrase and mistyped recovery key give `Result` failures.
- Migration: plain DB → encrypted with identical rows; interruption at each step recovers.

## Rules

- Never log, print or put into exceptions: passphrases, RK, VK, subkeys, plaintext. `toString` of
  key holders is redacted; byte arrays holding keys are zeroed (`sodium_memzero`) when dropped.
- Every format carries `format`; decoders for old formats stay.
- A change here needs a new ADR and updated vectors.
