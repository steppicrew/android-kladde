package de.steppicrew.kladde.crypto

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The device slot's file (docs/crypto.md, "Device"): the vault key wrapped by a platform key that
 * never leaves this device (Android Keystore AES-256-GCM). Not part of the header: it means nothing
 * anywhere else. [cipher] is the ciphertext with its tag appended, as in every format-1 field.
 */
@Serializable
data class DeviceSlot(
    val format: Int,
    val vaultId: String,
    val keystoreAlias: String,
    val iv: String,
    val cipher: String,
) {
    fun toJson(): String = json.encodeToString(serializer(), this)

    fun ivBytes(): ByteArray? = iv.unbase64()

    fun cipherBytes(): ByteArray? = cipher.unbase64()

    override fun toString() = "DeviceSlot($vaultId, $keystoreAlias)"

    companion object {
        /** Associated data of the platform cipher: binds the slot to its vault and format. */
        fun ad(vaultId: String): ByteArray = Vault.ad("slot/device", vaultId)

        fun of(
            vaultId: String,
            keystoreAlias: String,
            iv: ByteArray,
            cipher: ByteArray,
        ) = DeviceSlot(VaultHeader.FORMAT, vaultId, keystoreAlias, iv.base64(), cipher.base64())

        /** Null if [text] isn't a slot this version can read. */
        fun fromJson(text: String): DeviceSlot? =
            runCatching { json.decodeFromString(serializer(), text) }
                .getOrNull()
                ?.takeIf { it.format == VaultHeader.FORMAT }

        private val json = Json
    }
}
