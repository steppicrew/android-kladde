package de.steppicrew.kladde.crypto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Base64

/**
 * The vault header, format 1 (docs/crypto.md): public or encrypted fields only, so it can be
 * kept beside the data and, later, synced. Binary fields are unpadded base64url.
 */
@Serializable
data class VaultHeader(
    val format: Int,
    val vaultId: String,
    val createdAt: String,
    val slots: List<Slot>,
    val boxPublicKey: String,
    val boxSecretKey: Encrypted,
) {
    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        const val FORMAT = 1

        /** Null if [text] isn't a header this version can read. */
        fun fromJson(text: String): VaultHeader? =
            runCatching { json.decodeFromString(serializer(), text) }
                .getOrNull()
                ?.takeIf { it.format == FORMAT }
    }
}

/** A way to the vault key: each wraps the same key with a different key-encryption key. */
@Serializable
sealed interface Slot

@Serializable
@SerialName("passphrase")
data class PassphraseSlot(
    val kdf: String,
    val salt: String,
    val ops: Long,
    val mem: Long,
    val wrapped: Encrypted,
) : Slot {
    companion object {
        const val ARGON2ID13 = "argon2id13"
    }
}

@Serializable
@SerialName("recovery")
data class RecoverySlot(
    val wrapped: Encrypted,
) : Slot

/** XChaCha20-Poly1305: a random nonce and the ciphertext with its tag. */
@Serializable
data class Encrypted(
    val nonce: String,
    val cipher: String,
)

/** [message] under [key] with a fresh random nonce. */
internal fun Sodium.encrypt(
    message: ByteArray,
    ad: ByteArray,
    key: ByteArray,
): Encrypted {
    val nonce = random(Sodium.NONCE_BYTES)
    return Encrypted(nonce.base64(), aeadEncrypt(message, ad, nonce, key).base64())
}

/** The message, or null if anything about it, its nonce or [ad] was changed. */
internal fun Sodium.decrypt(
    encrypted: Encrypted,
    ad: ByteArray,
    key: ByteArray,
): ByteArray? {
    val nonce = encrypted.nonce.unbase64()?.takeIf { it.size == Sodium.NONCE_BYTES }
    val cipher = encrypted.cipher.unbase64()
    return if (nonce == null || cipher == null) null else aeadDecrypt(cipher, ad, nonce, key)
}

private val json =
    Json {
        classDiscriminator = "type"
        encodeDefaults = true
    }

internal fun ByteArray.base64(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(this)

internal fun String.unbase64(): ByteArray? = runCatching { Base64.getUrlDecoder().decode(this) }.getOrNull()
