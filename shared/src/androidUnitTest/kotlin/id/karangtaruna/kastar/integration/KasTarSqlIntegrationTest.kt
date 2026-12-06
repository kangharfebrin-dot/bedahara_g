package id.karangtaruna.kastar.integration

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import id.karangtaruna.kastar.app.KasTarContainer
import id.karangtaruna.kastar.backup.PortableZipCodec
import id.karangtaruna.kastar.database.BendaharaDatabase
import id.karangtaruna.kastar.domain.model.*
import id.karangtaruna.kastar.domain.repository.TimeAndIdProvider
import id.karangtaruna.kastar.domain.usecase.InitialSetupCommand
import id.karangtaruna.kastar.domain.usecase.PendingAttachmentInput
import id.karangtaruna.kastar.domain.usecase.SaveFinancialTransactionCommand
import id.karangtaruna.kastar.platform.InMemoryAttachmentStorage
import id.karangtaruna.kastar.platform.SqlDriverProvider
import id.karangtaruna.kastar.report.ReportExporters
import id.karangtaruna.kastar.security.EncryptedBackupCodec
import kotlin.test.*

/**
 * Rangkaian Pengujian Integrasi SQLite Penuh untuk Test Vectors TV-001 s.d. TV-022,
 * Migrasi Skema v1 -> v3, Konkurensi Iuran, CSV All-or-Nothing, dan Backup/Restore .kastar.
 */
class KasTarSqlIntegrationTest {

    private class FakeTimeAndIdProvider(
        var currentLocalDate: String = "2026-12-06",
        var currentEpochSec: Long = 1_796_515_200L
    ) : TimeAndIdProvider {
        private var seq = 1
        override fun nowUtcIso(): String = "${currentLocalDate}T08:00:${(seq % 60).toString().padStart(2, '0')}Z"
        override fun nowEpochSeconds(): Long = currentEpochSec
        override fun todayLocalDate(): String = currentLocalDate
        override fun newUuid(): String = "uuid-${(seq++).toString().padStart(5, '0')}"
    }

    private class JdbcTestDriverProvider : SqlDriverProvider {
        override val platformName: String = "JVM-SQLite-Test"

        override fun createPersistentDriver(): SqlDriver {
            val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
            driver.execute(null, "PRAGMA foreign_keys = ON;", 0)
            BendaharaDatabase.Schema.create(driver)
            return driver
        }

        override fun createInMemoryStagingDriver(): SqlDriver {
            val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
            driver.execute(null, "PRAGMA foreign_keys = ON;", 0)
            BendaharaDatabase.Schema.create(driver)
            return driver
        }
    }

    private fun createInitializedContainer(
        openingBalance: Long = 500_000L,
        cutOffDate: String = "2026-12-05",
        today: String = "2026-12-06",
        pin: String? = null
    ): Pair<KasTarContainer, FakeTimeAndIdProvider> {
        val time = FakeTimeAndIdProvider(currentLocalDate = today)
        val container = KasTarContainer(
            driverProvider = JdbcTestDriverProvider(),
            attachmentStorage = InMemoryAttachmentStorage(),
            timeAndIdProvider = time
        )
        val setupRes = container.setupSingleTreasurer(
            InitialSetupCommand(
                organizationName = "Karang Taruna Tunas Karya",
                treasurerName = "Rina Bendahara",
                primaryAccountName = "Kas Tunai Utama",
                primaryAccountType = AccountType.CASH,
                openingBalance = openingBalance,
                cutOffDate = cutOffDate,
                optionalPin = pin
            )
        )
        assertTrue(setupRes.isSuccess, "Setup harus berhasil: ${setupRes.errorOrNull()?.message}")
        return container to time
    }

