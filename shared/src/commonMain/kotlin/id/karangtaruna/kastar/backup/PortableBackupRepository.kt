package id.karangtaruna.kastar.backup

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import id.karangtaruna.kastar.data.repository.SqlDelightOrganizationRepository
import id.karangtaruna.kastar.data.repository.auditJson
import id.karangtaruna.kastar.database.BendaharaDatabase
import id.karangtaruna.kastar.domain.financial.BalanceCalculator
import id.karangtaruna.kastar.domain.model.*
import id.karangtaruna.kastar.domain.repository.BackupRepository
import id.karangtaruna.kastar.domain.repository.CreatedBackupPackage
import id.karangtaruna.kastar.domain.repository.TimeAndIdProvider
import id.karangtaruna.kastar.platform.PrivateAttachmentStorage
import id.karangtaruna.kastar.platform.SqlDriverProvider
import id.karangtaruna.kastar.security.CryptoPrimitives
import id.karangtaruna.kastar.security.EncryptedBackupCodec
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.random.Random

@Serializable
data class BackupManifestFileDto(
    val path: String,
    @SerialName("size_bytes") val sizeBytes: Long,
    val sha256: String
)

@Serializable
data class BackupManifestDto(
    @SerialName("backup_format") val backupFormat: String,
    @SerialName("backup_format_version") val backupFormatVersion: Int,
    @SerialName("schema_version") val schemaVersion: Long,
    @SerialName("organization_id") val organizationId: String,
    @SerialName("organization_name") val organizationName: String,
    @SerialName("created_at") val createdAt: String,
    @SerialName("source_platform") val sourcePlatform: String,
    @SerialName("app_version") val appVersion: String,
    @SerialName("record_counts") val recordCounts: Map<String, Int>,
    val files: List<BackupManifestFileDto>
)

@Serializable
internal data class OrgDto(
    val id: String,
    val name: String,
    val region: String? = null,
    val address: String? = null,
    val chair_name: String? = null,
    val treasurer_name: String? = null,
    val term_start: String? = null,
    val term_end: String? = null,
    val currency_code: String = "IDR",
    val cut_off_date: String? = null,
    val created_at: String,
    val updated_at: String
)

@Serializable
internal data class LocalUserDto(
    val id: String,
    val display_name: String,
    val role: String,
    val credential_hash: String,
    val credential_salt: String,
    val is_active: Long,
    val created_at: String,
    val last_login_at: String? = null
)

@Serializable
internal data class MemberDto(
    val id: String,
    val member_number: String? = null,
    val full_name: String,
    val phone: String? = null,
    val address: String? = null,
    val joined_on: String? = null,
    val status: String,
    val notes: String? = null,
    val created_at: String,
    val updated_at: String,
    val archived_at: String? = null
)

@Serializable
internal data class CashAccountDto(
    val id: String,
    val name: String,
    val type: String,
    val is_active: Long,
    val created_at: String,
    val updated_at: String,
    val archived_at: String? = null
)

@Serializable
internal data class CategoryDto(
    val id: String,
    val name: String,
    val direction: String,
    val is_system: Long,
    val is_active: Long,
    val sort_order: Long,
    val created_at: String,
    val updated_at: String
)

@Serializable
internal data class ActivityDto(
    val id: String,
    val name: String,
    val description: String? = null,
    val location: String? = null,
    val start_date: String? = null,
    val end_date: String? = null,
    val status: String,
    val person_in_charge: String? = null,
    val created_at: String,
    val updated_at: String
)

@Serializable
internal data class BudgetItemDto(
    val id: String,
    val activity_id: String,
    val name: String,
    val planned_amount: Long,
    val category_id: String? = null,
    val notes: String? = null
)

@Serializable
internal data class TransactionDto(
    val id: String,
    val code: String,
    val type: String,
    val purpose: String? = null,
    val status: String,
    val category_id: String? = null,
    val activity_id: String? = null,
    val transaction_date: String,
    val amount: Long,
    val counterparty: String? = null,
    val description: String,
    val notes: String? = null,
    val idempotency_key: String? = null,
    val replaces_transaction_id: String? = null,
    val cash_count_id: String? = null,
    val created_by: String? = null,
    val created_at: String,
    val updated_at: String,
    val posted_at: String? = null,
    val voided_at: String? = null,
    val voided_by: String? = null,
    val void_reason: String? = null
)

@Serializable
internal data class LedgerEntryDto(
    val id: String,
    val transaction_id: String,
    val account_id: String,
    val direction: String,
    val amount: Long,
    val created_at: String
)

@Serializable
internal data class DuesTypeDto(
    val id: String,
    val name: String,
    val default_amount: Long,
    val frequency: String,
    val due_day: Long? = null,
    val is_active: Long,
    val created_at: String,
    val updated_at: String
)

@Serializable
internal data class DuesBillDto(
    val id: String,
    val member_id: String,
    val dues_type_id: String,
    val period_key: String,
    val amount_due: Long,
    val due_date: String? = null,
    val status_override: String? = null,
    val waive_reason: String? = null,
    val waived_by: String? = null,
    val waived_at: String? = null,
    val created_at: String,
    val created_by: String? = null
)

@Serializable
internal data class DuesPaymentDto(
    val id: String,
    val bill_id: String,
    val transaction_id: String,
    val amount_paid: Long,
    val paid_at: String,
    val idempotency_key: String? = null,
    val created_at: String
)

@Serializable
internal data class AttachmentDto(
    val id: String,
    val owner_type: String,
    val owner_id: String,
    val file_name: String,
    val relative_path: String,
    val mime_type: String,
    val size_bytes: Long,
    val sha256: String,
    val created_at: String
)

@Serializable
internal data class AuditLogDto(
    val id: String,
    val actor_user_id: String? = null,
    val action: String,
    val entity_type: String,
    val entity_id: String,
    val before_json: String? = null,
    val after_json: String? = null,
    val reason: String? = null,
    val created_at: String
)

@Serializable
internal data class AppSettingDto(
    val key: String,
    val value: String,
    val updated_at: String
)

@Serializable
internal data class TransactionTemplateDto(
    val id: String,
    val name: String,
    val type: String,
    val category_id: String? = null,
    val default_account_id: String? = null,
    val secondary_account_id: String? = null,
    val default_description: String,
    val default_amount: Long? = null,
    val sort_order: Long = 0L,
    val created_at: String,
    val updated_at: String
)

@Serializable
internal data class CashCountDto(
    val id: String,
    val account_id: String,
    val count_date: String,
    val system_amount: Long,
    val physical_amount: Long,
    val difference_amount: Long,
    val reason: String? = null,
    val adjustment_transaction_id: String? = null,
    val created_by: String? = null,
    val created_at: String
)

@Serializable
internal data class BookPeriodDto(
    val id: String,
    val period_key: String,
    val label: String,
    val start_date: String,
    val end_date: String,
    val status: String,
    val latest_revision: Long,
    val closed_at: String? = null,
    val closed_by: String? = null,
    val reopened_at: String? = null,
    val reopened_by: String? = null,
    val reopen_reason: String? = null,
    val created_at: String,
    val updated_at: String
)

@Serializable
internal data class PeriodEventDto(
    val id: String,
    val period_id: String,
    val event_type: String,
    val revision: Long,
    val snapshot_json: String? = null,
    val reason: String? = null,
    val actor_user_id: String? = null,
    val created_at: String
)

@Serializable
internal data class ImportBatchDto(
    val id: String,
    val import_type: String,
    val file_name: String,
    val file_sha256: String,
    val total_rows: Long,
    val valid_rows: Long,
    val invalid_rows: Long,
    val duplicate_rows: Long,
    val committed_rows: Long,
    val status: String,
    val actor_user_id: String? = null,
    val created_at: String
)

@Serializable
internal data class ImportRowResultDto(
    val id: String,
    val batch_id: String,
    val row_number: Long,
    val status: String,
    val entity_id: String? = null,
    val message: String? = null
)

internal data class ParsedBackupBundle(
    val manifest: BackupManifestDto,
    val isEncrypted: Boolean,
    val encryptionVersion: String?,
    val organizations: List<OrgDto>,
    val localUsers: List<LocalUserDto>,
    val members: List<MemberDto>,
    val accounts: List<CashAccountDto>,
    val categories: List<CategoryDto>,
    val activities: List<ActivityDto>,
    val budgets: List<BudgetItemDto>,
    val transactions: List<TransactionDto>,
    val ledgerEntries: List<LedgerEntryDto>,
    val duesTypes: List<DuesTypeDto>,
    val duesBills: List<DuesBillDto>,
    val duesPayments: List<DuesPaymentDto>,
    val attachments: List<AttachmentDto>,
    val auditLogs: List<AuditLogDto>,
    val appSettings: List<AppSettingDto>,
    val transactionTemplates: List<TransactionTemplateDto>,
    val cashCounts: List<CashCountDto>,
    val bookPeriods: List<BookPeriodDto>,
    val periodEvents: List<PeriodEventDto>,
    val importBatches: List<ImportBatchDto>,
    val importRowResults: List<ImportRowResultDto>,
    val attachmentBytes: Map<String, ByteArray>
)

/**
 * Repositori Backup & Restore Paket Portabel `.kastar` (Tahap 5 #1..#8, TV-021):
 * - Membaca format baru `kastar-backup` (v2) maupun format legacy `karangtaruna-backup` (v1) + `KTENC01`.
 * - Snapshot konsisten seluruh tabel + lampiran + manifest SHA-256.
 * - Validasi lengkap pada database SQLite STAGING terisolasi sebelum mengganti database aktif.
 * - `lastSuccessfulBackupAt` (`saved_confirmed_at`) hanya diperbarui setelah OS mengonfirmasi penyimpanan berkas!
 */
