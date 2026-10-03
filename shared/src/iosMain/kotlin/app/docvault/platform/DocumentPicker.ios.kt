@file:OptIn(ExperimentalForeignApi::class)

package app.docvault.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.cinterop.ExperimentalForeignApi
import app.docvault.data.documents.PickedFile
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.NSURLFileSizeKey
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UniformTypeIdentifiers.UTType
import platform.darwin.NSObject

@Composable
actual fun rememberDocumentPicker(onPicked: (List<PickedFile>) -> Unit): () -> Unit {
    // The delegate must outlive the presentation: UIKit holds it weakly.
    val delegate = remember { PickerDelegate() }
    delegate.onPicked = onPicked
    return {
        val types = PickableMimeTypes.mapNotNull { UTType.typeWithMIMEType(it) }
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = types, asCopy = true)
        picker.allowsMultipleSelection = true
        picker.delegate = delegate
        UIApplication.sharedApplication.keyWindow?.rootViewController?.presentViewController(picker, true, null)
    }
}

private class PickerDelegate : NSObject(), UIDocumentPickerDelegateProtocol {
    var onPicked: (List<PickedFile>) -> Unit = {}

    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        onPicked(
            didPickDocumentsAtURLs.filterIsInstance<NSURL>().map { url ->
                val size = (url.resourceValuesForKeys(listOf(NSURLFileSizeKey), null)?.get(NSURLFileSizeKey) as? NSNumber)?.longLongValue
                val name = url.lastPathComponent ?: "document"
                val mime = when {
                    name.lowercase().endsWith(".pdf") -> "application/pdf"
                    name.lowercase().endsWith(".docx") -> PickableMimeTypes[1]
                    else -> null
                }
                PickedFile(url.absoluteString!!, name, size, mime)
            },
        )
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
        onPicked(emptyList())
    }
}
