package id.karangtaruna.kastar.domain.financial

import id.karangtaruna.kastar.domain.model.CashAccount
import id.karangtaruna.kastar.domain.model.CashAccountWithBalance
import id.karangtaruna.kastar.domain.model.DomainError
import id.karangtaruna.kastar.domain.model.DomainResult
import id.karangtaruna.kastar.domain.model.LedgerDirection
import id.karangtaruna.kastar.domain.model.LedgerEntry
import id.karangtaruna.kastar.domain.model.PostedLedgerMovement
import id.karangtaruna.kastar.domain.model.Transaction
import id.karangtaruna.kastar.domain.model.TransactionStatus
import id.karangtaruna.kastar.domain.model.TransactionType

/**
 * Sumber kebenaran tunggal rumus saldo akun, struktur ledger, dan validasi saldo berjalan kronologis.
 */
object BalanceCalculator {

    fun calculateAccountBalance(
        accountId: String,
        postedMovements: List<PostedLedgerMovement>
    ): Long {
        var balance = 0L
        for (entry in postedMovements) {
            if (entry.accountId == accountId) {
                balance = when (entry.direction) {
                    LedgerDirection.IN -> SafeMoneyMath.addExact(balance, entry.amount)
                    LedgerDirection.OUT -> SafeMoneyMath.subtractExact(balance, entry.amount)
                }
            }
        }
        return balance
    }

    fun calculateAccountBalanceAsOfDate(
        accountId: String,
        asOfDateInclusive: String,
        postedMovements: List<PostedLedgerMovement>
    ): Long {
        var balance = 0L
        for (entry in postedMovements) {
            if (entry.accountId == accountId && entry.transactionDate <= asOfDateInclusive) {
                balance = when (entry.direction) {
                    LedgerDirection.IN -> SafeMoneyMath.addExact(balance, entry.amount)
                    LedgerDirection.OUT -> SafeMoneyMath.subtractExact(balance, entry.amount)
                }
            }
        }
        return balance
    }

    fun calculateBalancesFromTransactions(
        accounts: List<CashAccount>,
        transactions: List<Transaction>,
        allLedgerEntries: List<LedgerEntry>
    ): List<CashAccountWithBalance> {
        val postedIds = transactions
            .asSequence()
            .filter { it.status == TransactionStatus.POSTED }
            .map { it.id }
            .toSet()

        val totalsByAccount = mutableMapOf<String, Long>()
        val historyAccountIds = mutableSetOf<String>()

        for (entry in allLedgerEntries) {
            historyAccountIds += entry.accountId
            if (entry.transactionId !in postedIds) continue
            val current = totalsByAccount[entry.accountId] ?: 0L
            totalsByAccount[entry.accountId] = when (entry.direction) {
                LedgerDirection.IN -> SafeMoneyMath.addExact(current, entry.amount)
                LedgerDirection.OUT -> SafeMoneyMath.subtractExact(current, entry.amount)
            }
        }

        return accounts.map { account ->
            CashAccountWithBalance(
                account = account,
                balance = totalsByAccount[account.id] ?: 0L,
                hasLedgerHistory = account.id in historyAccountIds
            )
        }
    }

    /**
     * Spesifikasi v3 §5:
     * Total organisasi adalah jumlah saldo semua akun yang memiliki saldo/histori,
     * TERMASUK akun yang diarsipkan; akun nonaktif hanya diblokir dari transaksi baru.
     */
    fun calculateOrganizationTotalBalance(accountBalances: List<CashAccountWithBalance>): Long {
        var total = 0L
        for (item in accountBalances) {
            if (item.account.isActive || item.hasLedgerHistory || item.balance != 0L) {
                total = SafeMoneyMath.addExact(total, item.balance)
            }
        }
        return total
    }

