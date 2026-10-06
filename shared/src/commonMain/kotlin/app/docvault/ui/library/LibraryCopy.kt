package app.docvault.ui.library

import kotlin.math.roundToInt

/** Library strings. The app owns user-facing copy for every server code (api-contract §2). */
object LibraryCopy {
    const val AVAILABLE_OFFLINE = "Available offline"
    fun offlineBanner(waiting: Int) = "Browsing and keyword search still work." +
        if (waiting > 0) " ${if (waiting == 1) "1 upload" else "$waiting uploads"} will start when you reconnect." else ""
    fun backOnline(sending: Int, total: Int) = "Uploads resumed · $sending of $total sending."
    fun waitingRow(n: Int, wifi: Boolean) = (if (n == 1) "1 upload" else "$n uploads") + if (wifi) " waiting for Wi-Fi" else " waiting for connection"
    const val TITLE = "Library"
    const val EMPTY_TITLE = "Add your first documents"
    const val EMPTY_BODY = "PDF and Word files. Share from any app, or pick from Files."
    const val EMPTY_ACTION = "Upload documents"
    const val ADD = "Add documents"
    const val ADD_BODY = "PDF and Word (.docx) files, photos or a scan. Add as many as you like — they're read in the background while you keep browsing."
    const val ADD_FILES = "Choose from Files"
    const val ADD_FILES_HINT = "iCloud Drive, Google Drive, Downloads and more"
    const val ADD_PHOTOS = "Photos"
    const val ADD_PHOTOS_HINT = "Turned into one PDF, a page per photo"
    const val ADD_SCAN = "Scan with camera"
    const val ADD_SCAN_HINT = "Finds the page edges and straightens them; saves a PDF"
    const val ADD_SHARE_HINT = "You can also share a file to DocVault from any app."
    const val SCANNED = "Scanned · text may contain errors"
    const val WAITING_NETWORK = "Connection lost during upload — resumes automatically"
    const val PAUSE = "Pause"
    const val RESUME = "Resume"
    const val RETRY_READING = "Retry reading"
    const val KEEP_FILE_ONLY = "Keep file only"
    const val SELECT = "Select"
    const val CANCEL = "Cancel"
    const val DELETE = "Delete"
    const val PRIVACY = "Files are encrypted on upload and never used to train AI models. Large files upload in parts and resume if you lose connection."
    const val OFFLINE = "You're offline. Browsing still works; uploads wait for a connection."

    fun count(n: Int) = if (n == 1) "1 document" else "$n documents"
    fun fileLabel(fileType: String) = when (fileType) { "pdf" -> "PDF"; "docx" -> "DOCX"; else -> "FILE" }
    fun kindName(fileType: String) = when (fileType) { "pdf" -> "PDF"; "docx" -> "Word"; else -> "File" }
    fun pages(n: Int) = if (n == 1) "1 page" else "$n pages"
    fun tagCount(n: Int) = if (n == 1) "1 tag" else "$n tags"

    fun size(bytes: Long): String = when {
        bytes >= 1_000_000_000 -> "${oneDecimal(bytes / 1e9)} GB"
        bytes >= 1_000_000 -> "${oneDecimal(bytes / 1e6)} MB"
        bytes >= 1_000 -> "${(bytes / 1e3).roundToInt()} KB"
        else -> "$bytes B"
    }

    private fun oneDecimal(v: Double): String {
        val tenths = (v * 10).roundToInt()
        return "${tenths / 10}.${tenths % 10}"
    }

    fun deleteTitle(title: String) = "Delete \"$title\"?"
    const val DELETE_BODY = "The file, its summary, key points and tags are removed from DocVault and from this phone. " +
        "Answers and research notes that cite it keep their text, but those citations will show as \"source deleted\". " +
        "Deletion is permanent and finishes within a few minutes. There is no undo."
    fun deleteManyTitle(n: Int) = "Delete $n documents?"
    const val DELETE_MANY_BODY = "The files, their summaries, key points and tags are removed from DocVault and from this phone. " +
        "Citations to them will show as \"source deleted\". Deletion is permanent. There is no undo."

    /** Failed card: headline, explanation, and whether retrying the read can help. */
    data class Failure(val headline: String, val body: String, val canRetry: Boolean, val canKeepFile: Boolean)

    fun failure(stage: String, code: String): Failure = when (code) {
        "PDF_ENCRYPTED" -> Failure(
            "Couldn't read this file",
            "The file uploaded, but it looks password‑protected so we couldn't read the text. Remove the password and try again, or keep it as a file you can open yourself.",
            canRetry = true, canKeepFile = true,
        )
        "FILE_CORRUPT" -> Failure(
            "Couldn't read this file",
            "The file uploaded, but it looks damaged so we couldn't read it. Try exporting it again, or keep it as a file you can open yourself.",
            canRetry = true, canKeepFile = true,
        )
        "DOCX_INVALID" -> Failure(
            "Couldn't open this Word file",
            "The file uploaded, but we couldn't convert it. Try saving it again in Word, or keep it as a file you can open yourself.",
            canRetry = true, canKeepFile = true,
        )
        "UNSUPPORTED_TYPE" -> Failure(
            "This isn't a PDF or Word file",
            "The file's contents don't match its type, so we couldn't read it. You can keep it as a file you can open yourself.",
            canRetry = false, canKeepFile = true,
        )
        "TOO_LARGE" -> Failure(
            "This document is too long to read",
            "DocVault reads documents up to 2,000 pages. You can keep it as a file you can open yourself.",
            canRetry = false, canKeepFile = true,
        )
        "HASH_MISMATCH" -> Failure(
            "The upload didn't arrive intact",
            "The file changed or was damaged while uploading. Delete this card and add the file again.",
            canRetry = false, canKeepFile = false,
        )
        "UPLOAD_EXPIRED" -> Failure(
            "The upload didn't finish",
            "The upload stopped for too long and expired. Delete this card and add the file again.",
            canRetry = false, canKeepFile = false,
        )
        "QUOTA_EXCEEDED_STORAGE" -> Failure(
            "You're out of storage space",
            "Delete documents you no longer need, then add this file again.",
            canRetry = false, canKeepFile = false,
        )
        "FILE_TOO_LARGE" -> Failure(
            "This file is too large to add",
            "Files can be up to 200 MB.",
            canRetry = false, canKeepFile = false,
        )
        else -> if (stage == "upload") {
            Failure("Couldn't upload this file", "Something went wrong while uploading. Delete this card and add the file again.", canRetry = false, canKeepFile = false)
        } else {
            Failure("Couldn't read this file", "Something went wrong while reading it. Try again in a moment.", canRetry = true, canKeepFile = true)
        }
    }

    fun categoryRefused(code: String) = when (code) {
        "CATEGORY_NAME_TAKEN" -> "You already have a category with that name."
        "CATEGORY_DEPTH" -> "Categories can only be nested one level deep."
        else -> "Couldn't change that category. Try again."
    }

    /** "Reading the text" etc. from live hints (events.schema.json `detail`). */
    fun progressDetail(detail: String?, ocr: Boolean): String = when (detail) {
        "converting" -> "Converting the Word file"
        "ocr" -> "Reading a scanned page"
        "chunking", "indexing" -> "Making it searchable"
        "summarising" -> "Writing the summary"
        else -> if (ocr) "Reading a scanned page" else "Reading the text"
    }
}
