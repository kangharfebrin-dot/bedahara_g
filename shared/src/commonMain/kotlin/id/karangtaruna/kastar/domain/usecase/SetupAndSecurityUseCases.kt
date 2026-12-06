package id.karangtaruna.kastar.domain.usecase

import id.karangtaruna.kastar.domain.financial.SafeMoneyMath
import id.karangtaruna.kastar.domain.model.*
import id.karangtaruna.kastar.domain.repository.OrganizationRepository
import id.karangtaruna.kastar.domain.repository.TimeAndIdProvider
import id.karangtaruna.kastar.domain.validation.AppPermission
import id.karangtaruna.kastar.domain.validation.DateAndInputValidator
import id.karangtaruna.kastar.domain.validation.PermissionPolicy
import id.karangtaruna.kastar.security.CryptoPrimitives

data class InitialSetupCommand(
    val organizationName: String,
    val treasurerName: String,
    val primaryAccountName: String = "Kas Tunai Bendahara",
    val primaryAccountType: AccountType = AccountType.CASH,
    val openingBalance: Long = 0L,
    val cutOffDate: String? = null, // Default: kemarin menurut Asia/Jakarta
    val optionalPin: String? = null,
    val region: String? = null,
    val address: String? = null
)

class SetupSingleTreasurerUseCase(
    private val organizationRepository: OrganizationRepository,
    private val timeAndIdProvider: TimeAndIdProvider
) {
    operator fun invoke(command: InitialSetupCommand): DomainResult<Organization> {
        if (organizationRepository.getOrganization() != null) {
            return DomainResult.Failure(
                DomainError.InvalidStateTransition("Organisasi sudah pernah disiapkan di perangkat ini.")
            )
        }

        val errors = mutableMapOf<String, String>()
        if (command.organizationName.isBlank()) {
            errors["organizationName"] = "Nama Karang Taruna wajib diisi."
        }
        if (command.treasurerName.isBlank()) {
            errors["treasurerName"] = "Nama Bendahara wajib diisi."
        }
        if (command.primaryAccountName.isBlank()) {
            errors["primaryAccountName"] = "Nama akun kas utama wajib diisi."
        }
        val amountCheck = SafeMoneyMath.validateNonNegativeAmount(command.openingBalance, "openingBalance")
        if (amountCheck is DomainResult.Failure) return amountCheck

        val todayJakarta = timeAndIdProvider.todayLocalDate()
        val resolvedCutOff = command.cutOffDate?.trim()?.ifEmpty { null }
            ?: DateAndInputValidator.yesterdayFrom(todayJakarta)

        if (!DateAndInputValidator.isValidIsoDate(resolvedCutOff)) {
            errors["cutOffDate"] = "Tanggal cut-off akhir hari harus berformat YYYY-MM-DD yang valid."
        }
        if (!DateAndInputValidator.isValidOptionalPin(command.optionalPin)) {
            errors["optionalPin"] = "PIN opsional harus terdiri dari 4 sampai 6 digit angka."
        }

        if (errors.isNotEmpty()) {
            return DomainResult.Failure(DomainError.ValidationError(errors.values.first(), errors))
        }

        val nowUtc = timeAndIdProvider.nowUtcIso()
        val orgId = timeAndIdProvider.newUuid()
        val operatorId = timeAndIdProvider.newUuid()
        val accountId = timeAndIdProvider.newUuid()

        val salt = CryptoPrimitives.generateSaltHex()
        val pinHash = if (command.optionalPin.isNullOrBlank()) {
            LocalUser.NO_PIN_SENTINEL
        } else {
            CryptoPrimitives.hashPin(command.optionalPin.trim(), salt)
        }

        val organization = Organization(
            id = orgId,
            name = command.organizationName.trim(),
            region = command.region?.trim()?.ifEmpty { null },
            address = command.address?.trim()?.ifEmpty { null },
            chairName = null,
            treasurerName = command.treasurerName.trim(),
            termStart = null,
            termEnd = null,
            currencyCode = "IDR",
            cutOffDate = resolvedCutOff,
            createdAt = nowUtc,
            updatedAt = nowUtc
        )

        val operator = LocalUser(
            id = operatorId,
            displayName = command.treasurerName.trim(),
            role = UserRole.TREASURER,
            credentialHash = pinHash,
            credentialSalt = salt,
            isActive = true,
            createdAt = nowUtc,
            lastLoginAt = nowUtc
        )

        val primaryAccount = CashAccount(
            id = accountId,
            name = command.primaryAccountName.trim(),
            type = command.primaryAccountType,
            isActive = true,
            createdAt = nowUtc,
            updatedAt = nowUtc
        )

        val (openingTx, openingLedger) = if (command.openingBalance > 0L) {
            val txId = timeAndIdProvider.newUuid()
            val compactDate = resolvedCutOff.replace("-", "")
            val tx = Transaction(
                id = txId,
                code = "OB-$compactDate-0001",
                type = TransactionType.OPENING_BALANCE,
                purpose = TransactionPurpose.OPENING_BALANCE,
                status = TransactionStatus.POSTED,
                categoryId = null,
                activityId = null,
                transactionDate = resolvedCutOff,
                amount = command.openingBalance,
                counterparty = null,
                description = "Saldo awal akhir hari cut-off ($resolvedCutOff) - ${primaryAccount.name}",
                notes = "Posisi saldo kas riil saat cut-off akhir hari",
                idempotencyKey = "setup-ob-$accountId",
                createdBy = operatorId,
                createdAt = nowUtc,
                updatedAt = nowUtc,
                postedAt = nowUtc
            )
            val entry = LedgerEntry(
                id = timeAndIdProvider.newUuid(),
                transactionId = txId,
                accountId = accountId,
                direction = LedgerDirection.IN,
                amount = command.openingBalance,
                createdAt = nowUtc
            )
            tx to entry
        } else {
            null to null
        }

        val defaultCategories = listOf(
            Category("cat-sys-iuran-anggota", "Iuran Anggota", CategoryDirection.INCOME, isSystem = true, isActive = true, sortOrder = 1, createdAt = nowUtc, updatedAt = nowUtc),
            Category(timeAndIdProvider.newUuid(), "Donasi & Sponsor", CategoryDirection.INCOME, isSystem = false, isActive = true, sortOrder = 2, createdAt = nowUtc, updatedAt = nowUtc),
            Category(timeAndIdProvider.newUuid(), "Bantuan Desa / Kelurahan", CategoryDirection.INCOME, isSystem = false, isActive = true, sortOrder = 3, createdAt = nowUtc, updatedAt = nowUtc),
            Category(timeAndIdProvider.newUuid(), "Usaha / Bazar Karang Taruna", CategoryDirection.INCOME, isSystem = false, isActive = true, sortOrder = 4, createdAt = nowUtc, updatedAt = nowUtc),
            Category(timeAndIdProvider.newUuid(), "Konsumsi Rapat & Kegiatan", CategoryDirection.EXPENSE, isSystem = false, isActive = true, sortOrder = 1, createdAt = nowUtc, updatedAt = nowUtc),
            Category(timeAndIdProvider.newUuid(), "Perlengkapan & Dekorasi", CategoryDirection.EXPENSE, isSystem = false, isActive = true, sortOrder = 2, createdAt = nowUtc, updatedAt = nowUtc),
            Category(timeAndIdProvider.newUuid(), "Sosial & Santunan Warga", CategoryDirection.EXPENSE, isSystem = false, isActive = true, sortOrder = 3, createdAt = nowUtc, updatedAt = nowUtc),
            Category(timeAndIdProvider.newUuid(), "Administrasi & Sekretariat", CategoryDirection.EXPENSE, isSystem = false, isActive = true, sortOrder = 4, createdAt = nowUtc, updatedAt = nowUtc),
            Category(timeAndIdProvider.newUuid(), "Olahraga & Kepemudaan", CategoryDirection.EXPENSE, isSystem = false, isActive = true, sortOrder = 5, createdAt = nowUtc, updatedAt = nowUtc)
        )

        val defaultDuesTypes = listOf(
            DuesType(
                id = timeAndIdProvider.newUuid(),
                name = "Iuran Kas Bulanan",
                defaultAmount = 10_000L,
                frequency = DuesFrequency.MONTHLY,
                dueDay = 10,
                isActive = true,
                createdAt = nowUtc,
                updatedAt = nowUtc
            )
        )

        return organizationRepository.setupSingleTreasurerAtomically(
            organization = organization,
            operator = operator,
            primaryAccount = primaryAccount,
            openingTransaction = openingTx,
            openingLedgerEntry = openingLedger,
            defaultCategories = defaultCategories,
            defaultDuesTypes = defaultDuesTypes
        )
    }
}

