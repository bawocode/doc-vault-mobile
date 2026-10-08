package app.docvault.ui.library

import app.docvault.data.documents.CategoryDto
import app.docvault.data.documents.DocumentDto
import app.docvault.data.documents.DocumentProgress
import app.docvault.data.documents.PendingUpload
import app.docvault.data.documents.UploadProgress
import app.docvault.data.documents.UploadState
import app.docvault.platform.formatShortDate
import kotlin.math.roundToInt

/** The four named stages of the stepper (DS-3). */
enum class Step { Upload, Read, Summarise, Ready }

/** What a card shows. Status drives the variant (DS-4). */
sealed interface CardModel {
    val id: String
    val title: String
    val fileType: String
    val thumbnailVersion: Int?
    val hasLocalThumb: Boolean

    data class Uploading(
        override val id: String,
        override val title: String,
        override val fileType: String,
        override val hasLocalThumb: Boolean,
        val meta: String,
        val paused: Boolean,
        val waitingForNetwork: Boolean,
        val failure: LibraryCopy.Failure?,
        val fraction: Float,
    ) : CardModel {
        override val thumbnailVersion: Int? = null
    }

    data class Processing(
        override val id: String,
        override val title: String,
        override val fileType: String,
        override val thumbnailVersion: Int?,
        override val hasLocalThumb: Boolean,
        val meta: String,
        val step: Step,
    ) : CardModel

    data class Failed(
        override val id: String,
        override val title: String,
        override val fileType: String,
        override val thumbnailVersion: Int?,
        override val hasLocalThumb: Boolean,
        val failure: LibraryCopy.Failure,
    ) : CardModel

    data class Ready(
        override val id: String,
        override val title: String,
        override val fileType: String,
        override val thumbnailVersion: Int?,
        override val hasLocalThumb: Boolean,
        val meta: String,
        val category: String?,
        val scanned: Boolean,
        val fileOnly: Boolean,
        val summary: String?,
        val keyPoints: List<String> = emptyList(),
        val tags: List<String> = emptyList(),
        /** "File this under Finance?" — the categorise sheet is waiting (CAT-7). */
        val suggestedCategory: String? = null,
        val reviewPending: Boolean = false,
        /** In the Favourites tab (star on the card). */
        val favourite: Boolean = false,
        /** The soonest upcoming date in the document: "Expires in 5 months · 18 Mar 2027". */
        val nextEvent: String? = null,
    ) : CardModel
}

/** Screen-reader sentence for a whole card (DS-4): "Employment Contract, PDF, 18 pages, Work, ready." */
fun CardModel.spokenSummary(): String = buildString {
    append(title).append(", ").append(LibraryCopy.kindName(fileType))
    when (val c = this@spokenSummary) {
        is CardModel.Uploading -> append(", ").append(
            when {
                c.failure != null -> "upload failed. ${c.failure.headline}"
                c.paused -> "upload paused"
                else -> "uploading, ${(c.fraction * 100).roundToInt()} percent"
            },
        )
        is CardModel.Processing -> append(", ").append(c.meta.substringAfterLast(" · ").lowercase())
        is CardModel.Failed -> append(", failed. ").append(c.failure.headline)
        is CardModel.Ready -> {
            c.meta.split(" · ").drop(1).forEach { append(", ").append(it) }
            c.category?.let { append(", ").append(it) }
            if (c.favourite) append(", favourite")
            append(", ready")
            c.nextEvent?.let { append(". ").append(it.replace(" · ", ", ")) }
            if (c.scanned) append(", scanned")
            if (c.fileOnly) append(", kept as a file, not searchable")
            c.summary?.let { append(". Summary: ").append(it.trimEnd('.')) }
            if (c.keyPoints.isNotEmpty()) append(". Key points: ").append(c.keyPoints.joinToString("; ") { it.trimEnd('.') })
            if (c.tags.isNotEmpty()) append(". Tags: ").append(c.tags.take(4).joinToString(", "))
            if (c.reviewPending) append(". ").append(c.suggestedCategory?.let { "Suggested category: $it" } ?: "Suggested tags to review")
        }
    }
    append('.')
}

