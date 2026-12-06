package id.karangtaruna.kastar.domain.usecase

import id.karangtaruna.kastar.domain.financial.BillStatusCalculator
import id.karangtaruna.kastar.domain.financial.SafeMoneyMath
import id.karangtaruna.kastar.domain.model.*
import id.karangtaruna.kastar.domain.repository.*
import id.karangtaruna.kastar.domain.validation.AppPermission
import id.karangtaruna.kastar.domain.validation.DateAndInputValidator
import id.karangtaruna.kastar.domain.validation.PermissionPolicy

class SaveMemberUseCase(
    private val organizationRepository: OrganizationRepository,
    private val masterDataRepository: MasterDataRepository,
    private val timeAndIdProvider: TimeAndIdProvider
) {
    operator fun invoke(
        existingId: String? = null,
        memberNumber: String? = null,
        fullName: String,
        phone: String? = null,
        address: String? = null,
        joinedOn: String? = null,
        status: MemberStatus = MemberStatus.ACTIVE,
        notes: String? = null
    ): DomainResult<Member> {
        val actorCheck = PermissionPolicy.requireOperatorPermission(
            actor = organizationRepository.getActiveOperator(),
            permission = AppPermission.MANAGE_MEMBERS,
            policy = organizationRepository.getPolicy()
        )
        val actor = when (actorCheck) {
            is DomainResult.Success -> actorCheck.data
            is DomainResult.Failure -> return actorCheck
        }

        if (fullName.isBlank()) {
            return DomainResult.Failure(
                DomainError.ValidationError("Nama lengkap anggota wajib diisi.", mapOf("fullName" to "Nama wajib diisi."))
            )
        }
        val cleanNum = memberNumber?.trim()?.ifEmpty { null }
        if (cleanNum != null) {
            val dup = masterDataRepository.getMemberByNumber(cleanNum)
            if (dup != null && dup.id != existingId) {
                return DomainResult.Failure(
                    DomainError.DuplicateEntity("Anggota", "Nomor anggota '$cleanNum' sudah digunakan oleh ${dup.fullName}.")
                )
            }
        }
        val cleanJoined = joinedOn?.trim()?.ifEmpty { null }
        if (cleanJoined != null && !DateAndInputValidator.isValidIsoDate(cleanJoined)) {
            return DomainResult.Failure(
                DomainError.ValidationError("Tanggal bergabung harus YYYY-MM-DD.", mapOf("joinedOn" to "Format tanggal tidak valid."))
            )
        }

        val nowUtc = timeAndIdProvider.nowUtcIso()
        val member = if (existingId == null) {
            Member(
                id = timeAndIdProvider.newUuid(),
                memberNumber = cleanNum,
                fullName = fullName.trim(),
                phone = phone?.trim()?.ifEmpty { null },
                address = address?.trim()?.ifEmpty { null },
                joinedOn = cleanJoined,
                status = status,
                notes = notes?.trim()?.ifEmpty { null },
                createdAt = nowUtc,
                updatedAt = nowUtc,
                archivedAt = if (status == MemberStatus.INACTIVE) nowUtc else null
            )
        } else {
            val existing = masterDataRepository.getMemberById(existingId)
                ?: return DomainResult.Failure(DomainError.EntityNotFound("Anggota", existingId))
            existing.copy(
                memberNumber = cleanNum,
                fullName = fullName.trim(),
                phone = phone?.trim()?.ifEmpty { null },
                address = address?.trim()?.ifEmpty { null },
                joinedOn = cleanJoined,
                status = status,
                notes = notes?.trim()?.ifEmpty { null },
                updatedAt = nowUtc,
                archivedAt = if (status == MemberStatus.INACTIVE) (existing.archivedAt ?: nowUtc) else null
            )
        }
        return masterDataRepository.saveMember(member, isNew = existingId == null, actorId = actor.id)
    }
}

