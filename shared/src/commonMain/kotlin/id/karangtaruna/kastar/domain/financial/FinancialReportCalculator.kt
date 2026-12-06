package id.karangtaruna.kastar.domain.financial

import id.karangtaruna.kastar.domain.model.AccountReportLine
import id.karangtaruna.kastar.domain.model.CashAccount
import id.karangtaruna.kastar.domain.model.CashFlowReport
import id.karangtaruna.kastar.domain.model.Category
import id.karangtaruna.kastar.domain.model.CategoryDirection
import id.karangtaruna.kastar.domain.model.CategoryReportLine
import id.karangtaruna.kastar.domain.model.DailyCashPoint
import id.karangtaruna.kastar.domain.model.DuesBillDetail
import id.karangtaruna.kastar.domain.model.LedgerDirection
import id.karangtaruna.kastar.domain.model.Organization
import id.karangtaruna.kastar.domain.model.PostedLedgerMovement
import id.karangtaruna.kastar.domain.model.ReportLedgerRow
import id.karangtaruna.kastar.domain.model.Transaction
import id.karangtaruna.kastar.domain.model.TransactionPurpose
import id.karangtaruna.kastar.domain.model.TransactionStatus
import id.karangtaruna.kastar.domain.model.TransactionType

/**
 * Kalkulator laporan keuangan tunggal yang melayani UI, PDF, CSV, dan XLSX.
 *
 * Memenuhi rumus wajib Spesifikasi v3 §5 & TV-022:
 * Saldo Akhir = Saldo Awal + Pemasukan Operasional - Pengeluaran Operasional + Penyesuaian Bersih
 *
 * Aturan cut-off akhir hari (TV-022):
 * - Transaksi OPENING_BALANCE pada tanggal <= startDate selalu dihitung sebagai bagian Saldo Awal
 *   dan tidak pernah masuk Pemasukan Operasional.
 * - Transaksi operasional normal dimulai pada tanggal setelah cut-off (transaction_date > cut_off_date),
 *   sehingga laporan mulai (cut_off_date + 1) otomatis memasukkan OPENING_BALANCE ke Saldo Awal.
 */
object FinancialReportCalculator {

