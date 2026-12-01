# 0003 — Encryption at rest, first step

- Status: accepted
- Date: 2026-11-28

## Context

Kladde keeps diary-like and health data in a plain Room database, protected only by Android's
app sandbox and file-based encryption. CLAUDE.md's target design (vault key, passphrase,
recovery key, Keystore cache, auto-lock with sealed pending records) is large; the owner chose
(2026-11-28) to start with "unlock once per phone start" and the full key structure, so that the
auto-lock step adds to it without re-encrypting anything. Spec: [crypto.md](../crypto.md).

## Decisions (agreed with the owner, 2026-11-28)

- **Key structure now:** one vault key (VK) with a passphrase slot, a recovery-key slot and a
  device slot, plus the vault's X25519 key pair; format versioned from 1.
- **Passphrase and recovery key at setup**, recovery key shown once; losing both loses the data,
  and the setup screen says so. Fingerprint / device PIN optional, never the only way in.
- **Database:** Room on SQLCipher, keyed with a VK subkey; the existing plain database is
  encrypted in place on the first unlock after setup.
- **Libraries** (no network access; all fine for an F-Droid build):

  | Library | Version | Licence | Why |
  |---|---|---|---|
  | `net.zetetic:sqlcipher-android` | 4.20.0 | BSD-style (SQLCipher Community) | Encrypted SQLite under Room |
  | `com.goterl:lazysodium-android` (libsodium inside) | 5.2.0 | MPL-2.0 (libsodium: ISC) | Argon2id, XChaCha20-Poly1305, KDF, sealed boxes |
  | `com.goterl:lazysodium-java` (tests only) | 5.2.0 | MPL-2.0 | The same calls on the JVM for `core/crypto` tests |
  | `net.java.dev.jna:jna` (pulled in by Lazysodium) | 5.17.0 (Lazysodium's) | Apache-2.0 / LGPL-2.1 | Native calls into libsodium |
  | `org.jetbrains.kotlinx:kotlinx-serialization-json` | 1.9.0 | Apache-2.0 | The vault header as JSON, readable by other clients |

  lazysodium-java 5.2 is built for Java 21; only the tests use it (they run on JDK 21), the
  module itself stays at Java 17.
  `core/crypto` stays free of Android: it uses a small interface of the libsodium calls it needs,
  backed by lazysodium-java in tests and lazysodium-android in the app.
  Considered: `ionspin` Kotlin-multiplatform libsodium (Apache-2.0), attractive for other clients
  later, but still 0.9.x; switching later changes no format, as both are libsodium.
- **No Hilt yet.** Manual wiring in `KladdeApp` works and is small; the vault becomes one more
  object there. Revisit when the module count grows.

## Does the device slot need the user's unlock? A1 (owner, 2026-11-28)

Android kills Kladde's process in the background whenever it likes (HyperOS often). Reminders,
notification buttons, boot rescheduling and ADX entries then start a new process with VK gone.
Whether that process can get VK back on its own decides how "unlock once per phone start" works:

| Option | Pros | Cons | Risks | Score |
|---|---|---|---|---|
| **A1. Device key usable without your fingerprint, after the phone's first unlock since boot** (like Android's own file encryption); opening Kladde still asks for fingerprint / PIN / passphrase | Reminders, Erledigt from the notification, boot and ADX keep working exactly as today; no locked-mode stores needed yet | The in-app prompt is a gate, not crypto: on the running, unlocked phone, a rooted attacker can use the key | Promises more than it does if worded badly; the policy text must say "encrypted on disk" only | **8/10** |
| A2. Device key needs your fingerprint / PIN; VK lives as long as the process | Unlock is real crypto | After the process is killed: no reminders until you open Kladde, notification buttons fail, after reboot nothing is scheduled | Missed reminders, which the owner relies on | 4/10 |
| A3. Like A2, plus the auto-lock step's locked-mode stores now | Strongest | That is the full step B, about three times the work | Long time with nothing usable | 6/10 now, 9/10 as the goal |

Decided: **A1** now. **Later:** the auto-lock step moves to A2/A3: the device key needs the
user's unlock, and reminders, notification actions and ADX get their locked-mode stores (sealed
pending records, a small reminder store outside the database).

## Consequences

- New module `core/crypto` (pure Kotlin) and vault code in `app`; `StubVault` goes.
- Privacy policy: a sentence on encryption at rest in the release that ships it.
- Play Console "App access" switches to **Ja** in that release, with reviewer instructions: no
  account; create a vault with any passphrase; fingerprint optional.
- Before the first install that migrates, copy the owner's database off the phone.

## Addendum 2026-12-01: a new recovery key, copied to the clipboard

The owner tapped past the one-time recovery key screen before saving the key and wants to keep it
in a password manager. So, with the passphrase typed first, Kladde can make a new recovery key
(`Vault.newRecoveryKey`: a new recovery slot of the same construction replaces the old one; no
format change), and the key screen has a copy button. The copy is marked sensitive (no clipboard
preview, Android 13+) and Kladde clears the clipboard when the screen is left, if it still holds
the key. Requiring the passphrase matters once sync exists: a recovery key opens the synced vault
anywhere, so someone holding the unlocked phone must not be able to make one.