class SaveCashAccountUseCase(
    private val organizationRepository: OrganizationRepository,
    private val masterDataRepository: MasterDataRepository,
    private val timeAndIdProvider: TimeAndIdProvider
) {
    operator fun invoke(
        existingId: String? = null,
        name: String,
        type: AccountType,
        isActive: Boolean = true
    ): DomainResult<CashAccount> {
        val actorCheck = PermissionPolicy.requireOperatorPermission(
            actor = organizationRepository.getActiveOperator(),
            permission = AppPermission.MANAGE_ACCOUNTS_AND_CATEGORIES,
            policy = organizationRepository.getPolicy()
        )
        val actor = when (actorCheck) {
            is DomainResult.Success -> actorCheck.data
            is DomainResult.Failure -> return actorCheck
        }
        if (name.isBlank()) {
            return DomainResult.Failure(
                DomainError.ValidationError("Nama akun kas wajib diisi.", mapOf("name" to "Nama akun wajib diisi."))
            )
        }
        val dup = masterDataRepository.getAllCashAccounts(activeOnly = false)
            .firstOrNull { it.name.equals(name.trim(), ignoreCase = true) && it.id != existingId }
        if (dup != null) {
            return DomainResult.Failure(DomainError.DuplicateEntity("Akun Kas", "Akun kas '${name.trim()}' sudah ada."))
        }

        val nowUtc = timeAndIdProvider.nowUtcIso()
        val account = if (existingId == null) {
            CashAccount(
                id = timeAndIdProvider.newUuid(),
                name = name.trim(),
                type = type,
                isActive = isActive,
                createdAt = nowUtc,
                updatedAt = nowUtc,
                archivedAt = if (!isActive) nowUtc else null
            )
        } else {
            val existing = masterDataRepository.getCashAccountById(existingId)
                ?: return DomainResult.Failure(DomainError.EntityNotFound("Akun Kas", existingId))
            existing.copy(
                name = name.trim(),
                type = type,
                isActive = isActive,
                updatedAt = nowUtc,
                archivedAt = if (!isActive) (existing.archivedAt ?: nowUtc) else null
            )
        }
        return masterDataRepository.saveCashAccount(account, isNew = existingId == null, actorId = actor.id)
    }
}

class SaveCategoryUseCase(
    private val organizationRepository: OrganizationRepository,
    private val masterDataRepository: MasterDataRepository,
    private val timeAndIdProvider: TimeAndIdProvider
) {
    operator fun invoke(
        existingId: String? = null,
        name: String,
        direction: CategoryDirection,
        isActive: Boolean = true,
        sortOrder: Int = 10
    ): DomainResult<Category> {
        val actorCheck = PermissionPolicy.requireOperatorPermission(
            actor = organizationRepository.getActiveOperator(),
            permission = AppPermission.MANAGE_ACCOUNTS_AND_CATEGORIES,
            policy = organizationRepository.getPolicy()
        )
        val actor = when (actorCheck) {
            is DomainResult.Success -> actorCheck.data
            is DomainResult.Failure -> return actorCheck
        }
        if (name.isBlank()) {
            return DomainResult.Failure(DomainError.ValidationError("Nama kategori wajib diisi."))
        }
        val dup = masterDataRepository.getAllCategories(direction = direction, activeOnly = false)
            .firstOrNull { it.name.equals(name.trim(), ignoreCase = true) && it.id != existingId }
        if (dup != null) {
            return DomainResult.Failure(DomainError.DuplicateEntity("Kategori", "Kategori '${name.trim()}' sudah ada."))
        }
        val nowUtc = timeAndIdProvider.nowUtcIso()
        val category = if (existingId == null) {
            Category(
                id = timeAndIdProvider.newUuid(),
                name = name.trim(),
                direction = direction,
                isSystem = false,
                isActive = isActive,
                sortOrder = sortOrder,
                createdAt = nowUtc,
                updatedAt = nowUtc
            )
        } else {
            val existing = masterDataRepository.getCategoryById(existingId)
                ?: return DomainResult.Failure(DomainError.EntityNotFound("Kategori", existingId))
            existing.copy(name = name.trim(), isActive = isActive, sortOrder = sortOrder, updatedAt = nowUtc)
        }
        return masterDataRepository.saveCategory(category, isNew = existingId == null, actorId = actor.id)
    }
}

