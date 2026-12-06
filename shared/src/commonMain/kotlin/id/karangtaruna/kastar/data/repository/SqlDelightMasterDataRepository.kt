package id.karangtaruna.kastar.data.repository

import id.karangtaruna.kastar.database.BendaharaDatabase
import id.karangtaruna.kastar.domain.model.*
import id.karangtaruna.kastar.domain.repository.MasterDataRepository
import id.karangtaruna.kastar.domain.repository.TimeAndIdProvider

class SqlDelightMasterDataRepository(
    private val db: BendaharaDatabase,
    private val timeAndIdProvider: TimeAndIdProvider
) : MasterDataRepository {

    override fun getAllMembers(): List<Member> {
        return db.masterDataQueries.selectAllMembers().executeAsList().map { it.toDomain() }
    }

    override fun searchMembers(query: String, statusFilter: MemberStatus?): List<Member> {
        return db.masterDataQueries.searchMembers(
            statusFilter = statusFilter?.dbValue,
            query = query.trim()
        ).executeAsList().map { it.toDomain() }
    }

    override fun getMemberById(id: String): Member? =
        db.masterDataQueries.selectMemberById(id).executeAsOneOrNull()?.toDomain()

    override fun getMemberByNumber(memberNumber: String): Member? =
        db.masterDataQueries.selectMemberByNumber(memberNumber).executeAsOneOrNull()?.toDomain()

    override fun saveMember(member: Member, isNew: Boolean, actorId: String): DomainResult<Member> {
        return try {
            val nowUtc = timeAndIdProvider.nowUtcIso()
            db.transaction {
                if (isNew) {
                    db.masterDataQueries.insertMember(
                        id = member.id,
                        member_number = member.memberNumber,
                        full_name = member.fullName,
                        phone = member.phone,
                        address = member.address,
                        joined_on = member.joinedOn,
                        status = member.status.dbValue,
                        notes = member.notes,
                        created_at = member.createdAt,
                        updated_at = member.updatedAt,
                        archived_at = member.archivedAt
                    )
                } else {
                    db.masterDataQueries.updateMember(
                        member_number = member.memberNumber,
                        full_name = member.fullName,
                        phone = member.phone,
                        address = member.address,
                        joined_on = member.joinedOn,
                        status = member.status.dbValue,
                        notes = member.notes,
                        updated_at = member.updatedAt,
                        archived_at = member.archivedAt,
                        id = member.id
                    )
                }
                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = actorId,
                    action = if (isNew) "CREATE_MEMBER" else "UPDATE_MEMBER",
                    entity_type = "MEMBER",
                    entity_id = member.id,
                    before_json = null,
                    after_json = auditJson("name" to member.fullName, "status" to member.status.dbValue),
                    reason = null,
                    created_at = nowUtc
                )
            }
            DomainResult.Success(member)
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal menyimpan anggota: ${e.message}"))
        }
    }

    override fun archiveOrDeleteMember(memberId: String, nowUtc: String, actorId: String): DomainResult<Unit> {
        return try {
            val existing = getMemberById(memberId)
                ?: return DomainResult.Failure(DomainError.EntityNotFound("Anggota", memberId))
            val billCount = db.masterDataQueries.countMemberBills(memberId).executeAsOne()
            db.transaction {
                if (billCount > 0L) {
                    db.masterDataQueries.updateMember(
                        member_number = existing.memberNumber,
                        full_name = existing.fullName,
                        phone = existing.phone,
                        address = existing.address,
                        joined_on = existing.joinedOn,
                        status = MemberStatus.INACTIVE.dbValue,
                        notes = existing.notes,
                        updated_at = nowUtc,
                        archived_at = nowUtc,
                        id = memberId
                    )
                } else {
                    db.masterDataQueries.deleteMemberById(memberId)
                }
                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = actorId,
                    action = if (billCount > 0L) "ARCHIVE_MEMBER" else "DELETE_MEMBER",
                    entity_type = "MEMBER",
                    entity_id = memberId,
                    before_json = auditJson("name" to existing.fullName),
                    after_json = auditJson("archived" to (billCount > 0L)),
                    reason = null,
                    created_at = nowUtc
                )
            }
            DomainResult.Success(Unit)
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal mengarsipkan anggota: ${e.message}"))
        }
    }

    override fun getAllCashAccounts(activeOnly: Boolean): List<CashAccount> {
        val rows = if (activeOnly) {
            db.masterDataQueries.selectActiveCashAccounts().executeAsList()
        } else {
            db.masterDataQueries.selectAllCashAccounts().executeAsList()
        }
        return rows.map { it.toDomain() }
    }

    override fun getCashAccountById(id: String): CashAccount? =
        db.masterDataQueries.selectCashAccountById(id).executeAsOneOrNull()?.toDomain()

    override fun getAccountBalances(): List<CashAccountWithBalance> {
        val accounts = getAllCashAccounts(activeOnly = false)
        val balanceRows = db.transactionsAndActivitiesQueries.selectAccountBalancesPosted().executeAsList()
            .associate { it.account_id to it.balance }
        return accounts.map { acc ->
            val entryCount = db.masterDataQueries.countAccountLedgerEntries(acc.id).executeAsOne()
            CashAccountWithBalance(
                account = acc,
                balance = balanceRows[acc.id] ?: 0L,
                hasLedgerHistory = entryCount > 0L
            )
        }
    }

    override fun getSingleAccountBalance(accountId: String): Long =
        db.transactionsAndActivitiesQueries.selectSingleAccountBalancePosted(accountId).executeAsOne()

    override fun saveCashAccount(account: CashAccount, isNew: Boolean, actorId: String): DomainResult<CashAccount> {
        return try {
            val nowUtc = timeAndIdProvider.nowUtcIso()
            db.transaction {
                if (isNew) {
                    db.masterDataQueries.insertCashAccount(
                        id = account.id,
                        name = account.name,
                        type = account.type.dbValue,
                        is_active = if (account.isActive) 1L else 0L,
                        created_at = account.createdAt,
                        updated_at = account.updatedAt,
                        archived_at = account.archivedAt
                    )
                } else {
                    db.masterDataQueries.updateCashAccount(
                        name = account.name,
                        type = account.type.dbValue,
                        is_active = if (account.isActive) 1L else 0L,
                        updated_at = account.updatedAt,
                        archived_at = account.archivedAt,
                        id = account.id
                    )
                }
                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = actorId,
                    action = if (isNew) "CREATE_CASH_ACCOUNT" else "UPDATE_CASH_ACCOUNT",
                    entity_type = "CASH_ACCOUNT",
                    entity_id = account.id,
                    before_json = null,
                    after_json = auditJson("name" to account.name, "type" to account.type.dbValue, "isActive" to account.isActive),
                    reason = null,
                    created_at = nowUtc
                )
            }
            DomainResult.Success(account)
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal menyimpan akun kas: ${e.message}"))
        }
    }

    override fun archiveCashAccount(accountId: String, nowUtc: String, actorId: String): DomainResult<CashAccount> {
        val existing = getCashAccountById(accountId)
            ?: return DomainResult.Failure(DomainError.EntityNotFound("Akun Kas", accountId))
        val updated = existing.copy(isActive = false, updatedAt = nowUtc, archivedAt = nowUtc)
        return saveCashAccount(updated, isNew = false, actorId = actorId)
    }

    override fun getAllCategories(direction: CategoryDirection?, activeOnly: Boolean): List<Category> {
        val rows = if (direction != null) {
            db.masterDataQueries.selectCategoriesByDirection(
                direction = direction.dbValue,
                activeOnly = if (activeOnly) 1L else 0L
            ).executeAsList()
        } else {
            db.masterDataQueries.selectAllCategories().executeAsList()
                .filter { !activeOnly || it.is_active == 1L }
        }
        return rows.map { it.toDomain() }
    }

    override fun getCategoryById(id: String): Category? =
        db.masterDataQueries.selectCategoryById(id).executeAsOneOrNull()?.toDomain()

    override fun saveCategory(category: Category, isNew: Boolean, actorId: String): DomainResult<Category> {
        return try {
            val nowUtc = timeAndIdProvider.nowUtcIso()
            db.transaction {
                if (isNew) {
                    db.masterDataQueries.insertCategory(
                        id = category.id,
                        name = category.name,
                        direction = category.direction.dbValue,
                        is_system = if (category.isSystem) 1L else 0L,
                        is_active = if (category.isActive) 1L else 0L,
                        sort_order = category.sortOrder.toLong(),
                        created_at = category.createdAt,
                        updated_at = category.updatedAt
                    )
                } else {
                    db.masterDataQueries.updateCategory(
                        name = category.name,
                        is_active = if (category.isActive) 1L else 0L,
                        sort_order = category.sortOrder.toLong(),
                        updated_at = category.updatedAt,
                        id = category.id
                    )
                }
                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = actorId,
                    action = if (isNew) "CREATE_CATEGORY" else "UPDATE_CATEGORY",
                    entity_type = "CATEGORY",
                    entity_id = category.id,
                    before_json = null,
                    after_json = auditJson("name" to category.name, "direction" to category.direction.dbValue),
                    reason = null,
                    created_at = nowUtc
                )
            }
            DomainResult.Success(category)
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal menyimpan kategori: ${e.message}"))
        }
    }
}

private fun id.karangtaruna.kastar.database.Members.toDomain() = Member(
    id = id,
    memberNumber = member_number,
    fullName = full_name,
    phone = phone,
    address = address,
    joinedOn = joined_on,
    status = MemberStatus.fromDb(status),
    notes = notes,
    createdAt = created_at,
    updatedAt = updated_at,
    archivedAt = archived_at
)

private fun id.karangtaruna.kastar.database.Cash_accounts.toDomain() = CashAccount(
    id = id,
    name = name,
    type = AccountType.fromDb(type),
    isActive = is_active == 1L,
    createdAt = created_at,
    updatedAt = updated_at,
    archivedAt = archived_at
)

private fun id.karangtaruna.kastar.database.Categories.toDomain() = Category(
    id = id,
    name = name,
    direction = CategoryDirection.fromDb(direction),
    isSystem = is_system == 1L,
    isActive = is_active == 1L,
    sortOrder = sort_order.toInt(),
    createdAt = created_at,
    updatedAt = updated_at
)
