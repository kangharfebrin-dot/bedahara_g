package id.karangtaruna.kastar.data.repository

import id.karangtaruna.kastar.database.BendaharaDatabase
import id.karangtaruna.kastar.domain.financial.BalanceCalculator
import id.karangtaruna.kastar.domain.model.*
import id.karangtaruna.kastar.domain.repository.TimeAndIdProvider
import id.karangtaruna.kastar.domain.repository.TransactionRepository
import id.karangtaruna.kastar.platform.PrivateAttachmentStorage
import id.karangtaruna.kastar.security.CryptoPrimitives

class SqlDelightTransactionRepository(
    private val db: BendaharaDatabase,
    private val attachmentStorage: PrivateAttachmentStorage,
    private val timeAndIdProvider: TimeAndIdProvider
) : TransactionRepository {

    override fun getAllTransactions(): List<Transaction> =
        db.transactionsAndActivitiesQueries.selectAllTransactions().executeAsList().map { it.toDomain() }

    override fun getTransactionById(id: String): Transaction? =
        db.transactionsAndActivitiesQueries.selectTransactionById(id).executeAsOneOrNull()?.toDomain()

    override fun getTransactionByIdempotencyKey(key: String): Transaction? =
        db.transactionsAndActivitiesQueries.selectTransactionByIdempotencyKey(key).executeAsOneOrNull()?.toDomain()

    override fun getLedgerEntriesForTransaction(transactionId: String): List<LedgerEntry> =
        db.transactionsAndActivitiesQueries.selectLedgerEntriesByTransaction(transactionId).executeAsList()
            .map { it.toDomain() }

    override fun getAllLedgerEntries(): List<LedgerEntry> =
        db.transactionsAndActivitiesQueries.selectAllLedgerEntries().executeAsList().map { it.toDomain() }

    override fun getPostedLedgerMovements(): List<PostedLedgerMovement> {
        return db.transactionsAndActivitiesQueries.selectPostedLedgerEntriesWithTransaction()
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
    }

    override fun getTransactionDetail(id: String): TransactionDetail? {
        val tx = getTransactionById(id) ?: return null
        val accounts = db.masterDataQueries.selectAllCashAccounts().executeAsList().associateBy { it.id }
        val categories = db.masterDataQueries.selectAllCategories().executeAsList().associateBy { it.id }
        val activities = db.transactionsAndActivitiesQueries.selectAllActivities().executeAsList().associateBy { it.id }
        return buildDetail(tx, accounts, categories, activities)
    }

    override fun getRecentTransactionDetails(limit: Int): List<TransactionDetail> {
        val txs = db.transactionsAndActivitiesQueries.selectRecentTransactions(limit.toLong())
            .executeAsList().map { it.toDomain() }
        val accounts = db.masterDataQueries.selectAllCashAccounts().executeAsList().associateBy { it.id }
        val categories = db.masterDataQueries.selectAllCategories().executeAsList().associateBy { it.id }
        val activities = db.transactionsAndActivitiesQueries.selectAllActivities().executeAsList().associateBy { it.id }
        return txs.map { buildDetail(it, accounts, categories, activities) }
    }

    private fun buildDetail(
        tx: Transaction,
        accounts: Map<String, id.karangtaruna.kastar.database.Cash_accounts>,
        categories: Map<String, id.karangtaruna.kastar.database.Categories>,
        activities: Map<String, id.karangtaruna.kastar.database.Activities>
    ): TransactionDetail {
        val entries = getLedgerEntriesForTransaction(tx.id)
        val primaryName: String
        val secondaryName: String?
        if (tx.type == TransactionType.TRANSFER) {
            val outEntry = entries.firstOrNull { it.direction == LedgerDirection.OUT }
            val inEntry = entries.firstOrNull { it.direction == LedgerDirection.IN }
            primaryName = outEntry?.let { accounts[it.accountId]?.name } ?: "-"
            secondaryName = inEntry?.let { accounts[it.accountId]?.name }
        } else {
            primaryName = entries.firstOrNull()?.let { accounts[it.accountId]?.name } ?: "-"
            secondaryName = null
        }
        val attachments = getAttachmentsForOwner(AttachmentOwnerType.TRANSACTION, tx.id)
        return TransactionDetail(
            transaction = tx,
            entries = entries,
            primaryAccountName = primaryName,
            secondaryAccountName = secondaryName,
            categoryName = tx.categoryId?.let { categories[it]?.name },
            activityName = tx.activityId?.let { activities[it]?.name },
            attachments = attachments
        )
    }

    override fun generateNextTransactionCode(type: TransactionType, date: String): String {
        val compactDate = date.replace("-", "")
        val prefix = "${type.codePrefix}-$compactDate-"
        var seq = db.transactionsAndActivitiesQueries.countTransactionsByPrefix(prefix).executeAsOne() + 1L
        var candidate = "$prefix${seq.toString().padStart(4, '0')}"
        while (db.transactionsAndActivitiesQueries.selectTransactionByCode(candidate).executeAsOneOrNull() != null) {
            seq++
            candidate = "$prefix${seq.toString().padStart(4, '0')}"
        }
        return candidate
    }

    override fun saveTransactionAtomically(
        transaction: Transaction,
        entries: List<LedgerEntry>,
        isUpdateDraft: Boolean,
        actorId: String,
        auditAction: String
    ): DomainResult<Transaction> {
        return try {
            db.transactionWithResult {
                if (!transaction.idempotencyKey.isNullOrBlank()) {
                    val existingByKey = db.transactionsAndActivitiesQueries
                        .selectTransactionByIdempotencyKey(transaction.idempotencyKey)
                        .executeAsOneOrNull()
                    if (existingByKey != null) {
                        return@transactionWithResult DomainResult.Success(existingByKey.toDomain())
                    }
                }

                val ledgerCheck = BalanceCalculator.validateLedgerStructure(
                    type = transaction.type,
                    headerAmount = transaction.amount,
                    entries = entries
                )
                if (ledgerCheck is DomainResult.Failure) {
                    rollback(ledgerCheck)
                }

                if (isUpdateDraft) {
                    db.transactionsAndActivitiesQueries.updateDraftTransaction(
                        category_id = transaction.categoryId,
                        activity_id = transaction.activityId,
                        transaction_date = transaction.transactionDate,
                        amount = transaction.amount,
                        counterparty = transaction.counterparty,
                        description = transaction.description,
                        notes = transaction.notes,
                        updated_at = transaction.updatedAt,
                        id = transaction.id
                    )
                    if (transaction.status == TransactionStatus.POSTED) {
                        db.transactionsAndActivitiesQueries.markTransactionPosted(
                            posted_at = transaction.postedAt ?: transaction.updatedAt,
                            updated_at = transaction.updatedAt,
                            id = transaction.id
                        )
                    }
                    db.transactionsAndActivitiesQueries.deleteLedgerEntriesByTransaction(transaction.id)
                } else {
                    db.transactionsAndActivitiesQueries.insertTransaction(
                        id = transaction.id,
                        code = transaction.code,
                        type = transaction.type.dbValue,
                        purpose = transaction.purpose.dbValue,
                        status = transaction.status.dbValue,
                        category_id = transaction.categoryId,
                        activity_id = transaction.activityId,
                        transaction_date = transaction.transactionDate,
                        amount = transaction.amount,
                        counterparty = transaction.counterparty,
                        description = transaction.description,
                        notes = transaction.notes,
                        idempotency_key = transaction.idempotencyKey,
                        replaces_transaction_id = transaction.replacesTransactionId,
                        cash_count_id = transaction.cashCountId,
                        created_by = transaction.createdBy,
                        created_at = transaction.createdAt,
                        updated_at = transaction.updatedAt,
                        posted_at = transaction.postedAt,
                        voided_at = transaction.voidedAt,
                        voided_by = transaction.voidedBy,
                        void_reason = transaction.voidReason
                    )
                }

                for (entry in entries) {
                    db.transactionsAndActivitiesQueries.insertLedgerEntry(
                        id = entry.id,
                        transaction_id = transaction.id,
                        account_id = entry.accountId,
                        direction = entry.direction.dbValue,
                        amount = entry.amount,
                        created_at = entry.createdAt
                    )
                }

                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = actorId,
                    action = auditAction,
                    entity_type = "TRANSACTION",
                    entity_id = transaction.id,
                    before_json = null,
                    after_json = auditJson(
                        "code" to transaction.code,
                        "type" to transaction.type.dbValue,
                        "purpose" to transaction.purpose.dbValue,
                        "status" to transaction.status.dbValue,
                        "amount" to transaction.amount,
                        "date" to transaction.transactionDate,
                        "replacesId" to transaction.replacesTransactionId
                    ),
                    reason = null,
                    created_at = transaction.updatedAt
                )

                DomainResult.Success(transaction)
            }
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal menyimpan transaksi secara atomik: ${e.message}"))
        }
    }

    override fun postDraftTransactionAtomically(
        transactionId: String,
        postedAt: String,
        actorId: String
    ): DomainResult<Transaction> {
        return try {
            db.transactionWithResult {
                val existing = db.transactionsAndActivitiesQueries.selectTransactionById(transactionId)
                    .executeAsOneOrNull()?.toDomain()
                    ?: return@transactionWithResult DomainResult.Failure(DomainError.EntityNotFound("Transaksi", transactionId))

                if (existing.status != TransactionStatus.DRAFT) {
                    return@transactionWithResult DomainResult.Failure(
                        DomainError.InvalidStateTransition("Transaksi bukan berstatus Draft.")
                    )
                }

                db.transactionsAndActivitiesQueries.markTransactionPosted(
                    posted_at = postedAt,
                    updated_at = postedAt,
                    id = transactionId
                )

                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = actorId,
                    action = "POST_DRAFT_${existing.type.dbValue}",
                    entity_type = "TRANSACTION",
                    entity_id = transactionId,
                    before_json = auditJson("status" to "DRAFT"),
                    after_json = auditJson("status" to "POSTED", "amount" to existing.amount),
                    reason = null,
                    created_at = postedAt
                )

                DomainResult.Success(
                    existing.copy(
                        status = TransactionStatus.POSTED,
                        postedAt = postedAt,
                        updatedAt = postedAt
                    )
                )
            }
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal memposting draft transaksi: ${e.message}"))
        }
    }

    override fun voidTransactionAtomically(
        transactionId: String,
        voidedAt: String,
        actorId: String,
        reason: String
    ): DomainResult<Transaction> {
        return try {
            db.transactionWithResult {
                val existing = db.transactionsAndActivitiesQueries.selectTransactionById(transactionId)
                    .executeAsOneOrNull()?.toDomain()
                    ?: return@transactionWithResult DomainResult.Failure(DomainError.EntityNotFound("Transaksi", transactionId))

                if (existing.status != TransactionStatus.POSTED) {
                    return@transactionWithResult DomainResult.Failure(
                        DomainError.InvalidStateTransition("Hanya transaksi POSTED yang dapat di-void.")
                    )
                }

                db.transactionsAndActivitiesQueries.markTransactionVoided(
                    voided_at = voidedAt,
                    voided_by = actorId,
                    void_reason = reason,
                    updated_at = voidedAt,
                    id = transactionId
                )

                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = actorId,
                    action = "VOID_TRANSACTION",
                    entity_type = "TRANSACTION",
                    entity_id = transactionId,
                    before_json = auditJson("status" to "POSTED", "amount" to existing.amount, "code" to existing.code),
                    after_json = auditJson("status" to "VOIDED"),
                    reason = reason,
                    created_at = voidedAt
                )

                DomainResult.Success(
                    existing.copy(
                        status = TransactionStatus.VOIDED,
                        voidedAt = voidedAt,
                        voidedBy = actorId,
                        voidReason = reason,
                        updatedAt = voidedAt
                    )
                )
            }
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal membatalkan (void) transaksi: ${e.message}"))
        }
    }

    override fun deleteDraftTransactionAtomically(transactionId: String, actorId: String): DomainResult<Unit> {
        return try {
            val nowUtc = timeAndIdProvider.nowUtcIso()
            db.transactionWithResult {
                val existing = db.transactionsAndActivitiesQueries.selectTransactionById(transactionId)
                    .executeAsOneOrNull()?.toDomain()
                    ?: return@transactionWithResult DomainResult.Failure(DomainError.EntityNotFound("Transaksi", transactionId))
                if (existing.status != TransactionStatus.DRAFT) {
                    return@transactionWithResult DomainResult.Failure(
                        DomainError.InvalidStateTransition("Transaksi POSTED/VOIDED dilarang dihapus permanen.")
                    )
                }

                val attachments = getAttachmentsForOwner(AttachmentOwnerType.TRANSACTION, transactionId)
                db.duesAttachmentsAuditQueries.deleteAttachmentsByOwner("TRANSACTION", transactionId)
                db.transactionsAndActivitiesQueries.deleteLedgerEntriesByTransaction(transactionId)
                db.transactionsAndActivitiesQueries.deleteDraftTransactionById(transactionId)

                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = actorId,
                    action = "DELETE_DRAFT",
                    entity_type = "TRANSACTION",
                    entity_id = transactionId,
                    before_json = auditJson("code" to existing.code, "amount" to existing.amount),
                    after_json = null,
                    reason = null,
                    created_at = nowUtc
                )

                for (att in attachments) {
                    attachmentStorage.deleteAttachment(att.relativePath)
                }

                DomainResult.Success(Unit)
            }
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal menghapus draft: ${e.message}"))
        }
    }

    override fun getAttachmentsForOwner(ownerType: AttachmentOwnerType, ownerId: String): List<Attachment> {
        return db.duesAttachmentsAuditQueries.selectAttachmentsByOwner(ownerType.dbValue, ownerId)
            .executeAsList()
            .map { row ->
                Attachment(
                    id = row.id,
                    ownerType = AttachmentOwnerType.fromDb(row.owner_type),
                    ownerId = row.owner_id,
                    fileName = row.file_name,
                    relativePath = row.relative_path,
                    mimeType = row.mime_type,
                    sizeBytes = row.size_bytes,
                    sha256 = row.sha256,
                    createdAt = row.created_at
                )
            }
    }

    override fun addAttachment(
        ownerType: AttachmentOwnerType,
        ownerId: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        actorId: String
    ): DomainResult<Attachment> {
        return try {
            val id = timeAndIdProvider.newUuid()
            val safeFileName = fileName.replace(Regex("""[^A-Za-z0-9._-]"""), "_").take(64).ifBlank { "bukti.jpg" }
            val relativePath = PrivateAttachmentStorage.sanitizeRelativePath("attachments/${ownerType.dbValue.lowercase()}/$id-$safeFileName")
            val sha256 = CryptoPrimitives.sha256Hex(bytes)
            val nowUtc = timeAndIdProvider.nowUtcIso()

            attachmentStorage.writeAttachment(relativePath, bytes)
            db.transaction {
                db.duesAttachmentsAuditQueries.insertAttachment(
                    id = id,
                    owner_type = ownerType.dbValue,
                    owner_id = ownerId,
                    file_name = safeFileName,
                    relative_path = relativePath,
                    mime_type = mimeType,
                    size_bytes = bytes.size.toLong(),
                    sha256 = sha256,
                    created_at = nowUtc
                )
                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = actorId,
                    action = "ADD_ATTACHMENT",
                    entity_type = ownerType.dbValue,
                    entity_id = ownerId,
                    before_json = null,
                    after_json = auditJson("fileName" to safeFileName, "sizeBytes" to bytes.size, "sha256" to sha256),
                    reason = null,
                    created_at = nowUtc
                )
            }
            DomainResult.Success(
                Attachment(
                    id = id,
                    ownerType = ownerType,
                    ownerId = ownerId,
                    fileName = safeFileName,
                    relativePath = relativePath,
                    mimeType = mimeType,
                    sizeBytes = bytes.size.toLong(),
                    sha256 = sha256,
                    createdAt = nowUtc
                )
            )
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal menyimpan lampiran bukti: ${e.message}"))
        }
    }

    override fun removeAttachment(attachmentId: String, actorId: String): DomainResult<Unit> {
        return try {
            val row = db.duesAttachmentsAuditQueries.selectAttachmentById(attachmentId).executeAsOneOrNull()
                ?: return DomainResult.Failure(DomainError.EntityNotFound("Lampiran", attachmentId))
            val nowUtc = timeAndIdProvider.nowUtcIso()
            db.transaction {
                db.duesAttachmentsAuditQueries.deleteAttachmentById(attachmentId)
                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = actorId,
                    action = "REMOVE_ATTACHMENT",
                    entity_type = row.owner_type,
                    entity_id = row.owner_id,
                    before_json = auditJson("fileName" to row.file_name),
                    after_json = null,
                    reason = null,
                    created_at = nowUtc
                )
            }
            attachmentStorage.deleteAttachment(row.relative_path)
            DomainResult.Success(Unit)
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal menghapus lampiran: ${e.message}"))
        }
    }

    override fun getAllTemplates(): List<TransactionTemplate> {
        return db.transactionsAndActivitiesQueries.selectAllTransactionTemplates().executeAsList().map { row ->
            TransactionTemplate(
                id = row.id,
                name = row.name,
                type = TransactionType.fromDb(row.type),
                categoryId = row.category_id,
                defaultAccountId = row.default_account_id,
                secondaryAccountId = row.secondary_account_id,
                defaultDescription = row.default_description,
                defaultAmount = row.default_amount,
                sortOrder = row.sort_order.toInt(),
                createdAt = row.created_at,
                updatedAt = row.updated_at
            )
        }
    }

    override fun saveTemplate(template: TransactionTemplate, isNew: Boolean, actorId: String): DomainResult<TransactionTemplate> {
        return try {
            db.transaction {
                if (isNew) {
                    db.transactionsAndActivitiesQueries.insertTransactionTemplate(
                        id = template.id,
                        name = template.name,
                        type = template.type.dbValue,
                        category_id = template.categoryId,
                        default_account_id = template.defaultAccountId,
                        secondary_account_id = template.secondaryAccountId,
                        default_description = template.defaultDescription,
                        default_amount = template.defaultAmount,
                        sort_order = template.sortOrder.toLong(),
                        created_at = template.createdAt,
                        updated_at = template.updatedAt
                    )
                } else {
                    db.transactionsAndActivitiesQueries.updateTransactionTemplate(
                        name = template.name,
                        type = template.type.dbValue,
                        category_id = template.categoryId,
                        default_account_id = template.defaultAccountId,
                        secondary_account_id = template.secondaryAccountId,
                        default_description = template.defaultDescription,
                        default_amount = template.defaultAmount,
                        sort_order = template.sortOrder.toLong(),
                        updated_at = template.updatedAt,
                        id = template.id
                    )
                }
            }
            DomainResult.Success(template)
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal menyimpan template transaksi: ${e.message}"))
        }
    }

    override fun deleteTemplate(templateId: String, actorId: String): DomainResult<Unit> {
        return try {
            db.transactionsAndActivitiesQueries.deleteTransactionTemplateById(templateId)
            DomainResult.Success(Unit)
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal menghapus template: ${e.message}"))
        }
    }
}

internal fun id.karangtaruna.kastar.database.Transactions.toDomain() = Transaction(
    id = id,
    code = code,
    type = TransactionType.fromDb(type),
    purpose = TransactionPurpose.fromDb(purpose),
    status = TransactionStatus.fromDb(status),
    categoryId = category_id,
    activityId = activity_id,
    transactionDate = transaction_date,
    amount = amount,
    counterparty = counterparty,
    description = description,
    notes = notes,
    idempotencyKey = idempotency_key,
    replacesTransactionId = replaces_transaction_id,
    cashCountId = cash_count_id,
    createdBy = created_by,
    createdAt = created_at,
    updatedAt = updated_at,
    postedAt = posted_at,
    voidedAt = voided_at,
    voidedBy = voided_by,
    voidReason = void_reason
)

internal fun id.karangtaruna.kastar.database.Ledger_entries.toDomain() = LedgerEntry(
    id = id,
    transactionId = transaction_id,
    accountId = account_id,
    direction = LedgerDirection.fromDb(direction),
    amount = amount,
    createdAt = created_at
)
