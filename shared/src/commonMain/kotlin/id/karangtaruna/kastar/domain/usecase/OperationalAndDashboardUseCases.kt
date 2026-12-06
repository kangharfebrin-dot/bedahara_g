package id.karangtaruna.kastar.domain.usecase

import id.karangtaruna.kastar.domain.financial.BalanceCalculator
import id.karangtaruna.kastar.domain.financial.FinancialReportCalculator
import id.karangtaruna.kastar.domain.financial.SafeMoneyMath
import id.karangtaruna.kastar.domain.model.*
import id.karangtaruna.kastar.domain.repository.*
import id.karangtaruna.kastar.domain.validation.AppPermission
import id.karangtaruna.kastar.domain.validation.DateAndInputValidator
import id.karangtaruna.kastar.domain.validation.PermissionPolicy

class SaveActivityUseCase(
    private val organizationRepository: OrganizationRepository,
    private val operationalRepository: OperationalRepository,
    private val timeAndIdProvider: TimeAndIdProvider
) {
    operator fun invoke(
        existingId: String? = null,
        name: String,
        description: String? = null,
        location: String? = null,
        startDate: String? = null,
        endDate: String? = null,
        status: ActivityStatus = ActivityStatus.PLANNED,
        personInCharge: String? = null,
        budgetDrafts: List<Triple<String, Long, String?>> = emptyList() // (itemName, plannedAmount, categoryId)
    ): DomainResult<ActivitySummary> {
        val actorCheck = PermissionPolicy.requireOperatorPermission(
            actor = organizationRepository.getActiveOperator(),
            permission = AppPermission.MANAGE_ACTIVITIES,
            policy = organizationRepository.getPolicy()
        )
        val actor = when (actorCheck) {
            is DomainResult.Success -> actorCheck.data
            is DomainResult.Failure -> return actorCheck
        }

        if (name.isBlank()) {
            return DomainResult.Failure(DomainError.ValidationError("Nama kegiatan wajib diisi."))
        }
        for ((itemName, amt, _) in budgetDrafts) {
            if (itemName.isBlank()) {
                return DomainResult.Failure(DomainError.ValidationError("Nama pos RAB tidak boleh kosong."))
            }
            val check = SafeMoneyMath.validateNonNegativeAmount(amt, "plannedAmount")
            if (check is DomainResult.Failure) return check
        }

        val nowUtc = timeAndIdProvider.nowUtcIso()
        val activityId = existingId ?: timeAndIdProvider.newUuid()
        val existing = existingId?.let { operationalRepository.getActivitySummaryById(it)?.activity }

        val activity = Activity(
            id = activityId,
            name = name.trim(),
            description = description?.trim()?.ifEmpty { null },
            location = location?.trim()?.ifEmpty { null },
            startDate = startDate?.trim()?.ifEmpty { null },
            endDate = endDate?.trim()?.ifEmpty { null },
            status = status,
            personInCharge = personInCharge?.trim()?.ifEmpty { null },
            createdAt = existing?.createdAt ?: nowUtc,
            updatedAt = nowUtc
        )

        val items = budgetDrafts.map { (itemName, amt, catId) ->
            ActivityBudgetItem(
                id = timeAndIdProvider.newUuid(),
                activityId = activityId,
                name = itemName.trim(),
                plannedAmount = amt,
                categoryId = catId,
                notes = null
            )
        }

        return operationalRepository.saveActivityWithBudgets(
            activity = activity,
            budgetItems = items,
            isNew = existingId == null,
            actorId = actor.id
        )
    }
}

class RecordCashOpnameUseCase(
    private val organizationRepository: OrganizationRepository,
    private val operationalRepository: OperationalRepository,
    private val timeAndIdProvider: TimeAndIdProvider
) {
    operator fun invoke(
        accountId: String,
        countDate: String,
        physicalAmount: Long,
        confirmAdjustment: Boolean,
        reason: String?
    ): DomainResult<CashCountRecord> {
        val policy = organizationRepository.getPolicy()
        val actorCheck = PermissionPolicy.requireOperatorPermission(
            actor = organizationRepository.getActiveOperator(),
            permission = AppPermission.MANAGE_CASH_OPNAME,
            policy = policy
        )
        val actor = when (actorCheck) {
            is DomainResult.Success -> actorCheck.data
            is DomainResult.Failure -> return actorCheck
        }

        if (!DateAndInputValidator.isValidIsoDate(countDate)) {
            return DomainResult.Failure(DomainError.ValidationError("Tanggal kas opname harus YYYY-MM-DD."))
        }
        val amtCheck = SafeMoneyMath.validateNonNegativeAmount(physicalAmount, "physicalAmount")
        if (amtCheck is DomainResult.Failure) return amtCheck

        return operationalRepository.recordCashCountAtomically(
            accountId = accountId,
            countDate = countDate,
            physicalAmount = physicalAmount,
            createAdjustment = confirmAdjustment,
            reason = reason,
            allowNegativeBalance = policy.allowNegativeBalance,
            actorId = actor.id,
            nowUtc = timeAndIdProvider.nowUtcIso()
        )
    }
}

