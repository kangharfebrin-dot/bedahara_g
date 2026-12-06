package id.karangtaruna.kastar.domain.model

data class AccountReportLine(
    val accountId: String,
    val accountName: String,
    val accountType: AccountType,
    val isActive: Boolean,
    val openingBalance: Long,
    val totalIn: Long,
    val totalOut: Long,
    val closingBalance: Long
)

data class CategoryReportLine(
    val categoryId: String?,
    val categoryName: String,
    val direction: CategoryDirection,
    val totalAmount: Long,
    val transactionCount: Int
)

data class DailyCashPoint(
    val date: String,
    val income: Long,
    val expense: Long,
    val runningTotalBalance: Long
)

/**
 * Model laporan keuangan terpadu yang digunakan bersama oleh:
 * Beranda, layar Laporan, ekspor PDF, ekspor CSV, dan ekspor XLSX.
 *
 * Invarian mutlak:
 * closingBalance == openingBalance + operationalIncome - operationalExpense + netAdjustment
 * Transfer ditampilkan terpisah (transferVolume) dan tidak memengaruhi total kas organisasi.
 */
data class CashFlowReport(
    val organizationName: String,
    val treasurerName: String,
    val startDate: String,
    val endDate: String,
    val cutOffDate: String?,
    val openingBalance: Long,
    val operationalIncome: Long,
    val operationalExpense: Long,
    val adjustmentIn: Long,
    val adjustmentOut: Long,
    val netAdjustment: Long,
    val transferVolume: Long,
    val closingBalance: Long,
    val totalRemainingDues: Long,
    val overdueDues: Long,
    val accountLines: List<AccountReportLine>,
    val incomeByCategory: List<CategoryReportLine>,
    val expenseByCategory: List<CategoryReportLine>,
    val dailySeries: List<DailyCashPoint>,
    val ledgerLines: List<ReportLedgerRow>
)

data class ReportLedgerRow(
    val date: String,
    val code: String,
    val type: TransactionType,
    val purpose: TransactionPurpose,
    val accountName: String,
    val categoryOrTarget: String,
    val description: String,
    val direction: LedgerDirection,
    val amount: Long,
    val runningOrganizationBalance: Long
)

data class DashboardSummary(
    val organization: Organization,
    val operator: LocalUser,
    val totalOrganizationBalance: Long,
    val accountBalances: List<CashAccountWithBalance>,
    val currentMonthIncome: Long,
    val currentMonthExpense: Long,
    val currentMonthNetAdjustment: Long,
    val currentMonthTransferVolume: Long,
    val totalRemainingDues: Long,
    val overdueDues: Long,
    val unpaidMemberCount: Int,
    val draftCount: Int,
    val recentTransactions: List<TransactionDetail>,
    val dailySeries: List<DailyCashPoint>,
    val expenseByCategory: List<CategoryReportLine>,
    val lastSuccessfulBackup: BackupHistoryItem?,
    val daysSinceLastBackup: Int?,
    val isBackupOverdue: Boolean
)
