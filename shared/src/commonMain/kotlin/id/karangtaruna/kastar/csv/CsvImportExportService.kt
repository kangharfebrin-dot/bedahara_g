package id.karangtaruna.kastar.csv

import id.karangtaruna.kastar.data.repository.auditJson
import id.karangtaruna.kastar.database.BendaharaDatabase
import id.karangtaruna.kastar.domain.financial.BalanceCalculator
import id.karangtaruna.kastar.domain.financial.BillStatusCalculator
import id.karangtaruna.kastar.domain.financial.MoneyFormatter
import id.karangtaruna.kastar.domain.financial.SafeMoneyMath
import id.karangtaruna.kastar.domain.model.*
import id.karangtaruna.kastar.domain.repository.*
import id.karangtaruna.kastar.domain.validation.AppPermission
import id.karangtaruna.kastar.domain.validation.DateAndInputValidator
import id.karangtaruna.kastar.domain.validation.PermissionPolicy
import id.karangtaruna.kastar.security.CryptoPrimitives

/**
 * Layanan Impor & Ekspor CSV Terkontrol (Tahap 4 #1..#8):
 * - Mematuhi kontrak template CSV dengan header eksplisit.
 * - Menolak kolom saldo akhir / saldo berjalan sebagai sumber kebenaran.
 * - Transaksi CSV standar hanya mengizinkan INCOME, EXPENSE, TRANSFER dan wajib > cut_off_date.
 * - Histori sebelum/pada cut_off_date hanya melalui HISTORICAL_CUTOFF apabila tidak tumpang tindih dengan OPENING_BALANCE.
 * - Pembayaran CSV wajib cocok ke tagihan (invoice) yang sudah ada; tidak pernah auto-create invoice dari nominal payment.
 * - Batch keuangan (TRANSACTIONS, HISTORICAL_CUTOFF, DUES_PAYMENTS) bersifat ALL-OR-NOTHING atomik.
 */
