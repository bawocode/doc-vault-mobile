package app.docvault.data.viewer

import app.docvault.data.documents.DocumentDto
import app.docvault.data.documents.DocumentsApi
import app.docvault.data.documents.LocalFiles
import app.docvault.data.remote.ApiException
import app.docvault.data.search.CachedFile
import app.docvault.data.search.SearchStore
import app.docvault.platform.gunzip
import app.docvault.platform.isGzip
import co.touchlab.kermit.Logger
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/** What the viewer can show for a document. */
sealed interface OpenResult {
    data class Ready(val viewPath: String, val layout: Layout?) : OpenResult
    /** Offline and not opened in the last 30 days (SCR-p25 "This file isn't on your phone yet"). */
    data object NotOnPhone : OpenResult
    /** Stored but not renderable (e.g. `.pages`): only "Open in another app". */
    data class Unsupported(val originalUrl: String?) : OpenResult
    data class Failed(val code: String) : OpenResult
}

/**
 * The viewer's 30-day file cache (ADR-0003, data-flows §12). Opening a document downloads the PDF to
 * render (the rendition for DOCX) and its layout artefact, indexes the page text for offline keyword
 * search, and records the open. Cached files open with no network; files not opened for 30 days are
 * removed. A re-read document (new `readyAt`) is fetched again.
 */
class DocumentCache(
    private val api: DocumentsApi,
    private val store: SearchStore,
    private val files: LocalFiles,
    private val clock: Clock = Clock.System,
) {
    suspend fun open(doc: DocumentDto, onProgress: (Long, Long?) -> Unit = { _, _ -> }): OpenResult {
        val now = clock.now().toEpochMilliseconds()
        val version = doc.readyAt ?: doc.updatedAt
        store.cachedFile(doc.id)?.let { cached ->
            val layout = cached.layoutPath?.let { readLayout(it) }
            val viewOk = files.readFile(cached.viewPath) != null || cached.sizeBytes == 0L
            if (cached.sourceVersion == version && viewOk) {
                store.touchCachedFile(doc.id, now)
                runCatching { api.opened(doc.id) } // best effort; offline opens are fine
                return OpenResult.Ready(cached.viewPath, layout)
            }
        }
        return try {
            download(doc, version, now, onProgress)
        } catch (e: ApiException.Network) {
            store.cachedFile(doc.id)?.let { stale -> OpenResult.Ready(stale.viewPath, stale.layoutPath?.let { readLayout(it) }) }
                ?: OpenResult.NotOnPhone
        } catch (e: ApiException.Http) {
            // Still processing on the server (or its view isn't ready): the copy kept from the upload opens.
            store.cachedFile(doc.id)?.let { local -> OpenResult.Ready(local.viewPath, local.layoutPath?.let { readLayout(it) }) }
                ?: OpenResult.Failed(e.code)
        }
    }

    /**
     * Right after an upload completes: keep the PDF as the document's offline copy instead of deleting
     * it, so it opens with no connection while the server reads it. Replaced by the server's view (and
     * layout, for highlights and find) the first time it's opened online once ready.
     */
    suspend fun adoptUpload(documentId: String, stagedPath: String, fileType: String, sizeBytes: Long): Boolean {
        if (fileType != "pdf") return false
        val path = files.adoptAsDocumentFile(stagedPath, documentId, "view.pdf") ?: return false
        val now = clock.now().toEpochMilliseconds()
        store.saveCachedFile(CachedFile(documentId, path, null, sizeBytes, LOCAL_VERSION, now), now)
        return true
    }

    private suspend fun download(doc: DocumentDto, version: String, now: Long, onProgress: (Long, Long?) -> Unit): OpenResult {
        val urls = api.file(doc.id)
        val viewUrl = urls.viewUrl ?: return OpenResult.Unsupported(urls.originalUrl)
        val viewSink = files.openDocumentFile(doc.id, "view.pdf")
        val viewPath = try {
            api.downloadTo(viewUrl, viewSink) { done, total -> onProgress(done, total ?: urls.viewSizeBytes) }
            viewSink.close()
        } catch (e: Exception) {
            viewSink.discard()
            throw e
        }
        var layout: Layout? = null
        var layoutPath: String? = null
        urls.layoutUrl?.let { url ->
            try {
                var bytes = api.download(url)
                // S3 serves the artefact with Content-Encoding: gzip; most clients inflate it already.
                if (bytes.isGzip()) bytes = gunzip(bytes)
                layout = Layout.parse(bytes.decodeToString())
                val sink = files.openDocumentFile(doc.id, "layout.json")
                sink.write(bytes, bytes.size)
                layoutPath = sink.close()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                // The viewer still renders; it just can't highlight (ADR-0003 fallback).
                Logger.w { "layout unavailable for a document: ${e::class.simpleName}" }
            }
        }
        store.saveCachedFile(CachedFile(doc.id, viewPath, layoutPath, urls.viewSizeBytes ?: 0, version, now), now)
        layout?.let { store.indexPages(doc.id, it.pages) }
        runCatching { api.opened(doc.id) }
        return OpenResult.Ready(viewPath, layout)
    }

    private suspend fun readLayout(path: String): Layout? =
        files.readFile(path)?.let { runCatching { Layout.parse(it.decodeToString()) }.getOrNull() }

    /** Removes files not opened for 30 days, and files of documents no longer in the library. */
    suspend fun sweep(exists: suspend (String) -> Boolean) {
        val cutoff = (clock.now() - RETENTION).toEpochMilliseconds()
        for (f in store.cachedFiles()) {
            if (f.lastOpenedAt < cutoff || !exists(f.documentId)) {
                files.deleteDocumentFiles(f.documentId)
                store.removeCachedFile(f.documentId)
            }
        }
    }

    /** Profile › Offline documents: how many files are on this phone and their size. */
    suspend fun usage(): Pair<Int, Long> = store.cachedFiles().let { files -> files.size to files.sumOf { it.sizeBytes } }

    /** Profile › Offline documents › Clear: they download again the next time they're opened. */
    suspend fun clear() {
        for (f in store.cachedFiles()) {
            files.deleteDocumentFiles(f.documentId)
            store.removeCachedFile(f.documentId)
        }
    }

    companion object {
        val RETENTION = 30.days
        /** sourceVersion of a copy kept from the upload (never equals a server version, so it refreshes). */
        const val LOCAL_VERSION = "local-upload"
    }
}
