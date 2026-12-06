package id.karangtaruna.kastar.data.repository

import id.karangtaruna.kastar.database.BendaharaDatabase
import id.karangtaruna.kastar.domain.model.*
import id.karangtaruna.kastar.domain.repository.OrganizationRepository
import id.karangtaruna.kastar.domain.repository.TimeAndIdProvider

class SqlDelightOrganizationRepository(
    private val db: BendaharaDatabase,
    private val timeAndIdProvider: TimeAndIdProvider
) : OrganizationRepository {

    companion object {
        const val KEY_ACTIVE_OPERATOR_ID = "active_operator_id"
        const val KEY_ALLOW_NEGATIVE_BALANCE = "policy_allow_negative_balance"
        const val KEY_ALLOW_DUES_OVERPAYMENT = "policy_allow_dues_overpayment"
        const val KEY_REQUIRE_EXPENSE_ATTACHMENT = "policy_require_expense_attachment"
        const val KEY_EXPENSE_ATTACHMENT_MIN = "policy_expense_attachment_min"
        const val KEY_BACKUP_REMINDER_DAYS = "policy_backup_reminder_days"
        const val KEY_DARK_THEME = "ui_dark_theme_preference"
        const val KEY_REDUCED_MOTION = "ui_reduced_motion"
    }

    override fun getOrganization(): Organization? {
        val row = db.organizationAndSettingsQueries.selectOrganization().executeAsOneOrNull() ?: return null
        return Organization(
            id = row.id,
            name = row.name,
            region = row.region,
            address = row.address,
            chairName = row.chair_name,
            treasurerName = row.treasurer_name,
            termStart = row.term_start,
            termEnd = row.term_end,
            currencyCode = row.currency_code,
            cutOffDate = row.cut_off_date,
            createdAt = row.created_at,
            updatedAt = row.updated_at
        )
    }

    override fun getAllUsers(): List<LocalUser> {
        return db.organizationAndSettingsQueries.selectAllLocalUsers().executeAsList().map { row ->
            LocalUser(
                id = row.id,
                displayName = row.display_name,
                role = UserRole.fromDb(row.role),
                credentialHash = row.credential_hash,
                credentialSalt = row.credential_salt,
                isActive = row.is_active == 1L,
                createdAt = row.created_at,
                lastLoginAt = row.last_login_at
            )
        }
    }

    override fun getActiveOperator(): LocalUser? {
        val configuredId = db.organizationAndSettingsQueries.selectSettingByKey(KEY_ACTIVE_OPERATOR_ID)
            .executeAsOneOrNull()?.value_
        val activeUsers = getAllUsers().filter { it.isActive }
        if (configuredId != null) {
            val found = activeUsers.firstOrNull { it.id == configuredId }
            if (found != null) return found
        }
        val operatorCandidates = activeUsers.filter { it.role == UserRole.TREASURER || it.role == UserRole.ADMIN }
        return if (operatorCandidates.size == 1) {
            operatorCandidates.first()
        } else if (activeUsers.size == 1 && operatorCandidates.isNotEmpty()) {
            operatorCandidates.first()
        } else {
            null
        }
    }

    override fun getPolicy(): OrganizationPolicy {
        val map = db.organizationAndSettingsQueries.selectAllSettings().executeAsList()
            .associate { it.key to it.value_ }
        return OrganizationPolicy(
            allowNegativeBalance = map[KEY_ALLOW_NEGATIVE_BALANCE]?.toBooleanStrictOrNull() ?: false,
            allowDuesOverpayment = map[KEY_ALLOW_DUES_OVERPAYMENT]?.toBooleanStrictOrNull() ?: false,
            requireExpenseAttachment = map[KEY_REQUIRE_EXPENSE_ATTACHMENT]?.toBooleanStrictOrNull() ?: false,
            expenseAttachmentMinAmount = map[KEY_EXPENSE_ATTACHMENT_MIN]?.toLongOrNull() ?: 500_000L,
            backupReminderDays = map[KEY_BACKUP_REMINDER_DAYS]?.toIntOrNull() ?: 30,
            darkThemePreference = map[KEY_DARK_THEME] ?: "SYSTEM",
            reducedMotion = map[KEY_REDUCED_MOTION]?.toBooleanStrictOrNull() ?: false
        )
    }

    override fun updatePolicy(policy: OrganizationPolicy, actorId: String): DomainResult<OrganizationPolicy> {
        return try {
            val nowUtc = timeAndIdProvider.nowUtcIso()
            val before = getPolicy()
            db.transaction {
                db.organizationAndSettingsQueries.upsertSetting(KEY_ALLOW_NEGATIVE_BALANCE, policy.allowNegativeBalance.toString(), nowUtc)
                db.organizationAndSettingsQueries.upsertSetting(KEY_ALLOW_DUES_OVERPAYMENT, policy.allowDuesOverpayment.toString(), nowUtc)
                db.organizationAndSettingsQueries.upsertSetting(KEY_REQUIRE_EXPENSE_ATTACHMENT, policy.requireExpenseAttachment.toString(), nowUtc)
                db.organizationAndSettingsQueries.upsertSetting(KEY_EXPENSE_ATTACHMENT_MIN, policy.expenseAttachmentMinAmount.toString(), nowUtc)
                db.organizationAndSettingsQueries.upsertSetting(KEY_BACKUP_REMINDER_DAYS, policy.backupReminderDays.toString(), nowUtc)
                db.organizationAndSettingsQueries.upsertSetting(KEY_DARK_THEME, policy.darkThemePreference, nowUtc)
                db.organizationAndSettingsQueries.upsertSetting(KEY_REDUCED_MOTION, policy.reducedMotion.toString(), nowUtc)

                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = actorId,
                    action = "UPDATE_POLICY",
                    entity_type = "SETTINGS",
                    entity_id = "POLICY",
                    before_json = auditJson(
                        "allowNegativeBalance" to before.allowNegativeBalance,
                        "allowDuesOverpayment" to before.allowDuesOverpayment,
                        "requireExpenseAttachment" to before.requireExpenseAttachment
                    ),
                    after_json = auditJson(
                        "allowNegativeBalance" to policy.allowNegativeBalance,
                        "allowDuesOverpayment" to policy.allowDuesOverpayment,
                        "requireExpenseAttachment" to policy.requireExpenseAttachment
                    ),
                    reason = null,
                    created_at = nowUtc
                )
            }
            DomainResult.Success(policy)
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal menyimpan pengaturan: ${e.message}"))
        }
    }

    override fun setupSingleTreasurerAtomically(
        organization: Organization,
        operator: LocalUser,
        primaryAccount: CashAccount,
        openingTransaction: Transaction?,
        openingLedgerEntry: LedgerEntry?,
        defaultCategories: List<Category>,
        defaultDuesTypes: List<DuesType>
    ): DomainResult<Organization> {
        return try {
            val nowUtc = organization.createdAt
            db.transaction {
                db.organizationAndSettingsQueries.upsertOrganization(
                    id = organization.id,
                    name = organization.name,
                    region = organization.region,
                    address = organization.address,
                    chair_name = organization.chairName,
                    treasurer_name = organization.treasurerName,
                    term_start = organization.termStart,
                    term_end = organization.termEnd,
                    currency_code = organization.currencyCode,
                    cut_off_date = organization.cutOffDate,
                    created_at = organization.createdAt,
                    updated_at = organization.updatedAt
                )

                db.organizationAndSettingsQueries.insertLocalUser(
                    id = operator.id,
                    display_name = operator.displayName,
                    role = operator.role.dbValue,
                    credential_hash = operator.credentialHash,
                    credential_salt = operator.credentialSalt,
                    is_active = 1L,
                    created_at = operator.createdAt,
                    last_login_at = operator.lastLoginAt
                )

                db.organizationAndSettingsQueries.upsertSetting(KEY_ACTIVE_OPERATOR_ID, operator.id, nowUtc)
                db.organizationAndSettingsQueries.upsertSetting(KEY_ALLOW_NEGATIVE_BALANCE, "false", nowUtc)
                db.organizationAndSettingsQueries.upsertSetting(KEY_ALLOW_DUES_OVERPAYMENT, "false", nowUtc)
                db.organizationAndSettingsQueries.upsertSetting(KEY_BACKUP_REMINDER_DAYS, "30", nowUtc)

                db.masterDataQueries.insertCashAccount(
                    id = primaryAccount.id,
                    name = primaryAccount.name,
                    type = primaryAccount.type.dbValue,
                    is_active = 1L,
                    created_at = primaryAccount.createdAt,
                    updated_at = primaryAccount.updatedAt,
                    archived_at = null
                )

                for (cat in defaultCategories) {
                    db.masterDataQueries.insertCategory(
                        id = cat.id,
                        name = cat.name,
                        direction = cat.direction.dbValue,
                        is_system = if (cat.isSystem) 1L else 0L,
                        is_active = 1L,
                        sort_order = cat.sortOrder.toLong(),
                        created_at = cat.createdAt,
                        updated_at = cat.updatedAt
                    )
                }

                for (dt in defaultDuesTypes) {
                    db.duesAttachmentsAuditQueries.insertDuesType(
                        id = dt.id,
                        name = dt.name,
                        default_amount = dt.defaultAmount,
                        frequency = dt.frequency.dbValue,
                        due_day = dt.dueDay?.toLong(),
                        is_active = 1L,
                        created_at = dt.createdAt,
                        updated_at = dt.updatedAt
                    )
                }

                if (openingTransaction != null && openingLedgerEntry != null) {
                    db.transactionsAndActivitiesQueries.insertTransaction(
                        id = openingTransaction.id,
                        code = openingTransaction.code,
                        type = openingTransaction.type.dbValue,
                        purpose = openingTransaction.purpose.dbValue,
                        status = openingTransaction.status.dbValue,
                        category_id = null,
                        activity_id = null,
                        transaction_date = openingTransaction.transactionDate,
                        amount = openingTransaction.amount,
                        counterparty = null,
                        description = openingTransaction.description,
                        notes = openingTransaction.notes,
                        idempotency_key = openingTransaction.idempotencyKey,
                        replaces_transaction_id = null,
                        cash_count_id = null,
                        created_by = operator.id,
                        created_at = openingTransaction.createdAt,
                        updated_at = openingTransaction.updatedAt,
                        posted_at = openingTransaction.postedAt,
                        voided_at = null,
                        voided_by = null,
                        void_reason = null
                    )

                    db.transactionsAndActivitiesQueries.insertLedgerEntry(
                        id = openingLedgerEntry.id,
                        transaction_id = openingLedgerEntry.transactionId,
                        account_id = openingLedgerEntry.accountId,
                        direction = openingLedgerEntry.direction.dbValue,
                        amount = openingLedgerEntry.amount,
                        created_at = openingLedgerEntry.createdAt
                    )
                }

                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = operator.id,
                    action = "INITIAL_SETUP",
                    entity_type = "ORGANIZATION",
                    entity_id = organization.id,
                    before_json = null,
                    after_json = auditJson(
                        "organization" to organization.name,
                        "treasurer" to operator.displayName,
                        "primaryAccount" to primaryAccount.name,
                        "openingBalance" to (openingTransaction?.amount ?: 0L),
                        "cutOffDate" to organization.cutOffDate
                    ),
                    reason = "Inisialisasi KasTar v3 Satu Bendahara",
                    created_at = nowUtc
                )
            }
            DomainResult.Success(organization)
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal menjalankan setup awal: ${e.message}"))
        }
    }

    override fun updateOrganizationProfile(
        organization: Organization,
        operatorName: String,
        actorId: String
    ): DomainResult<Organization> {
        return try {
            val nowUtc = timeAndIdProvider.nowUtcIso()
            val updatedOrg = organization.copy(treasurerName = operatorName, updatedAt = nowUtc)
            db.transaction {
                db.organizationAndSettingsQueries.upsertOrganization(
                    id = updatedOrg.id,
                    name = updatedOrg.name,
                    region = updatedOrg.region,
                    address = updatedOrg.address,
                    chair_name = updatedOrg.chairName,
                    treasurer_name = updatedOrg.treasurerName,
                    term_start = updatedOrg.termStart,
                    term_end = updatedOrg.termEnd,
                    currency_code = updatedOrg.currencyCode,
                    cut_off_date = updatedOrg.cutOffDate,
                    created_at = updatedOrg.createdAt,
                    updated_at = updatedOrg.updatedAt
                )
                val actor = db.organizationAndSettingsQueries.selectLocalUserById(actorId).executeAsOneOrNull()
                if (actor != null) {
                    db.organizationAndSettingsQueries.updateLocalUser(
                        display_name = operatorName,
                        role = actor.role,
                        credential_hash = actor.credential_hash,
                        credential_salt = actor.credential_salt,
                        is_active = 1L,
                        id = actor.id
                    )
                }
                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = actorId,
                    action = "UPDATE_ORGANIZATION",
                    entity_type = "ORGANIZATION",
                    entity_id = updatedOrg.id,
                    before_json = null,
                    after_json = auditJson("name" to updatedOrg.name, "treasurer" to operatorName),
                    reason = null,
                    created_at = nowUtc
                )
            }
            DomainResult.Success(updatedOrg)
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal memperbarui profil organisasi: ${e.message}"))
        }
    }

    /**
     * Migrasi aman profil multi-role lama menjadi satu operator Bendahara (Tahap 1 #4 & #5):
     * - Mempertahankan semua record di local_users agar foreign key histori/audit tidak putus.
     * - Menonaktifkan profil lain dan mempromosikan operator terpilih ke TREASURER bila perlu.
     * - Mengembalikan AmbiguousOperatorMigration bila terdapat >1 kandidat TREASURER/ADMIN aktif tanpa pilihan eksplisit.
     */
    override fun migrateToSingleOperator(selectedUserId: String?): DomainResult<LocalUser> {
        val allUsers = getAllUsers()
        if (allUsers.isEmpty()) {
            return DomainResult.Failure(DomainError.EntityNotFound("LocalUser", "NONE"))
        }

        val chosen = if (selectedUserId != null) {
            allUsers.firstOrNull { it.id == selectedUserId }
                ?: return DomainResult.Failure(DomainError.EntityNotFound("LocalUser", selectedUserId))
        } else {
            val activeTreasurers = allUsers.filter { it.isActive && it.role == UserRole.TREASURER }
            val activeAdmins = allUsers.filter { it.isActive && it.role == UserRole.ADMIN }
            val candidates = activeTreasurers + activeAdmins
            when {
                candidates.size == 1 -> candidates.first()
                candidates.size > 1 -> return DomainResult.Failure(
                    DomainError.AmbiguousOperatorMigration(candidates = candidates)
                )
                allUsers.size == 1 -> allUsers.first()
                else -> return DomainResult.Failure(
                    DomainError.AmbiguousOperatorMigration(candidates = allUsers)
                )
            }
        }

        val nowUtc = timeAndIdProvider.nowUtcIso()
        val normalizedRole = if (chosen.role in setOf(UserRole.TREASURER, UserRole.ADMIN)) {
            chosen.role
        } else {
            UserRole.TREASURER
        }

        db.transaction {
            db.organizationAndSettingsQueries.deactivateAllUsersExcept(chosen.id)
            db.organizationAndSettingsQueries.updateLocalUser(
                display_name = chosen.displayName,
                role = normalizedRole.dbValue,
                credential_hash = chosen.credentialHash,
                credential_salt = chosen.credentialSalt,
                is_active = 1L,
                id = chosen.id
            )
            db.organizationAndSettingsQueries.upsertSetting(KEY_ACTIVE_OPERATOR_ID, chosen.id, nowUtc)
            db.duesAttachmentsAuditQueries.insertAuditLog(
                id = timeAndIdProvider.newUuid(),
                actor_user_id = chosen.id,
                action = "MIGRATE_SINGLE_OPERATOR",
                entity_type = "LOCAL_USER",
                entity_id = chosen.id,
                before_json = auditJson("previousRole" to chosen.role.dbValue, "totalProfilesPreserved" to allUsers.size),
                after_json = auditJson("activeOperatorId" to chosen.id, "role" to normalizedRole.dbValue),
                reason = "Konsolidasi ke model Satu Bendahara tanpa menghapus referensi audit",
                created_at = nowUtc
            )
        }

        return DomainResult.Success(chosen.copy(role = normalizedRole, isActive = true))
    }

    override fun updateOperatorPin(
        operatorId: String,
        newHash: String,
        newSalt: String,
        nowUtc: String
    ): DomainResult<Unit> {
        return try {
            val existing = db.organizationAndSettingsQueries.selectLocalUserById(operatorId).executeAsOneOrNull()
                ?: return DomainResult.Failure(DomainError.EntityNotFound("Operator", operatorId))
            db.transaction {
                db.organizationAndSettingsQueries.updateLocalUser(
                    display_name = existing.display_name,
                    role = existing.role,
                    credential_hash = newHash,
                    credential_salt = newSalt,
                    is_active = 1L,
                    id = operatorId
                )
                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = operatorId,
                    action = if (newHash == LocalUser.NO_PIN_SENTINEL) "DISABLE_PIN" else "UPDATE_PIN",
                    entity_type = "SECURITY",
                    entity_id = operatorId,
                    before_json = null,
                    after_json = auditJson("pinEnabled" to (newHash != LocalUser.NO_PIN_SENTINEL)),
                    reason = null,
                    created_at = nowUtc
                )
            }
            DomainResult.Success(Unit)
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal memperbarui PIN: ${e.message}"))
        }
    }

    override fun recordOperatorUnlock(operatorId: String, nowUtc: String) {
        db.organizationAndSettingsQueries.updateLastLogin(nowUtc, operatorId)
    }

    override fun getAuditLogs(entityType: String?, entityId: String?, limit: Int): List<AuditLogEntry> {
        return db.duesAttachmentsAuditQueries.selectAuditLogsFiltered(
            entityType = entityType,
            entityId = entityId,
            limitCount = limit.toLong()
        ).executeAsList().map { row ->
            AuditLogEntry(
                id = row.id,
                actorUserId = row.actor_user_id,
                action = row.action,
                entityType = row.entity_type,
                entityId = row.entity_id,
                beforeJson = row.before_json,
                afterJson = row.after_json,
                reason = row.reason,
                createdAt = row.created_at
            )
        }
    }
}