    fun validateLedgerStructure(
        type: TransactionType,
        headerAmount: Long,
        entries: List<LedgerEntry>
    ): DomainResult<Unit> {
        val amountCheck = SafeMoneyMath.validatePositiveAmount(headerAmount)
        if (amountCheck is DomainResult.Failure) return amountCheck

        if (entries.any { it.amount <= 0L || it.amount > SafeMoneyMath.MAX_SAFE_RUPIAH }) {
            return DomainResult.Failure(
                DomainError.ValidationError("Setiap entri ledger wajib bernilai positif dalam batas aman.")
            )
        }

        return when (type) {
            TransactionType.OPENING_BALANCE, TransactionType.INCOME -> {
                if (entries.size != 1) {
                    return DomainResult.Failure(
                        DomainError.ValidationError("Transaksi ${type.label} wajib memiliki tepat 1 entri ledger.")
                    )
                }
                val entry = entries.first()
                if (entry.direction != LedgerDirection.IN) {
                    return DomainResult.Failure(
                        DomainError.ValidationError("Transaksi ${type.label} wajib memiliki arah ledger IN.")
                    )
                }
                if (entry.amount != headerAmount) {
                    return DomainResult.Failure(
                        DomainError.ValidationError("Nominal ledger harus sama persis dengan nominal header transaksi.")
                    )
                }
                DomainResult.Success(Unit)
            }

            TransactionType.EXPENSE -> {
                if (entries.size != 1) {
                    return DomainResult.Failure(
                        DomainError.ValidationError("Transaksi Uang Keluar wajib memiliki tepat 1 entri ledger.")
                    )
                }
                val entry = entries.first()
                if (entry.direction != LedgerDirection.OUT) {
                    return DomainResult.Failure(
                        DomainError.ValidationError("Transaksi Uang Keluar wajib memiliki arah ledger OUT.")
                    )
                }
                if (entry.amount != headerAmount) {
                    return DomainResult.Failure(
                        DomainError.ValidationError("Nominal ledger harus sama persis dengan nominal pengeluaran.")
                    )
                }
                DomainResult.Success(Unit)
            }

            TransactionType.TRANSFER -> {
                if (entries.size != 2) {
                    return DomainResult.Failure(
                        DomainError.ValidationError("Pindah Uang wajib memiliki tepat 2 entri ledger berpasangan (OUT dan IN).")
                    )
                }
                val outEntry = entries.firstOrNull { it.direction == LedgerDirection.OUT }
                val inEntry = entries.firstOrNull { it.direction == LedgerDirection.IN }
                if (outEntry == null || inEntry == null) {
                    return DomainResult.Failure(
                        DomainError.ValidationError("Pindah Uang wajib memiliki 1 entri OUT dan 1 entri IN.")
                    )
                }
                if (outEntry.accountId == inEntry.accountId) {
                    return DomainResult.Failure(
                        DomainError.ValidationError(
                            message = "Akun kas asal dan tujuan harus berbeda.",
                            fieldErrors = mapOf("secondaryAccountId" to "Pilih akun tujuan yang berbeda dari akun asal.")
                        )
                    )
                }
                if (outEntry.amount != headerAmount || inEntry.amount != headerAmount) {
                    return DomainResult.Failure(
                        DomainError.ValidationError("Nominal OUT, IN, dan header transfer harus sama persis.")
                    )
                }
                DomainResult.Success(Unit)
            }
        }
    }

    /**
     * Validasi saldo berjalan kronologis per akun (Tahap 2 #5, TV-011, TV-015).
     *
     * Mengelompokkan mutasi per tanggal secara kronologis (YYYY-MM-DD ASC).
     * Pada tanggal yang sama (karena transaksi bersifat date-only), semua penerimaan (IN)
     * dihitung terlebih dahulu sebelum pengeluaran (OUT) hari tersebut, lalu dipastikan
     * saldo akhir setiap tanggal tidak pernah turun di bawah Rp0 apabila allowNegativeBalance == false.
     */
    fun validateChronologicalAccountBalance(
        accountId: String,
        accountName: String,
        existingPostedMovements: List<PostedLedgerMovement>,
        additionalMovements: List<PostedLedgerMovement> = emptyList(),
        excludedTransactionIds: Set<String> = emptySet(),
        allowNegativeBalance: Boolean = false
    ): DomainResult<Long> {
        val combined = buildList {
            for (m in existingPostedMovements) {
                if (m.accountId == accountId && m.transactionId !in excludedTransactionIds) {
                    add(m)
                }
            }
            for (m in additionalMovements) {
                if (m.accountId == accountId && m.transactionId !in excludedTransactionIds) {
                    add(m)
                }
            }
        }.sortedWith(
            compareBy<PostedLedgerMovement> { it.transactionDate }
                .thenBy { if (it.transactionType == TransactionType.OPENING_BALANCE) 0 else 1 }
                .thenBy { if (it.direction == LedgerDirection.IN) 0 else 1 }
                .thenBy { it.transactionCreatedAt }
                .thenBy { it.entryId }
        )

        var runningBalance = 0L
        val byDate = combined.groupBy { it.transactionDate }

        for ((date, dayMovements) in byDate) {
            var dayIn = 0L
            var dayOut = 0L
            for (m in dayMovements) {
                when (m.direction) {
                    LedgerDirection.IN -> dayIn = SafeMoneyMath.addExact(dayIn, m.amount)
                    LedgerDirection.OUT -> dayOut = SafeMoneyMath.addExact(dayOut, m.amount)
                }
            }
            val availableBeforeOut = SafeMoneyMath.addExact(runningBalance, dayIn)
            if (!allowNegativeBalance && availableBeforeOut < dayOut) {
                return DomainResult.Failure(
                    DomainError.InsufficientBalance(
                        accountName = accountName,
                        availableBalance = availableBeforeOut,
                        requiredAmount = dayOut,
                        asOfDate = date
                    )
                )
            }
            runningBalance = SafeMoneyMath.subtractExact(availableBeforeOut, dayOut)
        }

        return DomainResult.Success(runningBalance)
    }
}
