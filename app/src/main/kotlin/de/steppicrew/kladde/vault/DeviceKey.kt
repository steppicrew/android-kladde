package de.steppicrew.kladde.vault

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import de.steppicrew.kladde.crypto.DeviceSlot
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The device slot's platform key: Android Keystore AES-256-GCM, non-exportable, in StrongBox where
 * the phone has one. No user authentication (ADR 0003, A1): usable once the phone was unlocked
 * after boot, so a process started by an alarm gets the vault key back.
 */
class DeviceKey(
    private val alias: String = ALIAS,
) {
    private val keyStore by lazy { KeyStore.getInstance(KEYSTORE).apply { load(null) } }

    /** Wraps [vaultKey] under a new platform key; the old one, if any, is replaced. */
    fun wrap(
        vaultId: String,
        vaultKey: ByteArray,
    ): DeviceSlot {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, newKey())
        cipher.updateAAD(DeviceSlot.ad(vaultId))
        return DeviceSlot.of(vaultId, alias, cipher.iv, cipher.doFinal(vaultKey))
    }

    /** The vault key, or null if the platform key is gone or refuses (reset, invalidated, changed file). */
    fun unwrap(slot: DeviceSlot): ByteArray? =
        runCatching {
            val key = keyStore.getKey(slot.keystoreAlias, null) as? SecretKey ?: return null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, slot.ivBytes() ?: return null))
            cipher.updateAAD(DeviceSlot.ad(slot.vaultId))
            cipher.doFinal(slot.cipherBytes() ?: return null)
        }.getOrNull()

    fun delete() {
        runCatching { keyStore.deleteEntry(alias) }
    }

    private fun newKey(): SecretKey {
        delete()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                return generate(strongBox = true)
            } catch (_: StrongBoxUnavailableException) {
                // No StrongBox on this phone: the TEE-backed key below.
            }
        }
        return generate(strongBox = false)
    }

    private fun generate(strongBox: Boolean): SecretKey {
        val spec =
            KeyGenParameterSpec
                .Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_BITS)
                .apply { if (strongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) setIsStrongBoxBacked(true) }
                .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
            init(spec)
            generateKey()
        }
    }

    companion object {
        const val ALIAS = "kladde-vault-v1"
        private const val KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_BITS = 256
        private const val TAG_BITS = 128
    }
}