    @Test
    fun tv001_tv002_tv003_tv004_tv016_coreLedgerTransferDraftVoidAndIdempotency() {
        val (c, _) = createInitializedContainer(openingBalance = 500_000L, cutOffDate = "2026-12-05", today = "2026-12-06")
        val cashAcc = c.masterDataRepository.getAllCashAccounts(activeOnly = true).first()
        val bankAcc = (c.saveCashAccount(null, "Bank BRI", AccountType.BANK, true) as DomainResult.Success).data
        val inCat = c.masterDataRepository.getAllCategories(CategoryDirection.INCOME, true).first()
        val exCat = c.masterDataRepository.getAllCategories(CategoryDirection.EXPENSE, true).first()

        // TV-001 & TV-016: Income + Idempotency
        val inCmd = SaveFinancialTransactionCommand(
            type = TransactionType.INCOME,
            transactionDate = "2026-12-06",
            amount = 250_000L,
            primaryAccountId = cashAcc.id,
            categoryId = inCat.id,
            description = "Donasi warga RW 05",
            postImmediately = true,
            idempotencyKey = "idem-donasi-001"
        )
        val txIn1 = (c.saveTransaction(inCmd) as DomainResult.Success).data
        val txInDuplicate = (c.saveTransaction(inCmd) as DomainResult.Success).data
        assertEquals(txIn1.id, txInDuplicate.id, "Idempotency key yang sama tidak boleh menggandakan transaksi")
        assertEquals(750_000L, c.masterDataRepository.getSingleAccountBalance(cashAcc.id))

        // TV-001: Expense
        val txEx = (c.saveTransaction(
            SaveFinancialTransactionCommand(
                type = TransactionType.EXPENSE,
                transactionDate = "2026-12-06",
                amount = 100_000L,
                primaryAccountId = cashAcc.id,
                categoryId = exCat.id,
                description = "Beli konsumsi kerja bakti",
                postImmediately = true
            )
        ) as DomainResult.Success).data
        assertEquals(650_000L, c.masterDataRepository.getSingleAccountBalance(cashAcc.id))

        // TV-002: Transfer 200.000 dari Kas Tunai ke Bank BRI (2 ledger berpasangan, netral bagi total organisasi)
        val txTf = (c.saveTransaction(
            SaveFinancialTransactionCommand(
                type = TransactionType.TRANSFER,
                transactionDate = "2026-12-06",
                amount = 200_000L,
                primaryAccountId = cashAcc.id,
                secondaryAccountId = bankAcc.id,
                description = "Setor tunai ke BRI",
                postImmediately = true
            )
        ) as DomainResult.Success).data
        assertEquals(2, c.transactionRepository.getLedgerEntriesForTransaction(txTf.id).size)
        assertEquals(450_000L, c.masterDataRepository.getSingleAccountBalance(cashAcc.id))
        assertEquals(200_000L, c.masterDataRepository.getSingleAccountBalance(bankAcc.id))
        val summaryAfterTf = (c.getDashboardSummary() as DomainResult.Success).data
        assertEquals(650_000L, summaryAfterTf.totalOrganizationBalance)
        assertEquals(200_000L, summaryAfterTf.currentMonthTransferVolume)

        // TV-003: Draft tidak dihitung ke saldo sampai diposting
        val draft = (c.saveTransaction(
            SaveFinancialTransactionCommand(
                type = TransactionType.EXPENSE,
                transactionDate = "2026-12-06",
                amount = 50_000L,
                primaryAccountId = cashAcc.id,
                categoryId = exCat.id,
                description = "Draft fotokopi",
                postImmediately = false
            )
        ) as DomainResult.Success).data
        assertEquals(450_000L, c.masterDataRepository.getSingleAccountBalance(cashAcc.id))
        assertTrue(c.postDraft(draft.id).isSuccess)
        assertEquals(400_000L, c.masterDataRepository.getSingleAccountBalance(cashAcc.id))

        // TV-004: Posted tidak boleh diedit/hapus langsung; wajib Void beralasan + pengganti
        assertTrue(c.deleteDraft(txEx.id).isFailure)
        assertTrue(c.voidTransaction(txEx.id, "ab").isFailure, "Alasan < 3 karakter harus ditolak")
        val voided = (c.voidTransaction(txEx.id, "Salah nominal dari nota toko") as DomainResult.Success).data
        assertEquals(TransactionStatus.VOIDED, voided.status)
        assertEquals(500_000L, c.masterDataRepository.getSingleAccountBalance(cashAcc.id))

        val replacement = (c.saveTransaction(
            SaveFinancialTransactionCommand(
                type = TransactionType.EXPENSE,
                transactionDate = "2026-12-06",
                amount = 80_000L,
                primaryAccountId = cashAcc.id,
                categoryId = exCat.id,
                description = "Beli konsumsi kerja bakti (koreksi nota)",
                postImmediately = true,
                replacesTransactionId = voided.id
            )
        ) as DomainResult.Success).data
        assertEquals(voided.id, replacement.replacesTransactionId)
        assertEquals(420_000L, c.masterDataRepository.getSingleAccountBalance(cashAcc.id))
    }

