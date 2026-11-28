package de.steppicrew.kladde.crypto

/**
 * The libsodium calls the vault needs, and nothing else: backed by Lazysodium, lazysodium-java in
 * tests and lazysodium-android in the app, so this module has no Android dependency. Every call is
 * a libsodium construction; nothing here combines primitives on its own (docs/crypto.md).
 */
interface Sodium {
    /** `randombytes_buf`. */
    fun random(size: Int): ByteArray

    /** `crypto_pwhash` with Argon2id 1.3; null if libsodium refuses, e.g. out of memory. */
    fun argon2id(
        passphrase: ByteArray,
        salt: ByteArray,
        ops: Long,
        mem: Long,
        size: Int,
    ): ByteArray?

    /** `crypto_aead_xchacha20poly1305_ietf_encrypt`: ciphertext with its tag appended. */
    fun aeadEncrypt(
        message: ByteArray,
        ad: ByteArray,
        nonce: ByteArray,
        key: ByteArray,
    ): ByteArray

    /** The reverse; null when the tag doesn't match: wrong key, AD or nonce, or changed bytes. */
    fun aeadDecrypt(
        cipher: ByteArray,
        ad: ByteArray,
        nonce: ByteArray,
        key: ByteArray,
    ): ByteArray?

    /** `crypto_kdf_derive_from_key`; [context] is exactly 8 ASCII characters. */
    fun kdf(
        size: Int,
        id: Long,
        context: String,
        key: ByteArray,
    ): ByteArray

    /** `crypto_box_keypair`. */
    fun boxKeyPair(): BoxKeyPair

    /** `crypto_box_seal`. */
    fun seal(
        message: ByteArray,
        publicKey: ByteArray,
    ): ByteArray

    /** `crypto_box_seal_open`; null if it wasn't sealed to this key pair or was changed. */
    fun sealOpen(
        cipher: ByteArray,
        keys: BoxKeyPair,
    ): ByteArray?

    /** `crypto_generichash` (BLAKE2b) without a key. */
    fun hash(
        size: Int,
        message: ByteArray,
    ): ByteArray

    /** `sodium_memzero`. */
    fun wipe(bytes: ByteArray)

    companion object {
        const val KEY_BYTES = 32
        const val NONCE_BYTES = 24
        const val TAG_BYTES = 16
        const val SALT_BYTES = 16
        const val KDF_CONTEXT_BYTES = 8
    }
}

/** An X25519 key pair. Its [toString] never shows the secret key. */
class BoxKeyPair(
    val publicKey: ByteArray,
    val secretKey: ByteArray,
) {
    override fun toString() = "BoxKeyPair(secret redacted)"
}
