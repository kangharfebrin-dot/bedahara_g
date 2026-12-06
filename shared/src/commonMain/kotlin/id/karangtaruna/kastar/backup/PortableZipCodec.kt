package id.karangtaruna.kastar.backup

/**
 * Encoder & Decoder ZIP portabel murni (tanpa ketergantungan platform)
 * dengan proteksi ketat terhadap:
 * - Path traversal (../, absolut, backslash, drive letter)
 * - Truncated / corrupted archive & ketidakcocokan CRC-32
 * - Oversized archive / Zip-bomb limit
 */
object PortableZipCodec {

    const val MAX_ARCHIVE_BYTES: Int = 64 * 1024 * 1024 // 64 MB
    const val MAX_SINGLE_ENTRY_BYTES: Int = 20 * 1024 * 1024 // 20 MB
    const val MAX_TOTAL_UNCOMPRESSED_BYTES: Long = 128L * 1024L * 1024L // 128 MB
    const val MAX_ENTRY_COUNT: Int = 2_000

    private const val LOCAL_FILE_HEADER_SIG = 0x04034b50
    private const val CENTRAL_DIR_HEADER_SIG = 0x02014b50
    private const val END_OF_CENTRAL_DIR_SIG = 0x06054b50

    private val CRC_TABLE = IntArray(256).apply {
        for (n in 0 until 256) {
            var c = n
            repeat(8) {
                c = if ((c and 1) != 0) -0x12477ce0 xor (c ushr 1) else c ushr 1
            }
            this[n] = c
        }
    }

    fun crc32(bytes: ByteArray): Int {
        var c = -1
        for (b in bytes) {
            c = CRC_TABLE[(c xor b.toInt()) and 0xff] xor (c ushr 8)
        }
        return c xor -1
    }

    fun encodeZip(entries: Map<String, ByteArray>): ByteArray {
        require(entries.size <= MAX_ENTRY_COUNT) { "Jumlah file melebihi batas maksimum ($MAX_ENTRY_COUNT)." }

        val out = DynamicByteBuffer()
        val centralDir = DynamicByteBuffer()
        var entryCount = 0

        for ((path, data) in entries) {
            require(data.size <= MAX_SINGLE_ENTRY_BYTES) { "Ukuran entri '$path' melebihi batas 20 MB." }
            val nameBytes = path.encodeToByteArray()
            val crc = crc32(data)
            val localHeaderOffset = out.size

            // Local file header (STORED = method 0)
            out.writeLe32(LOCAL_FILE_HEADER_SIG)
            out.writeLe16(20) // version needed
            out.writeLe16(0x0800) // UTF-8 flag
            out.writeLe16(0) // method 0 = STORED
            out.writeLe16(0) // mod time
            out.writeLe16(0x5821) // mod date
            out.writeLe32(crc)
            out.writeLe32(data.size)
            out.writeLe32(data.size)
            out.writeLe16(nameBytes.size)
            out.writeLe16(0) // extra len
            out.writeBytes(nameBytes)
            out.writeBytes(data)

            // Central directory header
            centralDir.writeLe32(CENTRAL_DIR_HEADER_SIG)
            centralDir.writeLe16(20) // version made by
            centralDir.writeLe16(20) // version needed
            centralDir.writeLe16(0x0800) // UTF-8 flag
            centralDir.writeLe16(0) // method 0 = STORED
            centralDir.writeLe16(0)
            centralDir.writeLe16(0x5821)
            centralDir.writeLe32(crc)
            centralDir.writeLe32(data.size)
            centralDir.writeLe32(data.size)
            centralDir.writeLe16(nameBytes.size)
            centralDir.writeLe16(0) // extra
            centralDir.writeLe16(0) // comment
            centralDir.writeLe16(0) // disk start
            centralDir.writeLe16(0) // internal attr
            centralDir.writeLe32(0) // external attr
            centralDir.writeLe32(localHeaderOffset)
            centralDir.writeBytes(nameBytes)

            entryCount++
        }

        val cdOffset = out.size
        val cdBytes = centralDir.toByteArray()
        out.writeBytes(cdBytes)

        // End of Central Directory (EOCD)
        out.writeLe32(END_OF_CENTRAL_DIR_SIG)
        out.writeLe16(0) // disk number
        out.writeLe16(0) // cd start disk
        out.writeLe16(entryCount)
        out.writeLe16(entryCount)
        out.writeLe32(cdBytes.size)
        out.writeLe32(cdOffset)
        out.writeLe16(0) // comment len

        return out.toByteArray()
    }

