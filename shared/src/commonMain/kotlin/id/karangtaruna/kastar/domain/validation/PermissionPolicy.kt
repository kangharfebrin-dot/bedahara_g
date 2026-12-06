package id.karangtaruna.kastar.domain.validation

import id.karangtaruna.kastar.domain.model.DomainError
import id.karangtaruna.kastar.domain.model.DomainResult
import id.karangtaruna.kastar.domain.model.LocalUser
import id.karangtaruna.kastar.domain.model.OrganizationPolicy
import id.karangtaruna.kastar.domain.model.UserRole

enum class AppPermission(val actionLabel: String) {
    VIEW_DASHBOARD("melihat beranda"),
    MANAGE_MEMBERS("mengelola anggota"),
    MANAGE_ACCOUNTS_AND_CATEGORIES("mengelola akun kas dan kategori"),
    MANAGE_DRAFT_TRANSACTIONS("mengelola draft transaksi"),
    POST_TRANSACTIONS("memposting transaksi"),
    VOID_TRANSACTIONS("membatalkan (void) transaksi"),
    MANAGE_DUES("mengelola iuran dan pembayaran"),
    MANAGE_ACTIVITIES("mengelola kegiatan dan RAB"),
    MANAGE_CASH_OPNAME("mencatat kas opname dan penyesuaian"),
    MANAGE_PERIODS("menutup atau membuka kembali periode buku"),
    IMPORT_EXPORT_DATA("mengimpor atau mengekspor data"),
    VIEW_FULL_REPORTS("melihat dan mengekspor laporan lengkap"),
    BACKUP_AND_RESTORE("melakukan backup atau restore data"),
    MANAGE_ORGANIZATION_AND_SECURITY("mengelola pengaturan organisasi dan keamanan")
}

/**
 * Kebijakan izin domain KasTar v3 (Satu Operator Bendahara).
 *
 * UI v3 hanya menyajikan satu operator Bendahara (role TREASURER atau ADMIN hasil migrasi),
 * namun setiap use case tetap memverifikasi PermissionPolicy agar tidak ada bypass domain
 * apabila record profil arsip (CHAIR/SECRETARY/MEMBER_VIEWER) tidak sengaja dipanggil.
 */
object PermissionPolicy {

    private val OPERATOR_ROLES = setOf(UserRole.TREASURER, UserRole.ADMIN)

    fun hasPermission(
        role: UserRole?,
        permission: AppPermission,
        @Suppress("UNUSED_PARAMETER") policy: OrganizationPolicy = OrganizationPolicy()
    ): Boolean {
        if (role == null) return false
        return when (permission) {
            AppPermission.VIEW_DASHBOARD -> role in OPERATOR_ROLES
            else -> role in OPERATOR_ROLES
        }
    }

    fun requireOperatorPermission(
        actor: LocalUser?,
        permission: AppPermission,
        policy: OrganizationPolicy = OrganizationPolicy()
    ): DomainResult<LocalUser> {
        if (actor == null || !actor.isActive) {
            return DomainResult.Failure(
                DomainError.PermissionDenied(
                    actionName = permission.actionLabel,
                    role = actor?.role,
                    message = "Profil Bendahara aktif belum siap. Selesaikan setup atau migrasi operator."
                )
            )
        }
        if (!hasPermission(actor.role, permission, policy)) {
            return DomainResult.Failure(
                DomainError.PermissionDenied(
                    actionName = permission.actionLabel,
                    role = actor.role,
                    message = "Hanya operator Bendahara aktif yang diizinkan untuk ${permission.actionLabel}."
                )
            )
        }
        return DomainResult.Success(actor)
    }
}