class CsvImportExportService(
    private val db: BendaharaDatabase,
    private val organizationRepository: OrganizationRepository,
    private val masterDataRepository: MasterDataRepository,
    private val transactionRepository: TransactionRepository,
    private val duesRepository: DuesRepository,
    private val operationalRepository: OperationalRepository,
    private val timeAndIdProvider: TimeAndIdProvider
) {

    companion object {
        const val MAX_CSV_BYTES = 5 * 1024 * 1024 // 5 MB

        private val FORBIDDEN_BALANCE_HEADERS = setOf(
            "running_balance",
            "closing_balance",
            "saldo_berjalan",
            "saldo_akhir",
            "current_balance",
            "balance"
        )

        fun requiredHeaders(type: CsvImportType): List<String> = when (type) {
            CsvImportType.MEMBERS -> listOf("member_number", "full_name", "phone", "address", "joined_on", "status")
            CsvImportType.CASH_ACCOUNTS -> listOf("name", "type", "is_active")
            CsvImportType.CATEGORIES -> listOf("name", "direction", "sort_order")
            CsvImportType.DUES_TYPES -> listOf("name", "default_amount", "frequency", "due_day")
            CsvImportType.TRANSACTIONS, CsvImportType.HISTORICAL_CUTOFF -> listOf(
                "external_id",
                "transaction_date",
                "type",
                "amount",
                "primary_account",
                "secondary_account",
                "category",
                "description",
                "counterparty",
                "notes"
            )
            CsvImportType.DUES_PAYMENTS -> listOf(
                "external_id",
                "member_identifier",
                "dues_type",
                "period_key",
                "payment_date",
                "amount_paid",
                "receiving_account",
                "notes"
            )
        }
    }

    fun generateTemplateCsv(type: CsvImportType): ByteArray {
        val headers = requiredHeaders(type)
        val sampleRows: List<List<String>> = when (type) {
            CsvImportType.MEMBERS -> listOf(
                listOf("KT-001", "Budi Santoso", "081234567890", "RT 02 / RW 05", "2026-01-10", "ACTIVE"),
                listOf("KT-002", "Siti Rahma", "081298765432", "RT 03 / RW 05", "2026-02-01", "ACTIVE")
            )
            CsvImportType.CASH_ACCOUNTS -> listOf(
                listOf("Kas Tunai Sekretariat", "CASH", "1"),
                listOf("Bank BRI Karang Taruna", "BANK", "1")
            )
            CsvImportType.CATEGORIES -> listOf(
                listOf("Sponsor Turnamen", "INCOME", "5"),
                listOf("Sewa Tenda & Sound", "EXPENSE", "5")
            )
            CsvImportType.DUES_TYPES -> listOf(
                listOf("Iuran Wajib Bulanan", "10000", "MONTHLY", "10")
            )
            CsvImportType.TRANSACTIONS -> listOf(
                listOf("TRX-EXT-001", "2026-12-06", "INCOME", "250000", "Kas Tunai Bendahara", "", "Donasi & Sponsor", "Donasi warga RW 05", "Pak Ketua RW", ""),
                listOf("TRX-EXT-002", "2026-12-06", "EXPENSE", "75000", "Kas Tunai Bendahara", "", "Konsumsi Rapat & Kegiatan", "Snack rapat pengurus", "Toko Kue Sari", "")
            )
            CsvImportType.HISTORICAL_CUTOFF -> listOf(
                listOf("HIST-001", "2026-11-15", "INCOME", "500000", "Kas Tunai Bendahara", "", "Donasi & Sponsor", "Histori kas sebelum cut-off", "", "")
            )
            CsvImportType.DUES_PAYMENTS -> listOf(
                listOf("PAY-EXT-001", "KT-001", "Iuran Kas Bulanan", "2026-12", "2026-12-06", "10000", "Kas Tunai Bendahara", "Lunas tunai")
            )
        }
        return CsvCodec.encodeFormulaSafe(headers, sampleRows)
    }

    fun exportMembersCsv(): ByteArray {
        val headers = requiredHeaders(CsvImportType.MEMBERS)
        val rows = masterDataRepository.getAllMembers().map { m ->
            // Minimalkan PII sensitif berlebihan bila kosong; ekspor tabel anggota terstruktur
            listOf(
                m.memberNumber.orEmpty(),
                m.fullName,
                m.phone.orEmpty(),
                m.address.orEmpty(),
                m.joinedOn.orEmpty(),
                m.status.dbValue
            )
        }
        return CsvCodec.encodeFormulaSafe(headers, rows)
    }

    fun exportTransactionsCsv(): ByteArray {
        val headers = listOf(
            "code",
            "transaction_date",
            "type",
            "purpose",
            "status",
            "amount",
            "primary_account",
            "secondary_account",
            "category",
            "description",
            "counterparty",
            "notes"
        )
        val accounts = masterDataRepository.getAllCashAccounts(activeOnly = false).associateBy { it.id }
        val categories = masterDataRepository.getAllCategories(activeOnly = false).associateBy { it.id }
        val rows = transactionRepository.getAllTransactions().map { tx ->
            val entries = transactionRepository.getLedgerEntriesForTransaction(tx.id)
            val primaryAcc = if (tx.type == TransactionType.TRANSFER) {
                entries.firstOrNull { it.direction == LedgerDirection.OUT }?.let { accounts[it.accountId]?.name }.orEmpty()
            } else {
                entries.firstOrNull()?.let { accounts[it.accountId]?.name }.orEmpty()
            }
            val secondaryAcc = if (tx.type == TransactionType.TRANSFER) {
                entries.firstOrNull { it.direction == LedgerDirection.IN }?.let { accounts[it.accountId]?.name }.orEmpty()
            } else ""
            listOf(
                tx.code,
                tx.transactionDate,
                tx.type.dbValue,
                tx.purpose.dbValue,
                tx.status.dbValue,
                tx.amount.toString(),
                primaryAcc,
                secondaryAcc,
                tx.categoryId?.let { categories[it]?.name }.orEmpty(),
                tx.description,
                tx.counterparty.orEmpty(),
                tx.notes.orEmpty()
            )
        }
        return CsvCodec.encodeFormulaSafe(headers, rows, numericColumnIndices = setOf(5))
    }

    fun previewImport(
        importType: CsvImportType,
        fileName: String,
        rawBytes: ByteArray
    ): DomainResult<CsvImportPreview> {
        return evaluateCsv(importType, fileName, rawBytes).map { it.preview }
    }

    fun commitImport(
        importType: CsvImportType,
        fileName: String,
        rawBytes: ByteArray
    ): DomainResult<CsvImportCommitResult> {
        val actorCheck = PermissionPolicy.requireOperatorPermission(
            actor = organizationRepository.getActiveOperator(),
            permission = AppPermission.IMPORT_EXPORT_DATA,
            policy = organizationRepository.getPolicy()
        )
        val actor = when (actorCheck) {
            is DomainResult.Success -> actorCheck.data
            is DomainResult.Failure -> return actorCheck
        }

        val evalResult = evaluateCsv(importType, fileName, rawBytes)
        val plan = when (evalResult) {
            is DomainResult.Success -> evalResult.data
            is DomainResult.Failure -> return evalResult
        }

        if (!plan.preview.canCommit) {
            // Catat batch ditolak di audit/import_batches tanpa menyentuh data buku kas
            val nowUtc = timeAndIdProvider.nowUtcIso()
            val batchId = timeAndIdProvider.newUuid()
            db.transaction {
                db.periodsAndImportsQueries.insertImportBatch(
                    id = batchId,
                    import_type = importType.dbValue,
                    file_name = fileName,
                    file_sha256 = plan.preview.fileSha256,
                    total_rows = plan.preview.totalRows.toLong(),
                    valid_rows = plan.preview.validRows.toLong(),
                    invalid_rows = plan.preview.invalidRows.toLong(),
                    duplicate_rows = plan.preview.duplicateRows.toLong(),
                    committed_rows = 0L,
                    status = "REJECTED",
                    actor_user_id = actor.id,
                    created_at = nowUtc
                )
            }
            return DomainResult.Failure(
                DomainError.CsvImportRejected(
                    message = plan.preview.blockingReason ?: "Berkas CSV tidak memenuhi syarat impor.",
                    invalidCount = plan.preview.invalidRows + plan.preview.cutoffRejectedRows
                )
            )
        }

        return try {
            val nowUtc = timeAndIdProvider.nowUtcIso()
            val batchId = timeAndIdProvider.newUuid()

            db.transactionWithResult {
                var committed = 0
                var duplicateSkipped = 0

                for (op in plan.operations) {
                    when (op) {
                        is StagedCsvOperation.SkipDuplicate -> {
                            duplicateSkipped++
                            db.periodsAndImportsQueries.insertImportRowResult(
                                id = timeAndIdProvider.newUuid(),
                                batch_id = batchId,
                                row_number = op.rowNumber.toLong(),
                                status = "DUPLICATE_SKIPPED",
                                entity_id = null,
                                message = op.reason
                            )
                        }
                        is StagedCsvOperation.InsertMember -> {
                            db.masterDataQueries.insertMember(
                                id = op.member.id,
                                member_number = op.member.memberNumber,
                                full_name = op.member.fullName,
                                phone = op.member.phone,
                                address = op.member.address,
                                joined_on = op.member.joinedOn,
                                status = op.member.status.dbValue,
                                notes = op.member.notes,
                                created_at = nowUtc,
                                updated_at = nowUtc,
                                archived_at = op.member.archivedAt
                            )
                            committed++
                        }
                        is StagedCsvOperation.InsertCashAccount -> {
                            db.masterDataQueries.insertCashAccount(
                                id = op.account.id,
                                name = op.account.name,
                                type = op.account.type.dbValue,
                                is_active = if (op.account.isActive) 1L else 0L,
                                created_at = nowUtc,
                                updated_at = nowUtc,
                                archived_at = op.account.archivedAt
                            )
                            committed++
                        }
                        is StagedCsvOperation.InsertCategory -> {
                            db.masterDataQueries.insertCategory(
                                id = op.category.id,
                                name = op.category.name,
                                direction = op.category.direction.dbValue,
                                is_system = 0L,
                                is_active = 1L,
                                sort_order = op.category.sortOrder.toLong(),
                                created_at = nowUtc,
                                updated_at = nowUtc
                            )
                            committed++
                        }
                        is StagedCsvOperation.InsertDuesType -> {
                            db.duesAttachmentsAuditQueries.insertDuesType(
                                id = op.duesType.id,
                                name = op.duesType.name,
                                default_amount = op.duesType.defaultAmount,
                                frequency = op.duesType.frequency.dbValue,
                                due_day = op.duesType.dueDay?.toLong(),
                                is_active = 1L,
                                created_at = nowUtc,
                                updated_at = nowUtc
                            )
                            committed++
                        }
                        is StagedCsvOperation.InsertTransaction -> {
                            val code = transactionRepository.generateNextTransactionCode(op.tx.type, op.tx.transactionDate)
                            db.transactionsAndActivitiesQueries.insertTransaction(
                                id = op.tx.id,
                                code = code,
                                type = op.tx.type.dbValue,
                                purpose = op.tx.purpose.dbValue,
                                status = TransactionStatus.POSTED.dbValue,
                                category_id = op.tx.categoryId,
                                activity_id = null,
                                transaction_date = op.tx.transactionDate,
                                amount = op.tx.amount,
                                counterparty = op.tx.counterparty,
                                description = op.tx.description,
                                notes = op.tx.notes,
                                idempotency_key = op.tx.idempotencyKey,
                                replaces_transaction_id = null,
                                cash_count_id = null,
                                created_by = actor.id,
                                created_at = nowUtc,
                                updated_at = nowUtc,
                                posted_at = nowUtc,
                                voided_at = null,
                                voided_by = null,
                                void_reason = null
                            )
                            for (le in op.entries) {
                                db.transactionsAndActivitiesQueries.insertLedgerEntry(
                                    id = le.id,
                                    transaction_id = op.tx.id,
                                    account_id = le.accountId,
                                    direction = le.direction.dbValue,
                                    amount = le.amount,
                                    created_at = nowUtc
                                )
                            }
                            committed++
                        }
                        is StagedCsvOperation.InsertDuesPayment -> {
                            // Verifikasi ulang sisa tagihan di dalam transaksi DB!
                            val postedPaid = db.duesAttachmentsAuditQueries.selectPostedPaymentTotalForBill(op.bill.id).executeAsOne()
                            val calc = BillStatusCalculator.calculate(op.bill, postedPaid)
                            if (calc.status == BillStatus.WAIVED || op.amountPaid > calc.remainingAmount) {
                                rollback(
                                    DomainResult.Failure(
                                        DomainError.CsvImportRejected(
                                            "Baris ${op.rowNumber}: Pembayaran melebihi sisa tagihan saat commit atomik. Seluruh batch dibatalkan."
                                        )
                                    )
                                )
                            }
                            val duesCat = duesRepository.ensureSystemDuesCategory(nowUtc)
                            val txId = timeAndIdProvider.newUuid()
                            val txCode = transactionRepository.generateNextTransactionCode(TransactionType.INCOME, op.paymentDate)
                            db.transactionsAndActivitiesQueries.insertTransaction(
                                id = txId,
                                code = txCode,
                                type = TransactionType.INCOME.dbValue,
                                purpose = TransactionPurpose.DUES_PAYMENT.dbValue,
                                status = TransactionStatus.POSTED.dbValue,
                                category_id = duesCat.id,
                                activity_id = null,
                                transaction_date = op.paymentDate,
                                amount = op.amountPaid,
                                counterparty = op.memberName,
                                description = "Impor Iuran ${op.duesTypeName} (${op.bill.periodKey}) - ${op.memberName}",
                                notes = op.notes,
                                idempotency_key = op.idempotencyKey?.let { "tx-$it" },
                                replaces_transaction_id = null,
                                cash_count_id = null,
                                created_by = actor.id,
                                created_at = nowUtc,
                                updated_at = nowUtc,
                                posted_at = nowUtc,
                                voided_at = null,
                                voided_by = null,
                                void_reason = null
                            )
                            db.transactionsAndActivitiesQueries.insertLedgerEntry(
                                id = timeAndIdProvider.newUuid(),
                                transaction_id = txId,
                                account_id = op.accountId,
                                direction = LedgerDirection.IN.dbValue,
                                amount = op.amountPaid,
                                created_at = nowUtc
                            )
                            db.duesAttachmentsAuditQueries.insertDuesPayment(
                                id = timeAndIdProvider.newUuid(),
                                bill_id = op.bill.id,
                                transaction_id = txId,
                                amount_paid = op.amountPaid,
                                paid_at = op.paymentDate,
                                idempotency_key = op.idempotencyKey,
                                created_at = nowUtc
                            )
                            committed++
                        }
                    }
                }

                db.periodsAndImportsQueries.insertImportBatch(
                    id = batchId,
                    import_type = importType.dbValue,
                    file_name = fileName,
                    file_sha256 = plan.preview.fileSha256,
                    total_rows = plan.preview.totalRows.toLong(),
                    valid_rows = plan.preview.validRows.toLong(),
                    invalid_rows = plan.preview.invalidRows.toLong(),
                    duplicate_rows = plan.preview.duplicateRows.toLong(),
                    committed_rows = committed.toLong(),
                    status = "COMMITTED",
                    actor_user_id = actor.id,
                    created_at = nowUtc
                )

                for (op in plan.operations) {
                    if (op !is StagedCsvOperation.SkipDuplicate) {
                        db.periodsAndImportsQueries.insertImportRowResult(
                            id = timeAndIdProvider.newUuid(),
                            batch_id = batchId,
                            row_number = op.rowNumber.toLong(),
                            status = "IMPORTED",
                            entity_id = op.entityId,
                            message = null
                        )
                    }
                }

                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = actor.id,
                    action = "IMPORT_CSV_${importType.dbValue}",
                    entity_type = "IMPORT_BATCH",
                    entity_id = batchId,
                    before_json = null,
                    after_json = auditJson(
                        "fileName" to fileName,
                        "committed" to committed,
                        "duplicateSkipped" to duplicateSkipped
                    ),
                    reason = null,
                    created_at = nowUtc
                )

                DomainResult.Success(
                    CsvImportCommitResult(
                        batchId = batchId,
                        importType = importType,
                        committedCount = committed,
                        duplicateSkippedCount = duplicateSkipped
                    )
                )
            }
        } catch (e: Exception) {
            DomainResult.Failure(
                DomainError.CsvImportRejected("Impor dibatalkan secara all-or-nothing karena kegagalan atomik: ${e.message}")
            )
        }
    }

    private fun evaluateCsv(
        importType: CsvImportType,
        fileName: String,
        rawBytes: ByteArray
    ): DomainResult<EvaluatedCsvPlan> {
        if (rawBytes.isEmpty()) {
            return DomainResult.Failure(DomainError.CsvImportRejected("Berkas CSV kosong."))
        }
        if (rawBytes.size > MAX_CSV_BYTES) {
            return DomainResult.Failure(DomainError.CsvImportRejected("Ukuran berkas CSV melebihi batas maksimal 5 MB."))
        }

        val decoded = try {
            rawBytes.decodeToString(throwOnInvalidSequence = true)
        } catch (_: Exception) {
            return DomainResult.Failure(DomainError.CsvImportRejected("Encoding berkas bukan UTF-8 yang valid."))
        }

        val parsed = try {
            CsvCodec.parse(decoded)
        } catch (e: CsvParseException) {
            return DomainResult.Failure(DomainError.CsvImportRejected("Format CSV rusak: ${e.message}"))
        }

        if (parsed.size < 2) {
            return DomainResult.Failure(DomainError.CsvImportRejected("CSV harus memiliki baris header dan minimal 1 baris data."))
        }

        val headerRow = parsed.first().map { it.trim().lowercase() }
        val forbiddenCol = headerRow.firstOrNull { it in FORBIDDEN_BALANCE_HEADERS }
        if (forbiddenCol != null) {
            return DomainResult.Failure(
                DomainError.CsvImportRejected(
                    "Kolom '$forbiddenCol' ditolak: dilarang mengimpor saldo akhir atau saldo berjalan sebagai sumber kebenaran."
                )
            )
        }

        val expectedHeaders = requiredHeaders(importType)
        val missingHeaders = expectedHeaders.filter { it !in headerRow }
        if (missingHeaders.isNotEmpty()) {
            return DomainResult.Failure(
                DomainError.CsvImportRejected("Kolom wajib tidak ditemukan pada CSV: ${missingHeaders.joinToString(", ")}.")
            )
        }

        val colIndex = headerRow.withIndex().associate { it.value to it.index }
        fun cell(row: List<String>, col: String): String =
            colIndex[col]?.let { idx -> row.getOrNull(idx)?.trim().orEmpty() }.orEmpty()

        val sha256 = CryptoPrimitives.sha256Hex(rawBytes)
        val nowUtc = timeAndIdProvider.nowUtcIso()
        val org = organizationRepository.getOrganization()
        val policy = organizationRepository.getPolicy()

        // Guard khusus HISTORICAL_CUTOFF: tolak bila sudah ada OPENING_BALANCE aktif agar tidak double-count!
        if (importType == CsvImportType.HISTORICAL_CUTOFF) {
            val hasOpeningBalance = transactionRepository.getAllTransactions()
                .any { it.type == TransactionType.OPENING_BALANCE && it.status == TransactionStatus.POSTED }
            if (hasOpeningBalance) {
                return DomainResult.Failure(
                    DomainError.CsvImportRejected(
                        "Impor histori sebelum cut-off ditolak karena sudah ada transaksi Saldo Awal Cut-off tercatat. Dilarang menggabungkan saldo awal dan histori yang sama agar kas tidak terhitung ganda."
                    )
                )
            }
        }

        val previewItems = mutableListOf<CsvRowPreviewItem>()
        val operations = mutableListOf<StagedCsvOperation>()
        var validCount = 0
        var invalidCount = 0
        var duplicateCount = 0
        var cutoffCount = 0

        val dataRows = parsed.drop(1)

        when (importType) {
            CsvImportType.MEMBERS -> {
                val existingNumbers = masterDataRepository.getAllMembers().mapNotNull { it.memberNumber?.lowercase() }.toMutableSet()
                val seenInBatch = mutableSetOf<String>()
                dataRows.forEachIndexed { idx, row ->
                    val rowNum = idx + 2
                    val num = cell(row, "member_number").ifEmpty { null }
                    val name = cell(row, "full_name")
                    val phone = cell(row, "phone").ifEmpty { null }
                    val address = cell(row, "address").ifEmpty { null }
                    val joined = cell(row, "joined_on").ifEmpty { null }
                    val statusRaw = cell(row, "status").ifEmpty { "ACTIVE" }.uppercase()

                    when {
                        name.isBlank() -> {
                            invalidCount++
                            previewItems += CsvRowPreviewItem(rowNum, "INVALID", name, "Nama anggota wajib diisi.")
                        }
                        statusRaw !in setOf("ACTIVE", "INACTIVE") -> {
                            invalidCount++
                            previewItems += CsvRowPreviewItem(rowNum, "INVALID", name, "Status harus ACTIVE atau INACTIVE.")
                        }
                        joined != null && !DateAndInputValidator.isValidIsoDate(joined) -> {
                            invalidCount++
                            previewItems += CsvRowPreviewItem(rowNum, "INVALID", name, "joined_on harus YYYY-MM-DD.")
                        }
                        num != null && (num.lowercase() in existingNumbers || !seenInBatch.add(num.lowercase())) -> {
                            duplicateCount++
                            previewItems += CsvRowPreviewItem(rowNum, "DUPLICATE", "$num - $name", "Nomor anggota sudah terdaftar (dilewati).")
                            operations += StagedCsvOperation.SkipDuplicate(rowNum, "Duplikat nomor anggota $num")
                        }
                        else -> {
                            val member = Member(
                                id = timeAndIdProvider.newUuid(),
                                memberNumber = num,
                                fullName = name,
                                phone = phone,
                                address = address,
                                joinedOn = joined,
                                status = MemberStatus.fromDb(statusRaw),
                                createdAt = nowUtc,
                                updatedAt = nowUtc
                            )
                            validCount++
                            previewItems += CsvRowPreviewItem(rowNum, "VALID", "${num ?: "-"} - $name")
                            operations += StagedCsvOperation.InsertMember(rowNum, member)
                        }
                    }
                }
            }

            CsvImportType.CASH_ACCOUNTS -> {
                val existingNames = masterDataRepository.getAllCashAccounts(activeOnly = false).map { it.name.lowercase() }.toMutableSet()
                dataRows.forEachIndexed { idx, row ->
                    val rowNum = idx + 2
                    val name = cell(row, "name")
                    val typeRaw = cell(row, "type").uppercase()
                    val activeRaw = cell(row, "is_active").ifEmpty { "1" }
                    when {
                        name.isBlank() -> {
                            invalidCount++
                            previewItems += CsvRowPreviewItem(rowNum, "INVALID", "-", "Nama akun wajib diisi.")
                        }
                        typeRaw !in setOf("CASH", "BANK", "EWALLET", "OTHER") -> {
                            invalidCount++
                            previewItems += CsvRowPreviewItem(rowNum, "INVALID", name, "Tipe akun harus CASH, BANK, EWALLET, atau OTHER.")
                        }
                        name.lowercase() in existingNames -> {
                            duplicateCount++
                            previewItems += CsvRowPreviewItem(rowNum, "DUPLICATE", name, "Nama akun sudah ada.")
                            operations += StagedCsvOperation.SkipDuplicate(rowNum, "Duplikat akun $name")
                        }
                        else -> {
                            existingNames += name.lowercase()
                            val isActive = activeRaw in setOf("1", "true", "TRUE", "ACTIVE")
                            val acc = CashAccount(timeAndIdProvider.newUuid(), name, AccountType.fromDb(typeRaw), isActive, nowUtc, nowUtc)
                            validCount++
                            previewItems += CsvRowPreviewItem(rowNum, "VALID", "$name ($typeRaw)")
                            operations += StagedCsvOperation.InsertCashAccount(rowNum, acc)
                        }
                    }
                }
            }

            CsvImportType.CATEGORIES -> {
                val existing = masterDataRepository.getAllCategories(activeOnly = false)
                    .map { "${it.direction.dbValue}:${it.name.lowercase()}" }.toMutableSet()
                dataRows.forEachIndexed { idx, row ->
                    val rowNum = idx + 2
                    val name = cell(row, "name")
                    val dirRaw = cell(row, "direction").uppercase()
                    val order = cell(row, "sort_order").toIntOrNull() ?: 10
                    val key = "$dirRaw:${name.lowercase()}"
                    when {
                        name.isBlank() -> {
                            invalidCount++
                            previewItems += CsvRowPreviewItem(rowNum, "INVALID", "-", "Nama kategori wajib diisi.")
                        }
                        dirRaw !in setOf("INCOME", "EXPENSE") -> {
                            invalidCount++
                            previewItems += CsvRowPreviewItem(rowNum, "INVALID", name, "direction harus INCOME atau EXPENSE.")
                        }
                        key in existing -> {
                            duplicateCount++
                            previewItems += CsvRowPreviewItem(rowNum, "DUPLICATE", name, "Kategori sudah ada.")
                            operations += StagedCsvOperation.SkipDuplicate(rowNum, "Duplikat kategori $name")
                        }
                        else -> {
                            existing += key
                            val cat = Category(timeAndIdProvider.newUuid(), name, CategoryDirection.fromDb(dirRaw), false, true, order, nowUtc, nowUtc)
                            validCount++
                            previewItems += CsvRowPreviewItem(rowNum, "VALID", "$name ($dirRaw)")
                            operations += StagedCsvOperation.InsertCategory(rowNum, cat)
                        }
                    }
                }
            }

            CsvImportType.DUES_TYPES -> {
                val existing = duesRepository.getAllDuesTypes(activeOnly = false).map { it.name.lowercase() }.toMutableSet()
                dataRows.forEachIndexed { idx, row ->
                    val rowNum = idx + 2
                    val name = cell(row, "name")
                    val amountResult = MoneyFormatter.parseRupiah(cell(row, "default_amount"))
                    val freqRaw = cell(row, "frequency").ifEmpty { "MONTHLY" }.uppercase()
                    val dueDayRaw = cell(row, "due_day").ifEmpty { null }?.toIntOrNull()
                    when {
                        name.isBlank() -> {
                            invalidCount++
                            previewItems += CsvRowPreviewItem(rowNum, "INVALID", "-", "Nama jenis iuran wajib diisi.")
                        }
                        amountResult is DomainResult.Failure -> {
                            invalidCount++
                            previewItems += CsvRowPreviewItem(rowNum, "INVALID", name, amountResult.error.message)
                        }
                        freqRaw !in setOf("WEEKLY", "MONTHLY", "QUARTERLY", "YEARLY", "CUSTOM") -> {
                            invalidCount++
                            previewItems += CsvRowPreviewItem(rowNum, "INVALID", name, "Frekuensi tidak valid.")
                        }
                        dueDayRaw != null && dueDayRaw !in 1..31 -> {
                            invalidCount++
                            previewItems += CsvRowPreviewItem(rowNum, "INVALID", name, "due_day harus 1..31.")
                        }
                        name.lowercase() in existing -> {
                            duplicateCount++
                            previewItems += CsvRowPreviewItem(rowNum, "DUPLICATE", name, "Jenis iuran sudah ada.")
                            operations += StagedCsvOperation.SkipDuplicate(rowNum, "Duplikat jenis iuran $name")
                        }
                        else -> {
                            existing += name.lowercase()
                            val amt = (amountResult as DomainResult.Success).data
                            val dt = DuesType(timeAndIdProvider.newUuid(), name, amt, DuesFrequency.fromDb(freqRaw), dueDayRaw, true, nowUtc, nowUtc)
                            validCount++
                            previewItems += CsvRowPreviewItem(rowNum, "VALID", "$name (${MoneyFormatter.formatRupiah(amt)})")
                            operations += StagedCsvOperation.InsertDuesType(rowNum, dt)
                        }
                    }
                }
            }

            CsvImportType.TRANSACTIONS, CsvImportType.HISTORICAL_CUTOFF -> {
                val accountsByName = masterDataRepository.getAllCashAccounts(activeOnly = true)
                    .associateBy { it.name.lowercase() }
                val categoriesByKey = masterDataRepository.getAllCategories(activeOnly = true)
                    .associateBy { "${it.direction.dbValue}:${it.name.lowercase()}" }
                val seenExternalIds = mutableSetOf<String>()
                val simulatedMovements = mutableListOf<PostedLedgerMovement>()

                dataRows.forEachIndexed { idx, row ->
                    val rowNum = idx + 2
                    val extId = cell(row, "external_id")
                    val date = cell(row, "transaction_date")
                    val typeRaw = cell(row, "type").uppercase()
                    val amountRes = MoneyFormatter.parseRupiah(cell(row, "amount"))
                    val primaryAccName = cell(row, "primary_account")
                    val secondaryAccName = cell(row, "secondary_account")
                    val catName = cell(row, "category")
                    val desc = cell(row, "description")
                    val counterparty = cell(row, "counterparty").ifEmpty { null }
                    val notes = cell(row, "notes").ifEmpty { null }

                    val idemKey = if (extId.isNotBlank()) "csv-tx-$extId" else null
                    val alreadyInDb = idemKey?.let { transactionRepository.getTransactionByIdempotencyKey(it) != null } ?: false

                    if (typeRaw == "OPENING_BALANCE" || typeRaw == "CASH_ADJUSTMENT") {
                        invalidCount++
                        previewItems += CsvRowPreviewItem(
                            rowNum,
                            "INVALID",
                            "$date $typeRaw",
                            "CSV transaksi standar hanya mendukung INCOME, EXPENSE, dan TRANSFER. Saldo awal / penyesuaian harus melalui fitur khusus."
                        )
                        return@forEachIndexed
                    }
                    if (typeRaw !in setOf("INCOME", "EXPENSE", "TRANSFER")) {
                        invalidCount++
                        previewItems += CsvRowPreviewItem(rowNum, "INVALID", "$date $typeRaw", "Tipe transaksi tidak dikenali: $typeRaw.")
                        return@forEachIndexed
                    }
                    if (!DateAndInputValidator.isValidIsoDate(date)) {
                        invalidCount++
                        previewItems += CsvRowPreviewItem(rowNum, "INVALID", date, "Tanggal harus YYYY-MM-DD.")
                        return@forEachIndexed
                    }

                    // Cek batas cut-off (TV-022)
                    if (org?.cutOffDate != null) {
                        if (importType == CsvImportType.TRANSACTIONS && date <= org.cutOffDate) {
                            cutoffCount++
                            previewItems += CsvRowPreviewItem(
                                rowNum,
                                "CUTOFF_REJECTED",
                                "$date - $desc",
                                "Tanggal $date berada pada/sebelum cut-off (${org.cutOffDate})."
                            )
                            return@forEachIndexed
                        }
                        if (importType == CsvImportType.HISTORICAL_CUTOFF && date > org.cutOffDate) {
                            cutoffCount++
                            previewItems += CsvRowPreviewItem(
                                rowNum,
                                "CUTOFF_REJECTED",
                                "$date - $desc",
                                "Mode histori cut-off hanya untuk tanggal <= ${org.cutOffDate}."
                            )
                            return@forEachIndexed
                        }
                    }

                    val locked = operationalRepository.findClosedPeriodContainingDate(date)
                    if (locked != null) {
                        invalidCount++
                        previewItems += CsvRowPreviewItem(rowNum, "INVALID", "$date - $desc", "Periode ${locked.periodKey} sudah ditutup.")
                        return@forEachIndexed
                    }

                    if (alreadyInDb || (extId.isNotBlank() && !seenExternalIds.add(extId.lowercase()))) {
                        duplicateCount++
                        previewItems += CsvRowPreviewItem(rowNum, "DUPLICATE", "$extId - $desc", "external_id '$extId' duplikat.")
                        return@forEachIndexed
                    }

                    if (amountRes is DomainResult.Failure) {
                        invalidCount++
                        previewItems += CsvRowPreviewItem(rowNum, "INVALID", desc, amountRes.error.message)
                        return@forEachIndexed
                    }
                    val amount = (amountRes as DomainResult.Success).data
                    if (desc.isBlank()) {
                        invalidCount++
                        previewItems += CsvRowPreviewItem(rowNum, "INVALID", "-", "Keterangan wajib diisi.")
                        return@forEachIndexed
                    }

                    val primaryAcc = accountsByName[primaryAccName.lowercase()]
                    if (primaryAcc == null) {
                        invalidCount++
                        previewItems += CsvRowPreviewItem(rowNum, "INVALID", desc, "Akun kas '$primaryAccName' tidak ditemukan/nonaktif.")
                        return@forEachIndexed
                    }

                    val txType = TransactionType.fromDb(typeRaw)
                    val txId = timeAndIdProvider.newUuid()
                    var resolvedCategoryId: String? = null
                    val entries: List<LedgerEntry>

                    when (txType) {
                        TransactionType.INCOME, TransactionType.EXPENSE -> {
                            val dir = if (txType == TransactionType.INCOME) "INCOME" else "EXPENSE"
                            val cat = categoriesByKey["$dir:${catName.lowercase()}"]
                            if (cat == null) {
                                invalidCount++
                                previewItems += CsvRowPreviewItem(rowNum, "INVALID", desc, "Kategori '$catName' ($dir) tidak ditemukan.")
                                return@forEachIndexed
                            }
                            resolvedCategoryId = cat.id
                            val ledgerDir = if (txType == TransactionType.INCOME) LedgerDirection.IN else LedgerDirection.OUT
                            entries = listOf(LedgerEntry(timeAndIdProvider.newUuid(), txId, primaryAcc.id, ledgerDir, amount, nowUtc))
                        }
                        TransactionType.TRANSFER -> {
                            val secAcc = accountsByName[secondaryAccName.lowercase()]
                            if (secAcc == null || secAcc.id == primaryAcc.id) {
                                invalidCount++
                                previewItems += CsvRowPreviewItem(rowNum, "INVALID", desc, "Akun tujuan '$secondaryAccName' tidak valid atau sama dengan asal.")
                                return@forEachIndexed
                            }
                            entries = listOf(
                                LedgerEntry(timeAndIdProvider.newUuid(), txId, primaryAcc.id, LedgerDirection.OUT, amount, nowUtc),
                                LedgerEntry(timeAndIdProvider.newUuid(), txId, secAcc.id, LedgerDirection.IN, amount, nowUtc)
                            )
                        }
                        TransactionType.OPENING_BALANCE -> return@forEachIndexed
                    }

                    val tx = Transaction(
                        id = txId,
                        code = "PREVIEW-$rowNum",
                        type = txType,
                        purpose = TransactionPurpose.OPERATIONAL,
                        status = TransactionStatus.POSTED,
                        categoryId = resolvedCategoryId,
                        transactionDate = date,
                        amount = amount,
                        counterparty = counterparty,
                        description = desc,
                        notes = notes,
                        idempotencyKey = idemKey,
                        createdAt = nowUtc,
                        updatedAt = nowUtc,
                        postedAt = nowUtc
                    )

                    for (e in entries) {
                        simulatedMovements += PostedLedgerMovement(
                            entryId = e.id,
                            transactionId = txId,
                            transactionCode = tx.code,
                            transactionType = txType,
                            transactionPurpose = TransactionPurpose.OPERATIONAL,
                            accountId = e.accountId,
                            direction = e.direction,
                            amount = e.amount,
                            categoryId = resolvedCategoryId,
                            transactionDate = date,
                            counterparty = counterparty,
                            description = desc,
                            transactionCreatedAt = nowUtc,
                            entryCreatedAt = nowUtc
                        )
                    }

                    validCount++
                    previewItems += CsvRowPreviewItem(rowNum, "VALID", "$date • ${txType.label} • ${MoneyFormatter.formatRupiah(amount)} • $desc")
                    operations += StagedCsvOperation.InsertTransaction(rowNum, tx, entries)
                }

                // Cek saldo kronologis gabungan untuk seluruh batch transaksi!
                if (!policy.allowNegativeBalance && simulatedMovements.isNotEmpty() && invalidCount == 0 && cutoffCount == 0 && duplicateCount == 0) {
                    val existingMovements = transactionRepository.getPostedLedgerMovements()
                    val affectedAccIds = simulatedMovements.map { it.accountId }.toSet()
                    for (accId in affectedAccIds) {
                        val acc = masterDataRepository.getCashAccountById(accId)
                        val chrono = BalanceCalculator.validateChronologicalAccountBalance(
                            accountId = accId,
                            accountName = acc?.name ?: accId,
                            existingPostedMovements = existingMovements,
                            additionalMovements = simulatedMovements,
                            allowNegativeBalance = false
                        )
                        if (chrono is DomainResult.Failure) {
                            return DomainResult.Success(
                                EvaluatedCsvPlan(
                                    preview = CsvImportPreview(
                                        importType = importType,
                                        fileName = fileName,
                                        fileSha256 = sha256,
                                        totalRows = dataRows.size,
                                        validRows = validCount,
                                        invalidRows = 1,
                                        duplicateRows = duplicateCount,
                                        cutoffRejectedRows = cutoffCount,
                                        canCommit = false,
                                        blockingReason = "Simulasi saldo kronologis gagal: ${chrono.error.message}",
                                        rows = previewItems
                                    ),
                                    operations = emptyList()
                                )
                            )
                        }
                    }
                }
            }

            CsvImportType.DUES_PAYMENTS -> {
                val members = masterDataRepository.getAllMembers()
                val duesTypesByName = duesRepository.getAllDuesTypes(activeOnly = false).associateBy { it.name.lowercase() }
                val accountsByName = masterDataRepository.getAllCashAccounts(activeOnly = true).associateBy { it.name.lowercase() }
                val seenExternal = mutableSetOf<String>()
                val cumulativeBatchPaidByBill = mutableMapOf<String, Long>()

                dataRows.forEachIndexed { idx, row ->
                    val rowNum = idx + 2
                    val extId = cell(row, "external_id")
                    val memberIdent = cell(row, "member_identifier")
                    val duesTypeName = cell(row, "dues_type")
                    val periodKey = cell(row, "period_key")
                    val paymentDate = cell(row, "payment_date")
                    val amountRes = MoneyFormatter.parseRupiah(cell(row, "amount_paid"))
                    val accName = cell(row, "receiving_account")
                    val notes = cell(row, "notes").ifEmpty { null }

                    val idemKey = if (extId.isNotBlank()) "csv-pay-$extId" else null
                    val dupInDb = idemKey?.let {
                        db.duesAttachmentsAuditQueries.selectDuesPaymentByIdempotencyKey(it).executeAsOneOrNull() != null
                    } ?: false

                    if (dupInDb || (extId.isNotBlank() && !seenExternal.add(extId.lowercase()))) {
                        duplicateCount++
                        previewItems += CsvRowPreviewItem(rowNum, "DUPLICATE", "$extId - $memberIdent", "Pembayaran '$extId' duplikat.")
                        return@forEachIndexed
                    }
                    if (!DateAndInputValidator.isValidIsoDate(paymentDate)) {
                        invalidCount++
                        previewItems += CsvRowPreviewItem(rowNum, "INVALID", memberIdent, "Tanggal bayar harus YYYY-MM-DD.")
                        return@forEachIndexed
                    }
                    if (org?.cutOffDate != null && paymentDate <= org.cutOffDate) {
                        cutoffCount++
                        previewItems += CsvRowPreviewItem(rowNum, "CUTOFF_REJECTED", "$paymentDate - $memberIdent", "Tanggal pembayaran <= cut-off (${org.cutOffDate}).")
                        return@forEachIndexed
                    }
                    if (operationalRepository.findClosedPeriodContainingDate(paymentDate) != null) {
                        invalidCount++
                        previewItems += CsvRowPreviewItem(rowNum, "INVALID", "$paymentDate - $memberIdent", "Periode tanggal $paymentDate sudah ditutup.")
                        return@forEachIndexed
                    }
                    if (amountRes is DomainResult.Failure) {
                        invalidCount++
                        previewItems += CsvRowPreviewItem(rowNum, "INVALID", memberIdent, amountRes.error.message)
                        return@forEachIndexed
                    }
                    val amountPaid = (amountRes as DomainResult.Success).data

                    val matchedMembers = members.filter {
                        (it.memberNumber != null && it.memberNumber.equals(memberIdent, ignoreCase = true)) ||
                            it.fullName.equals(memberIdent, ignoreCase = true)
                    }
                    if (matchedMembers.size != 1) {
                        invalidCount++
                        previewItems += CsvRowPreviewItem(
                            rowNum,
                            "INVALID",
                            memberIdent,
                            if (matchedMembers.isEmpty()) "Anggota '$memberIdent' tidak ditemukan." else "Nama anggota '$memberIdent' ambigu; gunakan nomor anggota."
                        )
                        return@forEachIndexed
                    }
                    val member = matchedMembers.first()
                    val dt = duesTypesByName[duesTypeName.lowercase()]
                    if (dt == null) {
                        invalidCount++
                        previewItems += CsvRowPreviewItem(rowNum, "INVALID", member.fullName, "Jenis iuran '$duesTypeName' tidak ditemukan.")
                        return@forEachIndexed
                    }

                    // Wajib cocok ke invoice yang sudah ada — dilarang auto-create invoice dari CSV payment! (Tahap 4 #6)
                    val bill = duesRepository.getBillByUniqueKey(member.id, dt.id, periodKey)
                    if (bill == null) {
                        invalidCount++
                        previewItems += CsvRowPreviewItem(
                            rowNum,
                            "INVALID",
                            "${member.fullName} ($periodKey)",
                            "Tagihan (invoice) untuk ${member.fullName} periode $periodKey belum ada. Generate tagihan terlebih dahulu."
                        )
                        return@forEachIndexed
                    }

                    val acc = accountsByName[accName.lowercase()]
                    if (acc == null) {
                        invalidCount++
                        previewItems += CsvRowPreviewItem(rowNum, "INVALID", member.fullName, "Akun penerima '$accName' tidak ditemukan/nonaktif.")
                        return@forEachIndexed
                    }

                    val existingPostedPaid = duesRepository.getPostedPaidAmountForBill(bill.id)
                    val stagedForBill = cumulativeBatchPaidByBill[bill.id] ?: 0L
                    val calc = BillStatusCalculator.calculate(bill, SafeMoneyMath.addExact(existingPostedPaid, stagedForBill))

                    if (calc.status == BillStatus.WAIVED) {
                        invalidCount++
                        previewItems += CsvRowPreviewItem(rowNum, "INVALID", member.fullName, "Tagihan berstatus WAIVED.")
                        return@forEachIndexed
                    }
                    if (!policy.allowDuesOverpayment && amountPaid > calc.remainingAmount) {
                        invalidCount++
                        previewItems += CsvRowPreviewItem(
                            rowNum,
                            "INVALID",
                            member.fullName,
                            "Nominal pembayaran (${MoneyFormatter.formatRupiah(amountPaid)}) melebihi sisa tagihan (${MoneyFormatter.formatRupiah(calc.remainingAmount)})."
                        )
                        return@forEachIndexed
                    }

                    cumulativeBatchPaidByBill[bill.id] = SafeMoneyMath.addExact(stagedForBill, amountPaid)
                    validCount++
                    previewItems += CsvRowPreviewItem(
                        rowNum,
                        "VALID",
                        "${member.fullName} • ${dt.name} ($periodKey) • ${MoneyFormatter.formatRupiah(amountPaid)}"
                    )
                    operations += StagedCsvOperation.InsertDuesPayment(
                        rowNumber = rowNum,
                        bill = bill,
                        memberName = member.fullName,
                        duesTypeName = dt.name,
                        paymentDate = paymentDate,
                        amountPaid = amountPaid,
                        accountId = acc.id,
                        notes = notes,
                        idempotencyKey = idemKey
                    )
                }
            }
        }

        val canCommit: Boolean
        val blockingReason: String?
        if (importType.isAllOrNothing) {
            if (invalidCount > 0 || cutoffCount > 0 || duplicateCount > 0 || validCount == 0) {
                canCommit = false
                blockingReason = "Impor keuangan bersifat all-or-nothing: ditemukan $invalidCount baris tidak valid, $cutoffCount baris melanggar cut-off, dan $duplicateCount duplikat. Perbaiki berkas CSV sebelum melanjutkan."
            } else {
                canCommit = true
                blockingReason = null
            }
        } else {
            if (invalidCount > 0 || validCount == 0) {
                canCommit = false
                blockingReason = if (invalidCount > 0) {
                    "Terdapat $invalidCount baris tidak valid pada CSV data master."
                } else {
                    "Tidak ada baris baru yang valid untuk diimpor."
                }
            } else {
                canCommit = true
                blockingReason = null
            }
        }

        return DomainResult.Success(
            EvaluatedCsvPlan(
                preview = CsvImportPreview(
                    importType = importType,
                    fileName = fileName,
                    fileSha256 = sha256,
                    totalRows = dataRows.size,
                    validRows = validCount,
                    invalidRows = invalidCount,
                    duplicateRows = duplicateCount,
                    cutoffRejectedRows = cutoffCount,
                    canCommit = canCommit,
                    blockingReason = blockingReason,
                    rows = previewItems
                ),
                operations = operations
            )
        )
    }

    private data class EvaluatedCsvPlan(
        val preview: CsvImportPreview,
        val operations: List<StagedCsvOperation>
    )

    private sealed class StagedCsvOperation(val rowNumber: Int, val entityId: String?) {
        class SkipDuplicate(rowNumber: Int, val reason: String) : StagedCsvOperation(rowNumber, null)
        class InsertMember(rowNumber: Int, val member: Member) : StagedCsvOperation(rowNumber, member.id)
        class InsertCashAccount(rowNumber: Int, val account: CashAccount) : StagedCsvOperation(rowNumber, account.id)
        class InsertCategory(rowNumber: Int, val category: Category) : StagedCsvOperation(rowNumber, category.id)
        class InsertDuesType(rowNumber: Int, val duesType: DuesType) : StagedCsvOperation(rowNumber, duesType.id)
        class InsertTransaction(rowNumber: Int, val tx: Transaction, val entries: List<LedgerEntry>) : StagedCsvOperation(rowNumber, tx.id)
        class InsertDuesPayment(
            rowNumber: Int,
            val bill: DuesBill,
            val memberName: String,
            val duesTypeName: String,
            val paymentDate: String,
            val amountPaid: Long,
            val accountId: String,
            val notes: String?,
            val idempotencyKey: String?
        ) : StagedCsvOperation(rowNumber, bill.id)
    }
}
