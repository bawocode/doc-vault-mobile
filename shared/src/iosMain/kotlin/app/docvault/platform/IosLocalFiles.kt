@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package app.docvault.platform

import app.docvault.data.documents.FileSink
import app.docvault.data.documents.LocalFiles
import app.docvault.data.documents.PickedFile
import app.docvault.data.documents.StagedFile
import app.docvault.data.documents.localThumbName
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.CoreCrypto.CC_SHA256_CTX
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.CoreCrypto.CC_SHA256_Final
import platform.CoreCrypto.CC_SHA256_Init
import platform.CoreCrypto.CC_SHA256_Update
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSData
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSUserDomainMask
import platform.Foundation.closeFile
import platform.Foundation.create
import platform.Foundation.fileHandleForReadingAtPath
import platform.Foundation.readDataOfLength
import platform.Foundation.seekToFileOffset
import platform.Foundation.writeToFile
import platform.PDFKit.PDFDocument
import platform.PDFKit.kPDFDisplayBoxMediaBox
import platform.UIKit.UIImagePNGRepresentation
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fwrite
import platform.posix.memcpy

/** Staged uploads in Application Support/uploads; thumbnails in Caches/thumbs. */
class IosLocalFiles : LocalFiles {
    private val fm = NSFileManager.defaultManager
    private val uploads = dir(NSApplicationSupportDirectory, "uploads")
    private val thumbs = dir(NSCachesDirectory, "thumbs")
    private val viewer = dir(NSApplicationSupportDirectory, "viewer")

    private fun dir(base: ULong, name: String): String {
        val root = fm.URLForDirectory(base, NSUserDomainMask, null, true, null)!!
        val path = root.URLByAppendingPathComponent(name)!!.path!!
        fm.createDirectoryAtPath(path, true, null, null)
        return path
    }

    override suspend fun stage(file: PickedFile, documentId: String): StagedFile = withContext(Dispatchers.IO) {
        val source = NSURL(string = file.uri)
        val scoped = source.startAccessingSecurityScopedResource()
        try {
            val target = "$uploads/$documentId"
            fm.removeItemAtPath(target, null)
            check(fm.copyItemAtPath(source.path!!, target, null)) { "cannot copy ${file.name}" }
            val (size, sha) = hashFile(target)
            val isPdf = file.mimeType == "application/pdf" || file.name.lowercase().endsWith(".pdf")
            var pages: Int? = null
            var thumb: String? = null
            if (isPdf) {
                PDFDocument(NSURL.fileURLWithPath(target))?.takeUnless { it.isLocked() }?.let { pdf ->
                    pages = pdf.pageCount.toInt()
                    pdf.pageAtIndex(0u)?.thumbnailOfSize(CGSizeMake(352.0, 448.0), kPDFDisplayBoxMediaBox)?.let { img ->
                        val name = localThumbName(documentId)
                        UIImagePNGRepresentation(img)?.writeToFile("$thumbs/$name", true)
                        thumb = name
                    }
                }
            }
            StagedFile(target, size, sha, pages, thumb)
        } finally {
            if (scoped) source.stopAccessingSecurityScopedResource()
        }
    }

    private fun hashFile(path: String): Pair<Long, String> = memScoped {
        val ctx = alloc<CC_SHA256_CTX>()
        CC_SHA256_Init(ctx.ptr)
        val handle = NSFileHandle.fileHandleForReadingAtPath(path) ?: error("cannot read $path")
        var size = 0L
        while (true) {
            val chunk = handle.readDataOfLength(256u * 1024u)
            val n = chunk.length.toInt()
            if (n == 0) break
            CC_SHA256_Update(ctx.ptr, chunk.bytes, n.toUInt())
            size += n
        }
        handle.closeFile()
        val out = allocArray<UByteVar>(CC_SHA256_DIGEST_LENGTH)
        CC_SHA256_Final(out, ctx.ptr)
        size to out.readBytes(CC_SHA256_DIGEST_LENGTH).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    }

    override suspend fun read(path: String, offset: Long, length: Int): ByteArray = withContext(Dispatchers.IO) {
        val handle = NSFileHandle.fileHandleForReadingAtPath(path) ?: error("cannot read $path")
        try {
            handle.seekToFileOffset(offset.toULong())
            handle.readDataOfLength(length.toULong()).toByteArray()
        } finally {
            handle.closeFile()
        }
    }

    override suspend fun delete(path: String) {
        withContext(Dispatchers.IO) { fm.removeItemAtPath(path, null) }
    }

    override suspend fun readCache(name: String): ByteArray? = withContext(Dispatchers.IO) {
        NSData.create(contentsOfFile = "$thumbs/$name")?.toByteArray()
    }

    override suspend fun writeCache(name: String, bytes: ByteArray) {
        withContext(Dispatchers.IO) { bytes.toNSData().writeToFile("$thumbs/$name", true) }
    }

    override suspend fun adoptAsDocumentFile(path: String, documentId: String, name: String): String? = withContext(Dispatchers.IO) {
        if (!fm.fileExistsAtPath(path)) return@withContext null
        val dir = "$viewer/$documentId"
        fm.createDirectoryAtPath(dir, true, null, null)
        val target = "$dir/$name"
        fm.removeItemAtPath(target, null)
        if (fm.moveItemAtPath(path, target, null)) target else null
    }

    override suspend fun openDocumentFile(documentId: String, name: String): FileSink = withContext(Dispatchers.IO) {
        val dir = "$viewer/$documentId"
        fm.createDirectoryAtPath(dir, true, null, null)
        val target = "$dir/$name"
        val partial = "$target.part"
        val file = fopen(partial, "wb") ?: error("cannot write $partial")
        object : FileSink {
            override suspend fun write(bytes: ByteArray, length: Int) = withContext(Dispatchers.IO) {
                if (length > 0) bytes.usePinned { fwrite(it.addressOf(0), 1u, length.toULong(), file) }
                Unit
            }
            override suspend fun close(): String = withContext(Dispatchers.IO) {
                fclose(file)
                fm.removeItemAtPath(target, null)
                check(fm.moveItemAtPath(partial, target, null)) { "rename failed" }
                target
            }
            override suspend fun discard() = withContext(Dispatchers.IO) {
                fclose(file)
                fm.removeItemAtPath(partial, null)
                Unit
            }
        }
    }

    override suspend fun readFile(path: String): ByteArray? = withContext(Dispatchers.IO) {
        NSData.create(contentsOfFile = path)?.toByteArray()
    }

    override suspend fun deleteDocumentFiles(documentId: String) {
        withContext(Dispatchers.IO) { fm.removeItemAtPath("$viewer/$documentId", null) }
    }

    override suspend fun wipe() {
        withContext(Dispatchers.IO) {
            for (d in listOf(uploads, thumbs, viewer)) {
                fm.removeItemAtPath(d, null)
                fm.createDirectoryAtPath(d, true, null, null)
            }
        }
    }
}

internal fun NSData.toByteArray(): ByteArray {
    val n = length.toInt()
    if (n == 0) return ByteArray(0)
    return ByteArray(n).also { out -> out.usePinned { memcpy(it.addressOf(0), bytes, length) } }
}

internal fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }
