package gains.android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentResolver
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import gains.core.TrainingRepository
import gains.platform.AppPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.charset.CharacterCodingException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

internal class AndroidPlatform(
    private val activity: ComponentActivity,
    savedState: Bundle?,
) : AppPlatform {
    private val files = activity.filesDir.toPath()
    private val resolver = activity.contentResolver
    private val clipboard: ClipboardManager
        get() = checkNotNull(activity.getSystemService(ClipboardManager::class.java)) { "Android clipboard is unavailable." }
    private var onImport: ((Result<String?>) -> Unit)? = null
    private var onExport: ((Result<Boolean>) -> Unit)? = null
    private var writingDocument = false

    // Android may recreate the activity while Files is open. Keep only the name of
    // the staged snapshot in the instance state, never an entire workout history.
    private var exportFile = savedState?.getString(EXPORT_FILE)?.let { name ->
        File(activity.cacheDir, name).takeIf { it.name == name && name.startsWith("outgoing-") }
    }
    private val openDocument = activity.registerForActivityResult(ActivityResultContracts.OpenDocument(), ::importSelected)
    private val createDocument = activity.registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"), ::exportSelected,
    )

    fun savePickerState(outState: Bundle) {
        exportFile?.let { outState.putString(EXPORT_FILE, it.name) }
    }

    private fun path(key: String): Path {
        require(key.isNotBlank() && key.all { it.isLetterOrDigit() || it in "-:_." })
        return files.resolve("$key.json")
    }

    override fun read(key: String): String? = try {
        Files.readAllBytes(path(key)).strictUtf8("The saved file")
    } catch (_: NoSuchFileException) {
        null
    }

    override fun write(key: String, value: String) {
        val destination = path(key)
        val staged = Files.createTempFile(files, "saving-", ".tmp")
        try {
            FileOutputStream(staged.toFile()).use {
                it.write(value.encodeToByteArray(throwOnInvalidSequence = true))
                it.fd.sync()
            }
            Files.move(staged, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(staged)
        }
    }

    override fun importJson(onResult: (Result<String?>) -> Unit) {
        if (pickerBusy()) {
            onResult(Result.failure(IllegalStateException("Finish the open file operation first.")))
            return
        }
        onImport = onResult
        runCatching { openDocument.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }
            .onFailure { onImport = null; onResult(Result.failure(it)) }
    }

    private fun importSelected(uri: Uri?) {
        val complete = onImport
        if (complete == null) {
            if (uri != null) notifyUser("The review was interrupted. Choose your file again in Settings.")
            return
        }
        if (uri == null) {
            onImport = null
            complete(Result.success(null))
            return
        }
        activity.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { openInput(uri).use { it.readBytes().strictUtf8("The selected document") } }
            }
            onImport = null
            complete(result)
        }
    }

    override fun exportJson(name: String, text: String, onResult: (Result<Boolean>) -> Unit) {
        export(name, onResult) { staged -> staged.writeBytes(text.encodeToByteArray(throwOnInvalidSequence = true)) }
    }

    override fun exportRawHistory(name: String, onResult: (Result<Boolean>) -> Unit) {
        export(name, onResult) { staged ->
            try {
                Files.copy(path(TrainingRepository.KEY), staged.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } catch (_: NoSuchFileException) {
                throw IOException("There is no stored history file yet.")
            }
        }
    }

    private fun pickerBusy() = onExport != null || onImport != null || exportFile != null || writingDocument

    private fun export(name: String, onResult: (Result<Boolean>) -> Unit, stage: (File) -> Unit) {
        if (pickerBusy()) {
            onResult(Result.failure(IllegalStateException("Finish the open file operation first.")))
            return
        }
        onExport = onResult
        runCatching {
            val file = File.createTempFile("outgoing-", ".json", activity.cacheDir)
            exportFile = file
            stage(file)
            createDocument.launch(name)
        }.onFailure {
            exportFile?.delete()
            exportFile = null
            onExport = null
            onResult(Result.failure(it))
        }
    }

    private fun exportSelected(uri: Uri?) {
        val file = exportFile
        val complete = onExport
        exportFile = null
        if (uri == null || file == null) {
            file?.delete()
            onExport = null
            if (uri == null) complete?.invoke(Result.success(false))
            else {
                val message = "The file export was interrupted. Export again from Settings."
                if (complete != null) complete(Result.failure(IOException(message))) else notifyUser(message)
            }
            return
        }
        writingDocument = true
        activity.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    requireDocumentUri(uri)
                    val expected = file.inputStream().use { it.sha256() }
                    val output = resolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open the destination file.")
                    output.use { destination -> file.inputStream().use { it.copyTo(destination) } }
                    val actual = openInput(uri).use { it.sha256() }
                    check(expected.contentEquals(actual)) { "The exported file could not be verified. Try another location." }
                    true
                }.also { file.delete() }
            }
            writingDocument = false
            onExport = null
            if (complete != null) complete(result)
            else notifyUser(result.fold({ "File exported. Reopen Settings to continue." }, { "Export failed. Try again in Settings." }))
        }
    }

    private fun requireDocumentUri(uri: Uri) {
        require(uri.scheme == ContentResolver.SCHEME_CONTENT) { "Choose a document from Android Files." }
    }

    private fun openInput(uri: Uri): InputStream {
        requireDocumentUri(uri)
        return resolver.openInputStream(uri) ?: throw IOException("Cannot open the selected file.")
    }

    private fun notifyUser(message: String) = Toast.makeText(activity, message, Toast.LENGTH_LONG).show()

    override fun copyText(text: String) {
        clipboard.setPrimaryClip(ClipData.newPlainText("Progressive Overload exercises", text))
    }

    override fun pasteText(): String? = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()

    private companion object {
        const val EXPORT_FILE = "gains.android.exportFile"
    }
}

private fun ByteArray.strictUtf8(source: String): String = try {
    decodeToString(throwOnInvalidSequence = true)
} catch (cause: CharacterCodingException) {
    throw IOException("$source contains invalid UTF-8.", cause)
}

private fun InputStream.sha256(): ByteArray {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (true) {
        val count = read(buffer)
        if (count < 0) return digest.digest()
        digest.update(buffer, 0, count)
    }
}