class PortableBackupRepository(
    private val activeDriver: SqlDriver,
    private val db: BendaharaDatabase,
    private val driverProvider: SqlDriverProvider,
    private val attachmentStorage: PrivateAttachmentStorage,
    private val timeAndIdProvider: TimeAndIdProvider,
    private val appVersion: String = "3.0.0"
) : BackupRepository {

    companion object {
        const val BACKUP_FORMAT_KASTAR = "kastar-backup"
        const val BACKUP_FORMAT_LEGACY = "karangtaruna-backup"
        const val BACKUP_FORMAT_VERSION = 2
        val CURRENT_SCHEMA_VERSION: Long get() = BendaharaDatabase.Schema.version
    }

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override fun getBackupHistory(): List<BackupHistoryItem> {
        return db.organizationAndSettingsQueries.selectAllBackupHistory().executeAsList().map { row ->
            BackupHistoryItem(
                id = row.id,
                fileName = row.file_name,
                backupFormatVersion = row.backup_format_version,
                schemaVersion = row.schema_version,
                createdAt = row.created_at,
                status = BackupStatus.fromDb(row.status),
                fileSize = row.file_size,
                checksum = row.checksum,
                savedConfirmedAt = row.saved_confirmed_at
            )
        }
    }

    override fun getLastSuccessfulBackup(): BackupHistoryItem? {
        val row = db.organizationAndSettingsQueries.selectLastSuccessfulBackup().executeAsOneOrNull() ?: return null
        return BackupHistoryItem(
            id = row.id,
            fileName = row.file_name,
            backupFormatVersion = row.backup_format_version,
            schemaVersion = row.schema_version,
            createdAt = row.created_at,
            status = BackupStatus.fromDb(row.status),
            fileSize = row.file_size,
            checksum = row.checksum,
            savedConfirmedAt = row.saved_confirmed_at
        )
    }

    override fun confirmBackupSaved(historyId: String, finalFileName: String): DomainResult<BackupHistoryItem> {
        return try {
            val existing = db.organizationAndSettingsQueries.selectBackupHistoryById(historyId).executeAsOneOrNull()
                ?: return DomainResult.Failure(DomainError.EntityNotFound("Riwayat Backup", historyId))
            val nowUtc = timeAndIdProvider.nowUtcIso()
            val cleanName = finalFileName.ifBlank { existing.file_name }
            db.transaction {
                db.organizationAndSettingsQueries.confirmBackupHistorySaved(
                    file_name = cleanName,
                    saved_confirmed_at = nowUtc,
                    id = historyId
                )
            }
            val updated = db.organizationAndSettingsQueries.selectBackupHistoryById(historyId).executeAsOne()
            DomainResult.Success(
                BackupHistoryItem(
                    id = updated.id,
                    fileName = updated.file_name,
                    backupFormatVersion = updated.backup_format_version,
                    schemaVersion = updated.schema_version,
                    createdAt = updated.created_at,
                    status = BackupStatus.fromDb(updated.status),
                    fileSize = updated.file_size,
                    checksum = updated.checksum,
                    savedConfirmedAt = updated.saved_confirmed_at
                )
            )
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal mengonfirmasi penyimpanan backup: ${e.message}"))
        }
    }

    override fun recordBackupFailure(fileName: String, reason: String) {
        try {
            val nowUtc = timeAndIdProvider.nowUtcIso()
            db.organizationAndSettingsQueries.insertBackupHistory(
                id = timeAndIdProvider.newUuid(),
                file_name = fileName.ifBlank { "backup-failed.kastar" },
                backup_format_version = BACKUP_FORMAT_VERSION.toLong(),
                schema_version = CURRENT_SCHEMA_VERSION,
                created_at = nowUtc,
                status = BackupStatus.FAILED.dbValue,
                file_size = null,
                checksum = null,
                saved_confirmed_at = null
            )
        } catch (_: Exception) {
        }
    }

    override fun createPortableBackup(password: String?, actorId: String): DomainResult<CreatedBackupPackage> {
        return try {
            val nowUtc = timeAndIdProvider.nowUtcIso()
            val today = timeAndIdProvider.todayLocalDate()

            val orgs = mutableListOf<OrgDto>()
            val users = mutableListOf<LocalUserDto>()
            val members = mutableListOf<MemberDto>()
            val accounts = mutableListOf<CashAccountDto>()
            val categories = mutableListOf<CategoryDto>()
            val activities = mutableListOf<ActivityDto>()
            val budgets = mutableListOf<BudgetItemDto>()
            val transactions = mutableListOf<TransactionDto>()
            val ledgerEntries = mutableListOf<LedgerEntryDto>()
            val duesTypes = mutableListOf<DuesTypeDto>()
            val duesBills = mutableListOf<DuesBillDto>()
            val duesPayments = mutableListOf<DuesPaymentDto>()
            val attachments = mutableListOf<AttachmentDto>()
            val auditLogs = mutableListOf<AuditLogDto>()
            val appSettings = mutableListOf<AppSettingDto>()
            val templates = mutableListOf<TransactionTemplateDto>()
            val cashCounts = mutableListOf<CashCountDto>()
            val bookPeriods = mutableListOf<BookPeriodDto>()
            val periodEvents = mutableListOf<PeriodEventDto>()
            val importBatches = mutableListOf<ImportBatchDto>()
            val importRows = mutableListOf<ImportRowResultDto>()

            db.transaction {
                db.organizationAndSettingsQueries.selectAllOrganizations().executeAsList().forEach {
                    orgs += OrgDto(it.id, it.name, it.region, it.address, it.chair_name, it.treasurer_name, it.term_start, it.term_end, it.currency_code, it.cut_off_date, it.created_at, it.updated_at)
                }
                db.organizationAndSettingsQueries.selectAllLocalUsers().executeAsList().forEach {
                    users += LocalUserDto(it.id, it.display_name, it.role, it.credential_hash, it.credential_salt, it.is_active, it.created_at, it.last_login_at)
                }
                db.masterDataQueries.selectAllMembers().executeAsList().forEach {
                    members += MemberDto(it.id, it.member_number, it.full_name, it.phone, it.address, it.joined_on, it.status, it.notes, it.created_at, it.updated_at, it.archived_at)
                }
                db.masterDataQueries.selectAllCashAccounts().executeAsList().forEach {
                    accounts += CashAccountDto(it.id, it.name, it.type, it.is_active, it.created_at, it.updated_at, it.archived_at)
                }
                db.masterDataQueries.selectAllCategories().executeAsList().forEach {
                    categories += CategoryDto(it.id, it.name, it.direction, it.is_system, it.is_active, it.sort_order, it.created_at, it.updated_at)
                }
                db.transactionsAndActivitiesQueries.selectAllActivities().executeAsList().forEach {
                    activities += ActivityDto(it.id, it.name, it.description, it.location, it.start_date, it.end_date, it.status, it.person_in_charge, it.created_at, it.updated_at)
                }
                db.transactionsAndActivitiesQueries.selectAllBudgetItems().executeAsList().forEach {
                    budgets += BudgetItemDto(it.id, it.activity_id, it.name, it.planned_amount, it.category_id, it.notes)
                }
                db.transactionsAndActivitiesQueries.selectAllTransactions().executeAsList().forEach {
                    transactions += TransactionDto(
                        it.id, it.code, it.type, it.purpose, it.status, it.category_id, it.activity_id,
                        it.transaction_date, it.amount, it.counterparty, it.description, it.notes,
                        it.idempotency_key, it.replaces_transaction_id, it.cash_count_id,
                        it.created_by, it.created_at, it.updated_at, it.posted_at, it.voided_at, it.voided_by, it.void_reason
                    )
                }
                db.transactionsAndActivitiesQueries.selectAllLedgerEntries().executeAsList().forEach {
                    ledgerEntries += LedgerEntryDto(it.id, it.transaction_id, it.account_id, it.direction, it.amount, it.created_at)
                }
                db.duesAttachmentsAuditQueries.selectAllDuesTypes().executeAsList().forEach {
                    duesTypes += DuesTypeDto(it.id, it.name, it.default_amount, it.frequency, it.due_day, it.is_active, it.created_at, it.updated_at)
                }
                db.duesAttachmentsAuditQueries.selectAllDuesBills().executeAsList().forEach {
                    duesBills += DuesBillDto(it.id, it.member_id, it.dues_type_id, it.period_key, it.amount_due, it.due_date, it.status_override, it.waive_reason, it.waived_by, it.waived_at, it.created_at, it.created_by)
                }
                db.duesAttachmentsAuditQueries.selectAllDuesPayments().executeAsList().forEach {
                    duesPayments += DuesPaymentDto(it.id, it.bill_id, it.transaction_id, it.amount_paid, it.paid_at, it.idempotency_key, it.created_at)
                }
                db.duesAttachmentsAuditQueries.selectAllAttachments().executeAsList().forEach {
                    attachments += AttachmentDto(it.id, it.owner_type, it.owner_id, it.file_name, it.relative_path, it.mime_type, it.size_bytes, it.sha256, it.created_at)
                }
                db.duesAttachmentsAuditQueries.selectAllAuditLogs().executeAsList().forEach {
                    auditLogs += AuditLogDto(it.id, it.actor_user_id, it.action, it.entity_type, it.entity_id, it.before_json, it.after_json, it.reason, it.created_at)
                }
                db.organizationAndSettingsQueries.selectAllSettings().executeAsList().forEach {
                    appSettings += AppSettingDto(it.key, it.value_, it.updated_at)
                }
                db.transactionsAndActivitiesQueries.selectAllTransactionTemplates().executeAsList().forEach {
                    templates += TransactionTemplateDto(it.id, it.name, it.type, it.category_id, it.default_account_id, it.secondary_account_id, it.default_description, it.default_amount, it.sort_order, it.created_at, it.updated_at)
                }
                db.transactionsAndActivitiesQueries.selectAllCashCounts().executeAsList().forEach {
                    cashCounts += CashCountDto(it.id, it.account_id, it.count_date, it.system_amount, it.physical_amount, it.difference_amount, it.reason, it.adjustment_transaction_id, it.created_by, it.created_at)
                }
                db.periodsAndImportsQueries.selectAllBookPeriods().executeAsList().forEach {
                    bookPeriods += BookPeriodDto(it.id, it.period_key, it.label, it.start_date, it.end_date, it.status, it.latest_revision, it.closed_at, it.closed_by, it.reopened_at, it.reopened_by, it.reopen_reason, it.created_at, it.updated_at)
                }
                db.periodsAndImportsQueries.selectAllPeriodEvents().executeAsList().forEach {
                    periodEvents += PeriodEventDto(it.id, it.period_id, it.event_type, it.revision, it.snapshot_json, it.reason, it.actor_user_id, it.created_at)
                }
                db.periodsAndImportsQueries.selectAllImportBatches().executeAsList().forEach {
                    importBatches += ImportBatchDto(it.id, it.import_type, it.file_name, it.file_sha256, it.total_rows, it.valid_rows, it.invalid_rows, it.duplicate_rows, it.committed_rows, it.status, it.actor_user_id, it.created_at)
                }
                db.periodsAndImportsQueries.selectAllImportRowResults().executeAsList().forEach {
                    importRows += ImportRowResultDto(it.id, it.batch_id, it.row_number, it.status, it.entity_id, it.message)
                }
            }

            val org = orgs.firstOrNull()
                ?: return DomainResult.Failure(DomainError.InvalidStateTransition("Organisasi belum diinisialisasi."))

            val zipEntries = linkedMapOf<String, ByteArray>()
            zipEntries["data/organization.json"] = json.encodeToString(orgs).encodeToByteArray()
            zipEntries["data/local_users.json"] = json.encodeToString(users).encodeToByteArray()
            zipEntries["data/members.json"] = json.encodeToString(members).encodeToByteArray()
            zipEntries["data/accounts.json"] = json.encodeToString(accounts).encodeToByteArray()
            zipEntries["data/categories.json"] = json.encodeToString(categories).encodeToByteArray()
            zipEntries["data/activities.json"] = json.encodeToString(activities).encodeToByteArray()
            zipEntries["data/budgets.json"] = json.encodeToString(budgets).encodeToByteArray()
            zipEntries["data/transactions.json"] = json.encodeToString(transactions).encodeToByteArray()
            zipEntries["data/ledger_entries.json"] = json.encodeToString(ledgerEntries).encodeToByteArray()
            zipEntries["data/dues_types.json"] = json.encodeToString(duesTypes).encodeToByteArray()
            zipEntries["data/dues_bills.json"] = json.encodeToString(duesBills).encodeToByteArray()
            zipEntries["data/dues_payments.json"] = json.encodeToString(duesPayments).encodeToByteArray()
            zipEntries["data/attachments.json"] = json.encodeToString(attachments).encodeToByteArray()
            zipEntries["data/audit_logs.json"] = json.encodeToString(auditLogs).encodeToByteArray()
            zipEntries["data/app_settings.json"] = json.encodeToString(appSettings).encodeToByteArray()
            zipEntries["data/transaction_templates.json"] = json.encodeToString(templates).encodeToByteArray()
            zipEntries["data/cash_counts.json"] = json.encodeToString(cashCounts).encodeToByteArray()
            zipEntries["data/book_periods.json"] = json.encodeToString(bookPeriods).encodeToByteArray()
            zipEntries["data/period_events.json"] = json.encodeToString(periodEvents).encodeToByteArray()
            zipEntries["data/import_batches.json"] = json.encodeToString(importBatches).encodeToByteArray()
            zipEntries["data/import_row_results.json"] = json.encodeToString(importRows).encodeToByteArray()

            for (att in attachments) {
                val safeRel = PrivateAttachmentStorage.sanitizeRelativePath(att.relative_path)
                val bytes = attachmentStorage.readAttachment(safeRel)
                    ?: return DomainResult.Failure(
                        DomainError.AttachmentMissing(
                            "Lampiran '${att.file_name}' tidak ditemukan di penyimpanan lokal. Backup dibatalkan agar paket tidak parsial."
                        )
                    )
                zipEntries[safeRel] = bytes
            }

            val manifestFiles = zipEntries.entries.map { (path, bytes) ->
                BackupManifestFileDto(
                    path = path,
                    sizeBytes = bytes.size.toLong(),
                    sha256 = CryptoPrimitives.sha256Hex(bytes)
                )
            }

            val manifest = BackupManifestDto(
                backupFormat = BACKUP_FORMAT_KASTAR,
                backupFormatVersion = BACKUP_FORMAT_VERSION,
                schemaVersion = CURRENT_SCHEMA_VERSION,
                organizationId = org.id,
                organizationName = org.name,
                createdAt = nowUtc,
                sourcePlatform = driverProvider.platformName,
                appVersion = appVersion,
                recordCounts = mapOf(
                    "organization" to orgs.size,
                    "local_users" to users.size,
                    "members" to members.size,
                    "accounts" to accounts.size,
                    "categories" to categories.size,
                    "activities" to activities.size,
                    "budgets" to budgets.size,
                    "transactions" to transactions.size,
                    "ledger_entries" to ledgerEntries.size,
                    "dues_types" to duesTypes.size,
                    "dues_bills" to duesBills.size,
                    "dues_payments" to duesPayments.size,
                    "attachments" to attachments.size,
                    "cash_counts" to cashCounts.size,
                    "book_periods" to bookPeriods.size
                ),
                files = manifestFiles
            )

            val allEntries = linkedMapOf<String, ByteArray>()
            allEntries["manifest.json"] = json.encodeToString(manifest).encodeToByteArray()
            allEntries.putAll(zipEntries)

            val plainZipBytes = PortableZipCodec.encodeZip(allEntries)
            val isEncrypted = !password.isNullOrEmpty()
            val finalBytes = if (isEncrypted) {
                val salt = Random.Default.nextBytes(16)
                val nonce = Random.Default.nextBytes(12)
                EncryptedBackupCodec.encryptV2(plainZipBytes, password!!, salt, nonce)
            } else {
                plainZipBytes
            }

            // Self-validation sebelum mengembalikan paket
            val selfCheck = parseAndValidateBundle(finalBytes, password)
            if (selfCheck is DomainResult.Failure) return selfCheck

            val packageChecksum = CryptoPrimitives.sha256Hex(finalBytes)
            val shortOrgId = org.id.take(8)
            val suggestedFileName = "kastar-backup-$today-$shortOrgId.kastar"
            val historyId = timeAndIdProvider.newUuid()

            // Status awal PENDING_SAVE (saved_confirmed_at = null) sesuai Tahap 5 #8!
            db.transaction {
                db.organizationAndSettingsQueries.insertBackupHistory(
                    id = historyId,
                    file_name = suggestedFileName,
                    backup_format_version = BACKUP_FORMAT_VERSION.toLong(),
                    schema_version = CURRENT_SCHEMA_VERSION,
                    created_at = nowUtc,
                    status = BackupStatus.PENDING_SAVE.dbValue,
                    file_size = finalBytes.size.toLong(),
                    checksum = packageChecksum,
                    saved_confirmed_at = null
                )
                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = actorId,
                    action = "CREATE_BACKUP_PACKAGE",
                    entity_type = "BACKUP",
                    entity_id = historyId,
                    before_json = null,
                    after_json = auditJson(
                        "fileName" to suggestedFileName,
                        "encrypted" to isEncrypted,
                        "encryptionVersion" to if (isEncrypted) "KTENC02" else "NONE",
                        "transactions" to transactions.size,
                        "sizeBytes" to finalBytes.size
                    ),
                    reason = null,
                    created_at = nowUtc
                )
            }

            DomainResult.Success(
                CreatedBackupPackage(
                    historyId = historyId,
                    suggestedFileName = suggestedFileName,
                    archiveBytes = finalBytes,
                    sha256Checksum = packageChecksum,
                    preview = manifest.toPreview(
                        attachmentCount = attachments.size,
                        isEncrypted = isEncrypted,
                        encryptionVersion = if (isEncrypted) "KTENC02" else null
                    )
                )
            )
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.DatabaseFailure("Gagal membuat paket backup .kastar: ${e.message}"))
        }
    }

    override fun inspectBackupArchive(archiveBytes: ByteArray, password: String?): DomainResult<BackupPreview> {
        return parseAndValidateBundle(archiveBytes, password).map { bundle ->
            bundle.manifest.toPreview(
                attachmentCount = bundle.attachments.size,
                isEncrypted = bundle.isEncrypted,
                encryptionVersion = bundle.encryptionVersion
            )
        }
    }

    override fun restoreFromBackupArchive(
        archiveBytes: ByteArray,
        fileName: String,
        password: String?,
        actorId: String?
    ): DomainResult<BackupPreview> {
        val parsed = parseAndValidateBundle(archiveBytes, password)
        val bundle = when (parsed) {
            is DomainResult.Success -> parsed.data
            is DomainResult.Failure -> return parsed
        }

        // FASE 1: Validasi penuh di STAGING SQLite terisolasi (database aktif belum disentuh sama sekali!)
        val stagingCheck = validateInStagingDatabase(bundle)
        if (stagingCheck is DomainResult.Failure) return stagingCheck

        // FASE 2: Atomic swap di database aktif setelah semua cek integritas lulus
        return try {
            val nowUtc = timeAndIdProvider.nowUtcIso()
            val packageChecksum = CryptoPrimitives.sha256Hex(archiveBytes)

            db.transaction {
                clearActiveDatabaseTables(activeDriver)
                insertBundleIntoDatabase(db, bundle)

                // Konsolidasi operator aktif tunggal tanpa menghapus record local_users yang dirujuk histori!
                val chosenOperator = selectSingleOperatorFromBundle(bundle.localUsers)
                if (chosenOperator != null) {
                    db.organizationAndSettingsQueries.deactivateAllUsersExcept(chosenOperator.id)
                    val normalizedRole = if (chosenOperator.role in setOf("TREASURER", "ADMIN")) chosenOperator.role else "TREASURER"
                    db.organizationAndSettingsQueries.updateLocalUser(
                        display_name = chosenOperator.display_name,
                        role = normalizedRole,
                        credential_hash = chosenOperator.credential_hash,
                        credential_salt = chosenOperator.credential_salt,
                        is_active = 1L,
                        id = chosenOperator.id
                    )
                    db.organizationAndSettingsQueries.upsertSetting(
                        SqlDelightOrganizationRepository.KEY_ACTIVE_OPERATOR_ID,
                        chosenOperator.id,
                        nowUtc
                    )
                }

                db.organizationAndSettingsQueries.insertBackupHistory(
                    id = timeAndIdProvider.newUuid(),
                    file_name = fileName.ifBlank { "restored.kastar" },
                    backup_format_version = bundle.manifest.backupFormatVersion.toLong(),
                    schema_version = bundle.manifest.schemaVersion,
                    created_at = nowUtc,
                    status = BackupStatus.RESTORED.dbValue,
                    file_size = archiveBytes.size.toLong(),
                    checksum = packageChecksum,
                    saved_confirmed_at = nowUtc
                )

                val validActor = actorId?.takeIf { id -> bundle.localUsers.any { it.id == id } }
                    ?: chosenOperator?.id

                db.duesAttachmentsAuditQueries.insertAuditLog(
                    id = timeAndIdProvider.newUuid(),
                    actor_user_id = validActor,
                    action = "RESTORE_BACKUP",
                    entity_type = "BACKUP",
                    entity_id = bundle.manifest.organizationId,
                    before_json = null,
                    after_json = auditJson(
                        "fileName" to fileName,
                        "backupFormat" to bundle.manifest.backupFormat,
                        "encryptionVersion" to bundle.encryptionVersion,
                        "transactionsCount" to bundle.transactions.size
                    ),
                    reason = "Pemulihan database lokal dari paket backup tervalidasi",
                    created_at = nowUtc
                )
            }

            attachmentStorage.replaceAllAttachmentsAtomically(bundle.attachmentBytes)

            DomainResult.Success(
                bundle.manifest.toPreview(
                    attachmentCount = bundle.attachments.size,
                    isEncrypted = bundle.isEncrypted,
                    encryptionVersion = bundle.encryptionVersion
                )
            )
        } catch (e: Exception) {
            DomainResult.Failure(
                DomainError.DatabaseFailure("Gagal menerapkan restore secara atomik (database aktif dipertahankan): ${e.message}")
            )
        }
    }

    private fun selectSingleOperatorFromBundle(users: List<LocalUserDto>): LocalUserDto? {
        return users.firstOrNull { it.is_active == 1L && it.role == "TREASURER" }
            ?: users.firstOrNull { it.is_active == 1L && it.role == "ADMIN" }
            ?: users.firstOrNull { it.is_active == 1L }
            ?: users.firstOrNull()
    }

    private fun parseAndValidateBundle(
        archiveBytes: ByteArray,
        password: String?
    ): DomainResult<ParsedBackupBundle> {
        if (archiveBytes.isEmpty()) {
            return DomainResult.Failure(DomainError.InvalidBackup("Berkas backup kosong."))
        }
        if (archiveBytes.size > PortableZipCodec.MAX_ARCHIVE_BYTES) {
            return DomainResult.Failure(DomainError.InvalidBackup("Ukuran berkas backup melebihi batas aman 64 MB."))
        }

        val encVersion = EncryptedBackupCodec.detectEncryptionVersion(archiveBytes)
        val isEncrypted = encVersion != null
        val zipBytes = if (isEncrypted) {
            if (password.isNullOrEmpty()) {
                return DomainResult.Failure(
                    DomainError.InvalidBackup("Berkas backup ini terenkripsi ($encVersion). Masukkan kata sandi backup.")
                )
            }
            EncryptedBackupCodec.decrypt(archiveBytes, password)
                ?: return DomainResult.Failure(
                    DomainError.InvalidBackup("Kata sandi backup salah atau berkas terenkripsi telah rusak/dimodifikasi.")
                )
        } else {
            archiveBytes
        }

        val entries = try {
            PortableZipCodec.decodeZip(zipBytes)
        } catch (e: Exception) {
            return DomainResult.Failure(DomainError.InvalidBackup("Arsip backup tidak valid atau korup: ${e.message}"))
        }

        val manifestBytes = entries["manifest.json"]
            ?: return DomainResult.Failure(DomainError.InvalidBackup("manifest.json tidak ditemukan di dalam arsip."))

        val manifest = try {
            json.decodeFromString<BackupManifestDto>(manifestBytes.decodeToString())
        } catch (e: Exception) {
            return DomainResult.Failure(DomainError.InvalidBackup("Format manifest.json rusak: ${e.message}"))
        }

        if (manifest.backupFormat !in setOf(BACKUP_FORMAT_KASTAR, BACKUP_FORMAT_LEGACY)) {
            return DomainResult.Failure(DomainError.InvalidBackup("Format backup '${manifest.backupFormat}' tidak dikenali."))
        }
        if (manifest.backupFormatVersion > BACKUP_FORMAT_VERSION) {
            return DomainResult.Failure(
                DomainError.InvalidBackup(
                    "Versi format backup (${manifest.backupFormatVersion}) lebih baru dari yang didukung aplikasi ini ($BACKUP_FORMAT_VERSION)."
                )
            )
        }
        if (manifest.schemaVersion > CURRENT_SCHEMA_VERSION) {
            return DomainResult.Failure(
                DomainError.UnsupportedSchemaVersion(manifest.schemaVersion, CURRENT_SCHEMA_VERSION)
            )
        }

        for (fileMeta in manifest.files) {
            val safePath = try {
                PrivateAttachmentStorage.sanitizeRelativePath(fileMeta.path)
            } catch (_: Exception) {
                return DomainResult.Failure(DomainError.InvalidBackup("Path berbahaya pada manifest: ${fileMeta.path}"))
            }
            val actualBytes = entries[safePath]
                ?: return DomainResult.Failure(DomainError.InvalidBackup("Berkas '$safePath' pada manifest hilang dari arsip."))
            if (actualBytes.size.toLong() != fileMeta.sizeBytes) {
                return DomainResult.Failure(DomainError.InvalidBackup("Ukuran berkas '$safePath' tidak cocok dengan manifest."))
            }
            val actualHash = CryptoPrimitives.sha256Hex(actualBytes)
            if (!actualHash.equals(fileMeta.sha256, ignoreCase = true)) {
                return DomainResult.Failure(DomainError.InvalidBackup("Checksum SHA-256 berkas '$safePath' tidak cocok (korup)."))
            }
        }

        fun <T> decodeRequired(path: String, decoder: (String) -> T): T {
            val bytes = entries[path] ?: throw IllegalArgumentException("Berkas wajib '$path' hilang dari arsip.")
            return decoder(bytes.decodeToString())
        }

        return try {
            val orgs = decodeRequired("data/organization.json") { json.decodeFromString<List<OrgDto>>(it) }
            val users = decodeRequired("data/local_users.json") { json.decodeFromString<List<LocalUserDto>>(it) }
            val members = decodeRequired("data/members.json") { json.decodeFromString<List<MemberDto>>(it) }
            val accounts = decodeRequired("data/accounts.json") { json.decodeFromString<List<CashAccountDto>>(it) }
            val categories = decodeRequired("data/categories.json") { json.decodeFromString<List<CategoryDto>>(it) }
            val activities = decodeRequired("data/activities.json") { json.decodeFromString<List<ActivityDto>>(it) }
            val budgets = decodeRequired("data/budgets.json") { json.decodeFromString<List<BudgetItemDto>>(it) }
            val transactions = decodeRequired("data/transactions.json") { json.decodeFromString<List<TransactionDto>>(it) }
            val ledgerEntries = decodeRequired("data/ledger_entries.json") { json.decodeFromString<List<LedgerEntryDto>>(it) }
            val duesTypes = decodeRequired("data/dues_types.json") { json.decodeFromString<List<DuesTypeDto>>(it) }
            val duesBills = decodeRequired("data/dues_bills.json") { json.decodeFromString<List<DuesBillDto>>(it) }
            val duesPayments = decodeRequired("data/dues_payments.json") { json.decodeFromString<List<DuesPaymentDto>>(it) }
            val attachments = decodeRequired("data/attachments.json") { json.decodeFromString<List<AttachmentDto>>(it) }
            val auditLogs = decodeRequired("data/audit_logs.json") { json.decodeFromString<List<AuditLogDto>>(it) }
            val appSettings = decodeRequired("data/app_settings.json") { json.decodeFromString<List<AppSettingDto>>(it) }

            // Opsional agar backup legacy (v1/v2) tetap 100% dapat dipulihkan!
            val templates = entries["data/transaction_templates.json"]?.let { json.decodeFromString<List<TransactionTemplateDto>>(it.decodeToString()) }.orEmpty()
            val cashCounts = entries["data/cash_counts.json"]?.let { json.decodeFromString<List<CashCountDto>>(it.decodeToString()) }.orEmpty()
            val bookPeriods = entries["data/book_periods.json"]?.let { json.decodeFromString<List<BookPeriodDto>>(it.decodeToString()) }.orEmpty()
            val periodEvents = entries["data/period_events.json"]?.let { json.decodeFromString<List<PeriodEventDto>>(it.decodeToString()) }.orEmpty()
            val importBatches = entries["data/import_batches.json"]?.let { json.decodeFromString<List<ImportBatchDto>>(it.decodeToString()) }.orEmpty()
            val importRows = entries["data/import_row_results.json"]?.let { json.decodeFromString<List<ImportRowResultDto>>(it.decodeToString()) }.orEmpty()

            if (orgs.isEmpty() || orgs.first().id != manifest.organizationId) {
                return DomainResult.Failure(DomainError.InvalidBackup("Data organisasi pada backup tidak konsisten dengan manifest."))
            }

            val actualCounts = mapOf(
                "members" to members.size,
                "transactions" to transactions.size,
                "ledger_entries" to ledgerEntries.size
            )
            for ((key, actual) in actualCounts) {
                val expected = manifest.recordCounts[key]
                if (expected != null && expected != actual) {
                    return DomainResult.Failure(
                        DomainError.InvalidBackup("Jumlah record '$key' ($actual) tidak sesuai manifest ($expected).")
                    )
                }
            }

            val attachmentMap = linkedMapOf<String, ByteArray>()
            for (att in attachments) {
                val safeRel = PrivateAttachmentStorage.sanitizeRelativePath(att.relative_path)
                val bytes = entries[safeRel]
                    ?: return DomainResult.Failure(DomainError.InvalidBackup("Lampiran '${att.file_name}' hilang dari arsip."))
                if (!CryptoPrimitives.sha256Hex(bytes).equals(att.sha256, ignoreCase = true)) {
                    return DomainResult.Failure(DomainError.InvalidBackup("Checksum lampiran '${att.file_name}' rusak."))
                }
                attachmentMap[safeRel] = bytes
            }

            // Validasi struktur ledger & relasi payment sebelum menyentuh staging DB
            val entriesByTx = ledgerEntries.groupBy { it.transaction_id }
            val txById = transactions.associateBy { it.id }
            val billById = duesBills.associateBy { it.id }

            for (tx in transactions) {
                if (TransactionStatus.fromDb(tx.status) == TransactionStatus.POSTED) {
                    val domainEntries = entriesByTx[tx.id].orEmpty().map {
                        LedgerEntry(it.id, it.transaction_id, it.account_id, LedgerDirection.fromDb(it.direction), it.amount, it.created_at)
                    }
                    val ledgerCheck = BalanceCalculator.validateLedgerStructure(
                        type = TransactionType.fromDb(tx.type),
                        headerAmount = tx.amount,
                        entries = domainEntries
                    )
                    if (ledgerCheck is DomainResult.Failure) {
                        return DomainResult.Failure(
                            DomainError.InvalidBackup("Integritas ledger transaksi '${tx.code}' tidak valid: ${ledgerCheck.error.message}")
                        )
                    }
                }
            }

            for (dp in duesPayments) {
                val linkedTx = txById[dp.transaction_id]
                    ?: return DomainResult.Failure(DomainError.InvalidBackup("Payment '${dp.id}' merujuk ke transaksi yang tidak ada."))
                if (linkedTx.type != "INCOME" || linkedTx.amount != dp.amount_paid) {
                    return DomainResult.Failure(DomainError.InvalidBackup("Nominal payment '${dp.id}' tidak cocok dengan transaksi kas."))
                }
                if (dp.bill_id !in billById) {
                    return DomainResult.Failure(DomainError.InvalidBackup("Payment '${dp.id}' merujuk ke invoice yang tidak ada."))
                }
            }

            DomainResult.Success(
                ParsedBackupBundle(
                    manifest = manifest,
                    isEncrypted = isEncrypted,
                    encryptionVersion = encVersion,
                    organizations = orgs,
                    localUsers = users,
                    members = members,
                    accounts = accounts,
                    categories = categories,
                    activities = activities,
                    budgets = budgets,
                    transactions = transactions,
                    ledgerEntries = ledgerEntries,
                    duesTypes = duesTypes,
                    duesBills = duesBills,
                    duesPayments = duesPayments,
                    attachments = attachments,
                    auditLogs = auditLogs,
                    appSettings = appSettings,
                    transactionTemplates = templates,
                    cashCounts = cashCounts,
                    bookPeriods = bookPeriods,
                    periodEvents = periodEvents,
                    importBatches = importBatches,
                    importRowResults = importRows,
                    attachmentBytes = attachmentMap
                )
            )
        } catch (e: Exception) {
            DomainResult.Failure(DomainError.InvalidBackup("Gagal mem-parse data JSON backup: ${e.message}"))
        }
    }

    private fun validateInStagingDatabase(bundle: ParsedBackupBundle): DomainResult<Unit> {
        val stagingDriver = driverProvider.createInMemoryStagingDriver()
        return try {
            stagingDriver.execute(null, "PRAGMA foreign_keys = ON;", 0)
            val stagingDb = BendaharaDatabase(stagingDriver)
            stagingDb.transaction {
                insertBundleIntoDatabase(stagingDb, bundle)
            }

            val fkViolations = stagingDriver.executeQuery(
                identifier = null,
                sql = "PRAGMA foreign_key_check;",
                mapper = { cursor ->
                    QueryResult.Value(cursor.next().value)
                },
                parameters = 0
            ).value
            if (fkViolations) {
                return DomainResult.Failure(DomainError.InvalidBackup("Pelanggaran relasi Foreign Key terdeteksi pada staging DB."))
            }

            val integrityResult = stagingDriver.executeQuery(
                identifier = null,
                sql = "PRAGMA integrity_check;",
                mapper = { cursor ->
                    val ok = if (cursor.next().value) cursor.getString(0) else "failed"
                    QueryResult.Value(ok ?: "failed")
                },
                parameters = 0
            ).value
            if (!integrityResult.equals("ok", ignoreCase = true)) {
                return DomainResult.Failure(DomainError.InvalidBackup("PRAGMA integrity_check gagal pada staging DB: $integrityResult"))
            }

            DomainResult.Success(Unit)
        } catch (e: Exception) {
            DomainResult.Failure(
                DomainError.InvalidBackup("Validasi staging database menolak paket backup: ${e.message}")
            )
        } finally {
            try {
                stagingDriver.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun clearActiveDatabaseTables(driver: SqlDriver) {
        val tablesInDeleteOrder = listOf(
            "import_row_results",
            "import_batches",
            "period_events",
            "book_periods",
            "dues_payments",
            "dues_bills",
            "dues_types",
            "cash_counts",
            "ledger_entries",
            "transaction_templates",
            "transactions",
            "activity_budget_items",
            "activities",
            "attachments",
            "audit_logs",
            "categories",
            "cash_accounts",
            "members",
            "app_settings",
            "local_users",
            "organization"
        )
        for (table in tablesInDeleteOrder) {
            driver.execute(null, "DELETE FROM $table;", 0)
        }
    }

    private fun insertBundleIntoDatabase(targetDb: BendaharaDatabase, bundle: ParsedBackupBundle) {
        val paymentTxIds = bundle.duesPayments.map { it.transaction_id }.toSet()

        for (o in bundle.organizations) {
            targetDb.organizationAndSettingsQueries.upsertOrganization(
                o.id, o.name, o.region, o.address, o.chair_name, o.treasurer_name,
                o.term_start, o.term_end, o.currency_code, o.cut_off_date, o.created_at, o.updated_at
            )
        }
        for (u in bundle.localUsers) {
            targetDb.organizationAndSettingsQueries.insertLocalUser(
                u.id, u.display_name, u.role, u.credential_hash, u.credential_salt, u.is_active, u.created_at, u.last_login_at
            )
        }
        for (s in bundle.appSettings) {
            targetDb.organizationAndSettingsQueries.upsertSetting(s.key, s.value, s.updated_at)
        }
        for (m in bundle.members) {
            targetDb.masterDataQueries.insertMember(
                m.id, m.member_number, m.full_name, m.phone, m.address, m.joined_on,
                m.status, m.notes, m.created_at, m.updated_at, m.archived_at
            )
        }
        for (a in bundle.accounts) {
            targetDb.masterDataQueries.insertCashAccount(
                a.id, a.name, a.type, a.is_active, a.created_at, a.updated_at, a.archived_at
            )
        }
        for (c in bundle.categories) {
            targetDb.masterDataQueries.insertCategory(
                c.id, c.name, c.direction, c.is_system, c.is_active, c.sort_order, c.created_at, c.updated_at
            )
        }
        for (act in bundle.activities) {
            targetDb.transactionsAndActivitiesQueries.insertActivity(
                act.id, act.name, act.description, act.location, act.start_date, act.end_date,
                act.status, act.person_in_charge, act.created_at, act.updated_at
            )
        }
        for (b in bundle.budgets) {
            targetDb.transactionsAndActivitiesQueries.insertBudgetItem(
                b.id, b.activity_id, b.name, b.planned_amount, b.category_id, b.notes
            )
        }
        // Urutkan agar transaksi yang dirujuk oleh replaces_transaction_id masuk lebih dulu
        val orderedTransactions = bundle.transactions.sortedWith(
            compareBy<TransactionDto> { if (it.replaces_transaction_id == null) 0 else 1 }.thenBy { it.created_at }
        )
        for (tx in orderedTransactions) {
            val inferredPurpose = tx.purpose ?: when {
                tx.type == "OPENING_BALANCE" -> "OPENING_BALANCE"
                tx.id in paymentTxIds -> "DUES_PAYMENT"
                else -> "OPERATIONAL"
            }
            targetDb.transactionsAndActivitiesQueries.insertTransaction(
                tx.id, tx.code, tx.type, inferredPurpose, tx.status, tx.category_id, tx.activity_id,
                tx.transaction_date, tx.amount, tx.counterparty, tx.description, tx.notes,
                tx.idempotency_key, tx.replaces_transaction_id, tx.cash_count_id,
                tx.created_by, tx.created_at, tx.updated_at, tx.posted_at, tx.voided_at, tx.voided_by, tx.void_reason
            )
        }
        for (le in bundle.ledgerEntries) {
            targetDb.transactionsAndActivitiesQueries.insertLedgerEntry(
                le.id, le.transaction_id, le.account_id, le.direction, le.amount, le.created_at
            )
        }
        for (cc in bundle.cashCounts) {
            targetDb.transactionsAndActivitiesQueries.insertCashCount(
                cc.id, cc.account_id, cc.count_date, cc.system_amount, cc.physical_amount,
                cc.difference_amount, cc.reason, cc.adjustment_transaction_id, cc.created_by, cc.created_at
            )
        }
        for (tpl in bundle.transactionTemplates) {
            targetDb.transactionsAndActivitiesQueries.insertTransactionTemplate(
                tpl.id, tpl.name, tpl.type, tpl.category_id, tpl.default_account_id, tpl.secondary_account_id,
                tpl.default_description, tpl.default_amount, tpl.sort_order, tpl.created_at, tpl.updated_at
            )
        }
        for (dt in bundle.duesTypes) {
            targetDb.duesAttachmentsAuditQueries.insertDuesType(
                dt.id, dt.name, dt.default_amount, dt.frequency, dt.due_day, dt.is_active, dt.created_at, dt.updated_at
            )
        }
        for (dbill in bundle.duesBills) {
            targetDb.duesAttachmentsAuditQueries.insertDuesBill(
                dbill.id, dbill.member_id, dbill.dues_type_id, dbill.period_key, dbill.amount_due, dbill.due_date,
                dbill.status_override, dbill.waive_reason, dbill.waived_by, dbill.waived_at, dbill.created_at, dbill.created_by
            )
        }
        for (dp in bundle.duesPayments) {
            targetDb.duesAttachmentsAuditQueries.insertDuesPayment(
                dp.id, dp.bill_id, dp.transaction_id, dp.amount_paid, dp.paid_at, dp.idempotency_key, dp.created_at
            )
        }
        for (att in bundle.attachments) {
            targetDb.duesAttachmentsAuditQueries.insertAttachment(
                att.id, att.owner_type, att.owner_id, att.file_name, att.relative_path,
                att.mime_type, att.size_bytes, att.sha256, att.created_at
            )
        }
        for (al in bundle.auditLogs) {
            targetDb.duesAttachmentsAuditQueries.insertAuditLog(
                al.id, al.actor_user_id, al.action, al.entity_type, al.entity_id,
                al.before_json, al.after_json, al.reason, al.created_at
            )
        }
        for (bp in bundle.bookPeriods) {
            targetDb.periodsAndImportsQueries.insertBookPeriod(
                bp.id, bp.period_key, bp.label, bp.start_date, bp.end_date, bp.status, bp.latest_revision,
                bp.closed_at, bp.closed_by, bp.reopened_at, bp.reopened_by, bp.reopen_reason, bp.created_at, bp.updated_at
            )
        }
        for (pe in bundle.periodEvents) {
            targetDb.periodsAndImportsQueries.insertPeriodEvent(
                pe.id, pe.period_id, pe.event_type, pe.revision, pe.snapshot_json, pe.reason, pe.actor_user_id, pe.created_at
            )
        }
        for (ib in bundle.importBatches) {
            targetDb.periodsAndImportsQueries.insertImportBatch(
                ib.id, ib.import_type, ib.file_name, ib.file_sha256, ib.total_rows, ib.valid_rows,
                ib.invalid_rows, ib.duplicate_rows, ib.committed_rows, ib.status, ib.actor_user_id, ib.created_at
            )
        }
        for (ir in bundle.importRowResults) {
            targetDb.periodsAndImportsQueries.insertImportRowResult(
                ir.id, ir.batch_id, ir.row_number, ir.status, ir.entity_id, ir.message
            )
        }
    }

    private fun BackupManifestDto.toPreview(
        attachmentCount: Int,
        isEncrypted: Boolean,
        encryptionVersion: String?
    ) = BackupPreview(
        backupFormat = backupFormat,
        backupFormatVersion = backupFormatVersion,
        schemaVersion = schemaVersion,
        encryptionVersion = encryptionVersion,
        isEncrypted = isEncrypted,
        organizationId = organizationId,
        organizationName = organizationName,
        createdAt = createdAt,
        sourcePlatform = sourcePlatform,
        appVersion = appVersion,
        recordCounts = recordCounts,
        attachmentCount = attachmentCount
    )
}