    @Test
    fun tv011_tv015_tv022_cutOffBoundaryAndChronologicalBackdateValidation() {
        // Cut-off akhir hari: 2026-12-05 dengan saldo awal 100.000
        val (c, _) = createInitializedContainer(openingBalance = 100_000L, cutOffDate = "2026-12-05", today = "2026-12-10")
        val cashAcc = c.masterDataRepository.getAllCashAccounts(activeOnly = true).first()
        val inCat = c.masterDataRepository.getAllCategories(CategoryDirection.INCOME, true).first()
        val exCat = c.masterDataRepository.getAllCategories(CategoryDirection.EXPENSE, true).first()

        // TV-022: Transaksi operasional pada atau sebelum cut-off (2026-12-05) WAJIB ditolak
        val onCutoff = c.saveTransaction(
            SaveFinancialTransactionCommand(
                type = TransactionType.INCOME,
                transactionDate = "2026-12-05",
                amount = 50_000L,
                primaryAccountId = cashAcc.id,
                categoryId = inCat.id,
                description = "Salah tanggal pada cut-off",
                postImmediately = true
            )
        )
        assertIs<DomainError.CutoffViolation>(onCutoff.errorOrNull())

        // Transaksi hari pertama sesudah cut-off (2026-12-06): pengeluaran 80.000 (sisa 20.000)
        assertTrue(
            c.saveTransaction(
                SaveFinancialTransactionCommand(
                    type = TransactionType.EXPENSE,
                    transactionDate = "2026-12-06",
                    amount = 80_000L,
                    primaryAccountId = cashAcc.id,
                    categoryId = exCat.id,
                    description = "Pengeluaran tanggal 6",
                    postImmediately = true
                )
            ).isSuccess
        )

        // Tanggal 2026-12-09 masuk 300.000 -> saldo saat ini 320.000
        val txIn9 = (c.saveTransaction(
            SaveFinancialTransactionCommand(
                type = TransactionType.INCOME,
                transactionDate = "2026-12-09",
                amount = 300_000L,
                primaryAccountId = cashAcc.id,
                categoryId = inCat.id,
                description = "Donasi tanggal 9",
                postImmediately = true
            )
        ) as DomainResult.Success).data
        assertEquals(320_000L, c.masterDataRepository.getSingleAccountBalance(cashAcc.id))

        // TV-011: Coba catat pengeluaran bertanggal mundur 2026-12-07 sebesar 50.000.
        // Meski saldo hari ini 320.000 (>= 50.000), pada 2026-12-07 saldo kronologis hanya 20.000! Wajib ditolak!
        val backdatedFail = c.saveTransaction(
            SaveFinancialTransactionCommand(
                type = TransactionType.EXPENSE,
                transactionDate = "2026-12-07",
                amount = 50_000L,
                primaryAccountId = cashAcc.id,
                categoryId = exCat.id,
                description = "Pengeluaran mundur melebihi saldo tanggal 7",
                postImmediately = true
            )
        )
        assertIs<DomainError.InsufficientBalance>(backdatedFail.errorOrNull())

        // TV-015: Bila pada 2026-12-10 dana dari txIn9 sudah dipakai belanja 250.000, maka void txIn9 harus ditolak!
        assertTrue(
            c.saveTransaction(
                SaveFinancialTransactionCommand(
                    type = TransactionType.EXPENSE,
                    transactionDate = "2026-12-10",
                    amount = 250_000L,
                    primaryAccountId = cashAcc.id,
                    categoryId = exCat.id,
                    description = "Belanja tenda",
                    postImmediately = true
                )
            ).isSuccess
        )
        val voidUsedIncome = c.voidTransaction(txIn9.id, "Coba batalkan donasi yang sudah dipakai")
        assertTrue(voidUsedIncome.isFailure, "Void pemasukan yang membuat saldo masa sesudahnya negatif harus ditolak")

        // TV-022 Laporan mulai 2026-12-06 s.d. 2026-12-10 sudah memasukkan OPENING_BALANCE (100.000) ke Saldo Awal
        val report = (c.generateReport("2026-12-06", "2026-12-10") as DomainResult.Success).data
        assertEquals(100_000L, report.openingBalance)
        assertEquals(300_000L, report.operationalIncome)
        assertEquals(330_000L, report.operationalExpense)
        assertEquals(70_000L, report.closingBalance)
    }

