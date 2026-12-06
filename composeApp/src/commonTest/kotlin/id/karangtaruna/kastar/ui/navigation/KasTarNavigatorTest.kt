package id.karangtaruna.kastar.ui.navigation

import id.karangtaruna.kastar.ui.MainNavTab
import id.karangtaruna.kastar.ui.screens.LainnyaSection
import kotlin.test.Test
import kotlin.test.assertEquals

class KasTarNavigatorTest {

    @Test
    fun submenuReturnsToParentHubThenMainTabReturnsDirectlyToBeranda() {
        var state = KasTarNavigationState()
        // Beranda -> Transaksi -> Iuran -> Lainnya -> Backup & Restore
        state = state.navigateToTab(MainNavTab.TRANSAKSI)
        state = state.navigateToTab(MainNavTab.IURAN)
        state = state.navigateToTab(MainNavTab.LAINNYA)
        state = state.navigateToLainnyaSection(LainnyaSection.BACKUP_RESTORE)

        // Back 1: Backup & Restore -> Hub Lainnya
        var res: BackActionResult
        state.navigateBack().let { state = it.first; res = it.second }
        assertEquals(BackActionResult.Handled, res)
        assertEquals(MainNavTab.LAINNYA, state.selectedTab)
        assertEquals(LainnyaSection.HUB, state.lainnyaSection)

        // Back 2: Hub Lainnya (menu utama) -> langsung kembali ke Beranda!
        state.navigateBack().let { state = it.first; res = it.second }
        assertEquals(BackActionResult.Handled, res)
        assertEquals(MainNavTab.BERANDA, state.selectedTab)

        // Back 3: Sudah di Beranda -> StayAtBeranda (tidak keluar aplikasi)
        state.navigateBack().let { state = it.first; res = it.second }
        assertEquals(BackActionResult.StayAtBeranda, res)
        assertEquals(MainNavTab.BERANDA, state.selectedTab)
    }

    @Test
    fun iuranSubTabAnggotaReturnsToTagihanThenDirectlyToBeranda() {
        var state = KasTarNavigationState()
            .navigateToTab(MainNavTab.TRANSAKSI)
            .navigateToTab(MainNavTab.IURAN)
            .selectIuranSubTab(1) // Tagihan (0) -> Anggota (1)

        // Back 1: Anggota -> Tagihan
        var res: BackActionResult
        state.navigateBack().let { state = it.first; res = it.second }
        assertEquals(BackActionResult.Handled, res)
        assertEquals(MainNavTab.IURAN, state.selectedTab)
        assertEquals(0, state.iuranSubTab)

        // Back 2: Iuran (menu utama) -> langsung ke Beranda
        state.navigateBack().let { state = it.first; res = it.second }
        assertEquals(BackActionResult.Handled, res)
        assertEquals(MainNavTab.BERANDA, state.selectedTab)
    }

    @Test
    fun transaksiMainTabReturnsDirectlyToBeranda() {
        val state = KasTarNavigationState().navigateToTab(MainNavTab.TRANSAKSI)
        val (next, res) = state.navigateBack()
        assertEquals(BackActionResult.Handled, res)
        assertEquals(MainNavTab.BERANDA, next.selectedTab)
    }
}
