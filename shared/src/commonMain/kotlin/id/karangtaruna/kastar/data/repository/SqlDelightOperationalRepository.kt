package id.karangtaruna.kastar.data.repository

import id.karangtaruna.kastar.database.BendaharaDatabase
import id.karangtaruna.kastar.domain.financial.BalanceCalculator
import id.karangtaruna.kastar.domain.financial.SafeMoneyMath
import id.karangtaruna.kastar.domain.model.*
import id.karangtaruna.kastar.domain.repository.OperationalRepository
import id.karangtaruna.kastar.domain.repository.TimeAndIdProvider
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.abs

class SqlDelightOperationalRepository(
    private val db: BendaharaDatabase,
    private val timeAndIdProvider: TimeAndIdProvider
) : OperationalRepository {

    private val json = Json { encodeDefaults = true }

    override fun getAllActivities(): List<ActivitySummary> {
        return db.transactionsAndActivitiesQueries.selectAllActivities().executeAsList().mapNotNull { row ->
            getActivitySummaryById(row.id)
        }
    }

    override fun getActivitySummaryById(id: String): ActivitySummary? {
        val row = db.transactionsAndActivitiesQueries.selectActivityById(id).executeAsOneOrNull() ?: return null
        val activity = Activity(
            id = row.id,
            name = row.name,
            description = row.description,
            location = row.location,
            startDate = row.start_date,
            endDate = row.end_date,
            status = ActivityStatus.fromDb(row.status),
            personInCharge = row.person_in_charge,
            createdAt = row.created_at,
            updatedAt = row.updated_at
        )
        val items = db.transactionsAndActivitiesQueries.selectBudgetItemsByActivity(id).executeAsList().map { b ->
            ActivityBudgetItem(
                id = b.id,
                activityId = b.activity_id,
                name = b.name,
                plannedAmount = b.planned_amount,
                categoryId = b.category_id,
                notes = b.notes
            )
        }
        // Anggaran (RAB) TIDAK menambah saldo kas; realisasi hanya berasal dari EXPENSE POSTED terkait kegiatan (Tahap 6 #6)
        var planned = 0L
        for (item in items) {
            planned = SafeMoneyMath.addExact(planned, item.plannedAmount)
        }
        val postedExpenses = db.transactionsAndActivitiesQueries.selectTransactionsByActivityPostedExpense(id).executeAsList()
        var realized = 0L
        for (tx in postedExpenses) {
            realized = SafeMoneyMath.addExact(realized, tx.amount)
        }
        return ActivitySummary(
            activity = activity,
            budgetItems = items,
            totalPlannedBudget = planned,
            totalRealizedExpense = realized,
            remainingBudget = SafeMoneyMath.subtractExact(planned, realized)
        )
    }

    override fun saveActivityWithBudgets(
        activity: Activity,
        budgetItems: List<ActivityBudgetItem>,
        isNew: Boolean,
        actorId: String
    ): DomainResult<ActivitySummary> {
        return try {
            val nowUtc = timeAndIdProvider.nowUtcIso()
            db.transaction {
                if (isNew) {
                    db.transactionsAndActivitiesQueries.insertActivity(
                        id = activity.id,
                        name = activity.name,
                        description = activity.description,
                        location = activity.location,
                        start_date = activity.startDate,
                        end_date = activity.endDate,
                        status = activity.status.dbValue,
                        person_in_charge = activity.personInCharge,
                        created_at = activity.createdAt,
                        updated_at = activity.updatedAt
                    )
                } else {
                    db.transactionsAndActivitiesQueries.updateActivity(
                        name = activity.name,
                        description = activity.description,
                        location = activity.location,
                        start_date = activity.startDate,
                        end_date = activity.endDate,
                        status = activity.status.dbValue,
                        person_in_charge = activity.personInCharge,
                        updated_at = activity.updatedAt,
                        id = activity.id
                    )
                    db.transactionsAndActivitiesQueries.deleteBudgetItemsByActivity(activity.id)
                }

                for (item in budgetItems) {
                    db.transactionsAndActivitiesQueries.insertBudgetItem(
                        id = item.id,
                        activity_id = activity.id,
                        name = item.name,
                        planned_amount = item.plannedAmount,
                        category_id = item.categoryId,
                        notes = item.notes
                    )
                }

                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = actorId,
                    action = if (isNew) "CREATE_ACTIVITY" else "UPDATE_ACTIVITY",
                    entity_type = "ACTIVITY",
                    entity_id = activity.id,
                    before_json = null,
                    after_json = auditJson("name" to activity.name, "budgetItems" to budgetItems.size),
                    reason = null,
                    created_at = nowUtc
                )
            }
            val summary = getActivitySummaryById(activity.id)
                ?: return DomainResult.Failure(DomainError.DatabaseFailure("Gagal memuat ringkasan kegiatan."))
            DomainResult.Success(summary)
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal menyimpan kegiatan/RAB: ${e.message}"))
        }
    }

    override fun getAllCashCounts(): List<CashCountRecord> {
        val accounts = db.masterDataQueries.selectAllCashAccounts().executeAsList().associateBy { it.id }
        return db.transactionsAndActivitiesQueries.selectAllCashCounts().executeAsList().map { row ->
            CashCountRecord(
                id = row.id,
                accountId = row.account_id,
                accountName = accounts[row.account_id]?.name ?: row.account_id,
                countDate = row.count_date,
                systemAmount = row.system_amount,
                physicalAmount = row.physical_amount,
                differenceAmount = row.difference_amount,
                reason = row.reason,
                adjustmentTransactionId = row.adjustment_transaction_id,
                createdBy = row.created_by,
                createdAt = row.created_at
            )
        }
    }

    /**
     * Kas Opname atomik (Tahap 6 #5, TV-012):
     * - Menghitung selisih = fisik - sistem per tanggal countDate.
     * - Bila createAdjustment == true dan difference != 0:
     *   wajib disertai alasan, memeriksa periode tutup buku & cut-off, memvalidasi saldo kronologis,
     *   serta membuat transaksi INCOME/EXPENSE dengan purpose = CASH_ADJUSTMENT yang terhubung ke cash_counts.
     */
    override fun recordCashCountAtomically(
        accountId: String,
        countDate: String,
        physicalAmount: Long,
        createAdjustment: Boolean,
        reason: String?,
        allowNegativeBalance: Boolean,
        actorId: String,
        nowUtc: String
    ): DomainResult<CashCountRecord> {
        return try {
            db.transactionWithResult {
                val account = db.masterDataQueries.selectCashAccountById(accountId).executeAsOneOrNull()
                    ?: return@transactionWithResult DomainResult.Failure(DomainError.EntityNotFound("Akun Kas", accountId))
                if (account.is_active != 1L) {
                    return@transactionWithResult DomainResult.Failure(
                        DomainError.ValidationError("Kas opname hanya dapat dilakukan pada akun kas aktif.")
                    )
                }

                val org = db.organizationAndSettingsQueries.selectOrganization().executeAsOneOrNull()
                if (org != null && !org.cut_off_date.isNullOrBlank() && countDate <= org.cut_off_date) {
                    return@transactionWithResult DomainResult.Failure(
                        DomainError.CutoffViolation(countDate, org.cut_off_date)
                    )
                }

                val lockedPeriod = db.periodsAndImportsQueries.selectClosedPeriodsContainingDate(countDate).executeAsOneOrNull()
                if (lockedPeriod != null) {
                    return@transactionWithResult DomainResult.Failure(
                        DomainError.PeriodLocked(lockedPeriod.period_key, countDate)
                    )
                }

                val movements = db.transactionsAndActivitiesQueries.selectPostedLedgerEntriesWithTransaction()
                    .executeAsList()
                    .map { row ->
                        PostedLedgerMovement(
                            entryId = row.entry_id,
                            transactionId = row.transaction_id,
                            transactionCode = row.transaction_code,
                            transactionType = TransactionType.fromDb(row.transaction_type),
                            transactionPurpose = TransactionPurpose.fromDb(row.transaction_purpose),
                            accountId = row.account_id,
                            direction = LedgerDirection.fromDb(row.direction),
                            amount = row.amount,
                            categoryId = row.category_id,
                            activityId = row.activity_id,
                            transactionDate = row.transaction_date,
                            counterparty = row.counterparty,
                            description = row.description,
                            transactionCreatedAt = row.transaction_created_at,
                            entryCreatedAt = row.entry_created_at
                        )
                    }

                val systemAmount = BalanceCalculator.calculateAccountBalanceAsOfDate(accountId, countDate, movements)
                val difference = SafeMoneyMath.subtractExact(physicalAmount, systemAmount)
                val trimmedReason = reason?.trim()?.ifEmpty { null }

                if (createAdjustment && difference != 0L && (trimmedReason == null || trimmedReason.length < 3)) {
                    return@transactionWithResult DomainResult.Failure(
                        DomainError.ValidationError(
                            message = "Alasan penyesuaian kas opname wajib diisi (minimal 3 karakter).",
                            fieldErrors = mapOf("reason" to "Isi alasan selisih kas sebelum membuat penyesuaian.")
                        )
                    )
                }

                val countId = timeAndIdProvider.newUuid()
                var adjustmentTxId: String? = null

                db.transactionsAndActivitiesQueries.insertCashCount(
                    id = countId,
                    account_id = accountId,
                    count_date = countDate,
                    system_amount = systemAmount,
                    physical_amount = physicalAmount,
                    difference_amount = difference,
                    reason = trimmedReason,
                    adjustment_transaction_id = null,
                    created_by = actorId,
                    created_at = nowUtc
                )

                if (createAdjustment && difference != 0L) {
                    val adjType = if (difference > 0L) TransactionType.INCOME else TransactionType.EXPENSE
                    val adjDirection = if (difference > 0L) LedgerDirection.IN else LedgerDirection.OUT
                    val absDiff = abs(difference)

                    val compactDate = countDate.replace("-", "")
                    val prefix = "${adjType.codePrefix}-$compactDate-"
                    var seq = db.transactionsAndActivitiesQueries.countTransactionsByPrefix(prefix).executeAsOne() + 1L
                    var txCode = "$prefix${seq.toString().padStart(4, '0')}"
                    while (db.transactionsAndActivitiesQueries.selectTransactionByCode(txCode).executeAsOneOrNull() != null) {
                        seq++
                        txCode = "$prefix${seq.toString().padStart(4, '0')}"
                    }

                    val txId = timeAndIdProvider.newUuid()
                    val entryId = timeAndIdProvider.newUuid()
                    val desc = if (difference > 0L) {
                        "Penyesuaian Kas Lebih (${account.name}): $trimmedReason"
                    } else {
                        "Penyesuaian Kas Kurang (${account.name}): $trimmedReason"
                    }

                    if (adjDirection == LedgerDirection.OUT && !allowNegativeBalance) {
                        val simMovement = PostedLedgerMovement(
                            entryId = entryId,
                            transactionId = txId,
                            transactionCode = txCode,
                            transactionType = adjType,
                            transactionPurpose = TransactionPurpose.CASH_ADJUSTMENT,
                            accountId = accountId,
                            direction = adjDirection,
                            amount = absDiff,
                            transactionDate = countDate,
                            description = desc,
                            transactionCreatedAt = nowUtc,
                            entryCreatedAt = nowUtc
                        )
                        val chronoCheck = BalanceCalculator.validateChronologicalAccountBalance(
                            accountId = accountId,
                            accountName = account.name,
                            existingPostedMovements = movements,
                            additionalMovements = listOf(simMovement),
                            allowNegativeBalance = false
                        )
                        if (chronoCheck is DomainResult.Failure) {
                            rollback(chronoCheck)
                        }
                    }

                    db.transactionsAndActivitiesQueries.insertTransaction(
                        id = txId,
                        code = txCode,
                        type = adjType.dbValue,
                        purpose = TransactionPurpose.CASH_ADJUSTMENT.dbValue,
                        status = TransactionStatus.POSTED.dbValue,
                        category_id = null,
                        activity_id = null,
                        transaction_date = countDate,
                        amount = absDiff,
                        counterparty = null,
                        description = desc,
                        notes = trimmedReason,
                        idempotency_key = "adj-$countId",
                        replaces_transaction_id = null,
                        cash_count_id = countId,
                        created_by = actorId,
                        created_at = nowUtc,
                        updated_at = nowUtc,
                        posted_at = nowUtc,
                        voided_at = null,
                        voided_by = null,
                        void_reason = null
                    )

                    db.transactionsAndActivitiesQueries.insertLedgerEntry(
                        id = entryId,
                        transaction_id = txId,
                        account_id = accountId,
                        direction = adjDirection.dbValue,
                        amount = absDiff,
                        created_at = nowUtc
                    )

                    db.transactionsAndActivitiesQueries.updateCashCountAdjustmentLink(
                        adjustment_transaction_id = txId,
                        reason = trimmedReason,
                        id = countId
                    )
                    adjustmentTxId = txId
                }

                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = actorId,
                    action = if (adjustmentTxId != null) "CASH_COUNT_WITH_ADJUSTMENT" else "RECORD_CASH_COUNT",
                    entity_type = "CASH_COUNT",
                    entity_id = countId,
                    before_json = auditJson("systemAmount" to systemAmount),
                    after_json = auditJson(
                        "physicalAmount" to physicalAmount,
                        "difference" to difference,
                        "adjustmentTxId" to adjustmentTxId
                    ),
                    reason = trimmedReason,
                    created_at = nowUtc
                )

                DomainResult.Success(
                    CashCountRecord(
                        id = countId,
                        accountId = accountId,
                        accountName = account.name,
                        countDate = countDate,
                        systemAmount = systemAmount,
                        physicalAmount = physicalAmount,
                        differenceAmount = difference,
                        reason = trimmedReason,
                        adjustmentTransactionId = adjustmentTxId,
                        createdBy = actorId,
                        createdAt = nowUtc
                    )
                )
            }
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal mencatat kas opname: ${e.message}"))
        }
    }

    override fun getAllBookPeriods(): List<BookPeriod> {
        return db.periodsAndImportsQueries.selectAllBookPeriods().executeAsList().map { it.toDomainWithEvents() }
    }

    override fun findClosedPeriodContainingDate(dateIso: String): BookPeriod? {
        return db.periodsAndImportsQueries.selectClosedPeriodsContainingDate(dateIso)
            .executeAsOneOrNull()?.toDomainWithEvents()
    }

    /**
     * Tutup periode buku atomik (Tahap 6 #1..#4, TV-013):
     * - Menyimpan snapshot ber-revisi (revision + 1) ke period_events tanpa menimpa snapshot lama.
     * - Mengunci tanggal dalam periode [startDate, endDate].
     * - TIDAK membuat transaksi OPENING_BALANCE baru!
     */
    override fun closeBookPeriodAtomically(
        periodKey: String,
        label: String,
        startDate: String,
        endDate: String,
        snapshot: PeriodSnapshot,
        actorId: String,
        nowUtc: String
    ): DomainResult<BookPeriod> {
        return try {
            db.transactionWithResult {
                val existing = db.periodsAndImportsQueries.selectBookPeriodByKey(periodKey).executeAsOneOrNull()
                if (existing != null && existing.status == "CLOSED") {
                    return@transactionWithResult DomainResult.Failure(
                        DomainError.InvalidStateTransition("Periode '$periodKey' sudah berstatus Tutup Buku.")
                    )
                }

                val periodId = existing?.id ?: timeAndIdProvider.newUuid()
                val nextRevision = (existing?.latest_revision?.toInt() ?: 0) + 1
                val revisionSnapshot = snapshot.copy(revision = nextRevision)
                val snapshotJsonStr = json.encodeToString(revisionSnapshot)

                if (existing == null) {
                    db.periodsAndImportsQueries.insertBookPeriod(
                        id = periodId,
                        period_key = periodKey,
                        label = label,
                        start_date = startDate,
                        end_date = endDate,
                        status = BookPeriodStatus.CLOSED.dbValue,
                        latest_revision = nextRevision.toLong(),
                        closed_at = nowUtc,
                        closed_by = actorId,
                        reopened_at = null,
                        reopened_by = null,
                        reopen_reason = null,
                        created_at = nowUtc,
                        updated_at = nowUtc
                    )
                } else {
                    db.periodsAndImportsQueries.markBookPeriodClosed(
                        latest_revision = nextRevision.toLong(),
                        closed_at = nowUtc,
                        closed_by = actorId,
                        updated_at = nowUtc,
                        id = periodId
                    )
                }

                db.periodsAndImportsQueries.insertPeriodEvent(
                    id = timeAndIdProvider.newUuid(),
                    period_id = periodId,
                    event_type = PeriodEventType.CLOSE.dbValue,
                    revision = nextRevision.toLong(),
                    snapshot_json = snapshotJsonStr,
                    reason = null,
                    actor_user_id = actorId,
                    created_at = nowUtc
                )

                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = actorId,
                    action = "CLOSE_BOOK_PERIOD",
                    entity_type = "BOOK_PERIOD",
                    entity_id = periodId,
                    before_json = existing?.let { auditJson("status" to it.status, "revision" to it.latest_revision) },
                    after_json = auditJson(
                        "periodKey" to periodKey,
                        "status" to "CLOSED",
                        "revision" to nextRevision,
                        "closingBalance" to revisionSnapshot.closingBalance
                    ),
                    reason = null,
                    created_at = nowUtc
                )

                val saved = db.periodsAndImportsQueries.selectBookPeriodById(periodId).executeAsOne().toDomainWithEvents()
                DomainResult.Success(saved)
            }
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal menutup periode buku: ${e.message}"))
        }
    }

    override fun reopenBookPeriodAtomically(
        periodId: String,
        reason: String,
        actorId: String,
        nowUtc: String
    ): DomainResult<BookPeriod> {
        return try {
            val trimmed = reason.trim()
            if (trimmed.length < 3) {
                return DomainResult.Failure(
                    DomainError.ValidationError(
                        message = "Alasan pembukaan kembali periode wajib diisi minimal 3 karakter.",
                        fieldErrors = mapOf("reason" to "Isi alasan pembukaan periode.")
                    )
                )
            }

            db.transactionWithResult {
                val existing = db.periodsAndImportsQueries.selectBookPeriodById(periodId).executeAsOneOrNull()
                    ?: return@transactionWithResult DomainResult.Failure(DomainError.EntityNotFound("Periode Buku", periodId))
                if (existing.status != "CLOSED") {
                    return@transactionWithResult DomainResult.Failure(
                        DomainError.InvalidStateTransition("Periode '${existing.period_key}' sedang tidak tertutup.")
                    )
                }

                db.periodsAndImportsQueries.markBookPeriodReopened(
                    reopened_at = nowUtc,
                    reopened_by = actorId,
                    reopen_reason = trimmed,
                    updated_at = nowUtc,
                    id = periodId
                )

                // Simpan event REOPEN tanpa menghapus/menimpa snapshot CLOSE lama!
                db.periodsAndImportsQueries.insertPeriodEvent(
                    id = timeAndIdProvider.newUuid(),
                    period_id = periodId,
                    event_type = PeriodEventType.REOPEN.dbValue,
                    revision = existing.latest_revision,
                    snapshot_json = null,
                    reason = trimmed,
                    actor_user_id = actorId,
                    created_at = nowUtc
                )

                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = actorId,
                    action = "REOPEN_BOOK_PERIOD",
                    entity_type = "BOOK_PERIOD",
                    entity_id = periodId,
                    before_json = auditJson("status" to "CLOSED", "revision" to existing.latest_revision),
                    after_json = auditJson("status" to "OPEN"),
                    reason = trimmed,
                    created_at = nowUtc
                )

                val reopened = db.periodsAndImportsQueries.selectBookPeriodById(periodId).executeAsOne().toDomainWithEvents()
                DomainResult.Success(reopened)
            }
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal membuka kembali periode buku: ${e.message}"))
        }
    }

    private fun id.karangtaruna.kastar.database.Book_periods.toDomainWithEvents(): BookPeriod {
        val events = db.periodsAndImportsQueries.selectPeriodEventsByPeriod(id).executeAsList().map { ev ->
            PeriodEvent(
                id = ev.id,
                periodId = ev.period_id,
                eventType = PeriodEventType.fromDb(ev.event_type),
                revision = ev.revision.toInt(),
                snapshotJson = ev.snapshot_json,
                reason = ev.reason,
                actorUserId = ev.actor_user_id,
                createdAt = ev.created_at
            )
        }
        return BookPeriod(
            id = id,
            periodKey = period_key,
            label = label,
            startDate = start_date,
            endDate = end_date,
            status = BookPeriodStatus.fromDb(status),
            latestRevision = latest_revision.toInt(),
            closedAt = closed_at,
            closedBy = closed_by,
            reopenedAt = reopened_at,
            reopenedBy = reopened_by,
            reopenReason = reopen_reason,
            createdAt = created_at,
            updatedAt = updated_at,
            events = events
        )
    }
}
