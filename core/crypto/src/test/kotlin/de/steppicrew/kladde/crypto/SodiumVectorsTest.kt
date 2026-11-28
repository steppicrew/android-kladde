package de.steppicrew.kladde.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Published vectors through our [Sodium] binding: proves the calls reach libsodium as meant. */
class SodiumVectorsTest {
    private val sodium = JvmSodium()

    // draft-irtf-cfrg-xchacha-03, A.3.1.
    private val plaintext =
        hex(
            "4c616469657320616e642047656e746c656d656e206f662074686520636c6173" +
                "73206f66202739393a204966204920636f756c64206f6666657220796f75206f" +
                "6e6c79206f6e652074697020666f7220746865206675747572652c2073756e73" +
                "637265656e20776f756c642062652069742e",
        )
    private val ad = hex("50515253c0c1c2c3c4c5c6c7")
    private val key = hex("808182838485868788898a8b8c8d8e8f909192939495969798999a9b9c9d9e9f")
    private val nonce = hex("404142434445464748494a4b4c4d4e4f5051525354555657")
    private val cipher =
        hex(
            "bd6d179d3e83d43b9576579493c0e939572a1700252bfaccbed2902c21396cbb" +
                "731c7f1b0b4aa6440bf3a82f4eda7e39ae64c6708c54c216cb96b72e1213b452" +
                "2f8c9ba40db5d945b11b69b982c1bb9e3f3fac2bc369488f76b2383565d3fff9" +
                "21f9664c97637da9768812f615c68b13b52e" +
                "c0875924c1c7987947deafd8780acf49",
        )

    @Test
    fun `xchacha20-poly1305 matches the IETF draft's vector`() {
        assertArrayEquals(cipher, sodium.aeadEncrypt(plaintext, ad, nonce, key))
        assertArrayEquals(plaintext, sodium.aeadDecrypt(cipher, ad, nonce, key))
    }

    @Test
    fun `xchacha20-poly1305 refuses a changed byte anywhere`() {
        for (i in cipher.indices) {
            val changed = cipher.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }
            assertNull(sodium.aeadDecrypt(changed, ad, nonce, key))
        }
        assertNull(sodium.aeadDecrypt(cipher, hex("50515253c0c1c2c3c4c5c6c8"), nonce, key))
        assertNull(sodium.aeadDecrypt(cipher.copyOf(10), ad, nonce, key))
    }

    // libsodium test/default/pwhash_argon2id.c, tv(), first two vectors; the salt is the first 16 bytes.
    @Test
    fun `argon2id matches libsodium's own vectors`() {
        val first =
            sodium.argon2id(
                hex(
                    "a347ae92bce9f80f6f595a4480fc9c2fe7e7d7148d371e9487d75f5c23008ffae0" +
                        "65577a928febd9b1973a5a95073acdbeb6a030cfc0d79caa2dc5cd011cef02c08d" +
                        "a232d76d52dfbca38ca8dcbd665b17d1665f7cf5fe59772ec909733b24de97d6f5" +
                        "8d220b20c60d7c07ec1fd93c52c31020300c6c1facd77937a597c7a6",
                ).copyOf(127),
                hex("5541fbc995d5c197ba290346d2c559de"),
                ops = 5,
                mem = 7256678,
                size = 155,
            )
        assertArrayEquals(
            hex(
                "18acec5d6507739f203d1f5d9f1d862f7c2cdac4f19d2bdff64487e60d969e3ced615337b9eec6ac4461c6ca07f0939741" +
                    "e57c24d0005c7ea171a0ee1e7348249d135b38f222e4dad7b9a033ed83f5ca27277393e316582033c74affe2566a2bea" +
                    "47f91f0fd9fe49ece7e1f79f3ad6e9b23e0277c8ecc4b313225748dd2a80f5679534a0700e246a79a49b3f74eb89ec62" +
                    "05fe1eeb941c73b1fcf1",
            ),
            first,
        )
        val second =
            sodium.argon2id(
                hex(
                    "e125cee61c8cb7778d9e5ad0a6f5d978ce9f84de213a8556d9ffe202020ab4a6ed" +
                        "9074a4eb3416f9b168f137510f3a30b70b96cbfa219ff99f6c6eaffb15c06b60e0" +
                        "0cc2890277f0fd3c622115772f7048adaebed86e",
                ),
                hex("f1192dd5dc2368b9cd421338b2243345"),
                ops = 4,
                mem = 7849083,
                size = 250,
            )
        assertArrayEquals(
            hex(
                "26bab5f101560e48c711da4f05e81f5a3802b7a93d5155b9cab153069cc42b8e9f910bfead747652a0708d70e4de0bada3" +
                    "7218bd203a1201c36b42f9a269b675b1f30cfc36f35a3030e9c7f57dfba0d341a974c1886f708c3e8297efbfe411bb9d" +
                    "51375264bd7c70d57a8a56fc9de2c1c97c08776803ec2cd0140bba8e61dc0f4ad3d3d1a89b4b710af81bfe35a0eea193" +
                    "e18a6da0f5ec05542c9eefc4584458e1da715611ba09617384748bd43b9bf1f3a6df4ecd091d0875e08d6e2fd8a5c7ce" +
                    "08904b5160cd38167b76ec76ef2d310049055a564da23d4ebd2b87e421cc33c401e12d5cd8d936c9baf75ebdfb557d34" +
                    "2d2858fc781da31860",
            ),
            second,
        )
    }

    @Test
    fun `a sealed box opens only with its key pair`() {
        val keys = sodium.boxKeyPair()
        val sealed = sodium.seal(plaintext, keys.publicKey)

        assertArrayEquals(plaintext, sodium.sealOpen(sealed, keys))
        assertNull(sodium.sealOpen(sealed, sodium.boxKeyPair()))
    }
}

fun hex(text: String): ByteArray = text.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
