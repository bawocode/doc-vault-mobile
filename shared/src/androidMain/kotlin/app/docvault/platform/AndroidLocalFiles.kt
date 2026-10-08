package app.docvault.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import app.docvault.data.documents.FileSink
import app.docvault.data.documents.LocalFiles
import app.docvault.data.documents.PickedFile
import app.docvault.data.documents.StagedFile
import app.docvault.data.documents.localThumbName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

/** Staged uploads in `filesDir/uploads` (kept until completed); thumbnails in `cacheDir/thumbs`. */
class AndroidLocalFiles(context: Context) : LocalFiles {
    private val app = context.applicationContext
    private val uploads = File(app.filesDir, "uploads")
    private val thumbs = File(app.cacheDir, "thumbs")
    private val viewer = File(app.filesDir, "viewer")

    override suspend fun stage(file: PickedFile, documentId: String): StagedFile = withContext(Dispatchers.IO) {
        uploads.mkdirs()
        val target = File(uploads, documentId)
        val digest = MessageDigest.getInstance("SHA-256")
        var size = 0L
        val input = app.contentResolver.openInputStream(Uri.parse(file.uri)) ?: error("cannot open ${file.name}")
        input.use { src ->
            target.outputStream().use { out ->
                val buf = ByteArray(256 * 1024)
                while (true) {
                    val n = src.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                    out.write(buf, 0, n)
                    size += n
                }
            }
        }
        val sha = digest.digest().joinToString("") { "%02x".format(it) }
        val (pages, thumb) = if (isPdf(file)) pdfInfo(target, documentId) else null to null
        // A photo PDF or shared copy made by DocVault is no longer needed once staged.
        Uri.parse(file.uri).takeIf { it.scheme == "file" }?.path?.let { File(it) }
            ?.takeIf { it.canonicalPath.startsWith(captureDir(app).canonicalPath) }?.delete()
        StagedFile(target.absolutePath, size, sha, pages, thumb)
    }

    /** Page count + page-1 preview. Encrypted or broken PDFs simply have neither (the server decides). */
    private fun pdfInfo(pdf: File, documentId: String): Pair<Int?, String?> = runCatching {
        ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                val count = renderer.pageCount
                val thumb = renderer.openPage(0).use { page ->
                    val width = 352
                    val height = (width * page.height.toFloat() / page.width).toInt().coerceAtLeast(1)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    thumbs.mkdirs()
                    val name = localThumbName(documentId)
                    File(thumbs, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bitmap.recycle()
                    name
                }
                count to thumb
            }
        }
    }.getOrElse { null to null }

    private fun isPdf(file: PickedFile) =
        file.mimeType == "application/pdf" || file.name.lowercase().endsWith(".pdf")

    override suspend fun read(path: String, offset: Long, length: Int): ByteArray = withContext(Dispatchers.IO) {
        RandomAccessFile(path, "r").use { f ->
            f.seek(offset)
            ByteArray(length).also { f.readFully(it) }
        }
    }

    override suspend fun delete(path: String) {
        withContext(Dispatchers.IO) { File(path).delete() }
    }

    override suspend fun readCache(name: String): ByteArray? = withContext(Dispatchers.IO) {
        File(thumbs, name).takeIf { it.isFile }?.readBytes()
    }

    override suspend fun writeCache(name: String, bytes: ByteArray) {
        withContext(Dispatchers.IO) {
            thumbs.mkdirs()
            File(thumbs, name).writeBytes(bytes)
        }
    }

    override suspend fun adoptAsDocumentFile(path: String, documentId: String, name: String): String? = withContext(Dispatchers.IO) {
        val source = File(path).takeIf { it.isFile } ?: return@withContext null
        val target = File(File(viewer, documentId).apply { mkdirs() }, name)
        target.delete()
        if (source.renameTo(target)) return@withContext target.absolutePath
        runCatching { source.copyTo(target, overwrite = true); source.delete(); target.absolutePath }.getOrNull()
    }

    override suspend fun openDocumentFile(documentId: String, name: String): FileSink = withContext(Dispatchers.IO) {
        val dir = File(viewer, documentId).apply { mkdirs() }
        val target = File(dir, name)
        val partial = File(dir, "$name.part")
        val out = partial.outputStream().buffered()
        object : FileSink {
            override suspend fun write(bytes: ByteArray, length: Int) = withContext(Dispatchers.IO) { out.write(bytes, 0, length) }
            override suspend fun close(): String = withContext(Dispatchers.IO) {
                out.close()
                check(partial.renameTo(target) || (target.delete() && partial.renameTo(target))) { "rename failed" }
                target.absolutePath
            }
            override suspend fun discard() = withContext(Dispatchers.IO) {
                runCatching { out.close() }
                partial.delete()
                Unit
            }
        }
    }

    override suspend fun readFile(path: String): ByteArray? = withContext(Dispatchers.IO) {
        File(path).takeIf { it.isFile }?.readBytes()
    }

    override suspend fun deleteDocumentFiles(documentId: String) {
        withContext(Dispatchers.IO) { File(viewer, documentId).deleteRecursively() }
    }

    override suspend fun wipe() {
        withContext(Dispatchers.IO) {
            uploads.deleteRecursively()
            thumbs.deleteRecursively()
            viewer.deleteRecursively()
            captureDir(app).deleteRecursively()
        }
    }
}
