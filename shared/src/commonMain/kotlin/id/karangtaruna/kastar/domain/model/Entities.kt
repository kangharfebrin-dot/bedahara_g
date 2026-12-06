package id.karangtaruna.kastar.domain.model

import kotlinx.serialization.Serializable

data class Organization(
    val id: String,
    val name: String,
    val region: String? = null,
    val address: String? = null,
    val chairName: String? = null,
    val treasurerName: String? = null,
    val termStart: String? = null,
    val termEnd: String? = null,
    val currencyCode: String = "IDR",
    val cutOffDate: String? = null,
    val createdAt: String,
    val updatedAt: String
)

data class LocalUser(
    val id: String,
    val displayName: String,
    val role: UserRole,
    val credentialHash: String,
    val credentialSalt: String,
    val isActive: Boolean,
    val createdAt: String,
    val lastLoginAt: String? = null
) {
    val hasPinConfigured: Boolean
        get() = credentialHash.isNotBlank() && credentialHash != NO_PIN_SENTINEL

    companion object {
        const val NO_PIN_SENTINEL = "NO_PIN"
    }
}

data class OrganizationPolicy(
    val allowNegativeBalance: Boolean = false,
    val allowDuesOverpayment: Boolean = false,
    val requireExpenseAttachment: Boolean = false,
    val expenseAttachmentMinAmount: Long = 500_000L,
    val backupReminderDays: Int = 30,
    val darkThemePreference: String = "SYSTEM", // SYSTEM, LIGHT, DARK
    val reducedMotion: Boolean = false
)

data class Member(
    val id: String,
    val memberNumber: String? = null,
    val fullName: String,
    val phone: String? = null,
    val address: String? = null,
    val joinedOn: String? = null,
    val status: MemberStatus = MemberStatus.ACTIVE,
    val notes: String? = null,
    val createdAt: String,
    val updatedAt: String,
    val archivedAt: String? = null
)

data class CashAccount(
    val id: String,
    val name: String,
    val type: AccountType,
    val isActive: Boolean = true,
    val createdAt: String,
    val updatedAt: String,
    val archivedAt: String? = null
)

data class CashAccountWithBalance(
    val account: CashAccount,
    val balance: Long,
    val hasLedgerHistory: Boolean = false
)

data class Category(
    val id: String,
    val name: String,
    val direction: CategoryDirection,
    val isSystem: Boolean = false,
    val isActive: Boolean = true,
    val sortOrder: Int = 0,
    val createdAt: String,
    val updatedAt: String
)

data class Transaction(
    val id: String,
    val code: String,
    val type: TransactionType,
    val purpose: TransactionPurpose = TransactionPurpose.OPERATIONAL,
    val status: TransactionStatus,
    val categoryId: String? = null,
    val activityId: String? = null,
    val transactionDate: String,
    val amount: Long,
    val counterparty: String? = null,
    val description: String,
    val notes: String? = null,
    val idempotencyKey: String? = null,
    val replacesTransactionId: String? = null,
    val cashCountId: String? = null,
    val createdBy: String? = null,
    val createdAt: String,
    val updatedAt: String,
    val postedAt: String? = null,
    val voidedAt: String? = null,
    val voidedBy: String? = null,
    val voidReason: String? = null
)

data class LedgerEntry(
    val id: String,
    val transactionId: String,
    val accountId: String,
    val direction: LedgerDirection,
    val amount: Long,
    val createdAt: String
)

data class PostedLedgerMovement(
    val entryId: String,
    val transactionId: String,
    val transactionCode: String,
    val transactionType: TransactionType,
    val transactionPurpose: TransactionPurpose,
    val accountId: String,
    val direction: LedgerDirection,
    val amount: Long,
    val categoryId: String? = null,
    val activityId: String? = null,
    val transactionDate: String,
    val counterparty: String? = null,
    val description: String,
    val transactionCreatedAt: String,
    val entryCreatedAt: String
)

data class TransactionDetail(
    val transaction: Transaction,
    val entries: List<LedgerEntry>,
    val primaryAccountName: String,
    val secondaryAccountName: String? = null,
    val categoryName: String? = null,
    val activityName: String? = null,
    val attachments: List<Attachment> = emptyList()
)

data class TransactionTemplate(
    val id: String,
    val name: String,
    val type: TransactionType,
    val categoryId: String? = null,
    val defaultAccountId: String? = null,
    val secondaryAccountId: String? = null,
    val defaultDescription: String,
    val defaultAmount: Long? = null,
    val sortOrder: Int = 0,
    val createdAt: String,
    val updatedAt: String
)

data class DuesType(
    val id: String,
    val name: String,
    val defaultAmount: Long,
    val frequency: DuesFrequency,
    val dueDay: Int? = null,
    val isActive: Boolean = true,
    val createdAt: String,
    val updatedAt: String
)

