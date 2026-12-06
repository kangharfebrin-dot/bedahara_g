package id.karangtaruna.kastar.domain.model

sealed class DomainResult<out T> {
    data class Success<T>(val data: T) : DomainResult<T>()
    data class Failure(val error: DomainError) : DomainResult<Nothing>()

    val isSuccess: Boolean get() = this is Success
    val isFailure: Boolean get() = this is Failure

    fun getOrNull(): T? = (this as? Success)?.data
    fun errorOrNull(): DomainError? = (this as? Failure)?.error
}

inline fun <T, R> DomainResult<T>.map(transform: (T) -> R): DomainResult<R> = when (this) {
    is DomainResult.Success -> DomainResult.Success(transform(data))
    is DomainResult.Failure -> this
}

sealed class DomainError(open val code: String, open val message: String) {
    data class ValidationError(
        override val message: String,
        val fieldErrors: Map<String, String> = emptyMap(),
        override val code: String = "ERR_VALIDATION"
    ) : DomainError(code, message)

    data class InsufficientBalance(
        val accountName: String,
        val availableBalance: Long,
        val requiredAmount: Long,
        val asOfDate: String? = null
    ) : DomainError(
        code = "ERR_INSUFFICIENT_BALANCE",
        message = if (asOfDate != null) {
            "Saldo akun '$accountName' pada tanggal $asOfDate tidak mencukupi (tersedia Rp$availableBalance, dibutuhkan Rp$requiredAmount)."
        } else {
            "Saldo akun '$accountName' tidak mencukupi (tersedia Rp$availableBalance, dibutuhkan Rp$requiredAmount)."
        }
    )

    data class CutoffViolation(
        val transactionDate: String,
        val cutOffDate: String,
        override val message: String = "Tanggal transaksi ($transactionDate) tidak boleh pada atau sebelum tanggal cut-off saldo awal ($cutOffDate). Gunakan Wizard Histori Cut-off bila ingin mengimpor data lama."
    ) : DomainError("ERR_CUTOFF_BOUNDARY", message)

    data class PeriodLocked(
        val periodKey: String,
        val transactionDate: String,
        override val message: String = "Periode '$periodKey' sudah ditutup buku. Tanggal $transactionDate terkunci; buka kembali periode dengan alasan bila perlu koreksi."
    ) : DomainError("ERR_PERIOD_LOCKED", message)

    data class DuplicateEntity(
        val entityName: String,
        override val message: String
    ) : DomainError("ERR_DUPLICATE", message)

    data class EntityNotFound(
        val entityName: String,
        val entityId: String
    ) : DomainError("ERR_NOT_FOUND", "$entityName ($entityId) tidak ditemukan.")

    data class InvalidStateTransition(
        override val message: String,
        override val code: String = "ERR_INVALID_STATE"
    ) : DomainError(code, message)

    data class PermissionDenied(
        val actionName: String,
        val role: UserRole?,
        override val message: String = "Operator tidak memiliki izin untuk $actionName."
    ) : DomainError("ERR_PERMISSION", message)

    data class PinLocked(
        val remainingSeconds: Long,
        override val message: String = "Terlalu banyak percobaan PIN salah. Coba lagi dalam $remainingSeconds detik."
    ) : DomainError("ERR_PIN_LOCKED", message)

    data class InvalidBackup(
        override val message: String,
        override val code: String = "ERR_BACKUP_INVALID"
    ) : DomainError(code, message)

    data class UnsupportedSchemaVersion(
        val backupSchemaVersion: Long,
        val currentSchemaVersion: Long
    ) : DomainError(
        code = "ERR_BACKUP_SCHEMA",
        message = "Versi skema backup ($backupSchemaVersion) lebih baru dari aplikasi ini ($currentSchemaVersion). Perbarui aplikasi terlebih dahulu."
    )

    data class AttachmentMissing(
        override val message: String
    ) : DomainError("ERR_ATTACHMENT_MISSING", message)

    data class CsvImportRejected(
        override val message: String,
        val invalidCount: Int = 0
    ) : DomainError("ERR_CSV_REJECTED", message)

    data class ArithmeticOverflow(
        override val message: String = "Nominal melebihi batas aman perhitungan Rupiah 64-bit."
    ) : DomainError("ERR_OVERFLOW", message)

    data class AmbiguousOperatorMigration(
        val candidates: List<LocalUser>,
        override val message: String = "Ditemukan beberapa profil operator lama. Pilih satu profil Bendahara untuk melanjutkan."
    ) : DomainError("ERR_AMBIGUOUS_OPERATOR", message)

    data class DatabaseFailure(
        override val message: String
    ) : DomainError("ERR_DATABASE", message)
}