class VerifyOperatorPinUseCase(
    private val organizationRepository: OrganizationRepository,
    private val timeAndIdProvider: TimeAndIdProvider
) {
    private var failedAttempts = 0
    private var lockUntilEpochSec = 0L

    operator fun invoke(pinInput: String): DomainResult<LocalUser> {
        val operator = organizationRepository.getActiveOperator()
            ?: return DomainResult.Failure(DomainError.EntityNotFound("Operator Bendahara", "ACTIVE"))

        if (!operator.hasPinConfigured) {
            return DomainResult.Success(operator)
        }

        val nowSec = timeAndIdProvider.nowEpochSeconds()
        if (nowSec < lockUntilEpochSec) {
            return DomainResult.Failure(DomainError.PinLocked(lockUntilEpochSec - nowSec))
        }

        val verified = CryptoPrimitives.verifyPin(pinInput, operator.credentialHash, operator.credentialSalt)
        return if (verified) {
            failedAttempts = 0
            lockUntilEpochSec = 0L
            organizationRepository.recordOperatorUnlock(operator.id, timeAndIdProvider.nowUtcIso())
            DomainResult.Success(operator)
        } else {
            failedAttempts++
            if (failedAttempts >= 5) {
                lockUntilEpochSec = nowSec + 30L
                failedAttempts = 0
                DomainResult.Failure(DomainError.PinLocked(30L))
            } else {
                DomainResult.Failure(
                    DomainError.ValidationError("PIN tidak sesuai. Percobaan tersisa sebelum jeda: ${5 - failedAttempts}.")
                )
            }
        }
    }
}

