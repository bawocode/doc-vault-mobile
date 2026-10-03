package app.docvault.data.documents

import androidx.compose.ui.graphics.ImageBitmap
import app.docvault.platform.decodeImage
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Local page-1 preview written while staging a picked PDF (shown until the server's thumbnail exists). */
fun localThumbName(documentId: String) = "local-$documentId.png"

/**
 * Card thumbnails: memory LRU → disk cache → server (signed URL). Cache keys include the server's
 * `thumbnailVersion`, so a re-generated thumbnail is fetched again and stale files are never shown.
 */
class Thumbnails(private val api: DocumentsApi, private val files: LocalFiles) {
    private val memory = LinkedHashMap<String, ImageBitmap>() // insertion order = recency (re-inserted on hit)
    private val lock = Mutex()

    suspend fun load(documentId: String, version: Int?, size: String = "m"): ImageBitmap? {
        val key = if (version != null) "$documentId-v$version-$size.webp" else localThumbName(documentId)
        lock.withLock { memory.remove(key)?.also { memory[key] = it } }?.let { return it }
        val bytes = files.readCache(key) ?: if (version != null) {
            val url = runCatching { api.thumbnailUrl(documentId, size) }.getOrNull() ?: return null
            runCatching { api.download(url) }.getOrNull()?.also { files.writeCache(key, it) }
        } else {
            null
        } ?: return null
        val image = decodeImage(bytes) ?: return null
        lock.withLock {
            memory[key] = image
            while (memory.size > MAX_IMAGES) memory.remove(memory.keys.first())
        }
        return image
    }

    suspend fun clear() = lock.withLock { memory.clear() }

    private companion object {
        const val MAX_IMAGES = 120
    }
}
