package id.karangtaruna.kastar.ui.navigation

import id.karangtaruna.kastar.ui.MainNavTab
import id.karangtaruna.kastar.ui.screens.LainnyaSection

sealed class BackActionResult {
    data object Handled : BackActionResult()
    data object StayAtBeranda : BackActionResult()
}

/**
 * State & logika navigasi Back terpusat (Android Bottom-Bar Standard):
 *
 * 1. Di dalam sub-layar / sub-tab / submenu -> kembali ke layar induk sebelumnya:
 *    - Iuran (Anggota) -> Iuran (Tagihan) bila sebelumnya dari Tagihan
 *    - Submenu Lainnya (Laporan, Backup & Restore, CSV, dll.) -> Hub Lainnya
 * 2. Di menu utama bottom bar selain Beranda (Transaksi, Iuran, Hub Lainnya) ->
 *    tekan Back langsung kembali ke Beranda.
 * 3. Di Beranda -> StayAtBeranda (tampilkan Snackbar, JANGAN tutup aplikasi).
 */
data class KasTarNavigationState(
    val selectedTab: MainNavTab = MainNavTab.BERANDA,
    val lainnyaSection: LainnyaSection = LainnyaSection.HUB,
    val iuranSubTab: Int = 0, // 0 = Tagihan, 1 = Anggota
    val iuranCameFromTagihan: Boolean = false
) {
    fun navigateToTab(target: MainNavTab): KasTarNavigationState {
        if (target == selectedTab) return this
        return copy(
            selectedTab = target,
            lainnyaSection = if (target == MainNavTab.LAINNYA) lainnyaSection else LainnyaSection.HUB,
            iuranSubTab = if (target == MainNavTab.IURAN) iuranSubTab else 0,
            iuranCameFromTagihan = false
        )
    }

    fun navigateToLainnyaSection(section: LainnyaSection): KasTarNavigationState {
        return copy(
            selectedTab = MainNavTab.LAINNYA,
            lainnyaSection = section,
            iuranCameFromTagihan = false
        )
    }

    fun selectIuranSubTab(subTabIndex: Int): KasTarNavigationState {
        if (subTabIndex == iuranSubTab) return this
        return copy(
            iuranSubTab = subTabIndex,
            iuranCameFromTagihan = (iuranSubTab == 0 && subTabIndex == 1)
        )
    }

    fun navigateBack(): Pair<KasTarNavigationState, BackActionResult> {
        // 1. Sub-tab Iuran: Anggota -> Tagihan bila sebelumnya dari Tagihan
        if (selectedTab == MainNavTab.IURAN && iuranSubTab == 1 && iuranCameFromTagihan) {
            return copy(iuranSubTab = 0, iuranCameFromTagihan = false) to BackActionResult.Handled
        }

        // 2. Submenu Lainnya -> Hub Lainnya
        if (selectedTab == MainNavTab.LAINNYA && lainnyaSection != LainnyaSection.HUB) {
            return copy(lainnyaSection = LainnyaSection.HUB) to BackActionResult.Handled
        }

        // 3. Root tab utama (Transaksi / Iuran / Hub Lainnya) -> langsung kembali ke Beranda
        if (selectedTab != MainNavTab.BERANDA) {
            return copy(
                selectedTab = MainNavTab.BERANDA,
                lainnyaSection = LainnyaSection.HUB,
                iuranSubTab = 0,
                iuranCameFromTagihan = false
            ) to BackActionResult.Handled
        }

        // 4. Sudah di Beranda -> tetap di Beranda (jangan keluar aplikasi)
        return this to BackActionResult.StayAtBeranda
    }
}