    @Test
    fun tv006_tv007_tv008_tv009_duesSnapshotPartialVoidQuickPayAndWaiveGuards() {
        val (c, _) = createInitializedContainer(openingBalance = 0L, cutOffDate = "2026-12-05", today = "2026-12-06")
        val cashAcc = c.masterDataRepository.getAllCashAccounts(activeOnly = true).first()
        val duesType = c.duesRepository.getAllDuesTypes(activeOnly = true).first() // default 10.000

        val m1 = (c.saveMember(null, "KT-01", "Andi Pratama", null, null) as DomainResult.Success).data
        val m2 = (c.saveMember(null, "KT-02", "Citra Dewi", null, null) as DomainResult.Success).data

        // TV-006: Generate tagihan unik & snapshot amount_due
        val gen1 = (c.generateDuesBills(duesType.id, "2026-12") as DomainResult.Success).data
        assertEquals(2, gen1.createdCount)
        val genDup = (c.generateDuesBills(duesType.id, "2026-12") as DomainResult.Success).data
        assertEquals(0, genDup.createdCount)
        assertEquals(2, genDup.skippedExistingCount)

        // Ubah defaultAmount jenis iuran menjadi 25.000 -> tagihan lama tetap 10.000!
        assertTrue(c.saveDuesType(duesType.id, duesType.name, 25_000L, duesType.frequency, duesType.dueDay, true).isSuccess)
        val billsInitial = c.duesRepository.getBillDetails(periodKey = "2026-12", referenceDate = "2026-12-06")
        val billAndi = billsInitial.first { it.bill.memberId == m1.id }
        val billCitra = billsInitial.first { it.bill.memberId == m2.id }
        assertEquals(10_000L, billAndi.bill.amountDue)

        // TV-007: Pembayaran parsial berkali-kali pada tagihan Andi (4.000 -> PARTIAL)
        val (afterPart1, receipt1) = (c.recordDuesPayment(billAndi.bill.id, 4_000L, cashAcc.id, "2026-12-06") as DomainResult.Success).data
        assertEquals(BillStatus.PARTIAL, afterPart1.status)
        assertEquals(6_000L, afterPart1.remainingAmount)
        assertEquals(4_000L, receipt1.paidNowAmount)

        // TV-009: Waive WAJIB DITOLAK pada status PARTIAL!
        val waivePartialAttempt = c.waiveDuesBill(billAndi.bill.id, "Minta keringanan sisa cicilan")
        assertTrue(waivePartialAttempt.isFailure, "Tagihan PARTIAL dilarang di-waive!")

        // Bayar melebihi sisa (7.000 > 6.000) harus ditolak
        assertTrue(c.recordDuesPayment(billAndi.bill.id, 7_000L, cashAcc.id, "2026-12-06").isFailure)

        // Tombol Lunas (requestedAmount = null) membayar tepat sisa 6.000 di dalam transaksi DB!
        val (afterFull, receipt2) = (c.recordDuesPayment(billAndi.bill.id, null, cashAcc.id, "2026-12-06") as DomainResult.Success).data
        assertEquals(BillStatus.PAID, afterFull.status)
        assertEquals(0L, afterFull.remainingAmount)
        assertEquals(6_000L, receipt2.paidNowAmount)

        // Ketukan ganda tombol Lunas sesudah PAID harus ditolak!
        assertTrue(c.recordDuesPayment(billAndi.bill.id, null, cashAcc.id, "2026-12-06").isFailure)

        // TV-008: Void payment kedua (6.000) harus mengembalikan status tagihan Andi menjadi PARTIAL dengan sisa 6.000!
        val secondPaymentTxId = afterFull.payments.last().transactionId
        assertTrue(c.voidTransaction(secondPaymentTxId, "Salah pilih anggota saat rapat").isSuccess)
        val afterVoidPay = c.duesRepository.getBillDetail(billAndi.bill.id, "2026-12-06")!!
        assertEquals(BillStatus.PARTIAL, afterVoidPay.status)
        assertEquals(4_000L, afterVoidPay.totalPaid)
        assertEquals(6_000L, afterVoidPay.remainingAmount)
        assertEquals(4_000L, c.masterDataRepository.getSingleAccountBalance(cashAcc.id))

        // TV-009: Waive penuh pada Citra (UNPAID tanpa histori payment sama sekali) berhasil, lalu tidak bisa dibayar
        val waivedCitra = (c.waiveDuesBill(billCitra.bill.id, "Dispensasi mahasiswa rantau") as DomainResult.Success).data
        assertEquals(BillStatus.WAIVED, waivedCitra.status)
        assertTrue(c.recordDuesPayment(billCitra.bill.id, null, cashAcc.id, "2026-12-06").isFailure)
    }

