package id.karangtaruna.kastar.domain.model

enum class UserRole(val dbValue: String, val label: String) {
    ADMIN("ADMIN", "Bendahara Utama"),
    TREASURER("TREASURER", "Bendahara"),
    CHAIR("CHAIR", "Arsip Ketua"),
    SECRETARY("SECRETARY", "Arsip Sekretaris"),
    MEMBER_VIEWER("MEMBER_VIEWER", "Arsip Pembaca");

    companion object {
        fun fromDb(value: String): UserRole =
            entries.firstOrNull { it.dbValue == value } ?: TREASURER
    }
}

enum class MemberStatus(val dbValue: String, val label: String) {
    ACTIVE("ACTIVE", "Aktif"),
    INACTIVE("INACTIVE", "Nonaktif");

    companion object {
        fun fromDb(value: String): MemberStatus =
            entries.firstOrNull { it.dbValue == value } ?: ACTIVE
    }
}

enum class AccountType(val dbValue: String, val label: String) {
    CASH("CASH", "Kas Tunai"),
    BANK("BANK", "Rekening Bank"),
    EWALLET("EWALLET", "Dompet Digital"),
    OTHER("OTHER", "Lainnya");

    companion object {
        fun fromDb(value: String): AccountType =
            entries.firstOrNull { it.dbValue == value } ?: CASH
    }
}

enum class CategoryDirection(val dbValue: String, val label: String) {
    INCOME("INCOME", "Uang Masuk"),
    EXPENSE("EXPENSE", "Uang Keluar");

    companion object {
        fun fromDb(value: String): CategoryDirection =
            entries.firstOrNull { it.dbValue == value } ?: INCOME
    }
}

enum class TransactionType(val dbValue: String, val label: String, val codePrefix: String) {
    OPENING_BALANCE("OPENING_BALANCE", "Saldo Awal", "OB"),
    INCOME("INCOME", "Uang Masuk", "IN"),
    EXPENSE("EXPENSE", "Uang Keluar", "EX"),
    TRANSFER("TRANSFER", "Pindah Uang", "TF");

    companion object {
        fun fromDb(value: String): TransactionType =
            entries.firstOrNull { it.dbValue == value }
                ?: throw IllegalArgumentException("Jenis transaksi tidak dikenali: $value")
    }
}

enum class TransactionPurpose(val dbValue: String, val label: String) {
    OPERATIONAL("OPERATIONAL", "Operasional"),
    OPENING_BALANCE("OPENING_BALANCE", "Saldo Awal Cut-off"),
    CASH_ADJUSTMENT("CASH_ADJUSTMENT", "Penyesuaian Kas Opname"),
    DUES_PAYMENT("DUES_PAYMENT", "Pembayaran Iuran");

    companion object {
        fun fromDb(value: String?): TransactionPurpose =
            entries.firstOrNull { it.dbValue == value } ?: OPERATIONAL
    }
}

enum class TransactionStatus(val dbValue: String, val label: String) {
    DRAFT("DRAFT", "Draft"),
    POSTED("POSTED", "Tercatat"),
    VOIDED("VOIDED", "Dibatalkan (Void)");

    companion object {
        fun fromDb(value: String): TransactionStatus =
            entries.firstOrNull { it.dbValue == value }
                ?: throw IllegalArgumentException("Status transaksi tidak dikenali: $value")
    }
}

enum class LedgerDirection(val dbValue: String) {
    IN("IN"),
    OUT("OUT");

    companion object {
        fun fromDb(value: String): LedgerDirection =
            entries.firstOrNull { it.dbValue == value }
                ?: throw IllegalArgumentException("Arah ledger tidak dikenali: $value")
    }
}

enum class DuesFrequency(val dbValue: String, val label: String) {
    WEEKLY("WEEKLY", "Mingguan"),
    MONTHLY("MONTHLY", "Bulanan"),
    QUARTERLY("QUARTERLY", "Triwulanan"),
    YEARLY("YEARLY", "Tahunan"),
    CUSTOM("CUSTOM", "Khusus");

    companion object {
        fun fromDb(value: String): DuesFrequency =
            entries.firstOrNull { it.dbValue == value } ?: MONTHLY
    }
}

enum class BillStatus(val label: String) {
    UNPAID("Belum Bayar"),
    PARTIAL("Cicilan Sebagian"),
    PAID("Lunas"),
    WAIVED("Dibebaskan"),
    OVERPAID("Lebih Bayar")
}

enum class ActivityStatus(val dbValue: String, val label: String) {
    PLANNED("PLANNED", "Direncanakan"),
    ONGOING("ONGOING", "Berjalan"),
    COMPLETED("COMPLETED", "Selesai"),
    CANCELLED("CANCELLED", "Dibatalkan");

    companion object {
        fun fromDb(value: String): ActivityStatus =
            entries.firstOrNull { it.dbValue == value } ?: PLANNED
    }
}

enum class AttachmentOwnerType(val dbValue: String) {
    TRANSACTION("TRANSACTION"),
    ACTIVITY("ACTIVITY"),
    MEMBER("MEMBER"),
    CASH_COUNT("CASH_COUNT");

    companion object {
        fun fromDb(value: String): AttachmentOwnerType =
            entries.firstOrNull { it.dbValue == value } ?: TRANSACTION
    }
}

enum class BookPeriodStatus(val dbValue: String, val label: String) {
    OPEN("OPEN", "Terbuka"),
    CLOSED("CLOSED", "Tutup Buku");

    companion object {
        fun fromDb(value: String): BookPeriodStatus =
            entries.firstOrNull { it.dbValue == value } ?: OPEN
    }
}

enum class PeriodEventType(val dbValue: String, val label: String) {
    CLOSE("CLOSE", "Tutup Buku"),
    REOPEN("REOPEN", "Buka Kembali");

    companion object {
        fun fromDb(value: String): PeriodEventType =
            entries.firstOrNull { it.dbValue == value } ?: CLOSE
    }
}

enum class CsvImportType(val dbValue: String, val label: String, val isAllOrNothing: Boolean) {
    MEMBERS("MEMBERS", "Anggota", isAllOrNothing = false),
    CASH_ACCOUNTS("CASH_ACCOUNTS", "Akun Kas", isAllOrNothing = false),
    CATEGORIES("CATEGORIES", "Kategori Transaksi", isAllOrNothing = false),
    DUES_TYPES("DUES_TYPES", "Jenis Iuran", isAllOrNothing = false),
    TRANSACTIONS("TRANSACTIONS", "Transaksi Operasional", isAllOrNothing = true),
    HISTORICAL_CUTOFF("HISTORICAL_CUTOFF", "Histori Sebelum Cut-off", isAllOrNothing = true),
    DUES_PAYMENTS("DUES_PAYMENTS", "Pembayaran Iuran", isAllOrNothing = true);

    companion object {
        fun fromDb(value: String): CsvImportType =
            entries.firstOrNull { it.dbValue == value } ?: MEMBERS
    }
}

enum class BackupStatus(val dbValue: String, val label: String) {
    SUCCESS("SUCCESS", "Tersimpan"),
    PENDING_SAVE("PENDING_SAVE", "Menunggu Simpan File"),
    FAILED("FAILED", "Gagal"),
    RESTORED("RESTORED", "Dipulihkan");

    companion object {
        fun fromDb(value: String): BackupStatus =
            entries.firstOrNull { it.dbValue == value } ?: FAILED
    }
}