    fun buildReport(
        organization: Organization,
        treasurerName: String,
        startDate: String,
        endDate: String,
        accounts: List<CashAccount>,
        categories: List<Category>,
        postedTransactions: List<Transaction>,
        postedMovements: List<PostedLedgerMovement>,
        billDetails: List<DuesBillDetail>,
        asOfDateForOverdue: String = endDate
    ): CashFlowReport {
        val accountMap = accounts.associateBy { it.id }
        val categoryMap = categories.associateBy { it.id }

        val sortedMovements = postedMovements.sortedWith(
            compareBy<PostedLedgerMovement> { it.transactionDate }
                .thenBy { if (it.transactionType == TransactionType.OPENING_BALANCE) 0 else 1 }
                .thenBy { if (it.direction == LedgerDirection.IN) 0 else 1 }
                .thenBy { it.transactionCreatedAt }
                .thenBy { it.entryId }
        )

        fun isOpeningPositionMovement(m: PostedLedgerMovement): Boolean {
            return m.transactionDate < startDate ||
                (m.transactionDate <= endDate && m.transactionType == TransactionType.OPENING_BALANCE)
        }

        var openingBalance = 0L
        val accountOpening = mutableMapOf<String, Long>()
        val accountPeriodIn = mutableMapOf<String, Long>()
        val accountPeriodOut = mutableMapOf<String, Long>()
        val accountsWithHistory = mutableSetOf<String>()

        for (m in sortedMovements) {
            accountsWithHistory += m.accountId
            if (m.transactionDate > endDate) continue

            if (isOpeningPositionMovement(m)) {
                val delta = if (m.direction == LedgerDirection.IN) m.amount else -m.amount
                openingBalance = SafeMoneyMath.addExact(openingBalance, delta)
                accountOpening[m.accountId] = SafeMoneyMath.addExact(accountOpening[m.accountId] ?: 0L, delta)
            } else if (m.transactionDate in startDate..endDate) {
                when (m.direction) {
                    LedgerDirection.IN -> {
                        accountPeriodIn[m.accountId] = SafeMoneyMath.addExact(accountPeriodIn[m.accountId] ?: 0L, m.amount)
                    }
                    LedgerDirection.OUT -> {
                        accountPeriodOut[m.accountId] = SafeMoneyMath.addExact(accountPeriodOut[m.accountId] ?: 0L, m.amount)
                    }
                }
            }
        }

        var operationalIncome = 0L
        var operationalExpense = 0L
        var adjustmentIn = 0L
        var adjustmentOut = 0L
        var transferVolume = 0L

        val incomeCategoryAgg = mutableMapOf<String?, Pair<Long, Int>>()
        val expenseCategoryAgg = mutableMapOf<String?, Pair<Long, Int>>()

        for (tx in postedTransactions) {
            if (tx.status != TransactionStatus.POSTED) continue
            if (tx.transactionDate !in startDate..endDate) continue

            when (tx.type) {
                TransactionType.OPENING_BALANCE -> {
                    // Sudah masuk ke openingBalance di atas apabila <= endDate
                }
                TransactionType.INCOME -> {
                    if (tx.purpose == TransactionPurpose.CASH_ADJUSTMENT) {
                        adjustmentIn = SafeMoneyMath.addExact(adjustmentIn, tx.amount)
                    } else {
                        operationalIncome = SafeMoneyMath.addExact(operationalIncome, tx.amount)
                        val prev = incomeCategoryAgg[tx.categoryId] ?: (0L to 0)
                        incomeCategoryAgg[tx.categoryId] = SafeMoneyMath.addExact(prev.first, tx.amount) to (prev.second + 1)
                    }
                }
                TransactionType.EXPENSE -> {
                    if (tx.purpose == TransactionPurpose.CASH_ADJUSTMENT) {
                        adjustmentOut = SafeMoneyMath.addExact(adjustmentOut, tx.amount)
                    } else {
                        operationalExpense = SafeMoneyMath.addExact(operationalExpense, tx.amount)
                        val prev = expenseCategoryAgg[tx.categoryId] ?: (0L to 0)
                        expenseCategoryAgg[tx.categoryId] = SafeMoneyMath.addExact(prev.first, tx.amount) to (prev.second + 1)
                    }
                }
                TransactionType.TRANSFER -> {
                    transferVolume = SafeMoneyMath.addExact(transferVolume, tx.amount)
                }
            }
        }

        val netAdjustment = SafeMoneyMath.subtractExact(adjustmentIn, adjustmentOut)
        val closingBalance = SafeMoneyMath.addExact(
            SafeMoneyMath.subtractExact(
                SafeMoneyMath.addExact(openingBalance, operationalIncome),
                operationalExpense
            ),
            netAdjustment
        )

        val accountLines = accounts
            .filter { it.isActive || it.id in accountsWithHistory }
            .map { acc ->
                val op = accountOpening[acc.id] ?: 0L
                val pIn = accountPeriodIn[acc.id] ?: 0L
                val pOut = accountPeriodOut[acc.id] ?: 0L
                val close = SafeMoneyMath.subtractExact(SafeMoneyMath.addExact(op, pIn), pOut)
                AccountReportLine(
                    accountId = acc.id,
                    accountName = acc.name,
                    accountType = acc.type,
                    isActive = acc.isActive,
                    openingBalance = op,
                    totalIn = pIn,
                    totalOut = pOut,
                    closingBalance = close
                )
            }

        val incomeByCategory = incomeCategoryAgg.entries
            .map { (catId, pair) ->
                CategoryReportLine(
                    categoryId = catId,
                    categoryName = catId?.let { categoryMap[it]?.name } ?: "Lainnya",
                    direction = CategoryDirection.INCOME,
                    totalAmount = pair.first,
                    transactionCount = pair.second
                )
            }
            .sortedByDescending { it.totalAmount }

        val expenseByCategory = expenseCategoryAgg.entries
            .map { (catId, pair) ->
                CategoryReportLine(
                    categoryId = catId,
                    categoryName = catId?.let { categoryMap[it]?.name } ?: "Lainnya",
                    direction = CategoryDirection.EXPENSE,
                    totalAmount = pair.first,
                    transactionCount = pair.second
                )
            }
            .sortedByDescending { it.totalAmount }

        // Bangun baris buku kas & seri harian dalam rentang [startDate, endDate]
        var runningOrgBalance = openingBalance
        val ledgerRows = mutableListOf<ReportLedgerRow>()
        val dailyMap = linkedMapOf<String, Triple<Long, Long, Long>>() // income, expense, running

        for (m in sortedMovements) {
            if (m.transactionDate !in startDate..endDate) continue
            if (m.transactionType == TransactionType.OPENING_BALANCE) continue

            val delta = if (m.direction == LedgerDirection.IN) m.amount else -m.amount
            runningOrgBalance = SafeMoneyMath.addExact(runningOrgBalance, delta)

            val categoryLabel = when (m.transactionType) {
                TransactionType.TRANSFER -> "Pindah Uang"
                TransactionType.OPENING_BALANCE -> "Saldo Awal"
                else -> if (m.transactionPurpose == TransactionPurpose.CASH_ADJUSTMENT) {
                    "Penyesuaian Kas Opname"
                } else {
                    m.categoryId?.let { categoryMap[it]?.name } ?: "-"
                }
            }

            ledgerRows += ReportLedgerRow(
                date = m.transactionDate,
                code = m.transactionCode,
                type = m.transactionType,
                purpose = m.transactionPurpose,
                accountName = accountMap[m.accountId]?.name ?: m.accountId,
                categoryOrTarget = categoryLabel,
                description = m.description,
                direction = m.direction,
                amount = m.amount,
                runningOrganizationBalance = runningOrgBalance
            )

            val prevDay = dailyMap[m.transactionDate] ?: Triple(0L, 0L, runningOrgBalance)
            val addIn = if (m.transactionType == TransactionType.INCOME) m.amount else 0L
            val addOut = if (m.transactionType == TransactionType.EXPENSE) m.amount else 0L
            dailyMap[m.transactionDate] = Triple(
                SafeMoneyMath.addExact(prevDay.first, addIn),
                SafeMoneyMath.addExact(prevDay.second, addOut),
                runningOrgBalance
            )
        }

        val dailySeries = dailyMap.entries.map { (date, t) ->
            DailyCashPoint(
                date = date,
                income = t.first,
                expense = t.second,
                runningTotalBalance = t.third
            )
        }

        var totalRemainingDues = 0L
        var overdueDues = 0L
        for (detail in billDetails) {
            totalRemainingDues = SafeMoneyMath.addExact(totalRemainingDues, detail.remainingAmount)
            if (BillStatusCalculator.isOverdue(detail.bill, detail.status, asOfDateForOverdue)) {
                overdueDues = SafeMoneyMath.addExact(overdueDues, detail.remainingAmount)
            }
        }

        return CashFlowReport(
            organizationName = organization.name,
            treasurerName = treasurerName,
            startDate = startDate,
            endDate = endDate,
            cutOffDate = organization.cutOffDate,
            openingBalance = openingBalance,
            operationalIncome = operationalIncome,
            operationalExpense = operationalExpense,
            adjustmentIn = adjustmentIn,
            adjustmentOut = adjustmentOut,
            netAdjustment = netAdjustment,
            transferVolume = transferVolume,
            closingBalance = closingBalance,
            totalRemainingDues = totalRemainingDues,
            overdueDues = overdueDues,
            accountLines = accountLines,
            incomeByCategory = incomeByCategory,
            expenseByCategory = expenseByCategory,
            dailySeries = dailySeries,
            ledgerLines = ledgerRows
        )
    }
}
