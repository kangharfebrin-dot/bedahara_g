package id.karangtaruna.kastar.domain.usecase

import id.karangtaruna.kastar.domain.financial.BalanceCalculator
import id.karangtaruna.kastar.domain.financial.SafeMoneyMath
import id.karangtaruna.kastar.domain.model.*
import id.karangtaruna.kastar.domain.repository.*
import id.karangtaruna.kastar.domain.validation.AppPermission
import id.karangtaruna.kastar.domain.validation.DateAndInputValidator
import id.karangtaruna.kastar.domain.validation.PermissionPolicy

data class PendingAttachmentInput(
    val fileName: String,
    val mimeType: String,
    val bytes: ByteArray
)

data class SaveFinancialTransactionCommand(
    val existingDraftId: String? = null,
    val type: TransactionType,
    val transactionDate: String,
    val amount: Long,
    val primaryAccountId: String,
    val secondaryAccountId: String? = null,
    val categoryId: String? = null,
    val activityId: String? = null,
    val counterparty: String? = null,
    val description: String,
    val notes: String? = null,
    val postImmediately: Boolean = true,
    val idempotencyKey: String? = null,
    val replacesTransactionId: String? = null,
    val allowHistoricalBeforeCutoff: Boolean = false,
    val pendingAttachments: List<PendingAttachmentInput> = emptyList()
)

data class PrefilledTransactionFormState(
    val type: TransactionType,
    val primaryAccountId: String?,
    val secondaryAccountId: String?,
    val categoryId: String?,
    val amount: Long?,
    val description: String
)

