package de.steppicrew.kladde.crypto

/**
 * The recovery key as the user writes it down: its 32 bytes as 52 base32 characters (RFC 4648
 * alphabet), then 4 check characters, the first 20 bits of its BLAKE2b hash, all in groups of
 * four. The check catches typos before anything is decrypted.
 */
object RecoveryKey {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    private const val BITS = 5
    private const val MASK = 0x1f
    private const val BYTE_MASK = 0xff
    private const val KEY_CHARS = 52
    private const val KEK_ID = 1L
    private const val KEK_CONTEXT = "KLrecov1"

    /** KEK_rec: the key that wraps VK in the recovery slot (docs/crypto.md). */
    internal fun kek(
        recovery: ByteArray,
        sodium: Sodium,
    ): ByteArray = sodium.kdf(Sodium.KEY_BYTES, KEK_ID, KEK_CONTEXT, recovery)

    private const val CHECK_CHARS = 4
    private const val GROUP = 4

    // Look-alikes a reader may write instead: base32 has no 0, 1 or 8.
    private val LOOK_ALIKES = mapOf('0' to 'O', '1' to 'I', '8' to 'B')

    fun format(
        key: ByteArray,
        sodium: Sodium,
    ): String {
        require(key.size == Sodium.KEY_BYTES)
        val text = base32(key) + check(key, sodium)
        return text.chunked(GROUP).joinToString(" ")
    }

    /** The key, or null if [text] can't be one: wrong length, a stray character, or a typo. */
    fun parse(
        text: String,
        sodium: Sodium,
    ): ByteArray? {
        val clean =
            text
                .uppercase()
                .filterNot { it.isWhitespace() || it == '-' }
                .map { LOOK_ALIKES[it] ?: it }
                .joinToString("")
        val valid = clean.length == KEY_CHARS + CHECK_CHARS && clean.all { it in ALPHABET }
        val key = if (valid) fromBase32(clean.take(KEY_CHARS)) else null
        return key?.takeIf { check(it, sodium) == clean.drop(KEY_CHARS) }
    }

    private fun check(
        key: ByteArray,
        sodium: Sodium,
    ): String = base32(sodium.hash(Sodium.KEY_BYTES, key)).take(CHECK_CHARS)

    private fun base32(bytes: ByteArray): String {
        val out = StringBuilder()
        var buffer = 0
        var bits = 0
        for (byte in bytes) {
            buffer = (buffer shl Byte.SIZE_BITS) or (byte.toInt() and BYTE_MASK)
            bits += Byte.SIZE_BITS
            while (bits >= BITS) {
                bits -= BITS
                out.append(ALPHABET[(buffer shr bits) and MASK])
            }
        }
        if (bits > 0) out.append(ALPHABET[(buffer shl (BITS - bits)) and MASK])
        return out.toString()
    }

    /** 52 characters back to 32 bytes; null if the 4 bits left over aren't zero. */
    private fun fromBase32(text: String): ByteArray? {
        val out = ByteArray(Sodium.KEY_BYTES)
        var buffer = 0
        var bits = 0
        var index = 0
        for (char in text) {
            buffer = (buffer shl BITS) or ALPHABET.indexOf(char)
            bits += BITS
            if (bits >= Byte.SIZE_BITS) {
                bits -= Byte.SIZE_BITS
                out[index++] = (buffer shr bits).toByte()
            }
            buffer = buffer and ((1 shl bits) - 1)
        }
        return out.takeIf { buffer == 0 }
    }
}