class UpdateOperatorPinUseCase(
    private val organizationRepository: OrganizationRepository,
    private val timeAndIdProvider: TimeAndIdProvider
) {
    operator fun invoke(currentPin: String?, newPinOrNull: String?): DomainResult<Unit> {
        val actorCheck = PermissionPolicy.requireOperatorPermission(
            actor = organizationRepository.getActiveOperator(),
            permission = AppPermission.MANAGE_ORGANIZATION_AND_SECURITY,
            policy = organizationRepository.getPolicy()
        )
        val actor = when (actorCheck) {
            is DomainResult.Success -> actorCheck.data
            is DomainResult.Failure -> return actorCheck
        }

        if (actor.hasPinConfigured) {
            if (currentPin.isNullOrBlank() || !CryptoPrimitives.verifyPin(currentPin, actor.credentialHash, actor.credentialSalt)) {
                return DomainResult.Failure(DomainError.ValidationError("PIN saat ini salah."))
            }
        }

        if (!DateAndInputValidator.isValidOptionalPin(newPinOrNull)) {
            return DomainResult.Failure(
                DomainError.ValidationError("PIN baru harus 4 sampai 6 digit angka (atau kosongkan untuk menonaktifkan).")
            )
        }

        val salt = CryptoPrimitives.generateSaltHex()
        val hash = if (newPinOrNull.isNullOrBlank()) {
            LocalUser.NO_PIN_SENTINEL
        } else {
            CryptoPrimitives.hashPin(newPinOrNull.trim(), salt)
        }
        return organizationRepository.updateOperatorPin(actor.id, hash, salt, timeAndIdProvider.nowUtcIso())
    }
}