    @Test
    fun tv012_tv013_tv017_tv018_cashOpnameBookPeriodActivitiesAndTemplates() {
        val (c, _) = createInitializedContainer(openingBalance = 200_000L, cutOffDate = "2026-12-05", today = "2026-12-20")
        val cashAcc = c.masterDataRepository.getAllCashAccounts(activeOnly = true).first()
        val exCat = c.masterDataRepository.getAllCategories(CategoryDirection.EXPENSE, true).first()

        // TV-017: Kegiatan & RAB 500.000 TIDAK menambah saldo kas!
        val actSummary = (c.saveActivity(
            name = "Turnamen Futsal Pemuda",
            budgetDrafts = listOf(Triple("Sewa Lapangan & Bola", 500_000L, exCat.id))
        ) as DomainResult.Success).data
        assertEquals(200_000L, c.masterDataRepository.getSingleAccountBalance(cashAcc.id))
        assertEquals(0L, actSummary.totalRealizedExpense)

        // TV-018: Template hanya mengisi form, tidak menambah transaksi
        val operator = c.organizationRepository.getActiveOperator()!!
        val tpl = TransactionTemplate("tpl-1", "Konsumsi Rapat", TransactionType.EXPENSE, exCat.id, cashAcc.id, null, "Snack rapat bulanan", 50_000L, 1, "2026-12-06T00:00:00Z", "2026-12-06T00:00:00Z")
        c.transactionRepository.saveTemplate(tpl, isNew = true, actorId = operator.id)
        val prefill = c.applyTemplate(tpl)
        assertEquals(50_000L, prefill.amount)
        assertEquals(1, c.transactionRepository.getAllTransactions().size, "Template tidak boleh auto-posting")

        // TV-012: Kas Opname fisik 185.000 vs sistem 200.000 -> selisih -15.000 dengan penyesuaian beralasan
        assertTrue(c.recordCashOpname(cashAcc.id, "2026-12-15", 185_000L, confirmAdjustment = true, reason = "").isFailure)
        val opname = (c.recordCashOpname(cashAcc.id, "2026-12-15", 185_000L, confirmAdjustment = true, reason = "Selisih uang kembalian parkir") as DomainResult.Success).data
        assertEquals(-15_000L, opname.differenceAmount)
        assertNotNull(opname.adjustmentTransactionId)
        assertEquals(185_000L, c.masterDataRepository.getSingleAccountBalance(cashAcc.id))

        // Pastikan penyesuaian kas opname dipisahkan dari pengeluaran operasional di laporan!
        val rep = (c.generateReport("2026-12-06", "2026-12-31") as DomainResult.Success).data
        assertEquals(200_000L, rep.openingBalance)
        assertEquals(0L, rep.operationalExpense)
        assertEquals(-15_000L, rep.netAdjustment)
        assertEquals(185_000L, rep.closingBalance)

        // TV-013: Tutup Buku Periode 2026-12 (Revisi 1) -> mengunci tanggal -> Reopen beralasan -> Close Revisi 2
        val txCountBeforeClose = c.transactionRepository.getAllTransactions().count { it.type == TransactionType.OPENING_BALANCE }
        val closed1 = (c.closeBookPeriod("2026-12", "Desember 2026", "2026-12-06", "2026-12-31") as DomainResult.Success).data
        assertEquals(BookPeriodStatus.CLOSED, closed1.status)
        assertEquals(1, closed1.latestRevision)
        assertEquals(txCountBeforeClose, c.transactionRepository.getAllTransactions().count { it.type == TransactionType.OPENING_BALANCE }, "Tutup buku tidak boleh membuat OPENING_BALANCE baru")

        // Transaksi baru pada tanggal terkunci harus ditolak
        val lockedTx = c.saveTransaction(
            SaveFinancialTransactionCommand(
                type = TransactionType.EXPENSE,
                transactionDate = "2026-12-20",
                amount = 10_000L,
                primaryAccountId = cashAcc.id,
                categoryId = exCat.id,
                description = "Coba masuk saat periode terkunci",
                postImmediately = true
            )
        )
        assertIs<DomainError.PeriodLocked>(lockedTx.errorOrNull())

        // Reopen wajib alasan & tidak menimpa snapshot CLOSE revisi 1
        assertTrue(c.reopenBookPeriod(closed1.id, "").isFailure)
        val reopened = (c.reopenBookPeriod(closed1.id, "Nota konsumsi terlambat diserahkan seksi olahraga") as DomainResult.Success).data
        assertEquals(BookPeriodStatus.OPEN, reopened.status)

        assertTrue(
            c.saveTransaction(
                SaveFinancialTransactionCommand(
                    type = TransactionType.EXPENSE,
                    transactionDate = "2026-12-20",
                    amount = 25_000L,
                    primaryAccountId = cashAcc.id,
                    categoryId = exCat.id,
                    activityId = actSummary.activity.id,
                    description = "Air mineral turnamen futsal",
                    postImmediately = true
                )
            ).isSuccess
        )

        val closed2 = (c.closeBookPeriod("2026-12", "Desember 2026", "2026-12-06", "2026-12-31") as DomainResult.Success).data
        assertEquals(2, closed2.latestRevision)
        val closeSnapshots = closed2.events.filter { it.eventType == PeriodEventType.CLOSE }
        assertEquals(2, closeSnapshots.size, "Snapshot CLOSE revisi 1 tidak boleh ditimpa oleh revisi 2")
    }

    @Test
    fun tv014_tv020_csvAllOrNothingRollbackAndReportExportersConsistency() {
        val (c, _) = createInitializedContainer(openingBalance = 300_000L, cutOffDate = "2026-12-05", today = "2026-12-10")

        // TV-014: Batch CSV transaksi di mana baris ke-1 valid namun baris ke-2 melanggar cut-off / invalid -> harus ditolak 100% (all-or-nothing)
        val badBatchCsv = """
            external_id,transaction_date,type,amount,primary_account,secondary_account,category,description,counterparty,notes
            EXT-1,2026-12-07,INCOME,100000,Kas Tunai Utama,,Donasi & Sponsor,Donasi valid,,
            EXT-2,2026-12-04,INCOME,50000,Kas Tunai Utama,,Donasi & Sponsor,Melanggar cut-off,,
        """.trimIndent().encodeToByteArray()

        val prevBad = (c.csvService.previewImport(CsvImportType.TRANSACTIONS, "bad.csv", badBatchCsv) as DomainResult.Success).data
        assertFalse(prevBad.canCommit)
        assertEquals(1, prevBad.cutoffRejectedRows)
        assertTrue(c.csvService.commitImport(CsvImportType.TRANSACTIONS, "bad.csv", badBatchCsv).isFailure)
        assertEquals(300_000L, (c.getDashboardSummary() as DomainResult.Success).data.totalOrganizationBalance)

        // Tolak kolom closing_balance sebagai sumber kebenaran
        val forbiddenBalanceCsv = "name,type,is_active,closing_balance\nKas Baru,CASH,1,999999".encodeToByteArray()
        assertTrue(c.csvService.previewImport(CsvImportType.CASH_ACCOUNTS, "forbidden.csv", forbiddenBalanceCsv).isFailure)

        // Batch CSV transaksi valid -> commit atomik berhasil
        val goodBatchCsv = """
            external_id,transaction_date,type,amount,primary_account,secondary_account,category,description,counterparty,notes
            EXT-10,2026-12-07,INCOME,120000,Kas Tunai Utama,,Donasi & Sponsor,Donasi warga,"Pak RT, SH",
            EXT-11,2026-12-08,EXPENSE,45000,Kas Tunai Utama,,Konsumsi Rapat & Kegiatan,Teh & gula rapat,,
        """.trimIndent().encodeToByteArray()

        val commitRes = c.csvService.commitImport(CsvImportType.TRANSACTIONS, "good.csv", goodBatchCsv)
        assertTrue(commitRes.isSuccess, "Commit CSV valid harus berhasil: ${commitRes.errorOrNull()?.message}")
        assertEquals(375_000L, (c.getDashboardSummary() as DomainResult.Success).data.totalOrganizationBalance)

        // TV-020: Verifikasi ekspor CSV, PDF, dan XLSX berasal dari model laporan yang sama
        val rep = (c.generateReport("2026-12-06", "2026-12-31") as DomainResult.Success).data
        assertEquals(375_000L, rep.closingBalance)

        val csvBytes = ReportExporters.exportCsv(rep)
        assertTrue(csvBytes.decodeToString().contains("375000"))

        val pdfBytes = ReportExporters.exportPdf(rep)
        val pdfText = pdfBytes.decodeToString()
        assertTrue(pdfText.startsWith("%PDF-1.4"))
        assertTrue(pdfText.contains("Rp375.000"))
        assertTrue(pdfText.trimEnd().endsWith("%%EOF"))

        val xlsxBytes = ReportExporters.exportXlsx(rep)
        val xlsxEntries = PortableZipCodec.decodeZip(xlsxBytes)
        val sheet1Xml = xlsxEntries["xl/worksheets/sheet1.xml"]!!.decodeToString()
        assertTrue(sheet1Xml.contains("<v>375000</v>"))
    }

