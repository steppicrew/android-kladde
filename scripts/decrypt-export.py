#!/usr/bin/env python3
"""Opens a password-protected Kladde export on a computer.

    uv run --with pynacl scripts/decrypt-export.py kladde-2026-12-02.kladde > kladde-2026-12-02.json
    (or: pip install pynacl, then python3 scripts/decrypt-export.py …)

Asks for the export's password (or reads it from the KLADDE_EXPORT_PASSWORD environment variable)
and writes the export's JSON to standard output. The format is in docs/crypto.md, "Export file":
Argon2id (libsodium's crypto_pwhash, ALG_ARGON2ID13) turns the password, normalized to Unicode NFC,
into a 32-byte key; XChaCha20-Poly1305 (IETF) decrypts with the associated data "kladde/1/export".
"""
import base64
import getpass
import json
import os
import sys
import unicodedata

try:
    from nacl import bindings, pwhash
    from nacl.exceptions import CryptoError
except ImportError:
    sys.exit("This needs PyNaCl: pip install pynacl")

AD = b"kladde/1/export"


def unbase64(text: str) -> bytes:
    return base64.urlsafe_b64decode(text + "=" * (-len(text) % 4))


def text(envelope: dict[str, object], name: str) -> str:
    value = envelope.get(name)
    if not isinstance(value, str):
        raise ValueError(f"no {name}")
    return value


def number(envelope: dict[str, object], name: str) -> int:
    value = envelope.get(name)
    if not isinstance(value, int):
        raise ValueError(f"no {name}")
    return value


def decrypt(envelope: dict[str, object], password: str) -> bytes:
    if (envelope.get("format"), envelope.get("version"), envelope.get("kdf")) != ("kladde-export-encrypted", 1, "argon2id13"):
        raise ValueError("not an encrypted Kladde export of version 1")
    key: bytes = pwhash.argon2id.kdf(
        32,
        unicodedata.normalize("NFC", password).encode("utf-8"),
        unbase64(text(envelope, "salt")),
        opslimit=number(envelope, "ops"),
        memlimit=number(envelope, "mem"),
    )
    plain: bytes = bindings.crypto_aead_xchacha20poly1305_ietf_decrypt(
        unbase64(text(envelope, "cipher")), AD, unbase64(text(envelope, "nonce")), key
    )
    return plain


def main() -> None:
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    with open(sys.argv[1], encoding="utf-8") as f:
        envelope: object = json.load(f)
    if not isinstance(envelope, dict):
        sys.exit("Can't read this file: not an encrypted Kladde export")
    password = os.environ.get("KLADDE_EXPORT_PASSWORD") or getpass.getpass("Password: ")
    try:
        plain = decrypt(envelope, password)
    except CryptoError:
        sys.exit("Wrong password, or the file was changed.")
    except (ValueError, KeyError) as e:
        sys.exit(f"Can't read this file: {e}")
    sys.stdout.buffer.write(plain)


if __name__ == "__main__":
    main()
