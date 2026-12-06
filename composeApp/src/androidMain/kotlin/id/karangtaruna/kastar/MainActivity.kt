package id.karangtaruna.kastar

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import id.karangtaruna.kastar.app.KasTarContainer
import id.karangtaruna.kastar.platform.AndroidPrivateAttachmentStorage
import id.karangtaruna.kastar.platform.AndroidSqlDriverProvider
import id.karangtaruna.kastar.ui.KasTarApp
import id.karangtaruna.kastar.ui.platform.BackNavigationController
import id.karangtaruna.kastar.ui.platform.PickedDeviceFile
import id.karangtaruna.kastar.ui.platform.SystemFileActions
import java.io.File

class MainActivity : ComponentActivity(), SystemFileActions {

    private lateinit var container: KasTarContainer
    private val backNavigationController = BackNavigationController()

    private var pendingSaveBytes: ByteArray? = null
    private var pendingSaveCallback: ((String?) -> Unit)? = null

    private var pendingPickCallback: ((PickedDeviceFile?) -> Unit)? = null

    private val createDocumentLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri: Uri? ->
            val bytes = pendingSaveBytes
            val cb = pendingSaveCallback
            pendingSaveBytes = null
            pendingSaveCallback = null

            if (uri == null || bytes == null) {
                cb?.invoke(null)
                return@registerForActivityResult
            }

            try {
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(bytes)
                    out.flush()
                } ?: run {
                    cb?.invoke(null)
                    return@registerForActivityResult
                }
                val resolvedName = resolveDisplayName(uri) ?: uri.lastPathSegment ?: "saved-file"
                cb?.invoke(resolvedName)
            } catch (_: Exception) {
                cb?.invoke(null)
            }
        }

    private val openDocumentLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            val cb = pendingPickCallback
            pendingPickCallback = null
            if (uri == null) {
                cb?.invoke(null)
                return@registerForActivityResult
            }
            try {
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                if (bytes == null) {
                    cb?.invoke(null)
                    return@registerForActivityResult
                }
                val name = resolveDisplayName(uri) ?: "imported-file"
                val mime = contentResolver.getType(uri) ?: "application/octet-stream"
                cb?.invoke(PickedDeviceFile(fileName = name, mimeType = mime, bytes = bytes))
            } catch (_: Exception) {
                cb?.invoke(null)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        container = KasTarContainer(
            driverProvider = AndroidSqlDriverProvider(applicationContext),
            attachmentStorage = AndroidPrivateAttachmentStorage(applicationContext)
        )

        // Integrasi tombol & gesture Back Android melalui OnBackPressedDispatcher.
        // Callback tetap aktif selama aplikasi berada di foreground dan tidak pernah memanggil finish().
        // Ketika aplikasi eksternal (file picker / Share Sheet / WhatsApp) aktif di foreground,
        // Android otomatis mengarahkan Back ke aplikasi eksternal tersebut terlebih dahulu.
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    backNavigationController.dispatchBack()
                }
            }
        )

        setContent {
            KasTarApp(
                container = container,
                fileActions = this,
                backNavigationController = backNavigationController
            )
        }
    }

    override fun saveFileToDevice(
        suggestedFileName: String,
        mimeType: String,
        bytes: ByteArray,
        onResult: (savedDisplayName: String?) -> Unit
    ) {
        pendingSaveBytes = bytes
        pendingSaveCallback = onResult
        createDocumentLauncher.launch(suggestedFileName)
    }

    override fun pickFileFromDevice(
        mimeTypes: Array<String>,
        onResult: (PickedDeviceFile?) -> Unit
    ) {
        pendingPickCallback = onResult
        openDocumentLauncher.launch(if (mimeTypes.isEmpty()) arrayOf("*/*") else mimeTypes)
    }

    override fun sharePlainText(chooserTitle: String, text: String, onOpened: () -> Unit) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(sendIntent, chooserTitle))
        onOpened()
    }

    override fun shareBinaryFile(
        chooserTitle: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        onOpened: () -> Unit
    ) {
        val exportDir = File(cacheDir, "exports").apply { mkdirs() }
        val safeName = fileName.replace(Regex("""[^A-Za-z0-9._-]"""), "_")
        val outFile = File(exportDir, safeName)
        outFile.writeBytes(bytes)
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", outFile)

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(shareIntent, chooserTitle))
        onOpened()
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }
}
