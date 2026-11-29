package de.steppicrew.kladde.crypto

import com.sun.jna.NativeLong

/**
 * [Sodium] through Lazysodium's native bindings: `SodiumJava` in this module's tests,
 * `SodiumAndroid` in the app. Both share the base class, so this one source is compiled into each
 * (a source directory, not a module: core/crypto itself never depends on Lazysodium).
 */
class LazySodium(
    private val sodium: com.goterl.lazysodium.Sodium,
) : Sodium {
    override fun random(size: Int) = ByteArray(size).also { sodium.randombytes_buf(it, size) }

    override fun argon2id(
        passphrase: ByteArray,
        salt: ByteArray,
        ops: Long,
        mem: Long,
        size: Int,
    ): ByteArray? {
        val out = ByteArray(size)
        val ok = sodium.crypto_pwhash(out, size.toLong(), passphrase, passphrase.size.toLong(), salt, ops, NativeLong(mem), ARGON2ID13)
        return out.takeIf { ok == 0 }
    }

    override fun aeadEncrypt(
        message: ByteArray,
        ad: ByteArray,
        nonce: ByteArray,
        key: ByteArray,
    ): ByteArray {
        val out = ByteArray(message.size + Sodium.TAG_BYTES)
        val length = LongArray(1)
        check(
            sodium.crypto_aead_xchacha20poly1305_ietf_encrypt(
                out,
                length,
                message,
                message.size.toLong(),
                ad,
                ad.size.toLong(),
                null,
                nonce,
                key,
            ) == 0,
        )
        return out
    }

    override fun aeadDecrypt(
        cipher: ByteArray,
        ad: ByteArray,
        nonce: ByteArray,
        key: ByteArray,
    ): ByteArray? {
        if (cipher.size < Sodium.TAG_BYTES) return null
        val out = ByteArray(cipher.size - Sodium.TAG_BYTES)
        val length = LongArray(1)
        val ok =
            sodium.crypto_aead_xchacha20poly1305_ietf_decrypt(
                out,
                length,
                null,
                cipher,
                cipher.size.toLong(),
                ad,
                ad.size.toLong(),
                nonce,
                key,
            )
        return out.takeIf { ok == 0 }
    }

    override fun kdf(
        size: Int,
        id: Long,
        context: String,
        key: ByteArray,
    ): ByteArray {
        val out = ByteArray(size)
        check(sodium.crypto_kdf_derive_from_key(out, size, id, context.toByteArray(Charsets.US_ASCII), key) == 0)
        return out
    }

    override fun boxKeyPair(): BoxKeyPair {
        val public = ByteArray(Sodium.KEY_BYTES)
        val secret = ByteArray(Sodium.KEY_BYTES)
        check(sodium.crypto_box_keypair(public, secret) == 0)
        return BoxKeyPair(public, secret)
    }

    override fun seal(
        message: ByteArray,
        publicKey: ByteArray,
    ): ByteArray {
        val out = ByteArray(message.size + SEAL_BYTES)
        check(sodium.crypto_box_seal(out, message, message.size.toLong(), publicKey) == 0)
        return out
    }

    override fun sealOpen(
        cipher: ByteArray,
        keys: BoxKeyPair,
    ): ByteArray? {
        if (cipher.size < SEAL_BYTES) return null
        val out = ByteArray(cipher.size - SEAL_BYTES)
        val ok = sodium.crypto_box_seal_open(out, cipher, cipher.size.toLong(), keys.publicKey, keys.secretKey)
        return out.takeIf { ok == 0 }
    }

    override fun hash(
        size: Int,
        message: ByteArray,
    ): ByteArray {
        val out = ByteArray(size)
        check(sodium.crypto_generichash(out, size, message, message.size.toLong(), null, 0) == 0)
        return out
    }

    override fun wipe(bytes: ByteArray) {
        sodium.sodium_memzero(bytes, bytes.size)
    }

    private companion object {
        const val ARGON2ID13 = 2
        const val SEAL_BYTES = 48
    }
}