class GenerateCashFlowReportUseCase(
    private val organizationRepository: OrganizationRepository,
    private val masterDataRepository: MasterDataRepository,
    private val transactionRepository: TransactionRepository,
    private val duesRepository: DuesRepository
) {
    operator fun invoke(startDate: String, endDate: String): DomainResult<CashFlowReport> {
        if (!DateAndInputValidator.isValidIsoDate(startDate) || !DateAndInputValidator.isValidIsoDate(endDate)) {
            return DomainResult.Failure(DomainError.ValidationError("Rentang tanggal laporan harus YYYY-MM-DD."))
        }
        if (startDate > endDate) {
            return DomainResult.Failure(DomainError.ValidationError("Tanggal mulai tidak boleh melebihi tanggal akhir."))
        }

        val org = organizationRepository.getOrganization()
            ?: return DomainResult.Failure(DomainError.InvalidStateTransition("Organisasi belum diinisialisasi."))
        val operator = organizationRepository.getActiveOperator()

        val accounts = masterDataRepository.getAllCashAccounts(activeOnly = false)
        val categories = masterDataRepository.getAllCategories(activeOnly = false)
        val postedTransactions = transactionRepository.getAllTransactions()
            .filter { it.status == TransactionStatus.POSTED }
        val postedMovements = transactionRepository.getPostedLedgerMovements()
        val billDetails = duesRepository.getBillDetails(referenceDate = endDate)

        val report = FinancialReportCalculator.buildReport(
            organization = org,
            treasurerName = org.treasurerName ?: operator?.displayName ?: "Bendahara",
            startDate = startDate,
            endDate = endDate,
            accounts = accounts,
            categories = categories,
            postedTransactions = postedTransactions,
            postedMovements = postedMovements,
            billDetails = billDetails,
            asOfDateForOverdue = endDate
        )
        return DomainResult.Success(report)
    }
}

class CloseBookPeriodUseCase(
    private val organizationRepository: OrganizationRepository,
    private val transactionRepository: TransactionRepository,
    private val operationalRepository: OperationalRepository,
    private val generateReportUseCase: GenerateCashFlowReportUseCase,
    private val timeAndIdProvider: TimeAndIdProvider
) {
    operator fun invoke(
        periodKey: String,
        label: String,
        startDate: String,
        endDate: String
    ): DomainResult<BookPeriod> {
        val actorCheck = PermissionPolicy.requireOperatorPermission(
            actor = organizationRepository.getActiveOperator(),
            permission = AppPermission.MANAGE_PERIODS,
            policy = organizationRepository.getPolicy()
        )
        val actor = when (actorCheck) {
            is DomainResult.Success -> actorCheck.data
            is DomainResult.Failure -> return actorCheck
        }

        if (!DateAndInputValidator.isValidIsoDate(startDate) || !DateAndInputValidator.isValidIsoDate(endDate) || startDate > endDate) {
            return DomainResult.Failure(DomainError.ValidationError("Rentang tanggal tutup buku tidak valid."))
        }

        val reportResult = generateReportUseCase(startDate, endDate)
        val report = when (reportResult) {
            is DomainResult.Success -> reportResult.data
            is DomainResult.Failure -> return reportResult
        }

        val allTxInPeriod = transactionRepository.getAllTransactions()
            .filter { it.transactionDate in startDate..endDate }
        val draftCount = allTxInPeriod.count { it.status == TransactionStatus.DRAFT }
        if (draftCount > 0) {
            return DomainResult.Failure(
                DomainError.InvalidStateTransition(
                    "Masih ada $draftCount transaksi Draft pada rentang $startDate s.d. $endDate. Posting atau hapus draft terlebih dahulu sebelum tutup buku."
                )
            )
        }

        val postedCount = allTxInPeriod.count { it.status == TransactionStatus.POSTED }
        val nowUtc = timeAndIdProvider.nowUtcIso()

        val snapshot = PeriodSnapshot(
            periodKey = periodKey.trim(),
            startDate = startDate,
            endDate = endDate,
            revision = 1,
            openingBalance = report.openingBalance,
            operationalIncome = report.operationalIncome,
            operationalExpense = report.operationalExpense,
            netAdjustment = report.netAdjustment,
            transferVolume = report.transferVolume,
            closingBalance = report.closingBalance,
            postedTransactionCount = postedCount,
            draftTransactionCount = 0,
            unpaidBillsTotal = report.totalRemainingDues,
            generatedAtUtc = nowUtc
        )

        return operationalRepository.closeBookPeriodAtomically(
            periodKey = periodKey.trim(),
            label = label.trim().ifEmpty { "Periode $periodKey" },
            startDate = startDate,
            endDate = endDate,
            snapshot = snapshot,
            actorId = actor.id,
            nowUtc = nowUtc
        )
    }
}

