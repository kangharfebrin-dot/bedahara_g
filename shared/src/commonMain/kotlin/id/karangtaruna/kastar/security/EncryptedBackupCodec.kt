package id.karangtaruna.kastar.security

/**
 * Codec Enkripsi Terautentikasi (Encrypt-then-MAC) untuk paket backup `.kastar`:
 * - Mendukung pembacaan paket legacy `KTENC01` (PBKDF2-HMAC-SHA256 60.000 iterasi,
 *   ChaCha20 RFC 8439 + HMAC-SHA256 256-bit tag).
 * - Menulis paket baru menggunakan versi eksplisit `KTENC02` (PBKDF2-HMAC-SHA256 210.000 iterasi
 *   sesuai rekomendasi OWASP, kunci cipher & MAC 256-bit terpisah, ChaCha20 RFC 8439 + HMAC-SHA256 EtM).
 * - Setiap perubahan 1-bit atau kata sandi salah ditolak pada verifikasi MAC waktu-konstan sebelum dekripsi.
 */
object EncryptedBackupCodec {

    private val MAGIC_V1 = "KTENC01\u0000".encodeToByteArray() // 8 bytes (legacy)
    private val MAGIC_V2 = "KTENC02\u0000".encodeToByteArray() // 8 bytes (v3 default)

    private const val SALT_LEN = 16
    private const val NONCE_LEN = 12
    private const val MAC_LEN = 32

    const val PBKDF2_ITERATIONS_V1 = 60_000
    const val PBKDF2_ITERATIONS_V2 = 210_000

    fun detectEncryptionVersion(bytes: ByteArray): String? {
        if (bytes.size < 8 + SALT_LEN + NONCE_LEN + MAC_LEN) return null
        if (matchesPrefix(bytes, MAGIC_V2)) return "KTENC02"
        if (matchesPrefix(bytes, MAGIC_V1)) return "KTENC01"
        return null
    }

    fun isEncryptedBackup(bytes: ByteArray): Boolean = detectEncryptionVersion(bytes) != null

    fun encryptV2(
        plainZipBytes: ByteArray,
        password: String,
        salt: ByteArray,
        nonce: ByteArray
    ): ByteArray = encryptInternal(
        magic = MAGIC_V2,
        iterations = PBKDF2_ITERATIONS_V2,
        plainZipBytes = plainZipBytes,
        password = password,
        salt = salt,
        nonce = nonce
    )

    /**
     * Disediakan khusus untuk uji regresi kompatibilitas mundur paket legacy KTENC01.
     */
    fun encryptLegacyV1ForTesting(
        plainZipBytes: ByteArray,
        password: String,
        salt: ByteArray,
        nonce: ByteArray
    ): ByteArray = encryptInternal(
        magic = MAGIC_V1,
        iterations = PBKDF2_ITERATIONS_V1,
        plainZipBytes = plainZipBytes,
        password = password,
        salt = salt,
        nonce = nonce
    )

    private fun encryptInternal(
        magic: ByteArray,
        iterations: Int,
        plainZipBytes: ByteArray,
        password: String,
        salt: ByteArray,
        nonce: ByteArray
    ): ByteArray {
        require(salt.size == SALT_LEN) { "Salt harus 16 byte." }
        require(nonce.size == NONCE_LEN) { "Nonce harus 12 byte." }

        val keyMaterial = CryptoPrimitives.pbkdf2HmacSha256(
            password = password.encodeToByteArray(),
            salt = salt,
            iterations = iterations,
            keyLengthBytes = 64
        )
        val encKey = keyMaterial.copyOfRange(0, 32)
        val macKey = keyMaterial.copyOfRange(32, 64)

        val ciphertext = chacha20Rfc8439Xor(encKey, nonce, initialCounter = 1, input = plainZipBytes)

        val headerAndCipher = ByteArray(magic.size + SALT_LEN + NONCE_LEN + ciphertext.size)
        var pos = 0
        magic.copyInto(headerAndCipher, pos); pos += magic.size
        salt.copyInto(headerAndCipher, pos); pos += SALT_LEN
        nonce.copyInto(headerAndCipher, pos); pos += NONCE_LEN
        ciphertext.copyInto(headerAndCipher, pos)

        val mac = CryptoPrimitives.hmacSha256(macKey, headerAndCipher)
        val out = ByteArray(headerAndCipher.size + MAC_LEN)
        headerAndCipher.copyInto(out, 0)
        mac.copyInto(out, headerAndCipher.size)
        return out
    }

