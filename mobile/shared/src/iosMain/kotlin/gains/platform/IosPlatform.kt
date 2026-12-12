@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package gains.platform

import gains.core.TrainingRepository
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.Foundation.*
import platform.UIKit.*
import platform.UniformTypeIdentifiers.UTTypeJSON
import platform.UniformTypeIdentifiers.UTTypePlainText
import platform.darwin.NSObject

internal class IosPlatform(private val host: () -> UIViewController) : AppPlatform {
    private val files = NSFileManager.defaultManager
    private val documents: NSURL by lazy {
        files.URLsForDirectory(NSApplicationSupportDirectory, NSUserDomainMask).first() as NSURL
    }
    // UIKit holds its document-picker delegate weakly. Keep it alive until completion.
    private var pickerDelegate: PickerDelegate? = null

    override fun read(key: String): String? = readUtf8(documents.child(storageName(key)), allowAbsent = true)

    override fun write(key: String, value: String) {
        createDirectory(documents)
        writeUtf8(documents.child(storageName(key)), value)
    }

    private fun storageName(key: String): String {
        require(key.isNotBlank() && key.all { it.isLetterOrDigit() || it in "-:_." })
        return "$key.json"
    }

    override fun importJson(onResult: (Result<String?>) -> Unit) {
        runCatching {
            val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeJSON, UTTypePlainText), asCopy = true)
            present(picker) { url ->
                onResult(runCatching { url?.let { readUtf8(it, allowAbsent = false) } })
            }
        }.onFailure { onResult(Result.failure(it)) }
    }

    override fun exportJson(name: String, text: String, onResult: (Result<Boolean>) -> Unit) {
        exportFile(name, onResult) { source -> writeUtf8(source, text) }
    }

    override fun exportRawHistory(name: String, onResult: (Result<Boolean>) -> Unit) {
        exportFile(name, onResult) { staged ->
            val saved = documents.child(storageName(TrainingRepository.KEY))
            memScoped {
                val failure = alloc<ObjCObjectVar<NSError?>>()
                if (!files.copyItemAtURL(saved, toURL = staged, error = failure.ptr)) {
                    val reason = failure.value
                    if (reason.isMissingFile()) error("There is no stored history file yet.")
                    error(reason?.localizedDescription ?: "Unable to copy the stored history file.")
                }
            }
        }
    }

    private fun exportFile(name: String, onResult: (Result<Boolean>) -> Unit, stage: (NSURL) -> Unit) {
        var staging: NSURL? = null
        runCatching {
            require(name.isNotBlank() && '/' !in name && name != "." && name != "..")
            val directory = files.temporaryDirectory().child(NSUUID().UUIDString)
            createDirectory(directory)
            staging = directory
            val source = directory.child(name)
            stage(source)
            present(UIDocumentPickerViewController(forExportingURLs = listOf(source), asCopy = true)) { destination ->
                files.removeItemAtURL(directory, error = null)
                onResult(Result.success(destination != null))
            }
        }.onFailure { failure ->
            staging?.let { files.removeItemAtURL(it, error = null) }
            onResult(Result.failure(failure))
        }
    }

    private fun present(picker: UIDocumentPickerViewController, finished: (NSURL?) -> Unit) {
        check(pickerDelegate == null) { "Finish the open file picker first." }
        val hostWindow = checkNotNull(host().view.window) { "The app window has closed." }
        // Compose presents sheets in a separate, higher-level window in this scene.
        // Presenting from the underlying SwiftUI host puts Files underneath the sheet.
        val visible = hostWindow.windowScene?.windows.orEmpty().filterIsInstance<UIWindow>()
            .asReversed().filter { !it.isHidden() && it.alpha > 0.0 && it.rootViewController != null }
        val front = visible.maxByOrNull { it.windowLevel } ?: hostWindow
        var presenter = checkNotNull(front.rootViewController) { "The app window has closed." }
        while (presenter.presentedViewController != null) presenter = presenter.presentedViewController!!
        check(presenter.view.window != null) { "The file picker could not be opened." }
        picker.modalPresentationStyle = UIModalPresentationFullScreen
        val delegate = PickerDelegate { url ->
            pickerDelegate = null
            finished(url)
        }
        pickerDelegate = delegate
        picker.delegate = delegate
        presenter.presentViewController(picker, animated = true, completion = null)
    }

    override fun copyText(text: String) { UIPasteboard.generalPasteboard.string = text }

    override fun pasteText(): String? = UIPasteboard.generalPasteboard.string

    private fun createDirectory(url: NSURL) = memScoped {
        val failure = alloc<ObjCObjectVar<NSError?>>()
        check(files.createDirectoryAtURL(url, withIntermediateDirectories = true, attributes = null, error = failure.ptr)) {
            failure.value?.localizedDescription ?: "Unable to create the storage directory."
        }
    }
}

private fun NSURL.child(name: String): NSURL =
    requireNotNull(URLByAppendingPathComponent(name)) { "Invalid document name." }

private fun NSError?.isMissingFile(): Boolean =
    this != null && domain == NSCocoaErrorDomain && (code == NSFileNoSuchFileError || code == NSFileReadNoSuchFileError)

private fun readUtf8(url: NSURL, allowAbsent: Boolean): String? = memScoped {
    val failure = alloc<ObjCObjectVar<NSError?>>()
    val text = NSString.stringWithContentsOfURL(url, NSUTF8StringEncoding, error = failure.ptr)
    if (text != null) return@memScoped text
    val reason = failure.value
    if (allowAbsent && reason.isMissingFile()) return@memScoped null
    error(reason?.localizedDescription ?: "Unable to read the document as UTF-8.")
}

private fun writeUtf8(url: NSURL, text: String) = memScoped {
    val failure = alloc<ObjCObjectVar<NSError?>>()
    check(NSString.create(string = text).writeToURL(url, atomically = true, encoding = NSUTF8StringEncoding, error = failure.ptr)) {
        failure.value?.localizedDescription ?: "Unable to save the document."
    }
}

private class PickerDelegate(private val result: (NSURL?) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        result(didPickDocumentsAtURLs.firstOrNull() as? NSURL)
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = result(null)
}