class SaveFinancialTransactionUseCase(
    private val organizationRepository: OrganizationRepository,
    private val masterDataRepository: MasterDataRepository,
    private val operationalRepository: OperationalRepository,
    private val transactionRepository: TransactionRepository,
    private val timeAndIdProvider: TimeAndIdProvider
) {
    operator fun invoke(command: SaveFinancialTransactionCommand): DomainResult<Transaction> {
        val policy = organizationRepository.getPolicy()
        val requiredPerm = if (command.postImmediately) {
            AppPermission.POST_TRANSACTIONS
        } else {
            AppPermission.MANAGE_DRAFT_TRANSACTIONS
        }
        val actorCheck = PermissionPolicy.requireOperatorPermission(
            actor = organizationRepository.getActiveOperator(),
            permission = requiredPerm,
            policy = policy
        )
        val actor = when (actorCheck) {
            is DomainResult.Success -> actorCheck.data
            is DomainResult.Failure -> return actorCheck
        }

        if (!command.idempotencyKey.isNullOrBlank()) {
            val existingByKey = transactionRepository.getTransactionByIdempotencyKey(command.idempotencyKey)
            if (existingByKey != null) {
                return DomainResult.Success(existingByKey)
            }
        }

        if (command.type == TransactionType.OPENING_BALANCE) {
            return DomainResult.Failure(
                DomainError.ValidationError("Saldo awal hanya dicatat saat Setup atau Wizard Cut-off khusus.")
            )
        }

        val amountCheck = SafeMoneyMath.validatePositiveAmount(command.amount)
        if (amountCheck is DomainResult.Failure) return amountCheck

        val fieldErrors = mutableMapOf<String, String>()
        if (!DateAndInputValidator.isValidIsoDate(command.transactionDate)) {
            fieldErrors["transactionDate"] = "Tanggal transaksi wajib berformat YYYY-MM-DD yang valid."
        }
        if (command.description.isBlank()) {
            fieldErrors["description"] = "Keterangan transaksi wajib diisi."
        }

        val org = organizationRepository.getOrganization()
        if (!command.allowHistoricalBeforeCutoff && org?.cutOffDate != null && DateAndInputValidator.isValidIsoDate(command.transactionDate)) {
            if (command.transactionDate <= org.cutOffDate) {
                return DomainResult.Failure(
                    DomainError.CutoffViolation(command.transactionDate, org.cutOffDate)
                )
            }
        }

        val lockedPeriod = operationalRepository.findClosedPeriodContainingDate(command.transactionDate)
        if (lockedPeriod != null) {
            return DomainResult.Failure(
                DomainError.PeriodLocked(lockedPeriod.periodKey, command.transactionDate)
            )
        }

        val existingDraft = if (command.existingDraftId != null) {
            val found = transactionRepository.getTransactionById(command.existingDraftId)
                ?: return DomainResult.Failure(DomainError.EntityNotFound("Transaksi", command.existingDraftId))
            if (found.status != TransactionStatus.DRAFT) {
                return DomainResult.Failure(
                    DomainError.InvalidStateTransition(
                        "Transaksi berstatus ${found.status.label} tidak bisa diedit langsung. Gunakan fitur Batalkan (Void) lalu buat pengganti."
                    )
                )
            }
            if (found.type != command.type) {
                return DomainResult.Failure(DomainError.ValidationError("Jenis transaksi pada draft tidak dapat diubah."))
            }
            found
        } else {
            null
        }

        if (command.replacesTransactionId != null) {
            val replaced = transactionRepository.getTransactionById(command.replacesTransactionId)
                ?: return DomainResult.Failure(DomainError.EntityNotFound("Transaksi Lama", command.replacesTransactionId))
            if (replaced.status != TransactionStatus.VOIDED) {
                return DomainResult.Failure(
                    DomainError.InvalidStateTransition("Transaksi lama harus dibatalkan (VOIDED) terlebih dahulu sebelum digantikan.")
                )
            }
        }

        val primaryAccount = masterDataRepository.getCashAccountById(command.primaryAccountId)
        if (primaryAccount == null || !primaryAccount.isActive) {
            fieldErrors["primaryAccountId"] = "Pilih akun kas aktif (akun arsip tidak boleh menerima transaksi baru)."
        }

        var secondaryAccount: CashAccount? = null
        when (command.type) {
            TransactionType.INCOME -> {
                val category = command.categoryId?.let { masterDataRepository.getCategoryById(it) }
                if (category == null || !category.isActive || category.direction != CategoryDirection.INCOME) {
                    fieldErrors["categoryId"] = "Pilih kategori Uang Masuk yang aktif."
                }
            }
            TransactionType.EXPENSE -> {
                val category = command.categoryId?.let { masterDataRepository.getCategoryById(it) }
                if (category == null || !category.isActive || category.direction != CategoryDirection.EXPENSE) {
                    fieldErrors["categoryId"] = "Pilih kategori Uang Keluar yang aktif."
                }
                if (command.activityId != null) {
                    val actSummary = operationalRepository.getActivitySummaryById(command.activityId)
                    if (actSummary == null) {
                        fieldErrors["activityId"] = "Kegiatan tidak ditemukan."
                    } else if (
                        command.postImmediately &&
                        actSummary.totalPlannedBudget > 0L &&
                        SafeMoneyMath.addExact(actSummary.totalRealizedExpense, command.amount) > actSummary.totalPlannedBudget &&
                        command.notes.isNullOrBlank()
                    ) {
                        fieldErrors["notes"] = "Pengeluaran melewati RAB kegiatan '${actSummary.activity.name}'. Isi alasan pada Catatan."
                    }
                }
            }
            TransactionType.TRANSFER -> {
                secondaryAccount = command.secondaryAccountId?.let { masterDataRepository.getCashAccountById(it) }
                if (secondaryAccount == null || !secondaryAccount.isActive) {
                    fieldErrors["secondaryAccountId"] = "Pilih akun kas tujuan yang aktif."
                } else if (secondaryAccount.id == command.primaryAccountId) {
                    fieldErrors["secondaryAccountId"] = "Akun asal dan akun tujuan harus berbeda."
                }
            }
            TransactionType.OPENING_BALANCE -> Unit
        }

        if (fieldErrors.isNotEmpty()) {
            return DomainResult.Failure(DomainError.ValidationError(fieldErrors.values.first(), fieldErrors))
        }

        if (command.postImmediately && command.type == TransactionType.EXPENSE && policy.requireExpenseAttachment) {
            if (command.amount >= policy.expenseAttachmentMinAmount) {
                val existingAtts = existingDraft?.let {
                    transactionRepository.getAttachmentsForOwner(AttachmentOwnerType.TRANSACTION, it.id).size
                } ?: 0
                if (existingAtts + command.pendingAttachments.size == 0) {
                    return DomainResult.Failure(
                        DomainError.ValidationError(
                            "Bukti transaksi wajib dilampirkan untuk pengeluaran >= Rp${policy.expenseAttachmentMinAmount}.",
                            mapOf("attachments" to "Lampirkan foto/berkas bukti.")
                        )
                    )
                }
            }
        }

        val nowUtc = timeAndIdProvider.newUuid().let { timeAndIdProvider.nowUtcIso() }
        val txId = existingDraft?.id ?: timeAndIdProvider.newUuid()
        val txCode = existingDraft?.code ?: transactionRepository.generateNextTransactionCode(command.type, command.transactionDate)

        val entries = when (command.type) {
            TransactionType.INCOME -> listOf(
                LedgerEntry(timeAndIdProvider.newUuid(), txId, command.primaryAccountId, LedgerDirection.IN, command.amount, nowUtc)
            )
            TransactionType.EXPENSE -> listOf(
                LedgerEntry(timeAndIdProvider.newUuid(), txId, command.primaryAccountId, LedgerDirection.OUT, command.amount, nowUtc)
            )
            TransactionType.TRANSFER -> listOf(
                LedgerEntry(timeAndIdProvider.newUuid(), txId, command.primaryAccountId, LedgerDirection.OUT, command.amount, nowUtc),
                LedgerEntry(timeAndIdProvider.newUuid(), txId, command.secondaryAccountId!!, LedgerDirection.IN, command.amount, nowUtc)
            )
            TransactionType.OPENING_BALANCE -> emptyList()
        }

        val structureCheck = BalanceCalculator.validateLedgerStructure(command.type, command.amount, entries)
        if (structureCheck is DomainResult.Failure) return structureCheck

        // Validasi saldo berjalan kronologis (Tahap 2 #5, TV-011) termasuk untuk tanggal mundur!
        if (command.postImmediately &&
            (command.type == TransactionType.EXPENSE || command.type == TransactionType.TRANSFER) &&
            !policy.allowNegativeBalance
        ) {
            val existingMovements = transactionRepository.getPostedLedgerMovements()
            val simulatedMovement = PostedLedgerMovement(
                entryId = entries.first { it.direction == LedgerDirection.OUT }.id,
                transactionId = txId,
                transactionCode = txCode,
                transactionType = command.type,
                transactionPurpose = TransactionPurpose.OPERATIONAL,
                accountId = primaryAccount!!.id,
                direction = LedgerDirection.OUT,
                amount = command.amount,
                categoryId = command.categoryId,
                activityId = command.activityId,
                transactionDate = command.transactionDate,
                counterparty = command.counterparty,
                description = command.description.trim(),
                transactionCreatedAt = nowUtc,
                entryCreatedAt = nowUtc
            )
            val chronoCheck = BalanceCalculator.validateChronologicalAccountBalance(
                accountId = primaryAccount.id,
                accountName = primaryAccount.name,
                existingPostedMovements = existingMovements,
                additionalMovements = listOf(simulatedMovement),
                allowNegativeBalance = false
            )
            if (chronoCheck is DomainResult.Failure) return chronoCheck
        }

        val status = if (command.postImmediately) TransactionStatus.POSTED else TransactionStatus.DRAFT
        val transaction = Transaction(
            id = txId,
            code = txCode,
            type = command.type,
            purpose = TransactionPurpose.OPERATIONAL,
            status = status,
            categoryId = if (command.type == TransactionType.TRANSFER) null else command.categoryId,
            activityId = if (command.type == TransactionType.EXPENSE) command.activityId else null,
            transactionDate = command.transactionDate,
            amount = command.amount,
            counterparty = command.counterparty?.trim()?.ifEmpty { null },
            description = command.description.trim(),
            notes = command.notes?.trim()?.ifEmpty { null },
            idempotencyKey = command.idempotencyKey,
            replacesTransactionId = command.replacesTransactionId,
            cashCountId = null,
            createdBy = existingDraft?.createdBy ?: actor.id,
            createdAt = existingDraft?.createdAt ?: nowUtc,
            updatedAt = nowUtc,
            postedAt = if (command.postImmediately) nowUtc else null
        )

        val auditAction = when {
            command.postImmediately && existingDraft != null -> "UPDATE_AND_POST_${command.type.name}"
            command.postImmediately -> "POST_${command.type.name}"
            existingDraft != null -> "UPDATE_DRAFT_${command.type.name}"
            else -> "CREATE_DRAFT_${command.type.name}"
        }

        val saved = transactionRepository.saveTransactionAtomically(
            transaction = transaction,
            entries = entries,
            isUpdateDraft = existingDraft != null,
            actorId = actor.id,
            auditAction = auditAction
        )

        if (saved is DomainResult.Success && command.pendingAttachments.isNotEmpty()) {
            for (att in command.pendingAttachments) {
                val res = transactionRepository.addAttachment(
                    ownerType = AttachmentOwnerType.TRANSACTION,
                    ownerId = txId,
                    fileName = att.fileName,
                    mimeType = att.mimeType,
                    bytes = att.bytes,
                    actorId = actor.id
                )
                if (res is DomainResult.Failure) return res
            }
        }

        return saved
    }
}

