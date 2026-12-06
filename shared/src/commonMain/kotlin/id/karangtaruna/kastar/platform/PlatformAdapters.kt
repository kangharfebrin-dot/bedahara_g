package id.karangtaruna.kastar.platform

import app.cash.sqldelight.db.SqlDriver

interface SqlDriverProvider {
    val platformName: String
    fun createPersistentDriver(): SqlDriver
    fun createInMemoryStagingDriver(): SqlDriver
}

interface PrivateAttachmentStorage {
    fun writeAttachment(relativePath: String, bytes: ByteArray)
    fun readAttachment(relativePath: String): ByteArray?
    fun deleteAttachment(relativePath: String)
    fun replaceAllAttachmentsAtomically(files: Map<String, ByteArray>)

    companion object {
        private val INVALID_SEGMENTS = setOf("", ".", "..")

        /**
         * Mencegah path traversal (.., path absolut, drive letter Windows, null byte, backslash).
         */
        fun sanitizeRelativePath(rawPath: String): String {
            if (rawPath.isBlank() || rawPath.contains('\u0000')) {
                throw IllegalArgumentException("Path kosong atau mengandung karakter null.")
            }
            if (rawPath.startsWith("/") || rawPath.startsWith("\\") || rawPath.contains(':')) {
                throw IllegalArgumentException("Path absolut atau drive letter dilarang: $rawPath")
            }
            if (rawPath.contains('\\')) {
                throw IllegalArgumentException("Backslash tidak diizinkan dalam path paket: $rawPath")
            }
            val parts = rawPath.split('/')
            if (parts.isEmpty() || parts.any { it in INVALID_SEGMENTS }) {
                throw IllegalArgumentException("Path mengandung segmen berbahaya: $rawPath")
            }
            return parts.joinToString("/")
        }
    }
}

class InMemoryAttachmentStorage : PrivateAttachmentStorage {
    private val store = linkedMapOf<String, ByteArray>()

    override fun writeAttachment(relativePath: String, bytes: ByteArray) {
        val safe = PrivateAttachmentStorage.sanitizeRelativePath(relativePath)
        store[safe] = bytes.copyOf()
    }

    override fun readAttachment(relativePath: String): ByteArray? {
        val safe = PrivateAttachmentStorage.sanitizeRelativePath(relativePath)
        return store[safe]?.copyOf()
    }

    override fun deleteAttachment(relativePath: String) {
        val safe = PrivateAttachmentStorage.sanitizeRelativePath(relativePath)
        store.remove(safe)
    }

    override fun replaceAllAttachmentsAtomically(files: Map<String, ByteArray>) {
        val validated = linkedMapOf<String, ByteArray>()
        for ((k, v) in files) {
            val safe = PrivateAttachmentStorage.sanitizeRelativePath(k)
            validated[safe] = v.copyOf()
        }
        store.clear()
        store.putAll(validated)
    }
}