class ReopenBookPeriodUseCase(
    private val organizationRepository: OrganizationRepository,
    private val operationalRepository: OperationalRepository,
    private val timeAndIdProvider: TimeAndIdProvider
) {
    operator fun invoke(periodId: String, reason: String): DomainResult<BookPeriod> {
        val actorCheck = PermissionPolicy.requireOperatorPermission(
            actor = organizationRepository.getActiveOperator(),
            permission = AppPermission.MANAGE_PERIODS,
            policy = organizationRepository.getPolicy()
        )
        val actor = when (actorCheck) {
            is DomainResult.Success -> actorCheck.data
            is DomainResult.Failure -> return actorCheck
        }

        return operationalRepository.reopenBookPeriodAtomically(
            periodId = periodId,
            reason = reason,
            actorId = actor.id,
            nowUtc = timeAndIdProvider.nowUtcIso()
        )
    }
}

class GetDashboardSummaryUseCase(
    private val organizationRepository: OrganizationRepository,
    private val masterDataRepository: MasterDataRepository,
    private val transactionRepository: TransactionRepository,
    private val duesRepository: DuesRepository,
    private val backupRepository: BackupRepository,
    private val generateReportUseCase: GenerateCashFlowReportUseCase,
    private val timeAndIdProvider: TimeAndIdProvider
) {
    operator fun invoke(): DomainResult<DashboardSummary> {
        val org = organizationRepository.getOrganization()
            ?: return DomainResult.Failure(DomainError.InvalidStateTransition("Setup belum selesai."))
        val operator = organizationRepository.getActiveOperator()
            ?: return DomainResult.Failure(DomainError.InvalidStateTransition("Operator Bendahara belum aktif."))
        val policy = organizationRepository.getPolicy()

        val today = timeAndIdProvider.todayLocalDate()
        val yearMonth = today.substring(0, 7)
        val (monthStart, monthEnd) = DateAndInputValidator.monthBounds(yearMonth)

        val accountBalances = masterDataRepository.getAccountBalances()
        val totalOrgBalance = BalanceCalculator.calculateOrganizationTotalBalance(accountBalances)

        val monthReport = when (val r = generateReportUseCase(monthStart, monthEnd)) {
            is DomainResult.Success -> r.data
            is DomainResult.Failure -> return r
        }

        val allBills = duesRepository.getBillDetails(referenceDate = today)
        var remainingDues = 0L
        var overdueDues = 0L
        val unpaidMembers = mutableSetOf<String>()
        for (b in allBills) {
            if (b.remainingAmount > 0L) {
                remainingDues = SafeMoneyMath.addExact(remainingDues, b.remainingAmount)
                unpaidMembers += b.bill.memberId
                if (b.isOverdue) {
                    overdueDues = SafeMoneyMath.addExact(overdueDues, b.remainingAmount)
                }
            }
        }

        val allTx = transactionRepository.getAllTransactions()
        val draftCount = allTx.count { it.status == TransactionStatus.DRAFT }
        val recentDetails = transactionRepository.getRecentTransactionDetails(limit = 10)

        val lastBackup = backupRepository.getLastSuccessfulBackup()
        val daysSinceBackup = lastBackup?.savedConfirmedAt?.let {
            DateAndInputValidator.daysBetween(it.take(10), today)
        }
        val isBackupOverdue = daysSinceBackup == null || daysSinceBackup >= policy.backupReminderDays

        return DomainResult.Success(
            DashboardSummary(
                organization = org,
                operator = operator,
                totalOrganizationBalance = totalOrgBalance,
                accountBalances = accountBalances,
                currentMonthIncome = monthReport.operationalIncome,
                currentMonthExpense = monthReport.operationalExpense,
                currentMonthNetAdjustment = monthReport.netAdjustment,
                currentMonthTransferVolume = monthReport.transferVolume,
                totalRemainingDues = remainingDues,
                overdueDues = overdueDues,
                unpaidMemberCount = unpaidMembers.size,
                draftCount = draftCount,
                recentTransactions = recentDetails,
                dailySeries = monthReport.dailySeries,
                expenseByCategory = monthReport.expenseByCategory,
                lastSuccessfulBackup = lastBackup,
                daysSinceLastBackup = daysSinceBackup,
                isBackupOverdue = isBackupOverdue
            )
        )
    }
}