class PostDraftTransactionUseCase(
    private val organizationRepository: OrganizationRepository,
    private val masterDataRepository: MasterDataRepository,
    private val operationalRepository: OperationalRepository,
    private val transactionRepository: TransactionRepository,
    private val timeAndIdProvider: TimeAndIdProvider
) {
    operator fun invoke(transactionId: String): DomainResult<Transaction> {
        val policy = organizationRepository.getPolicy()
        val actorCheck = PermissionPolicy.requireOperatorPermission(
            actor = organizationRepository.getActiveOperator(),
            permission = AppPermission.POST_TRANSACTIONS,
            policy = policy
        )
        val actor = when (actorCheck) {
            is DomainResult.Success -> actorCheck.data
            is DomainResult.Failure -> return actorCheck
        }

        val tx = transactionRepository.getTransactionById(transactionId)
            ?: return DomainResult.Failure(DomainError.EntityNotFound("Transaksi", transactionId))
        if (tx.status != TransactionStatus.DRAFT) {
            return DomainResult.Failure(
                DomainError.InvalidStateTransition("Hanya transaksi Draft yang dapat diposting.")
            )
        }

        val org = organizationRepository.getOrganization()
        if (org?.cutOffDate != null && tx.transactionDate <= org.cutOffDate) {
            return DomainResult.Failure(DomainError.CutoffViolation(tx.transactionDate, org.cutOffDate))
        }

        val lockedPeriod = operationalRepository.findClosedPeriodContainingDate(tx.transactionDate)
        if (lockedPeriod != null) {
            return DomainResult.Failure(DomainError.PeriodLocked(lockedPeriod.periodKey, tx.transactionDate))
        }

        val entries = transactionRepository.getLedgerEntriesForTransaction(tx.id)
        val structureCheck = BalanceCalculator.validateLedgerStructure(tx.type, tx.amount, entries)
        if (structureCheck is DomainResult.Failure) return structureCheck

        val existingMovements = transactionRepository.getPostedLedgerMovements()
        val nowUtc = timeAndIdProvider.nowUtcIso()

        for (entry in entries) {
            val acc = masterDataRepository.getCashAccountById(entry.accountId)
            if (acc == null || !acc.isActive) {
                return DomainResult.Failure(
                    DomainError.ValidationError("Akun kas pada transaksi sudah tidak aktif.")
                )
            }
            if (entry.direction == LedgerDirection.OUT && !policy.allowNegativeBalance) {
                val sim = PostedLedgerMovement(
                    entryId = entry.id,
                    transactionId = tx.id,
                    transactionCode = tx.code,
                    transactionType = tx.type,
                    transactionPurpose = tx.purpose,
                    accountId = acc.id,
                    direction = LedgerDirection.OUT,
                    amount = entry.amount,
                    categoryId = tx.categoryId,
                    activityId = tx.activityId,
                    transactionDate = tx.transactionDate,
                    counterparty = tx.counterparty,
                    description = tx.description,
                    transactionCreatedAt = nowUtc,
                    entryCreatedAt = entry.createdAt
                )
                val chronoCheck = BalanceCalculator.validateChronologicalAccountBalance(
                    accountId = acc.id,
                    accountName = acc.name,
                    existingPostedMovements = existingMovements,
                    additionalMovements = listOf(sim),
                    allowNegativeBalance = false
                )
                if (chronoCheck is DomainResult.Failure) return chronoCheck
            }
        }

        return transactionRepository.postDraftTransactionAtomically(tx.id, nowUtc, actor.id)
    }
}