class SaveDuesTypeUseCase(
    private val organizationRepository: OrganizationRepository,
    private val duesRepository: DuesRepository,
    private val timeAndIdProvider: TimeAndIdProvider
) {
    operator fun invoke(
        existingId: String? = null,
        name: String,
        defaultAmount: Long,
        frequency: DuesFrequency = DuesFrequency.MONTHLY,
        dueDay: Int? = 10,
        isActive: Boolean = true
    ): DomainResult<DuesType> {
        val actorCheck = PermissionPolicy.requireOperatorPermission(
            actor = organizationRepository.getActiveOperator(),
            permission = AppPermission.MANAGE_DUES,
            policy = organizationRepository.getPolicy()
        )
        val actor = when (actorCheck) {
            is DomainResult.Success -> actorCheck.data
            is DomainResult.Failure -> return actorCheck
        }
        val amtCheck = SafeMoneyMath.validatePositiveAmount(defaultAmount, "defaultAmount")
        if (amtCheck is DomainResult.Failure) return amtCheck
        if (name.isBlank()) {
            return DomainResult.Failure(DomainError.ValidationError("Nama jenis iuran wajib diisi."))
        }
        if (dueDay != null && dueDay !in 1..31) {
            return DomainResult.Failure(DomainError.ValidationError("Tanggal jatuh tempo harus antara 1 sampai 31."))
        }
        val dup = duesRepository.getAllDuesTypes(activeOnly = false)
            .firstOrNull { it.name.equals(name.trim(), ignoreCase = true) && it.id != existingId }
        if (dup != null) {
            return DomainResult.Failure(DomainError.DuplicateEntity("Jenis Iuran", "Jenis iuran '${name.trim()}' sudah ada."))
        }

        val nowUtc = timeAndIdProvider.nowUtcIso()
        val dt = if (existingId == null) {
            DuesType(
                id = timeAndIdProvider.newUuid(),
                name = name.trim(),
                defaultAmount = defaultAmount,
                frequency = frequency,
                dueDay = dueDay,
                isActive = isActive,
                createdAt = nowUtc,
                updatedAt = nowUtc
            )
        } else {
            val existing = duesRepository.getDuesTypeById(existingId)
                ?: return DomainResult.Failure(DomainError.EntityNotFound("Jenis Iuran", existingId))
            // Mengubah defaultAmount hanya berlaku untuk tagihan baru; amount_due tagihan lama tetap snapshot!
            existing.copy(
                name = name.trim(),
                defaultAmount = defaultAmount,
                frequency = frequency,
                dueDay = dueDay,
                isActive = isActive,
                updatedAt = nowUtc
            )
        }
        return duesRepository.saveDuesType(dt, isNew = existingId == null, actorId = actor.id)
    }
}

class GenerateDuesBillsUseCase(
    private val organizationRepository: OrganizationRepository,
    private val masterDataRepository: MasterDataRepository,
    private val duesRepository: DuesRepository,
    private val timeAndIdProvider: TimeAndIdProvider
) {
    operator fun invoke(
        duesTypeId: String,
        periodKey: String,
        dueDate: String? = null,
        specificMemberIds: Set<String>? = null
    ): DomainResult<GenerateBillsResult> {
        val actorCheck = PermissionPolicy.requireOperatorPermission(
            actor = organizationRepository.getActiveOperator(),
            permission = AppPermission.MANAGE_DUES,
            policy = organizationRepository.getPolicy()
        )
        val actor = when (actorCheck) {
            is DomainResult.Success -> actorCheck.data
            is DomainResult.Failure -> return actorCheck
        }

        val duesType = duesRepository.getDuesTypeById(duesTypeId)
            ?: return DomainResult.Failure(DomainError.EntityNotFound("Jenis Iuran", duesTypeId))
        if (!duesType.isActive) {
            return DomainResult.Failure(DomainError.ValidationError("Jenis iuran '${duesType.name}' tidak aktif."))
        }

        val trimmedPeriod = periodKey.trim()
        if (!DateAndInputValidator.isValidPeriodKey(trimmedPeriod)) {
            return DomainResult.Failure(
                DomainError.ValidationError("Kode periode tidak valid (contoh: 2026-12, 2026-Q4, 2026).")
            )
        }

        val resolvedDueDate = dueDate?.trim()?.ifEmpty { null } ?: inferDueDate(trimmedPeriod, duesType.dueDay)
        if (resolvedDueDate != null && !DateAndInputValidator.isValidIsoDate(resolvedDueDate)) {
            return DomainResult.Failure(DomainError.ValidationError("Tanggal jatuh tempo harus berformat YYYY-MM-DD."))
        }

        val activeMembers = masterDataRepository.searchMembers(statusFilter = MemberStatus.ACTIVE)
            .let { list -> if (specificMemberIds != null) list.filter { it.id in specificMemberIds } else list }
        if (activeMembers.isEmpty()) {
            return DomainResult.Failure(DomainError.ValidationError("Belum ada anggota aktif untuk dibuatkan tagihan."))
        }

        return duesRepository.generateBillsAtomically(
            duesType = duesType,
            periodKey = trimmedPeriod,
            dueDate = resolvedDueDate,
            activeMembers = activeMembers,
            createdAt = timeAndIdProvider.nowUtcIso(),
            actorId = actor.id
        )
    }

    private fun inferDueDate(periodKey: String, dueDay: Int?): String? {
        if (dueDay == null) return null
        if (Regex("""^\d{4}-(0[1-9]|1[0-2])$""").matches(periodKey)) {
            val year = periodKey.substring(0, 4).toInt()
            val month = periodKey.substring(5, 7).toInt()
            val maxDay = when (month) {
                1, 3, 5, 7, 8, 10, 12 -> 31
                4, 6, 9, 11 -> 30
                2 -> if (DateAndInputValidator.isLeapYear(year)) 29 else 28
                else -> 28
            }
            val clamped = dueDay.coerceIn(1, maxDay)
            return "$periodKey-${clamped.toString().padStart(2, '0')}"
        }
        return null
    }
}