    @Test
    fun tv021_backupRestoreEncryptedStagingSafetyAndSaveConfirmation() {
        val (sourceContainer, _) = createInitializedContainer(openingBalance = 400_000L, cutOffDate = "2026-12-05", today = "2026-12-10")
        val operator = sourceContainer.organizationRepository.getActiveOperator()!!
        val cashAcc = sourceContainer.masterDataRepository.getAllCashAccounts(true).first()
        val inCat = sourceContainer.masterDataRepository.getAllCategories(CategoryDirection.INCOME, true).first()

        // Tambah transaksi + lampiran bukti
        val tx = (sourceContainer.saveTransaction(
            SaveFinancialTransactionCommand(
                type = TransactionType.INCOME,
                transactionDate = "2026-12-08",
                amount = 175_000L,
                primaryAccountId = cashAcc.id,
                categoryId = inCat.id,
                description = "Hasil bazar pemuda",
                postImmediately = true,
                pendingAttachments = listOf(
                    PendingAttachmentInput("nota-bazar.jpg", "image/jpeg", byteArrayOf(1, 2, 3, 4, 5, 6, 7))
                )
            )
        ) as DomainResult.Success).data
        assertNotNull(tx)

        // Tahap 5 #8: Saat createPortableBackup dipanggil, getLastSuccessfulBackup() MASIH NULL sebelum OS konfirmasi!
        val createdPkg = (sourceContainer.backupRepository.createPortableBackup("SandiKuat#2026", operator.id) as DomainResult.Success).data
        assertTrue(createdPkg.suggestedFileName.endsWith(".kastar"))
        assertNull(sourceContainer.backupRepository.getLastSuccessfulBackup(), "lastSuccessfulBackup harus null sebelum file benar-benar disimpan di OS")

        // Konfirmasi file tersimpan oleh OS -> barulah lastSuccessfulBackup terisi!
        assertTrue(sourceContainer.backupRepository.confirmBackupSaved(createdPkg.historyId, createdPkg.suggestedFileName).isSuccess)
        assertNotNull(sourceContainer.backupRepository.getLastSuccessfulBackup())

        // Siapkan perangkat tujuan dengan data awal berbeda (saldo 99.000)
        val (targetContainer, _) = createInitializedContainer(openingBalance = 99_000L, cutOffDate = "2026-12-05", today = "2026-12-10")

        // 1. Kata sandi salah -> gagal, database aktif target tetap 99.000!
        assertTrue(targetContainer.backupRepository.restoreFromBackupArchive(createdPkg.archiveBytes, "backup.kastar", "SandiSalah", null).isFailure)
        assertEquals(99_000L, (targetContainer.getDashboardSummary() as DomainResult.Success).data.totalOrganizationBalance)

        // 2. Arsip terpotong (truncated) -> gagal, database aktif target tetap 99.000!
        val truncated = createdPkg.archiveBytes.copyOfRange(0, createdPkg.archiveBytes.size / 2)
        assertTrue(targetContainer.backupRepository.restoreFromBackupArchive(truncated, "trunc.kastar", "SandiKuat#2026", null).isFailure)
        assertEquals(99_000L, (targetContainer.getDashboardSummary() as DomainResult.Success).data.totalOrganizationBalance)

        // 3. Kata sandi benar -> staging DB valid -> atomic swap berhasil -> saldo menjadi 575.000 + lampiran utuh!
        val restoredPreview = (targetContainer.backupRepository.restoreFromBackupArchive(
            createdPkg.archiveBytes,
            createdPkg.suggestedFileName,
            "SandiKuat#2026",
            null
        ) as DomainResult.Success).data
        assertEquals("KTENC02", restoredPreview.encryptionVersion)
        assertEquals(575_000L, (targetContainer.getDashboardSummary() as DomainResult.Success).data.totalOrganizationBalance)
        val restoredAttachments = targetContainer.transactionRepository.getAttachmentsForOwner(AttachmentOwnerType.TRANSACTION, tx.id)
        assertEquals(1, restoredAttachments.size)
        assertNotNull(targetContainer.attachmentStorage.readAttachment(restoredAttachments.first().relativePath))

        // 4. Uji kompatibilitas paket terenkripsi legacy KTENC01
        val plainZip = EncryptedBackupCodec.decrypt(createdPkg.archiveBytes, "SandiKuat#2026")!!
        val legacyV1Bytes = EncryptedBackupCodec.encryptLegacyV1ForTesting(
            plainZipBytes = plainZip,
            password = "PasswordLama",
            salt = ByteArray(16) { 7 },
            nonce = ByteArray(12) { 9 }
        )
        val legacyInspect = targetContainer.backupRepository.inspectBackupArchive(legacyV1Bytes, "PasswordLama")
        assertTrue(legacyInspect.isSuccess)
        assertEquals("KTENC01", (legacyInspect as DomainResult.Success).data.encryptionVersion)
    }

    @Test
    fun schemaV1ToV3MigrationAndMultiRoleConsolidationTest() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        driver.execute(null, "PRAGMA foreign_keys = ON;", 0)

        // Buat struktur tabel baseline Schema v1 (sebelum kolom v3 ada)
        val v1Statements = listOf(
            """CREATE TABLE organization (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, region TEXT, address TEXT, chair_name TEXT, treasurer_name TEXT, term_start TEXT, term_end TEXT, currency_code TEXT NOT NULL DEFAULT 'IDR', created_at TEXT NOT NULL, updated_at TEXT NOT NULL);""",
            """CREATE TABLE local_users (id TEXT NOT NULL PRIMARY KEY, display_name TEXT NOT NULL, role TEXT NOT NULL, credential_hash TEXT NOT NULL, credential_salt TEXT NOT NULL, is_active INTEGER NOT NULL DEFAULT 1, created_at TEXT NOT NULL, last_login_at TEXT);""",
            """CREATE TABLE app_settings (key TEXT NOT NULL PRIMARY KEY, value TEXT NOT NULL, updated_at TEXT NOT NULL);""",
            """CREATE TABLE backup_history (id TEXT NOT NULL PRIMARY KEY, file_name TEXT NOT NULL, backup_format_version INTEGER NOT NULL, schema_version INTEGER NOT NULL, created_at TEXT NOT NULL, status TEXT NOT NULL, file_size INTEGER, checksum TEXT);""",
            """CREATE TABLE members (id TEXT NOT NULL PRIMARY KEY, member_number TEXT, full_name TEXT NOT NULL, phone TEXT, address TEXT, joined_on TEXT, status TEXT NOT NULL DEFAULT 'ACTIVE', notes TEXT, created_at TEXT NOT NULL, updated_at TEXT NOT NULL, archived_at TEXT);""",
            """CREATE TABLE cash_accounts (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, type TEXT NOT NULL, is_active INTEGER NOT NULL DEFAULT 1, created_at TEXT NOT NULL, updated_at TEXT NOT NULL, archived_at TEXT);""",
            """CREATE TABLE categories (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, direction TEXT NOT NULL, is_system INTEGER NOT NULL DEFAULT 0, is_active INTEGER NOT NULL DEFAULT 1, sort_order INTEGER NOT NULL DEFAULT 0, created_at TEXT NOT NULL, updated_at TEXT NOT NULL);""",
            """CREATE TABLE activities (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, description TEXT, location TEXT, start_date TEXT, end_date TEXT, status TEXT NOT NULL DEFAULT 'PLANNED', person_in_charge TEXT, created_at TEXT NOT NULL, updated_at TEXT NOT NULL);""",
            """CREATE TABLE activity_budget_items (id TEXT NOT NULL PRIMARY KEY, activity_id TEXT NOT NULL REFERENCES activities(id), name TEXT NOT NULL, planned_amount INTEGER NOT NULL, category_id TEXT REFERENCES categories(id), notes TEXT);""",
            """CREATE TABLE transactions (id TEXT NOT NULL PRIMARY KEY, code TEXT NOT NULL UNIQUE, type TEXT NOT NULL, status TEXT NOT NULL, category_id TEXT REFERENCES categories(id), activity_id TEXT REFERENCES activities(id), transaction_date TEXT NOT NULL, amount INTEGER NOT NULL, counterparty TEXT, description TEXT NOT NULL, notes TEXT, created_by TEXT REFERENCES local_users(id), created_at TEXT NOT NULL, updated_at TEXT NOT NULL, posted_at TEXT, voided_at TEXT, voided_by TEXT REFERENCES local_users(id), void_reason TEXT);""",
            """CREATE TABLE ledger_entries (id TEXT NOT NULL PRIMARY KEY, transaction_id TEXT NOT NULL REFERENCES transactions(id), account_id TEXT NOT NULL REFERENCES cash_accounts(id), direction TEXT NOT NULL, amount INTEGER NOT NULL, created_at TEXT NOT NULL);""",
            """CREATE TABLE dues_types (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, default_amount INTEGER NOT NULL, frequency TEXT NOT NULL, due_day INTEGER, is_active INTEGER NOT NULL DEFAULT 1, created_at TEXT NOT NULL, updated_at TEXT NOT NULL);""",
            """CREATE TABLE dues_bills (id TEXT NOT NULL PRIMARY KEY, member_id TEXT NOT NULL REFERENCES members(id), dues_type_id TEXT NOT NULL REFERENCES dues_types(id), period_key TEXT NOT NULL, amount_due INTEGER NOT NULL, due_date TEXT, status_override TEXT, waive_reason TEXT, waived_by TEXT REFERENCES local_users(id), waived_at TEXT, created_at TEXT NOT NULL, created_by TEXT REFERENCES local_users(id), UNIQUE(member_id, dues_type_id, period_key));""",
            """CREATE TABLE dues_payments (id TEXT NOT NULL PRIMARY KEY, bill_id TEXT NOT NULL REFERENCES dues_bills(id), transaction_id TEXT NOT NULL UNIQUE REFERENCES transactions(id), amount_paid INTEGER NOT NULL, paid_at TEXT NOT NULL, created_at TEXT NOT NULL);""",
            """CREATE TABLE attachments (id TEXT NOT NULL PRIMARY KEY, owner_type TEXT NOT NULL, owner_id TEXT NOT NULL, file_name TEXT NOT NULL, relative_path TEXT NOT NULL UNIQUE, mime_type TEXT NOT NULL, size_bytes INTEGER NOT NULL, sha256 TEXT NOT NULL, created_at TEXT NOT NULL);""",
            """CREATE TABLE audit_logs (id TEXT NOT NULL PRIMARY KEY, actor_user_id TEXT REFERENCES local_users(id), action TEXT NOT NULL, entity_type TEXT NOT NULL, entity_id TEXT NOT NULL, before_json TEXT, after_json TEXT, reason TEXT, created_at TEXT NOT NULL);"""
        )
        v1Statements.forEach { driver.execute(null, it, 0) }

