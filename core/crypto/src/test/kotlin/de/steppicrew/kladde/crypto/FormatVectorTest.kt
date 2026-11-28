package de.steppicrew.kladde.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

/**
 * Format 1 frozen: with fixed "random" bytes, creating a vault must give exactly this header,
 * recovery key text and database key. A change here is a format change: new format number,
 * new ADR, and the old decoder stays (docs/crypto.md).
 */
class FormatVectorTest {
    /** libsodium with random bytes 0, 1, 2, … and a key pair from fixed bytes, so results repeat. */
    private class FixedSodium(
        private val sodium: Sodium = JvmSodium(),
    ) : Sodium by sodium {
        private var next = 0

        override fun random(size: Int) = ByteArray(size) { (next++).toByte() }

        // RFC 7748's key pair below: libsodium has no seeded call for it in this interface.
        override fun boxKeyPair(): BoxKeyPair = fixedPair
    }

    @Test
    fun `format 1 is unchanged`() {
        val sodium = FixedSodium()
        val created = Vault(sodium, KdfParams(1, 8192)).create("Tageslauf im Dezember".toCharArray(), "vault-1", Instant.EPOCH)

        assertEquals(HEADER, created.header.toJson())
        assertEquals(RECOVERY, created.recoveryKey)
        assertArrayEquals(hex(DB_KEY), created.key.databaseKey())
    }

    private companion object {
        // X25519 pair of RFC 7748 6.1 (Alice), so it is fixed without a seeded keypair call.
        val fixedPair =
            BoxKeyPair(
                hex("8520f0098930a754748b7ddcb43ef75a0dbf3a0d26381af4eba4a98eaa9b4e6a"),
                hex("77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a"),
            )

        const val HEADER =
            "{\"format\":1,\"vaultId\":\"vault-1\",\"createdAt\":\"1970-01-01T00:00:00Z\"," +
                "\"slots\":[{\"type\":\"passphrase\",\"kdf\":\"argon2id13\"," +
                "\"salt\":\"QEFCQ0RFRkdISUpLTE1OTw\",\"ops\":1,\"mem\":8192," +
                "\"wrapped\":{\"nonce\":\"UFFSU1RVVldYWVpbXF1eX2BhYmNkZWZn\"," +
                "\"cipher\":\"XADeMMtht69ci2k6dBR3SsA21wJlq4HpuiOxymUpujOnmjl1L7OpvUivVR3xphXY\"}}," +
                "{\"type\":\"recovery\",\"wrapped\":{\"nonce\":\"aGlqa2xtbm9wcXJzdHV2d3h5ent8fX5_\"," +
                "\"cipher\":\"i99D6iKgblAfknFLXJctq0yi7JwdDC8agvuB3CsyZkHB4tQR3N7Aias27NvaVcTA\"}}]," +
                "\"boxPublicKey\":\"hSDwCYkwp1R0i33ctD73Wg2_Og0mOBr066SpjqqbTmo\"," +
                "\"boxSecretKey\":{\"nonce\":\"gIGCg4SFhoeIiYqLjI2Oj5CRkpOUlZaX\"," +
                "\"cipher\":\"euIMUWsdtSLow_avD_BLgyFlV6I4NkBGiUN0CqM90CtJWHqjwf7ZBjmNCxkhEhGL\"}}"
        const val RECOVERY = "EAQS EIZE EUTC OKBJ FIVS YLJO F4YD CMRT GQ2T MNZY HE5D WPB5 HY7Q EDYB"

        // Checked independently: BLAKE2b(key = bytes 0..31, salt = id 1, personal = "KLdbkey1"), Python hashlib.
        const val DB_KEY = "b3d6d0003d159588ff0160d7b11acdd388b62c6cc96b5a33bbdcda58069c7ce2"
    }
}