class VoidTransactionUseCase(
    private val organizationRepository: OrganizationRepository,
    private val masterDataRepository: MasterDataRepository,
    private val operationalRepository: OperationalRepository,
    private val transactionRepository: TransactionRepository,
    private val timeAndIdProvider: TimeAndIdProvider
) {
    operator fun invoke(transactionId: String, reason: String): DomainResult<Transaction> {
        val policy = organizationRepository.getPolicy()
        val actorCheck = PermissionPolicy.requireOperatorPermission(
            actor = organizationRepository.getActiveOperator(),
            permission = AppPermission.VOID_TRANSACTIONS,
            policy = policy
        )
        val actor = when (actorCheck) {
            is DomainResult.Success -> actorCheck.data
            is DomainResult.Failure -> return actorCheck
        }

        val trimmedReason = reason.trim()
        if (trimmedReason.length < 3) {
            return DomainResult.Failure(
                DomainError.ValidationError(
                    "Alasan pembatalan (void) wajib diisi minimal 3 karakter.",
                    mapOf("reason" to "Isi alasan pembatalan dengan jelas.")
                )
            )
        }

        val tx = transactionRepository.getTransactionById(transactionId)
            ?: return DomainResult.Failure(DomainError.EntityNotFound("Transaksi", transactionId))
        if (tx.status != TransactionStatus.POSTED) {
            return DomainResult.Failure(
                DomainError.InvalidStateTransition("Hanya transaksi Tercatat (Posted) yang dapat dibatalkan (Void).")
            )
        }
        if (tx.type == TransactionType.OPENING_BALANCE) {
            return DomainResult.Failure(
                DomainError.InvalidStateTransition("Transaksi Saldo Awal Cut-off tidak dapat di-void melalui form biasa.")
            )
        }

        val lockedPeriod = operationalRepository.findClosedPeriodContainingDate(tx.transactionDate)
        if (lockedPeriod != null) {
            return DomainResult.Failure(DomainError.PeriodLocked(lockedPeriod.periodKey, tx.transactionDate))
        }

        // Pastikan pembatalan transaksi IN tidak membuat saldo berjalan kronologis di masa sesudahnya menjadi negatif (TV-015)
        if (!policy.allowNegativeBalance) {
            val entries = transactionRepository.getLedgerEntriesForTransaction(tx.id)
            val existingMovements = transactionRepository.getPostedLedgerMovements()
            for (entry in entries) {
                if (entry.direction == LedgerDirection.IN) {
                    val acc = masterDataRepository.getCashAccountById(entry.accountId)
                    val chronoCheck = BalanceCalculator.validateChronologicalAccountBalance(
                        accountId = entry.accountId,
                        accountName = acc?.name ?: entry.accountId,
                        existingPostedMovements = existingMovements,
                        excludedTransactionIds = setOf(tx.id),
                        allowNegativeBalance = false
                    )
                    if (chronoCheck is DomainResult.Failure) {
                        return DomainResult.Failure(
                            DomainError.InvalidStateTransition(
                                "Pembatalan pemasukan ini ditolak karena dana tersebut sudah terpakai pada pengeluaran sesudahnya (${chronoCheck.error.message}). Batalkan pengeluaran terkait atau masukkan pemasukan pengganti terlebih dahulu."
                            )
                        )
                    }
                }
            }
        }

        return transactionRepository.voidTransactionAtomically(
            transactionId = tx.id,
            voidedAt = timeAndIdProvider.nowUtcIso(),
            actorId = actor.id,
            reason = trimmedReason
        )
    }
}

