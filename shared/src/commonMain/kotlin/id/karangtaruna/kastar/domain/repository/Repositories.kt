package id.karangtaruna.kastar.domain.repository

import id.karangtaruna.kastar.domain.model.*

interface TimeAndIdProvider {
    fun nowUtcIso(): String
    fun nowEpochSeconds(): Long
    fun todayLocalDate(): String // Asia/Jakarta YYYY-MM-DD
    fun newUuid(): String
}

data class GenerateBillsResult(
    val createdCount: Int,
    val skippedExistingCount: Int
)

data class CreatedBackupPackage(
    val historyId: String,
    val suggestedFileName: String,
    val archiveBytes: ByteArray,
    val sha256Checksum: String,
    val preview: BackupPreview
)

data class CsvRowPreviewItem(
    val rowNumber: Int,
    val status: String, // VALID, INVALID, DUPLICATE, CUTOFF_REJECTED
    val summary: String,
    val errorMessage: String? = null
)

data class CsvImportPreview(
    val importType: CsvImportType,
    val fileName: String,
    val fileSha256: String,
    val totalRows: Int,
    val validRows: Int,
    val invalidRows: Int,
    val duplicateRows: Int,
    val cutoffRejectedRows: Int,
    val canCommit: Boolean,
    val blockingReason: String? = null,
    val rows: List<CsvRowPreviewItem>
)

data class CsvImportCommitResult(
    val batchId: String,
    val importType: CsvImportType,
    val committedCount: Int,
    val duplicateSkippedCount: Int
)

interface OrganizationRepository {
    fun getOrganization(): Organization?
    fun getActiveOperator(): LocalUser?
    fun getAllUsers(): List<LocalUser>
    fun getPolicy(): OrganizationPolicy
    fun updatePolicy(policy: OrganizationPolicy, actorId: String): DomainResult<OrganizationPolicy>
    fun setupSingleTreasurerAtomically(
        organization: Organization,
        operator: LocalUser,
        primaryAccount: CashAccount,
        openingTransaction: Transaction?,
        openingLedgerEntry: LedgerEntry?,
        defaultCategories: List<Category>,
        defaultDuesTypes: List<DuesType>
    ): DomainResult<Organization>
    fun updateOrganizationProfile(organization: Organization, operatorName: String, actorId: String): DomainResult<Organization>
    fun migrateToSingleOperator(selectedUserId: String? = null): DomainResult<LocalUser>
    fun updateOperatorPin(operatorId: String, newHash: String, newSalt: String, nowUtc: String): DomainResult<Unit>
    fun recordOperatorUnlock(operatorId: String, nowUtc: String)
    fun getAuditLogs(entityType: String? = null, entityId: String? = null, limit: Int = 200): List<AuditLogEntry>
}

interface MasterDataRepository {
    fun getAllMembers(): List<Member>
    fun searchMembers(query: String = "", statusFilter: MemberStatus? = null): List<Member>
    fun getMemberById(id: String): Member?
    fun getMemberByNumber(memberNumber: String): Member?
    fun saveMember(member: Member, isNew: Boolean, actorId: String): DomainResult<Member>
    fun archiveOrDeleteMember(memberId: String, nowUtc: String, actorId: String): DomainResult<Unit>

    fun getAllCashAccounts(activeOnly: Boolean = false): List<CashAccount>
    fun getCashAccountById(id: String): CashAccount?
    fun getAccountBalances(): List<CashAccountWithBalance>
    fun getSingleAccountBalance(accountId: String): Long
    fun saveCashAccount(account: CashAccount, isNew: Boolean, actorId: String): DomainResult<CashAccount>
    fun archiveCashAccount(accountId: String, nowUtc: String, actorId: String): DomainResult<CashAccount>

    fun getAllCategories(direction: CategoryDirection? = null, activeOnly: Boolean = false): List<Category>
    fun getCategoryById(id: String): Category?
    fun saveCategory(category: Category, isNew: Boolean, actorId: String): DomainResult<Category>
}

interface TransactionRepository {
    fun getAllTransactions(): List<Transaction>
    fun getTransactionById(id: String): Transaction?
    fun getTransactionByIdempotencyKey(key: String): Transaction?
    fun getTransactionDetail(id: String): TransactionDetail?
    fun getRecentTransactionDetails(limit: Int = 20): List<TransactionDetail>
    fun getLedgerEntriesForTransaction(transactionId: String): List<LedgerEntry>
    fun getAllLedgerEntries(): List<LedgerEntry>
    fun getPostedLedgerMovements(): List<PostedLedgerMovement>
    fun generateNextTransactionCode(type: TransactionType, date: String): String
    fun saveTransactionAtomically(
        transaction: Transaction,
        entries: List<LedgerEntry>,
        isUpdateDraft: Boolean,
        actorId: String,
        auditAction: String
    ): DomainResult<Transaction>
    fun postDraftTransactionAtomically(
        transactionId: String,
        postedAt: String,
        actorId: String
    ): DomainResult<Transaction>
    fun voidTransactionAtomically(
        transactionId: String,
        voidedAt: String,
        actorId: String,
        reason: String
    ): DomainResult<Transaction>
    fun deleteDraftTransactionAtomically(transactionId: String, actorId: String): DomainResult<Unit>