data class DuesBill(
    val id: String,
    val memberId: String,
    val duesTypeId: String,
    val periodKey: String,
    val amountDue: Long,
    val dueDate: String? = null,
    val statusOverride: String? = null,
    val waiveReason: String? = null,
    val waivedBy: String? = null,
    val waivedAt: String? = null,
    val createdAt: String,
    val createdBy: String? = null
)

data class DuesPaymentRecord(
    val id: String,
    val billId: String,
    val transactionId: String,
    val transactionCode: String,
    val transactionStatus: TransactionStatus,
    val amountPaid: Long,
    val paidAt: String,
    val idempotencyKey: String? = null,
    val createdAt: String
)

data class DuesBillDetail(
    val bill: DuesBill,
    val memberName: String,
    val memberNumber: String?,
    val memberStatus: MemberStatus,
    val duesTypeName: String,
    val totalPaid: Long,
    val remainingAmount: Long,
    val status: BillStatus,
    val isOverdue: Boolean,
    val payments: List<DuesPaymentRecord> = emptyList()
)

data class DuesReceipt(
    val receiptNumber: String,
    val organizationName: String,
    val treasurerName: String,
    val memberName: String,
    val duesTypeName: String,
    val periodKey: String,
    val paymentDate: String,
    val paidNowAmount: Long,
    val cumulativePaidAmount: Long,
    val billTotalAmount: Long,
    val remainingAmount: Long,
    val statusAfterPayment: BillStatus,
    val receivingAccountName: String
)

data class Activity(
    val id: String,
    val name: String,
    val description: String? = null,
    val location: String? = null,
    val startDate: String? = null,
    val endDate: String? = null,
    val status: ActivityStatus = ActivityStatus.PLANNED,
    val personInCharge: String? = null,
    val createdAt: String,
    val updatedAt: String
)

data class ActivityBudgetItem(
    val id: String,
    val activityId: String,
    val name: String,
    val plannedAmount: Long,
    val categoryId: String? = null,
    val notes: String? = null
)

data class ActivitySummary(
    val activity: Activity,
    val budgetItems: List<ActivityBudgetItem>,
    val totalPlannedBudget: Long,
    val totalRealizedExpense: Long,
    val remainingBudget: Long
)

data class CashCountRecord(
    val id: String,
    val accountId: String,
    val accountName: String,
    val countDate: String,
    val systemAmount: Long,
    val physicalAmount: Long,
    val differenceAmount: Long,
    val reason: String? = null,
    val adjustmentTransactionId: String? = null,
    val createdBy: String? = null,
    val createdAt: String
)

@Serializable
data class PeriodSnapshot(
    val periodKey: String,
    val startDate: String,
    val endDate: String,
    val revision: Int,
    val openingBalance: Long,
    val operationalIncome: Long,
    val operationalExpense: Long,
    val netAdjustment: Long,
    val transferVolume: Long,
    val closingBalance: Long,
    val postedTransactionCount: Int,
    val draftTransactionCount: Int,
    val unpaidBillsTotal: Long,
    val generatedAtUtc: String
)

data class BookPeriod(
    val id: String,
    val periodKey: String,
    val label: String,
    val startDate: String,
    val endDate: String,
    val status: BookPeriodStatus,
    val latestRevision: Int,
    val closedAt: String? = null,
    val closedBy: String? = null,
    val reopenedAt: String? = null,
    val reopenedBy: String? = null,
    val reopenReason: String? = null,
    val createdAt: String,
    val updatedAt: String,
    val events: List<PeriodEvent> = emptyList()
)

data class PeriodEvent(
    val id: String,
    val periodId: String,
    val eventType: PeriodEventType,
    val revision: Int,
    val snapshotJson: String? = null,
    val reason: String? = null,
    val actorUserId: String? = null,
    val createdAt: String
)

data class Attachment(
    val id: String,
    val ownerType: AttachmentOwnerType,
    val ownerId: String,
    val fileName: String,
    val relativePath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String,
    val createdAt: String
)

data class AuditLogEntry(
    val id: String,
    val actorUserId: String? = null,
    val action: String,
    val entityType: String,
    val entityId: String,
    val beforeJson: String? = null,
    val afterJson: String? = null,
    val reason: String? = null,
    val createdAt: String
)

data class BackupHistoryItem(
    val id: String,
    val fileName: String,
    val backupFormatVersion: Long,
    val schemaVersion: Long,
    val createdAt: String,
    val status: BackupStatus,
    val fileSize: Long? = null,
    val checksum: String? = null,
    val savedConfirmedAt: String? = null
)

data class BackupPreview(
    val backupFormat: String,
    val backupFormatVersion: Int,
    val schemaVersion: Long,
    val encryptionVersion: String?,
    val isEncrypted: Boolean,
    val organizationId: String,
    val organizationName: String,
    val createdAt: String,
    val sourcePlatform: String,
    val appVersion: String,
    val recordCounts: Map<String, Int>,
    val attachmentCount: Int
)