class DeleteDraftTransactionUseCase(
    private val organizationRepository: OrganizationRepository,
    private val transactionRepository: TransactionRepository
) {
    operator fun invoke(transactionId: String): DomainResult<Unit> {
        val actorCheck = PermissionPolicy.requireOperatorPermission(
            actor = organizationRepository.getActiveOperator(),
            permission = AppPermission.MANAGE_DRAFT_TRANSACTIONS,
            policy = organizationRepository.getPolicy()
        )
        val actor = when (actorCheck) {
            is DomainResult.Success -> actorCheck.data
            is DomainResult.Failure -> return actorCheck
        }

        val tx = transactionRepository.getTransactionById(transactionId)
            ?: return DomainResult.Failure(DomainError.EntityNotFound("Transaksi", transactionId))
        if (tx.status != TransactionStatus.DRAFT) {
            return DomainResult.Failure(
                DomainError.InvalidStateTransition("Transaksi Tercatat/Void dilarang dihapus permanen.")
            )
        }
        return transactionRepository.deleteDraftTransactionAtomically(tx.id, actor.id)
    }
}

/**
 * Tahap 6 #7: Template HANYA mengisi form (prefill), tidak pernah langsung memposting transaksi.
 */
class ApplyTransactionTemplateUseCase {
    operator fun invoke(template: TransactionTemplate): PrefilledTransactionFormState {
        return PrefilledTransactionFormState(
            type = template.type,
            primaryAccountId = template.defaultAccountId,
            secondaryAccountId = template.secondaryAccountId,
            categoryId = template.categoryId,
            amount = template.defaultAmount,
            description = template.defaultDescription
        )
    }
}
