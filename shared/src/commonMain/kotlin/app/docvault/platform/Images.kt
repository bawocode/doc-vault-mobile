package app.docvault.platform

import androidx.compose.ui.graphics.ImageBitmap

/** Decodes PNG/JPEG/WebP bytes (BitmapFactory on Android, Skia on iOS); null if unreadable. */
expect fun decodeImage(bytes: ByteArray): ImageBitmap?
