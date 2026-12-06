package id.karangtaruna.kastar.app

import app.cash.sqldelight.db.SqlDriver
import id.karangtaruna.kastar.backup.PortableBackupRepository
import id.karangtaruna.kastar.csv.CsvImportExportService
import id.karangtaruna.kastar.data.repository.*
import id.karangtaruna.kastar.database.BendaharaDatabase
import id.karangtaruna.kastar.domain.repository.*
import id.karangtaruna.kastar.domain.usecase.*
import id.karangtaruna.kastar.domain.validation.DateAndInputValidator
import id.karangtaruna.kastar.platform.PrivateAttachmentStorage
import id.karangtaruna.kastar.platform.SqlDriverProvider
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

class SystemTimeAndIdProvider : TimeAndIdProvider {
    @OptIn(ExperimentalTime::class)
    override fun nowUtcIso(): String = Clock.System.now().toString()

    @OptIn(ExperimentalTime::class)
    override fun nowEpochSeconds(): Long = Clock.System.now().epochSeconds

    override fun todayLocalDate(): String = DateAndInputValidator.todayJakarta()

    override fun newUuid(): String {
        val bytes = Random.Default.nextBytes(16)
        bytes[6] = ((bytes[6].toInt() and 0x0f) or 0x40).toByte()
        bytes[8] = ((bytes[8].toInt() and 0x3f) or 0x80).toByte()
        val hex = "0123456789abcdef"
        val sb = StringBuilder(36)
        for (i in 0 until 16) {
            if (i == 4 || i == 6 || i == 8 || i == 10) sb.append('-')
            val v = bytes[i].toInt() and 0xff
            sb.append(hex[v ushr 4]).append(hex[v and 0x0f])
        }
        return sb.toString()
    }
}

class KasTarContainer(
    val driverProvider: SqlDriverProvider,
    val attachmentStorage: PrivateAttachmentStorage,
    val timeAndIdProvider: TimeAndIdProvider = SystemTimeAndIdProvider()
) {
    val activeDriver: SqlDriver = driverProvider.createPersistentDriver().also { driver ->
        driver.execute(null, "PRAGMA foreign_keys = ON;", 0)
    }

    val database: BendaharaDatabase = BendaharaDatabase(activeDriver)

    val organizationRepository: OrganizationRepository =
        SqlDelightOrganizationRepository(database, timeAndIdProvider)

    val masterDataRepository: MasterDataRepository =
        SqlDelightMasterDataRepository(database, timeAndIdProvider)

    val transactionRepository: TransactionRepository =
        SqlDelightTransactionRepository(database, attachmentStorage, timeAndIdProvider)

    val duesRepository: DuesRepository =
        SqlDelightDuesRepository(database, timeAndIdProvider)

    val operationalRepository: OperationalRepository =
        SqlDelightOperationalRepository(database, timeAndIdProvider)

    val backupRepository: BackupRepository =
        PortableBackupRepository(
            activeDriver = activeDriver,
            db = database,
            driverProvider = driverProvider,
            attachmentStorage = attachmentStorage,
            timeAndIdProvider = timeAndIdProvider
        )

    val csvService: CsvImportExportService =
        CsvImportExportService(
            db = database,
            organizationRepository = organizationRepository,
            masterDataRepository = masterDataRepository,
            transactionRepository = transactionRepository,
            duesRepository = duesRepository,
            operationalRepository = operationalRepository,
            timeAndIdProvider = timeAndIdProvider
        )

    // Use Cases
    val setupSingleTreasurer = SetupSingleTreasurerUseCase(organizationRepository, timeAndIdProvider)
    val verifyPin = VerifyOperatorPinUseCase(organizationRepository, timeAndIdProvider)
    val updatePin = UpdateOperatorPinUseCase(organizationRepository, timeAndIdProvider)

    val saveTransaction = SaveFinancialTransactionUseCase(
        organizationRepository,
        masterDataRepository,
        operationalRepository,
        transactionRepository,
        timeAndIdProvider
    )
    val postDraft = PostDraftTransactionUseCase(
        organizationRepository,
        masterDataRepository,
        operationalRepository,
        transactionRepository,
        timeAndIdProvider
    )
    val voidTransaction = VoidTransactionUseCase(
        organizationRepository,
        masterDataRepository,
        operationalRepository,
        transactionRepository,
        timeAndIdProvider
    )
    val deleteDraft = DeleteDraftTransactionUseCase(organizationRepository, transactionRepository)
    val applyTemplate = ApplyTransactionTemplateUseCase()

    val saveMember = SaveMemberUseCase(organizationRepository, masterDataRepository, timeAndIdProvider)
    val saveCashAccount = SaveCashAccountUseCase(organizationRepository, masterDataRepository, timeAndIdProvider)
    val saveCategory = SaveCategoryUseCase(organizationRepository, masterDataRepository, timeAndIdProvider)

    val saveDuesType = SaveDuesTypeUseCase(organizationRepository, duesRepository, timeAndIdProvider)
    val generateDuesBills = GenerateDuesBillsUseCase(organizationRepository, masterDataRepository, duesRepository, timeAndIdProvider)
    val recordDuesPayment = RecordDuesPaymentUseCase(organizationRepository, masterDataRepository, duesRepository, timeAndIdProvider)
    val waiveDuesBill = WaiveDuesBillUseCase(organizationRepository, duesRepository, timeAndIdProvider)

    val saveActivity = SaveActivityUseCase(organizationRepository, operationalRepository, timeAndIdProvider)
    val recordCashOpname = RecordCashOpnameUseCase(organizationRepository, operationalRepository, timeAndIdProvider)
    val generateReport = GenerateCashFlowReportUseCase(organizationRepository, masterDataRepository, transactionRepository, duesRepository)
    val closeBookPeriod = CloseBookPeriodUseCase(organizationRepository, transactionRepository, operationalRepository, generateReport, timeAndIdProvider)
    val reopenBookPeriod = ReopenBookPeriodUseCase(organizationRepository, operationalRepository, timeAndIdProvider)
    val getDashboardSummary = GetDashboardSummaryUseCase(
        organizationRepository,
        masterDataRepository,
        transactionRepository,
        duesRepository,
        backupRepository,
        generateReport,
        timeAndIdProvider
    )
}
