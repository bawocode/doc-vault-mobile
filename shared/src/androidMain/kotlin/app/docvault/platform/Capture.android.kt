package app.docvault.platform

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import app.docvault.data.documents.PickedFile
import co.touchlab.kermit.Logger
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_PHOTOS = 30
// Long side of a photo page. Enough to read a receipt or letter; keeps a page around 1–3 MB.
private const val MAX_PIXELS = 1600
private const val PAGE_WIDTH_PT = 595 // A4 width

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun today(): String = LocalDate.now().format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK))

/** App-private files made from photos, scans and shares; staging copies them, the sweep removes old ones. */
internal fun captureDir(context: Context): File = File(context.cacheDir, "captures").apply { mkdirs() }

/** Photos (or shared images) → one PDF, a page per image, in EXIF orientation. */
internal fun imagesToPdf(context: Context, uris: List<Uri>, name: String): PickedFile? {
    val pdf = PdfDocument()
    var pages = 0
    try {
        for ((i, uri) in uris.withIndex()) {
            val bitmap = runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                    val (w, h) = info.size.width to info.size.height
                    val scale = minOf(1.0, MAX_PIXELS.toDouble() / maxOf(w, h))
                    decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            }.getOrElse {
                Logger.w { "an image could not be read: ${it::class.simpleName}" }
                null
            } ?: continue
            val pageHeight = (PAGE_WIDTH_PT * bitmap.height.toDouble() / bitmap.width).toInt().coerceIn(1, 14_400)
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH_PT, pageHeight, i + 1).create())
            page.canvas.drawBitmap(bitmap, null, RectF(0f, 0f, PAGE_WIDTH_PT.toFloat(), pageHeight.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
            pdf.finishPage(page)
            bitmap.recycle()
            pages++
        }
        if (pages == 0) return null
        val out = File(captureDir(context), "${UUID.randomUUID()}.pdf")
        out.outputStream().use { pdf.writeTo(it) }
        return PickedFile(Uri.fromFile(out).toString(), name, out.length(), "application/pdf")
    } finally {
        pdf.close()
    }
}

private fun displayName(context: Context, uri: Uri): String? =
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

/**
 * Share target (Stage 9): copies shared PDFs and Word files into app storage at once (the read grant
 * ends with the share), and turns shared images into one PDF. Other types are ignored.
 */
fun importShared(context: Context, uris: List<Uri>): List<PickedFile> {
    val resolver = context.contentResolver
    val images = mutableListOf<Uri>()
    val files = mutableListOf<PickedFile>()
    for (uri in uris) {
        if (!acceptsSharedUri(uri.scheme, uri.authority, context.packageName)) {
            Logger.w { "share ignored: not a content URI from another app" }
            continue
        }
        val type = resolver.getType(uri) ?: ""
        val name = displayName(context, uri) ?: uri.lastPathSegment ?: "document"
        when {
            type.startsWith("image/") -> images += uri
            type in PickableMimeTypes || name.endsWith(".pdf", true) || name.endsWith(".docx", true) -> runCatching {
                val dir = File(captureDir(context), UUID.randomUUID().toString()).apply { mkdirs() }
                val out = File(dir, name.replace('/', '_'))
                resolver.openInputStream(uri)?.use { input -> out.outputStream().use { input.copyTo(it) } } ?: error("unreadable")
                files += PickedFile(Uri.fromFile(out).toString(), name, out.length(), type.ifEmpty { null })
            }.onFailure { Logger.w { "a shared file could not be read: ${it::class.simpleName}" } }
            else -> Logger.i { "share ignored: type '$type' is not PDF, Word or an image" }
        }
    }
    if (images.isNotEmpty()) imagesToPdf(context, images, "Photos ${today()}.pdf")?.let { files += it }
    return files
}

/**
 * Only content:// URIs that another app grants: a file:// URI (or our own FileProvider) in a share
 * intent would make DocVault read its own private files on another app's behalf (confused deputy,
 * MASVS-PLATFORM; found in the Stage 11 review).
 */
internal fun acceptsSharedUri(scheme: String?, authority: String?, ownPackage: String): Boolean =
    scheme == "content" && authority != null && !authority.startsWith(ownPackage)

@Composable
actual fun rememberPhotoPicker(onPicked: (List<PickedFile>) -> Unit): (() -> Unit)? {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_PHOTOS)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val pdf = withContext(Dispatchers.IO) { imagesToPdf(context, uris, "Photos ${today()}.pdf") }
            onPicked(listOfNotNull(pdf))
        }
    }
    return remember(launcher) { { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } }
}

@Composable
actual fun rememberDocumentScanner(onScanned: (List<PickedFile>) -> Unit): (() -> Unit)? {
    val context = LocalContext.current
    val activity = context.findActivity() ?: return null
    // The ML Kit scanner runs inside Google Play services (downloaded on first use).
    if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) != ConnectionResult.SUCCESS) return null
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val pdf = GmsDocumentScanningResult.fromActivityResultIntent(result.data)?.pdf ?: return@rememberLauncherForActivityResult
        onScanned(listOf(PickedFile(pdf.uri.toString(), "Scan ${today()}.pdf", null, "application/pdf")))
    }
    val client = remember {
        GmsDocumentScanning.getClient(
            GmsDocumentScannerOptions.Builder()
                .setGalleryImportAllowed(true)
                .setPageLimit(MAX_PHOTOS)
                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                .build(),
        )
    }
    return remember(launcher, client) {
        {
            client.getStartScanIntent(activity)
                .addOnSuccessListener { launcher.launch(IntentSenderRequest.Builder(it).build()) }
                .addOnFailureListener { Logger.w { "scanner unavailable: ${it::class.simpleName}" } }
        }
    }
}