    fun decodeZip(zipBytes: ByteArray): Map<String, ByteArray> {
        if (zipBytes.size < 22) {
            throw IllegalArgumentException("Berkas ZIP terpotong atau terlalu kecil.")
        }
        if (zipBytes.size > MAX_ARCHIVE_BYTES) {
            throw IllegalArgumentException("Ukuran berkas arsip melebihi batas aman (${MAX_ARCHIVE_BYTES / (1024 * 1024)} MB).")
        }

        // Cari EOCD dari akhir berkas untuk memastikan arsip tidak terpotong (truncated)
        var eocdPos = -1
        val minSearch = maxOf(0, zipBytes.size - 65_557)
        for (p in zipBytes.size - 22 downTo minSearch) {
            if (readLe32(zipBytes, p) == END_OF_CENTRAL_DIR_SIG) {
                val commentLen = readLe16(zipBytes, p + 20)
                if (p + 22 + commentLen == zipBytes.size) {
                    eocdPos = p
                    break
                }
            }
        }
        if (eocdPos < 0) {
            throw IllegalArgumentException("Struktur End-of-Central-Directory ZIP hilang atau berkas terpotong.")
        }

        val totalEntries = readLe16(zipBytes, eocdPos + 10)
        if (totalEntries > MAX_ENTRY_COUNT) {
            throw IllegalArgumentException("Jumlah file dalam arsip ($totalEntries) melebihi batas aman ($MAX_ENTRY_COUNT).")
        }

        val cdSize = readLe32(zipBytes, eocdPos + 12)
        val cdOffset = readLe32(zipBytes, eocdPos + 16)
        if (cdOffset < 0 || cdSize < 0 || cdOffset.toLong() + cdSize.toLong() > eocdPos.toLong()) {
            throw IllegalArgumentException("Offset Central Directory ZIP rusak.")
        }

        val result = linkedMapOf<String, ByteArray>()
        var totalUncompressed = 0L
        var cdPos = cdOffset

        repeat(totalEntries) {
            if (cdPos + 46 > eocdPos || readLe32(zipBytes, cdPos) != CENTRAL_DIR_HEADER_SIG) {
                throw IllegalArgumentException("Header Central Directory ZIP korup.")
            }
            val method = readLe16(zipBytes, cdPos + 10)
            val expectedCrc = readLe32(zipBytes, cdPos + 16)
            val compSize = readLe32(zipBytes, cdPos + 20)
            val uncompSize = readLe32(zipBytes, cdPos + 24)
            val nameLen = readLe16(zipBytes, cdPos + 28)
            val extraLen = readLe16(zipBytes, cdPos + 30)
            val commentLen = readLe16(zipBytes, cdPos + 32)
            val localOffset = readLe32(zipBytes, cdPos + 42)

            if (method != 0) {
                throw IllegalArgumentException("Metode kompresi ZIP ($method) tidak didukung oleh codec paket KasTar.")
            }
            if (compSize < 0 || uncompSize < 0 || compSize != uncompSize) {
                throw IllegalArgumentException("Ukuran data STORED pada ZIP tidak konsisten.")
            }
            if (uncompSize > MAX_SINGLE_ENTRY_BYTES) {
                throw IllegalArgumentException("Ukuran satu berkas dalam arsip melebihi batas aman 20 MB.")
            }
            totalUncompressed += uncompSize.toLong()
            if (totalUncompressed > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                throw IllegalArgumentException("Total ukuran arsip melampaui batas anti-zip-bomb.")
            }

            if (cdPos + 46 + nameLen > eocdPos) {
                throw IllegalArgumentException("Nama file pada Central Directory terpotong.")
            }
            val rawName = zipBytes.copyOfRange(cdPos + 46, cdPos + 46 + nameLen).decodeToString()
            val safeName = id.karangtaruna.kastar.platform.PrivateAttachmentStorage.sanitizeRelativePath(rawName)

            if (localOffset < 0 || localOffset + 30 > cdOffset || readLe32(zipBytes, localOffset) != LOCAL_FILE_HEADER_SIG) {
                throw IllegalArgumentException("Local File Header untuk '$safeName' tidak valid.")
            }
            val localNameLen = readLe16(zipBytes, localOffset + 26)
            val localExtraLen = readLe16(zipBytes, localOffset + 28)
            val dataStart = localOffset + 30 + localNameLen + localExtraLen
            val dataEnd = dataStart + compSize
            if (dataStart < 0 || dataEnd > cdOffset) {
                throw IllegalArgumentException("Isi berkas '$safeName' terpotong di dalam arsip.")
            }

            val data = zipBytes.copyOfRange(dataStart, dataEnd)
            val actualCrc = crc32(data)
            if (actualCrc != expectedCrc) {
                throw IllegalArgumentException("CRC-32 berkas '$safeName' tidak cocok (data korup).")
            }
            if (safeName in result) {
                throw IllegalArgumentException("Duplikasi nama berkas '$safeName' di dalam arsip.")
            }
            result[safeName] = data

            cdPos += 46 + nameLen + extraLen + commentLen
        }

        return result
    }

    private fun readLe16(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xff) or ((b[off + 1].toInt() and 0xff) shl 8)

    private fun readLe32(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xff) or
            ((b[off + 1].toInt() and 0xff) shl 8) or
            ((b[off + 2].toInt() and 0xff) shl 16) or
            ((b[off + 3].toInt() and 0xff) shl 24)

    private class DynamicByteBuffer(initialCapacity: Int = 4096) {
        private var buf = ByteArray(initialCapacity)
        var size: Int = 0
            private set

        private fun ensure(extra: Int) {
            if (size + extra <= buf.size) return
            var newCap = buf.size * 2
            while (newCap < size + extra) newCap *= 2
            buf = buf.copyOf(newCap)
        }

        fun writeLe16(v: Int) {
            ensure(2)
            buf[size++] = (v and 0xff).toByte()
            buf[size++] = ((v ushr 8) and 0xff).toByte()
        }

        fun writeLe32(v: Int) {
            ensure(4)
            buf[size++] = (v and 0xff).toByte()
            buf[size++] = ((v ushr 8) and 0xff).toByte()
            buf[size++] = ((v ushr 16) and 0xff).toByte()
            buf[size++] = ((v ushr 24) and 0xff).toByte()
        }

        fun writeBytes(src: ByteArray) {
            ensure(src.size)
            src.copyInto(buf, size)
            size += src.size
        }

        fun toByteArray(): ByteArray = buf.copyOfRange(0, size)
    }
}