        // Masukkan data multi-role lama (Bendahara + Ketua) beserta histori audit
        driver.execute(null, "INSERT INTO organization(id, name, currency_code, created_at, updated_at) VALUES ('org-1', 'KT Lama', 'IDR', '2026-01-01T00:00:00Z', '2026-01-01T00:00:00Z');", 0)
        driver.execute(null, "INSERT INTO local_users(id, display_name, role, credential_hash, credential_salt, is_active, created_at) VALUES ('u-treas', 'Sari Bendahara', 'TREASURER', 'NO_PIN', '00', 1, '2026-01-01T00:00:00Z');", 0)
        driver.execute(null, "INSERT INTO local_users(id, display_name, role, credential_hash, credential_salt, is_active, created_at) VALUES ('u-chair', 'Bambang Ketua', 'CHAIR', 'NO_PIN', '00', 1, '2026-01-01T00:00:00Z');", 0)
        driver.execute(null, "INSERT INTO audit_logs(id, actor_user_id, action, entity_type, entity_id, created_at) VALUES ('al-1', 'u-chair', 'VIEW_REPORT', 'REPORT', 'r-1', '2026-01-02T00:00:00Z');", 0)

        // Jalankan migrasi SQLDelight v1 -> v3!
        BendaharaDatabase.Schema.migrate(driver, 1, BendaharaDatabase.Schema.version)

        val provider = object : SqlDriverProvider {
            override val platformName: String = "Migration-Test"
            override fun createPersistentDriver(): SqlDriver = driver
            override fun createInMemoryStagingDriver(): SqlDriver = JdbcTestDriverProvider().createInMemoryStagingDriver()
        }
        val migratedContainer = KasTarContainer(provider, InMemoryAttachmentStorage(), FakeTimeAndIdProvider())

        // Konsolidasi operator tunggal: memilih u-treas otomatis, menonaktifkan u-chair TANPA menghapus baris u-chair!
        val migratedOp = (migratedContainer.organizationRepository.migrateToSingleOperator(null) as DomainResult.Success).data
        assertEquals("u-treas", migratedOp.id)
        val allPreservedUsers = migratedContainer.organizationRepository.getAllUsers()
        assertEquals(2, allPreservedUsers.size, "Record local_users lama wajib dipertahankan demi FK audit_logs")
        assertFalse(allPreservedUsers.first { it.id == "u-chair" }.isActive)
    }
}
