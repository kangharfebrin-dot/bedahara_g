package id.karangtaruna.kastar.platform

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import app.cash.sqldelight.driver.native.inMemoryDriver
import id.karangtaruna.kastar.database.BendaharaDatabase

class IosSqlDriverProvider(
    private val dbFileName: String = "kastar_bendahara.db"
) : SqlDriverProvider {
    override val platformName: String = "iOS"

    override fun createPersistentDriver(): SqlDriver =
        NativeSqliteDriver(BendaharaDatabase.Schema, dbFileName)

    override fun createInMemoryStagingDriver(): SqlDriver =
        inMemoryDriver(BendaharaDatabase.Schema)
}
