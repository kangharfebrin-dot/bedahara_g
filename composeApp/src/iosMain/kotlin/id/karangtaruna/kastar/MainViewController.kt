package id.karangtaruna.kastar

import androidx.compose.ui.window.ComposeUIViewController
import id.karangtaruna.kastar.app.KasTarContainer
import id.karangtaruna.kastar.platform.InMemoryAttachmentStorage
import id.karangtaruna.kastar.platform.IosSqlDriverProvider
import id.karangtaruna.kastar.ui.KasTarApp

fun MainViewController() = ComposeUIViewController {
    val container = KasTarContainer(
        driverProvider = IosSqlDriverProvider(),
        attachmentStorage = InMemoryAttachmentStorage()
    )
    KasTarApp(container = container)
}
