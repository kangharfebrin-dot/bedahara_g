package id.karangtaruna.kastar.platform

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import id.karangtaruna.kastar.database.BendaharaDatabase
import java.io.File

class AndroidSqlDriverProvider(
    private val context: Context,
    private val dbFileName: String = "kastar_bendahara.db"
) : SqlDriverProvider {

    override val platformName: String = "Android"

    override fun createPersistentDriver(): SqlDriver {
        return AndroidSqliteDriver(
            schema = BendaharaDatabase.Schema,
            context = context,
            name = dbFileName,
            callback = object : AndroidSqliteDriver.Callback(BendaharaDatabase.Schema) {
                override fun onConfigure(db: SupportSQLiteDatabase) {
                    super.onConfigure(db)
                    db.setForeignKeyConstraintsEnabled(true)
                }
            }
        )
    }

    override fun createInMemoryStagingDriver(): SqlDriver {
        return AndroidSqliteDriver(
            schema = BendaharaDatabase.Schema,
            context = context,
            name = null,
            callback = object : AndroidSqliteDriver.Callback(BendaharaDatabase.Schema) {
                override fun onConfigure(db: SupportSQLiteDatabase) {
                    super.onConfigure(db)
                    db.setForeignKeyConstraintsEnabled(true)
                }
            }
        )
    }
}

class AndroidPrivateAttachmentStorage(
    private val context: Context
) : PrivateAttachmentStorage {

    private val rootDir: File
        get() = File(context.filesDir, "private_store").apply { mkdirs() }

    private fun resolveSafeFile(relativePath: String): File {
        val sanitized = PrivateAttachmentStorage.sanitizeRelativePath(relativePath)
        val target = File(rootDir, sanitized)
        val canonicalRoot = rootDir.canonicalPath
        val canonicalTarget = target.canonicalPath
        if (!canonicalTarget.startsWith(canonicalRoot + File.separator) && canonicalTarget != canonicalRoot) {
            throw SecurityException("Path traversal terdeteksi: $relativePath")
        }
        return target
    }

    override fun writeAttachment(relativePath: String, bytes: ByteArray) {
        val file = resolveSafeFile(relativePath)
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
    }

    override fun readAttachment(relativePath: String): ByteArray? {
        val file = resolveSafeFile(relativePath)
        return if (file.exists() && file.isFile) file.readBytes() else null
    }

    override fun deleteAttachment(relativePath: String) {
        val file = resolveSafeFile(relativePath)
        if (file.exists()) file.delete()
    }

    override fun replaceAllAttachmentsAtomically(files: Map<String, ByteArray>) {
        val stagingRoot = File(context.filesDir, "private_store_staging_${System.currentTimeMillis()}")
        stagingRoot.mkdirs()
        try {
            for ((rel, data) in files) {
                val safe = PrivateAttachmentStorage.sanitizeRelativePath(rel)
                val dest = File(stagingRoot, safe)
                dest.parentFile?.mkdirs()
                dest.writeBytes(data)
            }
            val currentRoot = rootDir
            currentRoot.deleteRecursively()
            stagingRoot.renameTo(currentRoot)
        } finally {
            if (stagingRoot.exists()) {
                stagingRoot.deleteRecursively()
            }
        }
    }
}
