package id.karangtaruna.kastar.ui.platform

/**
 * Bridge navigasi Back yang 100% netral platform (commonMain).
 * Di Android, MainActivity menghubungkan OnBackPressedDispatcher ke controller ini
 * tanpa membawa dependensi Android ke dalam kode UI multiplatform.
 */
class BackNavigationController {
    private var backHandler: (() -> Boolean)? = null

    fun setHandler(handler: (() -> Boolean)?) {
        backHandler = handler
    }

    fun dispatchBack(): Boolean {
        return backHandler?.invoke() ?: true
    }
}
