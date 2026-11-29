package de.steppicrew.kladde.vault

import androidx.test.ext.junit.runners.AndroidJUnit4
import de.steppicrew.kladde.crypto.KdfParams
import de.steppicrew.kladde.crypto.Unlock
import de.steppicrew.kladde.crypto.Vault
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/**
 * The adapter is the one core/crypto's vector tests run on the JVM; this proves libsodium loads
 * on a device and the calls reach it there too.
 */
@RunWith(AndroidJUnit4::class)
class AndroidSodiumTest {
    private val sodium = AndroidSodium()

    @Test
    fun xchachaMatchesTheIetfDraftsVector() {
        // draft-irtf-cfrg-xchacha-03, A.3.1, first 16 bytes of its plaintext.
        val plaintext = hex("4c616469657320616e642047656e746c")
        val ad = hex("50515253c0c1c2c3c4c5c6c7")
        val key = hex("808182838485868788898a8b8c8d8e8f909192939495969798999a9b9c9d9e9f")
        val nonce = hex("404142434445464748494a4b4c4d4e4f5051525354555657")
        val cipher = sodium.aeadEncrypt(plaintext, ad, nonce, key)

        assertArrayEquals(hex("bd6d179d3e83d43b9576579493c0e939"), cipher.copyOf(plaintext.size))
        assertArrayEquals(plaintext, sodium.aeadDecrypt(cipher, ad, nonce, key))
        assertNull(sodium.aeadDecrypt(cipher, hex("50515253c0c1c2c3c4c5c6c8"), nonce, key))
    }

    @Test
    fun aVaultOpensWithItsPassphraseAndRecoveryKey() {
        val vault = Vault(sodium, KdfParams.DEFAULT)
        val created = vault.create("Tageslauf im Dezember".toCharArray(), "vault-1", Instant.EPOCH)

        assertTrue(vault.unlock(created.header, "Tageslauf im Dezember".toCharArray()) is Unlock.Opened)
        assertTrue(vault.recover(created.header, created.recoveryKey) is Unlock.Opened)
        assertTrue(vault.unlock(created.header, "Tageslauf im November".toCharArray()) is Unlock.Failed)
    }

    private fun hex(text: String) = text.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
