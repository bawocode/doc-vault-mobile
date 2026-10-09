@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package app.docvault.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.Foundation.writeToURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication

@Composable
actual fun rememberShareFile(): (ByteArray, String, String) -> Unit = remember {
    { bytes, filename, _ ->
        val url = NSURL.fileURLWithPath(NSTemporaryDirectory() + filename.replace('/', '_'))
        val data = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
        data.writeToURL(url, atomically = true)
        var vc = UIApplication.sharedApplication.keyWindow?.rootViewController
        while (vc?.presentedViewController != null) vc = vc.presentedViewController
        vc?.presentViewController(UIActivityViewController(listOf(url), null), animated = true, completion = null)
    }
}

/** iOS: the share sheet offers "Add to Calendar" for an .ics. */
@Composable
actual fun rememberOpenFile(): (ByteArray, String, String) -> Unit = rememberShareFile()