    fun decrypt(encryptedBytes: ByteArray, password: String): ByteArray? {
        val version = detectEncryptionVersion(encryptedBytes) ?: return null
        val iterations = when (version) {
            "KTENC02" -> PBKDF2_ITERATIONS_V2
            "KTENC01" -> PBKDF2_ITERATIONS_V1
            else -> return null
        }

        val headerAndCipherLen = encryptedBytes.size - MAC_LEN
        val headerAndCipher = encryptedBytes.copyOfRange(0, headerAndCipherLen)
        val expectedMac = encryptedBytes.copyOfRange(headerAndCipherLen, encryptedBytes.size)

        var pos = 8
        val salt = encryptedBytes.copyOfRange(pos, pos + SALT_LEN); pos += SALT_LEN
        val nonce = encryptedBytes.copyOfRange(pos, pos + NONCE_LEN); pos += NONCE_LEN
        val ciphertext = encryptedBytes.copyOfRange(pos, headerAndCipherLen)

        val keyMaterial = CryptoPrimitives.pbkdf2HmacSha256(
            password = password.encodeToByteArray(),
            salt = salt,
            iterations = iterations,
            keyLengthBytes = 64
        )
        val encKey = keyMaterial.copyOfRange(0, 32)
        val macKey = keyMaterial.copyOfRange(32, 64)

        val actualMac = CryptoPrimitives.hmacSha256(macKey, headerAndCipher)
        if (!CryptoPrimitives.constantTimeEquals(expectedMac, actualMac)) {
            return null
        }

        return chacha20Rfc8439Xor(encKey, nonce, initialCounter = 1, input = ciphertext)
    }

    private fun matchesPrefix(bytes: ByteArray, prefix: ByteArray): Boolean {
        if (bytes.size < prefix.size) return false
        for (i in prefix.indices) {
            if (bytes[i] != prefix[i]) return false
        }
        return true
    }

    internal fun chacha20Rfc8439Xor(
        key: ByteArray,
        nonce: ByteArray,
        initialCounter: Int,
        input: ByteArray
    ): ByteArray {
        val output = ByteArray(input.size)
        val keyWords = IntArray(8) { readLe32(key, it * 4) }
        val nonceWords = IntArray(3) { readLe32(nonce, it * 4) }

        var blockCounter = initialCounter
        var offset = 0
        val keyStreamBlock = ByteArray(64)
        val state = IntArray(16)
        val working = IntArray(16)

        while (offset < input.size) {
            state[0] = 0x61707865
            state[1] = 0x3320646e
            state[2] = 0x79622d32
            state[3] = 0x6b206574
            for (i in 0 until 8) state[4 + i] = keyWords[i]
            state[12] = blockCounter
            state[13] = nonceWords[0]
            state[14] = nonceWords[1]
            state[15] = nonceWords[2]

            state.copyInto(working)
            repeat(10) {
                quarterRound(working, 0, 4, 8, 12)
                quarterRound(working, 1, 5, 9, 13)
                quarterRound(working, 2, 6, 10, 14)
                quarterRound(working, 3, 7, 11, 15)
                quarterRound(working, 0, 5, 10, 15)
                quarterRound(working, 1, 6, 11, 12)
                quarterRound(working, 2, 7, 8, 13)
                quarterRound(working, 3, 4, 9, 14)
            }
            for (i in 0 until 16) {
                writeLe32(working[i] + state[i], keyStreamBlock, i * 4)
            }

            val chunk = minOf(64, input.size - offset)
            for (i in 0 until chunk) {
                output[offset + i] = (input[offset + i].toInt() xor keyStreamBlock[i].toInt()).toByte()
            }
            offset += chunk
            blockCounter++
        }
        return output
    }

    private fun quarterRound(x: IntArray, a: Int, b: Int, c: Int, d: Int) {
        x[a] += x[b]; x[d] = (x[d] xor x[a]).rotateLeft(16)
        x[c] += x[d]; x[b] = (x[b] xor x[c]).rotateLeft(12)
        x[a] += x[b]; x[d] = (x[d] xor x[a]).rotateLeft(8)
        x[c] += x[d]; x[b] = (x[b] xor x[c]).rotateLeft(7)
    }

    private fun readLe32(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xff) or
            ((b[off + 1].toInt() and 0xff) shl 8) or
            ((b[off + 2].toInt() and 0xff) shl 16) or
            ((b[off + 3].toInt() and 0xff) shl 24)

    private fun writeLe32(v: Int, out: ByteArray, off: Int) {
        out[off] = v.toByte()
        out[off + 1] = (v ushr 8).toByte()
        out[off + 2] = (v ushr 16).toByte()
        out[off + 3] = (v ushr 24).toByte()
    }
}