class RecordDuesPaymentUseCase(
    private val organizationRepository: OrganizationRepository,
    private val masterDataRepository: MasterDataRepository,
    private val duesRepository: DuesRepository,
    private val timeAndIdProvider: TimeAndIdProvider
) {
    /**
     * Mode Bayar Cepat ("Lunas"): requestedAmount = null -> membaca sisa terbaru di dalam transaksi DB!
     * Mode Bayar Sebagian ("Parsial"): requestedAmount > 0 dan <= sisa tagihan!
     */
    operator fun invoke(
        billId: String,
        requestedAmount: Long?, // null = Lunas (bayar sisa terbaru di dalam transaksi DB)
        accountId: String,
        paymentDate: String,
        notes: String? = null,
        idempotencyKey: String? = null
    ): DomainResult<Pair<DuesBillDetail, DuesReceipt>> {
        val policy = organizationRepository.getPolicy()
        val actorCheck = PermissionPolicy.requireOperatorPermission(
            actor = organizationRepository.getActiveOperator(),
            permission = AppPermission.MANAGE_DUES,
            policy = policy
        )
        val actor = when (actorCheck) {
            is DomainResult.Success -> actorCheck.data
            is DomainResult.Failure -> return actorCheck
        }

        if (!DateAndInputValidator.isValidIsoDate(paymentDate)) {
            return DomainResult.Failure(
                DomainError.ValidationError("Tanggal pembayaran harus YYYY-MM-DD.", mapOf("paymentDate" to "Tanggal tidak valid."))
            )
        }
        if (requestedAmount != null) {
            val amtCheck = SafeMoneyMath.validatePositiveAmount(requestedAmount, "amountPaid")
            if (amtCheck is DomainResult.Failure) return amtCheck
        }

        val account = masterDataRepository.getCashAccountById(accountId)
            ?: return DomainResult.Failure(DomainError.EntityNotFound("Akun Kas", accountId))
        if (!account.isActive) {
            return DomainResult.Failure(DomainError.ValidationError("Akun kas penerima sedang tidak aktif."))
        }

        return duesRepository.recordDuesPaymentAtomically(
            billId = billId,
            requestedAmount = requestedAmount,
            allowOverpayment = policy.allowDuesOverpayment,
            allowNegativeBalance = policy.allowNegativeBalance,
            receivingAccount = account,
            paymentDate = paymentDate,
            notes = notes,
            idempotencyKey = idempotencyKey,
            actorId = actor.id,
            nowUtc = timeAndIdProvider.nowUtcIso()
        )
    }
}

class WaiveDuesBillUseCase(
    private val organizationRepository: OrganizationRepository,
    private val duesRepository: DuesRepository,
    private val timeAndIdProvider: TimeAndIdProvider
) {
    operator fun invoke(billId: String, reason: String): DomainResult<DuesBillDetail> {
        val actorCheck = PermissionPolicy.requireOperatorPermission(
            actor = organizationRepository.getActiveOperator(),
            permission = AppPermission.MANAGE_DUES,
            policy = organizationRepository.getPolicy()
        )
        val actor = when (actorCheck) {
            is DomainResult.Success -> actorCheck.data
            is DomainResult.Failure -> return actorCheck
        }

        val trimmedReason = reason.trim()
        if (trimmedReason.length < 3) {
            return DomainResult.Failure(
                DomainError.ValidationError("Alasan pembebasan (waive) wajib diisi minimal 3 karakter.")
            )
        }

        val bill = duesRepository.getBillById(billId)
            ?: return DomainResult.Failure(DomainError.EntityNotFound("Tagihan Iuran", billId))

        // Guard awal di use case + guard ulang di dalam transaksi DB (Tahap 3 #8)
        val postedPaid = duesRepository.getPostedPaidAmountForBill(bill.id)
        val anyCount = duesRepository.countAnyPaymentsForBill(bill.id)
        val calc = BillStatusCalculator.calculate(bill, postedPaid)

        if (calc.status == BillStatus.WAIVED) {
            return DomainResult.Failure(DomainError.InvalidStateTransition("Tagihan sudah dibebaskan."))
        }
        if (postedPaid > 0L || anyCount > 0L || calc.status != BillStatus.UNPAID) {
            return DomainResult.Failure(
                DomainError.InvalidStateTransition(
                    "Tagihan berstatus ${calc.status.label} atau memiliki histori pembayaran tidak boleh dibebaskan (waive). Waive hanya untuk tagihan penuh tanpa pembayaran."
                )
            )
        }

        return duesRepository.waiveBillAtomically(
            billId = bill.id,
            reason = trimmedReason,
            waivedAt = timeAndIdProvider.nowUtcIso(),
            actorId = actor.id
        )
    }
}
