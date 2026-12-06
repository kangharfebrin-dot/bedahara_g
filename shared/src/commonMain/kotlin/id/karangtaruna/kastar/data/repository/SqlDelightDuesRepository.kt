package id.karangtaruna.kastar.data.repository

import id.karangtaruna.kastar.database.BendaharaDatabase
import id.karangtaruna.kastar.domain.financial.BillStatusCalculator
import id.karangtaruna.kastar.domain.financial.SafeMoneyMath
import id.karangtaruna.kastar.domain.model.*
import id.karangtaruna.kastar.domain.repository.DuesRepository
import id.karangtaruna.kastar.domain.repository.GenerateBillsResult
import id.karangtaruna.kastar.domain.repository.TimeAndIdProvider

class SqlDelightDuesRepository(
    private val db: BendaharaDatabase,
    private val timeAndIdProvider: TimeAndIdProvider
) : DuesRepository {

    companion object {
        const val SYSTEM_DUES_CATEGORY_ID = "cat-sys-iuran-anggota"
    }

    override fun getAllDuesTypes(activeOnly: Boolean): List<DuesType> {
        val rows = if (activeOnly) {
            db.duesAttachmentsAuditQueries.selectActiveDuesTypes().executeAsList()
        } else {
            db.duesAttachmentsAuditQueries.selectAllDuesTypes().executeAsList()
        }
        return rows.map { it.toDomain() }
    }

    override fun getDuesTypeById(id: String): DuesType? =
        db.duesAttachmentsAuditQueries.selectDuesTypeById(id).executeAsOneOrNull()?.toDomain()

    override fun saveDuesType(duesType: DuesType, isNew: Boolean, actorId: String): DomainResult<DuesType> {
        return try {
            val nowUtc = timeAndIdProvider.nowUtcIso()
            db.transaction {
                if (isNew) {
                    db.duesAttachmentsAuditQueries.insertDuesType(
                        id = duesType.id,
                        name = duesType.name,
                        default_amount = duesType.defaultAmount,
                        frequency = duesType.frequency.dbValue,
                        due_day = duesType.dueDay?.toLong(),
                        is_active = if (duesType.isActive) 1L else 0L,
                        created_at = duesType.createdAt,
                        updated_at = duesType.updatedAt
                    )
                } else {
                    db.duesAttachmentsAuditQueries.updateDuesType(
                        name = duesType.name,
                        default_amount = duesType.defaultAmount,
                        frequency = duesType.frequency.dbValue,
                        due_day = duesType.dueDay?.toLong(),
                        is_active = if (duesType.isActive) 1L else 0L,
                        updated_at = duesType.updatedAt,
                        id = duesType.id
                    )
                }
                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = actorId,
                    action = if (isNew) "CREATE_DUES_TYPE" else "UPDATE_DUES_TYPE",
                    entity_type = "DUES_TYPE",
                    entity_id = duesType.id,
                    before_json = null,
                    after_json = auditJson("name" to duesType.name, "defaultAmount" to duesType.defaultAmount),
                    reason = null,
                    created_at = nowUtc
                )
            }
            DomainResult.Success(duesType)
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal menyimpan jenis iuran: ${e.message}"))
        }
    }

    override fun getBillById(id: String): DuesBill? =
        db.duesAttachmentsAuditQueries.selectDuesBillById(id).executeAsOneOrNull()?.toDomain()

    override fun getBillByUniqueKey(memberId: String, duesTypeId: String, periodKey: String): DuesBill? =
        db.duesAttachmentsAuditQueries.selectDuesBillByUniqueKey(memberId, duesTypeId, periodKey)
            .executeAsOneOrNull()?.toDomain()

    override fun getPostedPaidAmountForBill(billId: String): Long =
        db.duesAttachmentsAuditQueries.selectPostedPaymentTotalForBill(billId).executeAsOne()

    override fun countAnyPaymentsForBill(billId: String): Long =
        db.duesAttachmentsAuditQueries.countAnyPaymentsForBill(billId).executeAsOne()

    override fun ensureSystemDuesCategory(nowUtc: String): Category {
        val existing = db.masterDataQueries.selectCategoryById(SYSTEM_DUES_CATEGORY_ID).executeAsOneOrNull()
        if (existing != null) {
            return Category(
                id = existing.id,
                name = existing.name,
                direction = CategoryDirection.fromDb(existing.direction),
                isSystem = existing.is_system == 1L,
                isActive = existing.is_active == 1L,
                sortOrder = existing.sort_order.toInt(),
                createdAt = existing.created_at,
                updatedAt = existing.updated_at
            )
        }
        val byName = db.masterDataQueries.selectAllCategories().executeAsList()
            .firstOrNull { it.direction == "INCOME" && it.name.equals("Iuran Anggota", ignoreCase = true) }
        if (byName != null) {
            return Category(
                id = byName.id,
                name = byName.name,
                direction = CategoryDirection.INCOME,
                isSystem = byName.is_system == 1L,
                isActive = byName.is_active == 1L,
                sortOrder = byName.sort_order.toInt(),
                createdAt = byName.created_at,
                updatedAt = byName.updated_at
            )
        }
        db.masterDataQueries.insertCategory(
            id = SYSTEM_DUES_CATEGORY_ID,
            name = "Iuran Anggota",
            direction = "INCOME",
            is_system = 1L,
            is_active = 1L,
            sort_order = 1L,
            created_at = nowUtc,
            updated_at = nowUtc
        )
        return Category(
            id = SYSTEM_DUES_CATEGORY_ID,
            name = "Iuran Anggota",
            direction = CategoryDirection.INCOME,
            isSystem = true,
            isActive = true,
            sortOrder = 1,
            createdAt = nowUtc,
            updatedAt = nowUtc
        )
    }

    override fun getBillDetail(billId: String, referenceDate: String): DuesBillDetail? {
        val bill = getBillById(billId) ?: return null
        val member = db.masterDataQueries.selectMemberById(bill.memberId).executeAsOneOrNull()
        val duesType = db.duesAttachmentsAuditQueries.selectDuesTypeById(bill.duesTypeId).executeAsOneOrNull()
        val postedPaid = getPostedPaidAmountForBill(bill.id)
        val calc = BillStatusCalculator.calculate(bill, postedPaid)
        val payments = db.duesAttachmentsAuditQueries.selectDuesPaymentsByBillWithStatus(bill.id)
            .executeAsList()
            .map { p ->
                DuesPaymentRecord(
                    id = p.id,
                    billId = p.bill_id,
                    transactionId = p.transaction_id,
                    transactionCode = p.transaction_code,
                    transactionStatus = TransactionStatus.fromDb(p.transaction_status),
                    amountPaid = p.amount_paid,
                    paidAt = p.paid_at,
                    idempotencyKey = p.idempotency_key,
                    createdAt = p.created_at
                )
            }

        return DuesBillDetail(
            bill = bill,
            memberName = member?.full_name ?: bill.memberId,
            memberNumber = member?.member_number,
            memberStatus = member?.let { MemberStatus.fromDb(it.status) } ?: MemberStatus.ACTIVE,
            duesTypeName = duesType?.name ?: bill.duesTypeId,
            totalPaid = calc.totalPaid,
            remainingAmount = calc.remainingAmount,
            status = calc.status,
            isOverdue = BillStatusCalculator.isOverdue(bill, calc.status, referenceDate),
            payments = payments
        )
    }

    override fun getBillDetails(
        periodKey: String?,
        duesTypeId: String?,
        memberId: String?,
        referenceDate: String
    ): List<DuesBillDetail> {
        val bills = db.duesAttachmentsAuditQueries.selectDuesBillsByPeriod(
            periodKey = periodKey,
            duesTypeId = duesTypeId,
            memberId = memberId
        ).executeAsList().map { it.toDomain() }

        val members = db.masterDataQueries.selectAllMembers().executeAsList().associateBy { it.id }
        val duesTypes = db.duesAttachmentsAuditQueries.selectAllDuesTypes().executeAsList().associateBy { it.id }
        val totalsMap = db.duesAttachmentsAuditQueries.selectAllPostedPaymentTotalsByBill().executeAsList()
            .associate { it.bill_id to it.total_paid }

        return bills.map { bill ->
            val member = members[bill.memberId]
            val duesType = duesTypes[bill.duesTypeId]
            val postedPaid = totalsMap[bill.id] ?: 0L
            val calc = BillStatusCalculator.calculate(bill, postedPaid)
            val payments = db.duesAttachmentsAuditQueries.selectDuesPaymentsByBillWithStatus(bill.id)
                .executeAsList()
                .map { p ->
                    DuesPaymentRecord(
                        id = p.id,
                        billId = p.bill_id,
                        transactionId = p.transaction_id,
                        transactionCode = p.transaction_code,
                        transactionStatus = TransactionStatus.fromDb(p.transaction_status),
                        amountPaid = p.amount_paid,
                        paidAt = p.paid_at,
                        idempotencyKey = p.idempotency_key,
                        createdAt = p.created_at
                    )
                }

            DuesBillDetail(
                bill = bill,
                memberName = member?.full_name ?: bill.memberId,
                memberNumber = member?.member_number,
                memberStatus = member?.let { MemberStatus.fromDb(it.status) } ?: MemberStatus.ACTIVE,
                duesTypeName = duesType?.name ?: bill.duesTypeId,
                totalPaid = calc.totalPaid,
                remainingAmount = calc.remainingAmount,
                status = calc.status,
                isOverdue = BillStatusCalculator.isOverdue(bill, calc.status, referenceDate),
                payments = payments
            )
        }.sortedWith(compareBy<DuesBillDetail>({ it.status == BillStatus.PAID || it.status == BillStatus.WAIVED }, { it.memberName.lowercase() }))
    }

    override fun generateBillsAtomically(
        duesType: DuesType,
        periodKey: String,
        dueDate: String?,
        activeMembers: List<Member>,
        createdAt: String,
        actorId: String
    ): DomainResult<GenerateBillsResult> {
        return try {
            db.transactionWithResult {
                var created = 0
                var skipped = 0
                for (member in activeMembers) {
                    val existing = db.duesAttachmentsAuditQueries
                        .selectDuesBillByUniqueKey(member.id, duesType.id, periodKey)
                        .executeAsOneOrNull()
                    if (existing != null) {
                        skipped++
                        continue
                    }
                    // Snapshot amount_due dari defaultAmount saat tagihan dibuat (Tahap 3 #2)
                    db.duesAttachmentsAuditQueries.insertDuesBill(
                        id = timeAndIdProvider.newUuid(),
                        member_id = member.id,
                        dues_type_id = duesType.id,
                        period_key = periodKey,
                        amount_due = duesType.defaultAmount,
                        due_date = dueDate,
                        status_override = null,
                        waive_reason = null,
                        waived_by = null,
                        waived_at = null,
                        created_at = createdAt,
                        created_by = actorId
                    )
                    created++
                }
                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = actorId,
                    action = "GENERATE_DUES_BILLS",
                    entity_type = "DUES_TYPE",
                    entity_id = duesType.id,
                    before_json = null,
                    after_json = auditJson(
                        "periodKey" to periodKey,
                        "snapshotAmount" to duesType.defaultAmount,
                        "createdCount" to created,
                        "skippedExisting" to skipped
                    ),
                    reason = null,
                    created_at = createdAt
                )
                DomainResult.Success(GenerateBillsResult(createdCount = created, skippedExistingCount = skipped))
            }
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal men-generate tagihan iuran: ${e.message}"))
        }
    }

    /**
     * Pembayaran iuran atomik (Tahap 3 #3..#6, #9):
     * - Membaca ulang sisa tagihan terbaru DI DALAM transaksi SQLite untuk mencegah double-pay konkurensi.
     * - Bila requestedAmount == null (mode tombol "Lunas"), membayar tepat sisa terbaru di dalam transaksi DB.
     * - Membuat dues_payment + transaksi INCOME POSTED (purpose=DUES_PAYMENT) + ledger IN + audit log atomik.
     */
    override fun recordDuesPaymentAtomically(
        billId: String,
        requestedAmount: Long?,
        allowOverpayment: Boolean,
        @Suppress("UNUSED_PARAMETER") allowNegativeBalance: Boolean,
        receivingAccount: CashAccount,
        paymentDate: String,
        notes: String?,
        idempotencyKey: String?,
        actorId: String,
        nowUtc: String
    ): DomainResult<Pair<DuesBillDetail, DuesReceipt>> {
        return try {
            db.transactionWithResult {
                val orgRow = db.organizationAndSettingsQueries.selectOrganization().executeAsOneOrNull()
                    ?: return@transactionWithResult DomainResult.Failure(
                        DomainError.InvalidStateTransition("Organisasi belum diinisialisasi.")
                    )

                // Idempotency guard di dalam transaksi DB
                if (!idempotencyKey.isNullOrBlank()) {
                    val existingPayment = db.duesAttachmentsAuditQueries
                        .selectDuesPaymentByIdempotencyKey(idempotencyKey)
                        .executeAsOneOrNull()
                    if (existingPayment != null) {
                        val existingDetail = getBillDetail(existingPayment.bill_id, paymentDate)
                            ?: return@transactionWithResult DomainResult.Failure(DomainError.EntityNotFound("Tagihan", existingPayment.bill_id))
                        val tx = db.transactionsAndActivitiesQueries.selectTransactionById(existingPayment.transaction_id).executeAsOne()
                        val receipt = DuesReceipt(
                            receiptNumber = tx.code,
                            organizationName = orgRow.name,
                            treasurerName = orgRow.treasurer_name ?: "Bendahara",
                            memberName = existingDetail.memberName,
                            duesTypeName = existingDetail.duesTypeName,
                            periodKey = existingDetail.bill.periodKey,
                            paymentDate = existingPayment.paid_at,
                            paidNowAmount = existingPayment.amount_paid,
                            cumulativePaidAmount = existingDetail.totalPaid,
                            billTotalAmount = existingDetail.bill.amountDue,
                            remainingAmount = existingDetail.remainingAmount,
                            statusAfterPayment = existingDetail.status,
                            receivingAccountName = receivingAccount.name
                        )
                        return@transactionWithResult DomainResult.Success(existingDetail to receipt)
                    }
                }

                // Cek periode tutup buku & batas tanggal cut-off di dalam transaksi DB
                val lockedPeriod = db.periodsAndImportsQueries.selectClosedPeriodsContainingDate(paymentDate).executeAsOneOrNull()
                if (lockedPeriod != null) {
                    return@transactionWithResult DomainResult.Failure(
                        DomainError.PeriodLocked(lockedPeriod.period_key, paymentDate)
                    )
                }
                if (!orgRow.cut_off_date.isNullOrBlank() && paymentDate <= orgRow.cut_off_date) {
                    return@transactionWithResult DomainResult.Failure(
                        DomainError.CutoffViolation(paymentDate, orgRow.cut_off_date)
                    )
                }

                // Baca ulang akun penerima di dalam transaksi DB
                val freshAccount = db.masterDataQueries.selectCashAccountById(receivingAccount.id).executeAsOneOrNull()
                if (freshAccount == null || freshAccount.is_active != 1L) {
                    return@transactionWithResult DomainResult.Failure(
                        DomainError.ValidationError("Akun kas penerima tidak ditemukan atau sudah diarsipkan.")
                    )
                }

                // Baca ulang tagihan & total payment POSTED di dalam transaksi DB!
                val bill = db.duesAttachmentsAuditQueries.selectDuesBillById(billId).executeAsOneOrNull()?.toDomain()
                    ?: return@transactionWithResult DomainResult.Failure(DomainError.EntityNotFound("Tagihan Iuran", billId))

                val postedPaidBefore = db.duesAttachmentsAuditQueries.selectPostedPaymentTotalForBill(bill.id).executeAsOne()
                val calcBefore = BillStatusCalculator.calculate(bill, postedPaidBefore)

                if (calcBefore.status == BillStatus.WAIVED) {
                    return@transactionWithResult DomainResult.Failure(
                        DomainError.InvalidStateTransition("Tagihan sudah dibebaskan (WAIVED) dan tidak dapat dibayar.")
                    )
                }
                if ((calcBefore.status == BillStatus.PAID || calcBefore.status == BillStatus.OVERPAID) && !allowOverpayment) {
                    return@transactionWithResult DomainResult.Failure(
                        DomainError.InvalidStateTransition("Tagihan iuran ini sudah lunas.")
                    )
                }

                val actualAmount = requestedAmount ?: calcBefore.remainingAmount
                val amountCheck = SafeMoneyMath.validatePositiveAmount(actualAmount, "amountPaid")
                if (amountCheck is DomainResult.Failure) {
                    return@transactionWithResult amountCheck
                }

                if (!allowOverpayment && actualAmount > calcBefore.remainingAmount) {
                    return@transactionWithResult DomainResult.Failure(
                        DomainError.ValidationError(
                            message = "Nominal pembayaran melebihi sisa tagihan (Rp${calcBefore.remainingAmount}).",
                            fieldErrors = mapOf("amountPaid" to "Maksimal pembayaran: Rp${calcBefore.remainingAmount}.")
                        )
                    )
                }

                val member = db.masterDataQueries.selectMemberById(bill.memberId).executeAsOneOrNull()
                    ?: return@transactionWithResult DomainResult.Failure(DomainError.EntityNotFound("Anggota", bill.memberId))
                val duesType = db.duesAttachmentsAuditQueries.selectDuesTypeById(bill.duesTypeId).executeAsOneOrNull()
                    ?: return@transactionWithResult DomainResult.Failure(DomainError.EntityNotFound("Jenis Iuran", bill.duesTypeId))

                val duesCategory = ensureSystemDuesCategory(nowUtc)
                val compactDate = paymentDate.replace("-", "")
                val codePrefix = "IN-$compactDate-"
                var seq = db.transactionsAndActivitiesQueries.countTransactionsByPrefix(codePrefix).executeAsOne() + 1L
                var txCode = "$codePrefix${seq.toString().padStart(4, '0')}"
                while (db.transactionsAndActivitiesQueries.selectTransactionByCode(txCode).executeAsOneOrNull() != null) {
                    seq++
                    txCode = "$codePrefix${seq.toString().padStart(4, '0')}"
                }

                val txId = timeAndIdProvider.newUuid()
                val paymentId = timeAndIdProvider.newUuid()
                val description = "Iuran ${duesType.name} (${bill.periodKey}) - ${member.full_name}"

                db.transactionsAndActivitiesQueries.insertTransaction(
                    id = txId,
                    code = txCode,
                    type = TransactionType.INCOME.dbValue,
                    purpose = TransactionPurpose.DUES_PAYMENT.dbValue,
                    status = TransactionStatus.POSTED.dbValue,
                    category_id = duesCategory.id,
                    activity_id = null,
                    transaction_date = paymentDate,
                    amount = actualAmount,
                    counterparty = member.full_name,
                    description = description,
                    notes = notes?.trim()?.ifEmpty { null },
                    idempotency_key = idempotencyKey?.let { "tx-$it" },
                    replaces_transaction_id = null,
                    cash_count_id = null,
                    created_by = actorId,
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
                    account_id = receivingAccount.id,
                    direction = LedgerDirection.IN.dbValue,
                    amount = actualAmount,
                    created_at = nowUtc
                )

                db.duesAttachmentsAuditQueries.insertDuesPayment(
                    id = paymentId,
                    bill_id = bill.id,
                    transaction_id = txId,
                    amount_paid = actualAmount,
                    paid_at = paymentDate,
                    idempotency_key = idempotencyKey,
                    created_at = nowUtc
                )

                val detailAfter = getBillDetail(bill.id, paymentDate)
                    ?: rollback(DomainResult.Failure(DomainError.DatabaseFailure("Gagal memuat detail tagihan setelah pembayaran.")))

                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = actorId,
                    action = "RECORD_DUES_PAYMENT",
                    entity_type = "DUES_BILL",
                    entity_id = bill.id,
                    before_json = auditJson("paid" to calcBefore.totalPaid, "status" to calcBefore.status.name),
                    after_json = auditJson(
                        "paidNow" to actualAmount,
                        "totalPaid" to detailAfter.totalPaid,
                        "remaining" to detailAfter.remainingAmount,
                        "status" to detailAfter.status.name,
                        "transactionCode" to txCode
                    ),
                    reason = null,
                    created_at = nowUtc
                )

                val receipt = DuesReceipt(
                    receiptNumber = txCode,
                    organizationName = orgRow.name,
                    treasurerName = orgRow.treasurer_name ?: "Bendahara",
                    memberName = member.full_name,
                    duesTypeName = duesType.name,
                    periodKey = bill.periodKey,
                    paymentDate = paymentDate,
                    paidNowAmount = actualAmount,
                    cumulativePaidAmount = detailAfter.totalPaid,
                    billTotalAmount = bill.amountDue,
                    remainingAmount = detailAfter.remainingAmount,
                    statusAfterPayment = detailAfter.status,
                    receivingAccountName = receivingAccount.name
                )

                DomainResult.Success(detailAfter to receipt)
            }
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal mencatat pembayaran iuran: ${e.message}"))
        }
    }

    /**
     * Pembebasan tagihan atomik (Tahap 3 #8):
     * - Hanya mengizinkan waive penuh pada invoice yang BELUM PERNAH memiliki payment record sama sekali.
     * - Menolak status PARTIAL, PAID, WAIVED, maupun histori payment yang di-void di dalam transaksi DB!
     */
    override fun waiveBillAtomically(
        billId: String,
        reason: String,
        waivedAt: String,
        actorId: String
    ): DomainResult<DuesBillDetail> {
        return try {
            db.transactionWithResult {
                val bill = db.duesAttachmentsAuditQueries.selectDuesBillById(billId).executeAsOneOrNull()?.toDomain()
                    ?: return@transactionWithResult DomainResult.Failure(DomainError.EntityNotFound("Tagihan Iuran", billId))

                val postedPaid = db.duesAttachmentsAuditQueries.selectPostedPaymentTotalForBill(bill.id).executeAsOne()
                val anyPaymentCount = db.duesAttachmentsAuditQueries.countAnyPaymentsForBill(bill.id).executeAsOne()
                val calc = BillStatusCalculator.calculate(bill, postedPaid)

                if (calc.status == BillStatus.WAIVED) {
                    return@transactionWithResult DomainResult.Failure(
                        DomainError.InvalidStateTransition("Tagihan ini sudah berstatus dibebaskan (WAIVED).")
                    )
                }
                if (postedPaid > 0L || anyPaymentCount > 0L || calc.status != BillStatus.UNPAID) {
                    return@transactionWithResult DomainResult.Failure(
                        DomainError.InvalidStateTransition(
                            "Tagihan dengan histori pembayaran atau status ${calc.status.label} tidak boleh dibebaskan (WAIVED). Waive hanya berlaku untuk tagihan penuh tanpa histori pembayaran."
                        )
                    )
                }

                db.duesAttachmentsAuditQueries.waiveDuesBill(
                    waive_reason = reason,
                    waived_by = actorId,
                    waived_at = waivedAt,
                    id = bill.id
                )

                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = actorId,
                    action = "WAIVE_DUES_BILL",
                    entity_type = "DUES_BILL",
                    entity_id = bill.id,
                    before_json = auditJson("status" to "UNPAID", "amountDue" to bill.amountDue),
                    after_json = auditJson("status" to "WAIVED"),
                    reason = reason,
                    created_at = waivedAt
                )

                val detail = getBillDetail(bill.id, waivedAt.take(10))
                    ?: rollback(DomainResult.Failure(DomainError.DatabaseFailure("Gagal memuat tagihan setelah waive.")))

                DomainResult.Success(detail)
            }
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal membebaskan tagihan: ${e.message}"))
        }
    }
}

private fun id.karangtaruna.kastar.database.Dues_types.toDomain() = DuesType(
    id = id,
    name = name,
    defaultAmount = default_amount,
    frequency = DuesFrequency.fromDb(frequency),
    dueDay = due_day?.toInt(),
    isActive = is_active == 1L,
    createdAt = created_at,
    updatedAt = updated_at
)

private fun id.karangtaruna.kastar.database.Dues_bills.toDomain() = DuesBill(
    id = id,
    memberId = member_id,
    duesTypeId = dues_type_id,
    periodKey = period_key,
    amountDue = amount_due,
    dueDate = due_date,
    statusOverride = status_override,
    waiveReason = waive_reason,
    waivedBy = waived_by,
    waivedAt = waived_at,
    createdAt = created_at,
    createdBy = created_by
)