/** Builds the feed: local uploads that haven't reached the server first, then the synced library. */
fun buildCards(
    docs: List<DocumentDto>,
    uploads: List<PendingUpload>,
    uploadProgress: Map<String, UploadProgress>,
    live: Map<String, DocumentProgress>,
    categories: List<CategoryDto>,
    /** Documents whose file is saved on this phone ("Available offline", OFF-5). */
    cached: Set<String> = emptySet(),
): List<CardModel> {
    val serverIds = docs.mapTo(HashSet()) { it.id }
    val byId = categories.associateBy { it.id }
    val local = uploads.filter { it.documentId !in serverIds }.sortedByDescending { it.createdAt }.map { u ->
        val p = uploadProgress[u.documentId]
        val sent = p?.bytesSent ?: (u.partsDone.size * (u.partSize ?: 0L)).coerceAtMost(u.sizeBytes)
        val fraction = if (u.sizeBytes > 0) (sent.toFloat() / u.sizeBytes).coerceIn(0f, 1f) else 0f
        val failure = if (u.state == UploadState.Failed) LibraryCopy.failure("upload", u.errorCode ?: "") else null
        val pct = (fraction * 100).roundToInt()
        val held = u.state == UploadState.Queued || u.state == UploadState.Uploading
        val status = when {
            u.state == UploadState.Paused -> "Paused at $pct %"
            held && p?.waitingForWifi == true -> "Waiting for Wi-Fi" + if (pct > 0) " · $pct % sent" else ""
            held && p?.waitingForNetwork == true -> if (pct > 0) "Waiting · $pct % sent" else "Waiting…"
            else -> "Uploading $pct %"
        }
        CardModel.Uploading(
            id = u.documentId,
            title = u.title,
            fileType = u.fileType,
            hasLocalThumb = u.thumbPath != null,
            meta = "${LibraryCopy.kindName(u.fileType)} · ${LibraryCopy.size(u.sizeBytes)} · $status",
            paused = u.state == UploadState.Paused,
            waitingForNetwork = held && (p?.waitingForNetwork == true || p?.waitingForWifi == true),
            failure = failure,
            fraction = fraction,
        )
    }
    val localIds = uploads.mapTo(HashSet()) { it.documentId }
    return local + docs.map { d -> d.toCard(byId, live[d.id], hasLocalThumb = d.id in localIds, cached = d.id in cached) }
}

private fun DocumentDto.toCard(categories: Map<String, CategoryDto>, live: DocumentProgress?, hasLocalThumb: Boolean, cached: Boolean = false): CardModel {
    val kind = LibraryCopy.kindName(fileType)
    val pagesOrSize = pageCount?.let(LibraryCopy::pages) ?: LibraryCopy.size(sizeBytes)
    return when (status) {
        "failed" -> CardModel.Failed(
            id, title, fileType, thumbnailVersion, hasLocalThumb,
            LibraryCopy.failure(failure?.stage ?: "read", failure?.code ?: ""),
        )
        "processing", "uploading" -> {
            val step = when (stage) {
                "upload" -> Step.Upload
                "read" -> Step.Read
                else -> Step.Summarise
            }
            val detail = when (step) {
                Step.Read -> LibraryCopy.progressDetail(live?.detail, ocr)
                Step.Summarise -> "Summarising"
                else -> "Finishing the upload"
            }
            CardModel.Processing(id, title, fileType, thumbnailVersion, hasLocalThumb, "$kind · $pagesOrSize · $detail", step)
        }
        else -> {
            val names = categoryIds.mapNotNull { categories[it]?.name }
            val category = names.firstOrNull()?.let { if (names.size > 1) "$it +${names.size - 1}" else it }
            CardModel.Ready(
                id, title, fileType, thumbnailVersion, hasLocalThumb,
                meta = "$kind · $pagesOrSize · ${formatShortDate(createdAt)}" + if (cached) " · ${LibraryCopy.AVAILABLE_OFFLINE}" else "",
                category = category,
                scanned = ocr,
                fileOnly = indexStatus == "not_applicable",
                summary = summary,
                // A key point that only repeats the summary adds nothing to the card.
                keyPoints = keyPoints.map { it.text }.filter { it.trim() != summary?.trim() }.take(3),
                tags = tags.map { it.name },
                suggestedCategory = suggestion?.categoryName,
                reviewPending = suggestion?.state == "pending",
                favourite = favouritedAt != null,
                nextEvent = nextEvent?.let { e ->
                    app.docvault.platform.Ymd.parse(e.date)?.let { d ->
                        "${e.label} ${app.docvault.ui.viewer.countdown(app.docvault.platform.todayLocal(), d)} · ${app.docvault.platform.formatYmd(d)}"
                    }
                },
            )
        }
    }
}
