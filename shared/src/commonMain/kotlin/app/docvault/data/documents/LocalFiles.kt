package app.docvault.data.documents

/** A file the user picked in the system picker (Android content URI / iOS file URL). */
data class PickedFile(val uri: String, val name: String, val sizeBytes: Long?, val mimeType: String?)

/** The staged copy in app storage plus what the phone learned while copying it. */
data class StagedFile(val path: String, val sizeBytes: Long, val sha256: String, val pageCount: Int?, val thumbPath: String?)

/**
 * App-private file storage for uploads and thumbnails (platform implementations). Staging copies the
 * picked file while hashing it (SHA-256, streamed) and, for PDFs, reads the page count and renders a
 * page-1 thumbnail — so the card is complete the moment files are picked (DS-4 "Uploading").
 */
interface LocalFiles {
    suspend fun stage(file: PickedFile, documentId: String): StagedFile
    suspend fun read(path: String, offset: Long, length: Int): ByteArray
    suspend fun delete(path: String)
    suspend fun readCache(name: String): ByteArray?
    suspend fun writeCache(name: String, bytes: ByteArray)
    /** Viewer cache: a streaming writer for one of a document's files; `close()` returns its path. */
    suspend fun openDocumentFile(documentId: String, name: String): FileSink
    suspend fun readFile(path: String): ByteArray?
    suspend fun deleteDocumentFiles(documentId: String)
    /**
     * Moves a staged upload into the document's viewer files (so it opens offline right after
     * uploading, before the server has processed it). Returns the new path, or null if not supported.
     */
    suspend fun adoptAsDocumentFile(path: String, documentId: String, name: String): String? = null

    /** Sign-out: staged uploads, cached thumbnails and viewer files. */
    suspend fun wipe()
}

/** Appends bytes to a file being downloaded. */
interface FileSink {
    suspend fun write(bytes: ByteArray, length: Int)
    /** Finishes the file and returns its absolute path. */
    suspend fun close(): String
    /** Abandons a partial file. */
    suspend fun discard()
}
