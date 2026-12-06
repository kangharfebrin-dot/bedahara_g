package id.karangtaruna.kastar.security

import kotlin.random.Random

/**
 * Primitif kriptografi lintas-platform murni (SHA-256, HMAC-SHA256, PBKDF2-HMAC-SHA256,
 * perbandingan waktu-konstan, dan verifikasi PIN lokal dengan salt).
 * Tidak pernah menulis PIN atau password ke log.
 */
object CryptoPrimitives {

    private val K = intArrayOf(
        0x428a2f98, 0x71374491, -0x4a3f0431, -0x164a245b, 0x3956c25b, 0x59f111f1, -0x6dc07d5c, -0x54e3a12b,
        -0x27f85568, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, -0x7f214e02, -0x6423f959, -0x3e640e8c,
        -0x1b64963f, -0x1041b87a, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
        -0x67c1aeae, -0x57ce3993, -0x4ffcd838, -0x40a68039, -0x391ff40d, -0x2a586eb9, 0x06ca6351, 0x14292967,
        0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, -0x7e3d36d2, -0x6d8dd37b,
        -0x5d40175f, -0x57e599b5, -0x3db47490, -0x3893ae5d, -0x2e6d17e7, -0x2966f9dc, -0xbf1ca7b, 0x106aa070,
        0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, -0x7b3787ec, -0x7338fdf8, -0x6f410006, -0x5baf9315, -0x41065c09, -0x398e870e
    )

    fun sha256(data: ByteArray): ByteArray {
        var h0 = 0x6a09e667
        var h1 = -0x4498517b
        var h2 = 0x3c6ef372
        var h3 = -0x5ab00ac6
        var h4 = 0x510e527f
        var h5 = -0x64fa9774
        var h6 = 0x1f83d9ab
        var h7 = 0x5be0cd19

        val bitLen = data.size.toLong() * 8L
        val padLen = ((56 - (data.size + 1) % 64) + 64) % 64
        val padded = ByteArray(data.size + 1 + padLen + 8)
        data.copyInto(padded, 0)
        padded[data.size] = 0x80.toByte()
        for (i in 0 until 8) {
            padded[padded.size - 1 - i] = ((bitLen ushr (i * 8)) and 0xffL).toByte()
        }

        val w = IntArray(64)
        var offset = 0
        while (offset < padded.size) {
            for (i in 0 until 16) {
                val idx = offset + i * 4
                w[i] = ((padded[idx].toInt() and 0xff) shl 24) or
                    ((padded[idx + 1].toInt() and 0xff) shl 16) or
                    ((padded[idx + 2].toInt() and 0xff) shl 8) or
                    (padded[idx + 3].toInt() and 0xff)
            }
            for (i in 16 until 64) {
                val s0 = w[i - 15].rotateRight(7) xor w[i - 15].rotateRight(18) xor (w[i - 15] ushr 3)
                val s1 = w[i - 2].rotateRight(17) xor w[i - 2].rotateRight(19) xor (w[i - 2] ushr 10)
                w[i] = w[i - 16] + s0 + w[i - 7] + s1
            }

            var a = h0
            var b = h1
            var c = h2
            var d = h3
            var e = h4
            var f = h5
            var g = h6
            var h = h7

            for (i in 0 until 64) {
                val s1 = e.rotateRight(6) xor e.rotateRight(11) xor e.rotateRight(25)
                val ch = (e and f) xor (e.inv() and g)
                val temp1 = h + s1 + ch + K[i] + w[i]
                val s0 = a.rotateRight(2) xor a.rotateRight(13) xor a.rotateRight(22)
                val maj = (a and b) xor (a and c) xor (b and c)
                val temp2 = s0 + maj

                h = g
                g = f
                f = e
                e = d + temp1
                d = c
                c = b
                b = a
                a = temp1 + temp2
            }

            h0 += a
            h1 += b
            h2 += c
            h3 += d
            h4 += e
            h5 += f
            h6 += g
            h7 += h
            offset += 64
        }

        val out = ByteArray(32)
        val hs = intArrayOf(h0, h1, h2, h3, h4, h5, h6, h7)
        for (i in hs.indices) {
            val v = hs[i]
            out[i * 4] = (v ushr 24).toByte()
            out[i * 4 + 1] = (v ushr 16).toByte()
            out[i * 4 + 2] = (v ushr 8).toByte()
            out[i * 4 + 3] = v.toByte()
        }
        return out
    }

    fun sha256Hex(data: ByteArray): String = toHex(sha256(data))

    fun hmacSha256(key: ByteArray, message: ByteArray): ByteArray {
        val blockSize = 64
        val actualKey = if (key.size > blockSize) sha256(key) else key
        val keyBlock = ByteArray(blockSize)
        actualKey.copyInto(keyBlock, 0)

        val oKeyPad = ByteArray(blockSize) { (keyBlock[it].toInt() xor 0x5c).toByte() }
        val iKeyPad = ByteArray(blockSize) { (keyBlock[it].toInt() xor 0x36).toByte() }

        val inner = ByteArray(blockSize + message.size)
        iKeyPad.copyInto(inner, 0)
        message.copyInto(inner, blockSize)
        val innerHash = sha256(inner)

        val outer = ByteArray(blockSize + innerHash.size)
        oKeyPad.copyInto(outer, 0)
        innerHash.copyInto(outer, blockSize)
        return sha256(outer)
    }

    fun pbkdf2HmacSha256(
        password: ByteArray,
        salt: ByteArray,
        iterations: Int,
        keyLengthBytes: Int
    ): ByteArray {
        require(iterations > 0) { "Iterasi PBKDF2 harus positif" }
        val hashLen = 32
        val blocks = (keyLengthBytes + hashLen - 1) / hashLen
        val derived = ByteArray(blocks * hashLen)
        val saltPlusBlock = ByteArray(salt.size + 4)
        salt.copyInto(saltPlusBlock, 0)

        for (block in 1..blocks) {
            saltPlusBlock[salt.size] = (block ushr 24).toByte()
            saltPlusBlock[salt.size + 1] = (block ushr 16).toByte()
            saltPlusBlock[salt.size + 2] = (block ushr 8).toByte()
            saltPlusBlock[salt.size + 3] = block.toByte()

            var u = hmacSha256(password, saltPlusBlock)
            val t = u.copyOf()
            for (iter in 2..iterations) {
                u = hmacSha256(password, u)
                for (j in 0 until hashLen) {
                    t[j] = (t[j].toInt() xor u[j].toInt()).toByte()
                }
            }
            t.copyInto(derived, (block - 1) * hashLen)
        }
        return derived.copyOfRange(0, keyLengthBytes)
    }

    fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
        if (a.size != b.size) return false
        var diff = 0
        for (i in a.indices) {
            diff = diff or (a[i].toInt() xor b[i].toInt())
        }
        return diff == 0
    }

    fun generateSaltHex(byteLen: Int = 16): String =
        toHex(Random.Default.nextBytes(byteLen))

    fun hashPin(pin: String, saltHex: String, iterations: Int = 60_000): String {
        val derived = pbkdf2HmacSha256(
            password = pin.trim().encodeToByteArray(),
            salt = fromHex(saltHex),
            iterations = iterations,
            keyLengthBytes = 32
        )
        return toHex(derived)
    }

    fun verifyPin(pin: String, expectedHashHex: String, saltHex: String): Boolean {
        if (expectedHashHex.isBlank() || expectedHashHex == "NO_PIN") return true
        val actual = fromHex(hashPin(pin, saltHex))
        val expected = try {
            fromHex(expectedHashHex)
        } catch (_: Exception) {
            return false
        }
        return constantTimeEquals(actual, expected)
    }

    fun toHex(bytes: ByteArray): String {
        val hexChars = "0123456789abcdef"
        val out = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xff
            out[i * 2] = hexChars[v ushr 4]
            out[i * 2 + 1] = hexChars[v and 0x0f]
        }
        return out.concatToString()
    }

    fun fromHex(hex: String): ByteArray {
        val clean = hex.trim()
        require(clean.length % 2 == 0) { "Panjang hex ganjil" }
        return ByteArray(clean.length / 2) { idx ->
            val hi = clean[idx * 2].digitToInt(16)
            val lo = clean[idx * 2 + 1].digitToInt(16)
            ((hi shl 4) or lo).toByte()
        }
    }
}
