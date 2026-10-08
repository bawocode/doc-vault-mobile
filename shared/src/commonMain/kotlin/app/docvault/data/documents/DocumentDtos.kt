package app.docvault.data.documents

import kotlinx.serialization.Serializable

// DTOs mirror contracts/openapi.json (checked by ContractFixturesTest).

@Serializable data class DocumentFailureDto(val stage: String, val code: String)
@Serializable data class KeyPointDto(val text: String, val page: Int? = null)
@Serializable data class DocumentTagDto(val id: String, val name: String, val source: String, val confirmed: Boolean)
@Serializable data class SuggestionDto(val state: String, val categoryId: String? = null, val categoryName: String? = null)
/** The document's soonest upcoming date (Document Intelligence), for the library card's teaser. */
@Serializable data class NextEventDto(val type: String, val label: String, val date: String)
@Serializable data class UserEditedDto(val title: Boolean = false, val summary: Boolean = false, val keyPoints: Boolean = false)

@Serializable
data class DocumentDto(
    val id: String,
    val title: String,
    val titleSource: String,
    val originalFilename: String,
    val fileType: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String,
    val pageCount: Int? = null,
    val language: String? = null,
    val status: String,
    val stage: String,
    val failure: DocumentFailureDto? = null,
    val ocr: Boolean = false,
    val summary: String? = null,
    val keyPoints: List<KeyPointDto> = emptyList(),
    val docType: String? = null,
    val summaryStatus: String,
    val indexStatus: String,
    val categoryIds: List<String> = emptyList(),
    val tags: List<DocumentTagDto> = emptyList(),
    val suggestion: SuggestionDto? = null,
    val userEdited: UserEditedDto = UserEditedDto(),
    val thumbnailVersion: Int? = null,
    val createdAt: String,
    val updatedAt: String,
    val readyAt: String? = null,
    val lastOpenedAt: String? = null,
    /** Set when marked as a favourite (Favourites tab); null = not a favourite. */
    val favouritedAt: String? = null,
    val nextEvent: NextEventDto? = null,
)

@Serializable
data class ProcessingStageDto(
    val stage: String,
    val attempt: Int,
    val status: String,
    val errorCode: String? = null,
    val queuedAt: String,
    val startedAt: String? = null,
    val finishedAt: String? = null,
    val durationMs: Long? = null,
)

/** `GET /v1/documents/{id}`: the card's document plus the processing history (SCR-p44). */
@Serializable
data class DocumentDetailDto(
    val id: String,
    val status: String,
    val stage: String,
    val failure: DocumentFailureDto? = null,
    val ocr: Boolean = false,
    val pageCount: Int? = null,
    val processing: List<ProcessingStageDto> = emptyList(),
)

@Serializable
data class CategoryDto(
    val id: String,
    val name: String,
    val colorKey: String,
    val iconKey: String,
    val parentId: String? = null,
    val sortOrder: Int,
    val documentCount: Int,
)

@Serializable data class TombstoneDto(val entity: String, val id: String)

@Serializable
data class SyncResponseDto(
    val documents: List<DocumentDto>,
    val categories: List<CategoryDto>,
    val tombstones: List<TombstoneDto>,
    val nextCursor: String,
    val hasMore: Boolean,
)

// --- uploads ---------------------------------------------------------------------------------------

@Serializable
data class InitiateUploadRequest(
    val documentId: String,
    val filename: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String,
    val pageCount: Int? = null,
    val title: String? = null,
    val categoryIds: List<String>? = null,
)

@Serializable data class PresignedPartDto(val partNumber: Int, val url: String, val expiresAt: String)

@Serializable
data class InitiateUploadResponseDto(
    val status: String, // "upload" | "duplicate"
    val documentId: String,
    val uploadId: String? = null,
    val partSize: Long? = null,
    val partCount: Int? = null,
    val parts: List<PresignedPartDto> = emptyList(),
    val linkedCategoryIds: List<String> = emptyList(),
)

@Serializable
data class UploadStatusDto(
    val status: String, // active | completed | aborted | expired
    val documentId: String,
    val partSize: Long,
    val partCount: Int,
    val completedParts: List<Int>,
)

@Serializable data class PartNumbersRequest(val partNumbers: List<Int>)
@Serializable data class PartsResponseDto(val parts: List<PresignedPartDto>)
@Serializable data class CompleteUploadResponseDto(val document: DocumentDto)

// --- search and viewer (Stage 3) -------------------------------------------------------------------

@Serializable
data class SearchMatchDto(
    val page: Int,
    val headingPath: List<String> = emptyList(),
    val snippet: String,
    /** `[start, end)` offsets into [snippet]. */
    val highlights: List<List<Int>> = emptyList(),
    val chunkId: String,
    /** `[start, end)` offsets into the page text, for the viewer highlight (ADR-0003). */
    val charRange: List<Int>,
)

@Serializable
data class SearchHitDto(
    val kind: String,
    val documentId: String,
    val score: Double,
    val match: SearchMatchDto? = null,
    val relatedLabel: String? = null,
)

@Serializable data class SearchResponseDto(val items: List<SearchHitDto>, val total: Int)

/** "Related by meaning" (Stage 5). `degraded`: the embedding service is down; keyword results still work. */
@Serializable data class SemanticResponseDto(val items: List<SearchHitDto>, val degraded: Boolean)

@Serializable
data class DocumentFileDto(
    val viewUrl: String? = null,
    val originalUrl: String,
    val layoutUrl: String? = null,
    val expiresAt: String,
    val viewSizeBytes: Long? = null,
    val layoutVersion: Int? = null,
)

// --- Stage 4: edits, tags, suggestions, categories, bulk ------------------------------------------

@Serializable data class KeyPointInput(val text: String, val page: Int? = null)

/** PATCH /v1/documents/{id}: only the fields present are changed (and become user-edited, CARD-5). */
@Serializable
data class UpdateDocumentRequest(
    val title: String? = null,
    val summary: String? = null,
    val keyPoints: List<KeyPointInput>? = null,
    val favourite: Boolean? = null,
)

@Serializable data class AddTagRequest(val name: String)

@Serializable
data class SuggestionRequest(val action: String, val categoryIds: List<String>? = null, val keepTagIds: List<String>? = null)

@Serializable data class SetCategoriesRequest(val categoryIds: List<String>)

@Serializable
data class BulkRequest(val action: String, val documentIds: List<String>, val categoryIds: List<String>? = null)

@Serializable data class BulkResultDto(val id: String, val ok: Boolean, val error: String? = null)
@Serializable data class BulkResponseDto(val results: List<BulkResultDto>)

@Serializable
data class CreateCategoryRequest(val name: String, val colorKey: String, val iconKey: String, val parentId: String? = null)

@Serializable data class RenameCategoryRequest(val name: String)
@Serializable data class MergeCategoryRequest(val intoCategoryId: String)
@Serializable data class CategoryOrderRequest(val ids: List<String>)

@Serializable data class TagDto(val id: String, val name: String, val documentCount: Int)
@Serializable data class TagListDto(val items: List<TagDto>)