    fun getAttachmentsForOwner(ownerType: AttachmentOwnerType, ownerId: String): List<Attachment>
    fun addAttachment(
        ownerType: AttachmentOwnerType,
        ownerId: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        actorId: String
    ): DomainResult<Attachment>
    fun removeAttachment(attachmentId: String, actorId: String): DomainResult<Unit>

    fun getAllTemplates(): List<TransactionTemplate>
    fun saveTemplate(template: TransactionTemplate, isNew: Boolean, actorId: String): DomainResult<TransactionTemplate>
    fun deleteTemplate(templateId: String, actorId: String): DomainResult<Unit>
}

interface DuesRepository {
    fun getAllDuesTypes(activeOnly: Boolean = false): List<DuesType>
    fun getDuesTypeById(id: String): DuesType?
    fun saveDuesType(duesType: DuesType, isNew: Boolean, actorId: String): DomainResult<DuesType>

    fun getBillById(id: String): DuesBill?
    fun getBillByUniqueKey(memberId: String, duesTypeId: String, periodKey: String): DuesBill?
    fun getBillDetail(billId: String, referenceDate: String): DuesBillDetail?
    fun getBillDetails(periodKey: String? = null, duesTypeId: String? = null, memberId: String? = null, referenceDate: String): List<DuesBillDetail>
    fun getPostedPaidAmountForBill(billId: String): Long
    fun countAnyPaymentsForBill(billId: String): Long
    fun ensureSystemDuesCategory(nowUtc: String): Category
    fun generateBillsAtomically(
        duesType: DuesType,
        periodKey: String,
        dueDate: String?,
        activeMembers: List<Member>,
        createdAt: String,
        actorId: String
    ): DomainResult<GenerateBillsResult>
    fun recordDuesPaymentAtomically(
        billId: String,
        requestedAmount: Long?, // null berarti bayar penuh sisa terbaru di dalam transaksi DB!
        allowOverpayment: Boolean,
        allowNegativeBalance: Boolean,
        receivingAccount: CashAccount,
        paymentDate: String,
        notes: String?,
        idempotencyKey: String?,
        actorId: String,
        nowUtc: String
    ): DomainResult<Pair<DuesBillDetail, DuesReceipt>>
    fun waiveBillAtomically(
        billId: String,
        reason: String,
        waivedAt: String,
        actorId: String
    ): DomainResult<DuesBillDetail>
}

interface OperationalRepository {
    fun getAllActivities(): List<ActivitySummary>
    fun getActivitySummaryById(id: String): ActivitySummary?
    fun saveActivityWithBudgets(
        activity: Activity,
        budgetItems: List<ActivityBudgetItem>,
        isNew: Boolean,
        actorId: String
    ): DomainResult<ActivitySummary>

    fun getAllCashCounts(): List<CashCountRecord>
    fun recordCashCountAtomically(
        accountId: String,
        countDate: String,
        physicalAmount: Long,
        createAdjustment: Boolean,
        reason: String?,
        allowNegativeBalance: Boolean,
        actorId: String,
        nowUtc: String
    ): DomainResult<CashCountRecord>

    fun getAllBookPeriods(): List<BookPeriod>
    fun findClosedPeriodContainingDate(dateIso: String): BookPeriod?
    fun closeBookPeriodAtomically(
        periodKey: String,
        label: String,
        startDate: String,
        endDate: String,
        snapshot: PeriodSnapshot,
        actorId: String,
        nowUtc: String
    ): DomainResult<BookPeriod>
    fun reopenBookPeriodAtomically(
        periodId: String,
        reason: String,
        actorId: String,
        nowUtc: String
    ): DomainResult<BookPeriod>
}

interface BackupRepository {
    fun getBackupHistory(): List<BackupHistoryItem>
    fun getLastSuccessfulBackup(): BackupHistoryItem?
    fun createPortableBackup(password: String?, actorId: String): DomainResult<CreatedBackupPackage>
    fun confirmBackupSaved(historyId: String, finalFileName: String): DomainResult<BackupHistoryItem>
    fun recordBackupFailure(fileName: String, reason: String)
    fun inspectBackupArchive(archiveBytes: ByteArray, password: String?): DomainResult<BackupPreview>
    fun restoreFromBackupArchive(
        archiveBytes: ByteArray,
        fileName: String,
        password: String?,
        actorId: String?
    ): DomainResult<BackupPreview>
}
