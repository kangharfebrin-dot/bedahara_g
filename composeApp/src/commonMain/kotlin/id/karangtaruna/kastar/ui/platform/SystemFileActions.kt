package id.karangtaruna.kastar.ui.platform

data class PickedDeviceFile(
    val fileName: String,
    val mimeType: String,
    val bytes: ByteArray
)

/**
 * Kontrak aksi sistem operasi lokal (Simpan Berkas, Buka Berkas, dan Share Sheet)
 * sepenuhnya offline tanpa jaringan internet.
 */
interface SystemFileActions {
    fun saveFileToDevice(
        suggestedFileName: String,
        mimeType: String,
        bytes: ByteArray,
        onResult: (savedDisplayName: String?) -> Unit
    )

    fun pickFileFromDevice(
        mimeTypes: Array<String>,
        onResult: (PickedDeviceFile?) -> Unit
    )

    fun sharePlainText(
        chooserTitle: String,
        text: String,
        onOpened: () -> Unit = {}
    )

    fun shareBinaryFile(
        chooserTitle: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        onOpened: () -> Unit = {}
    )
}

object NoOpSystemFileActions : SystemFileActions {
    override fun saveFileToDevice(
        suggestedFileName: String,
        mimeType: String,
        bytes: ByteArray,
        onResult: (String?) -> Unit
    ) {
        onResult(null)
    }

    override fun pickFileFromDevice(
        mimeTypes: Array<String>,
        onResult: (PickedDeviceFile?) -> Unit
    ) {
        onResult(null)
    }

    override fun sharePlainText(chooserTitle: String, text: String, onOpened: () -> Unit) {
        onOpened()
    }

    override fun shareBinaryFile(
        chooserTitle: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        onOpened: () -> Unit
    ) {
        onOpened()
    }
}
