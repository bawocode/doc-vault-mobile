package app.docvault.ui.profile

import app.docvault.data.auth.MeDto
import app.docvault.data.privacy.ExportDto
import app.docvault.data.privacy.ShareLinkDto
import app.docvault.data.remote.ApiException
import app.docvault.ui.library.LibraryCopy

/** Profile and privacy copy (SCR-p38…p41). The app owns user-facing text; server messages are fallbacks. */
object PrivacyCopy {
    // Privacy and your data (SCR-p39): four plain facts. Backups follow OQ-9 (30 days).
    val FACTS = listOf(
        "Encrypted on our servers and on the way there." to "Links you share expire and can be revoked.",
        "Only you can see, search or ask about your files." to "Searches and answers are limited to your own account by design.",
        "Never used to train AI models." to "To write summaries and answers, short passages are sent to an AI provider under a no-training, no-retention agreement — never whole files.",
        "Delete is real." to "Deleting a document removes the file, its summary, tags and the passages behind any answers, usually within minutes. Copies in our encrypted backups are removed within 30 days.",
    )

    fun signedInWith(methods: List<String>): String = methods.joinToString(" · ") { methodName(it) }.ifEmpty { "Email" }

    fun methodName(m: String) = when (m) {
        "email" -> "Email"
        "passkey" -> "Passkey"
        "apple" -> "Apple"
        "google" -> "Google"
        else -> m.replaceFirstChar { it.uppercase() }
    }

    fun initials(me: MeDto): String {
        val source = me.displayName?.takeIf { it.isNotBlank() } ?: me.email.substringBefore('@')
        val parts = source.split(' ', '.', '_', '-').filter { it.isNotBlank() }
        return (parts.take(2).joinToString("") { it.first().uppercase() }).ifEmpty { "?" }
    }

    fun storage(me: MeDto): String {
        val used = LibraryCopy.size(me.storageUsedBytes).let { if (me.storageUsedBytes == 0L) "Nothing" else it }
        return me.storageQuotaBytes?.let { "$used used of ${LibraryCopy.size(it)}" } ?: "$used used"
    }

    fun counts(me: MeDto): String = listOfNotNull(
        if (me.documentCount == 1) "1 document" else "${me.documentCount} documents",
        me.researchNoteCount.takeIf { it > 0 }?.let { if (it == 1) "1 research note" else "$it research notes" },
    ).joinToString(" · ")

    fun offline(files: Pair<Int, Long>?): String = when {
        files == null -> "Keep files opened in the last 30 days"
        files.first == 0 -> "Keep files opened in the last 30 days · none on this phone"
        else -> "Keep files opened in the last 30 days · ${LibraryCopy.size(files.second)}"
    }

    fun links(links: List<ShareLinkDto>?, date: (String) -> String): String {
        val active = links?.filter { it.active } ?: return "Expiring links to single files"
        if (active.isEmpty()) return "None active · links expire and can be revoked"
        val soonest = active.minBy { it.expiresAt }
        return "${active.size} active · expires ${date(soonest.expiresAt)} · revoke any time"
    }

    fun exportRow(e: ExportDto?, date: (String) -> String): String = when (e?.status) {
        "queued", "running" -> "Preparing your export · ${percent(e)} %"
        "ready" -> "Ready to download until ${e.expiresAt?.let(date) ?: "soon"}"
        "failed" -> "Export stopped at ${percent(e)} % · nothing was lost"
        else -> "Original files, summaries, tags, answers — as a ZIP"
    }

    fun percent(e: ExportDto): Int {
        val p = e.progress
        return when {
            p.phase == "done" -> 100
            p.bytesTotal > 0 -> (p.bytesDone * 100 / p.bytesTotal).toInt().coerceIn(0, 99)
            p.filesTotal > 0 -> (p.filesDone * 100 / p.filesTotal).coerceIn(0, 99)
            else -> 0
        }
    }

    fun exportProgress(e: ExportDto): String {
        val p = e.progress
        return when (p.phase) {
            "queued" -> "Waiting to start"
            "collecting" -> "Collecting summaries, tags and categories"
            "packaging" -> "Original files · ${p.filesDone} of ${p.filesTotal} · ${LibraryCopy.size(p.bytesDone)} of ${LibraryCopy.size(p.bytesTotal)}"
            "finishing" -> "Adding the index and your Ask conversations"
            else -> "Done"
        }
    }

    const val EXPORT_WHATS_IN =
        "A ZIP with your original PDFs and Word files in their category folders, plus a readable index (CSV and JSON) of titles, summaries, key points, tags, categories, answers and citations."
    const val EXPORT_BACKGROUND =
        "The download link works for 7 days. Leaving this screen won't stop the export."

    // Delete all (SCR-p40).
    fun deleteItems(me: MeDto?): List<String> = listOf(
        me?.let { "${if (it.documentCount == 1) "1 document" else "${it.documentCount} documents"} (${LibraryCopy.size(it.storageUsedBytes)}) and their summaries, key points, tags and categories" }
            ?: "All your documents and their summaries, key points, tags and categories",
        "All Ask conversations and saved answers",
        "Files saved on this phone for offline use, and any active shared links",
        "Your account and sign-in methods. You'd start again from scratch.",
    )
    const val DELETE_RUNS = "Deletion runs within minutes and cannot be undone. Copies in our encrypted backups are removed within 30 days. Original files in Files, email or other apps are not touched."
    const val DELETE_TICK = "I understand this permanently deletes all my documents and closes my account."

    fun closedBody(documents: Int) =
        "Your ${if (documents == 1) "1 document" else "$documents documents"}, conversations and account are being removed now — this finishes within minutes. Nothing stays on this phone, and copies in our encrypted backups are removed within 30 days."

    fun shareExpiry(days: Int) = when (days) {
        1 -> "1 day"
        30 -> "30 days"
        else -> "$days days"
    }

    fun error(e: ApiException): String = when (e) {
        is ApiException.Network -> "No connection. Try again when you're back online."
        is ApiException.Http -> when (e.code) {
            "CODE_INVALID" -> "That code isn't right. Check the email and try again."
            "CODE_EXPIRED" -> "That code has expired. Send a new one."
            "RATE_LIMITED" -> "Too many tries. Wait a few minutes, then try again."
            "REAUTH_REQUIRED" -> "Please confirm with a new code."
            "EXPORT_IN_PROGRESS" -> "Another export is already running."
            "DOCUMENT_NOT_FOUND" -> "That document no longer exists."
            "LINK_NOT_FOUND" -> "That link was already removed."
            "EMAIL_UNAVAILABLE", "DEPENDENCY_UNAVAILABLE" -> "We couldn't send the email just now. Try again in a minute."
            else -> "Something went wrong. Try again."
        }
    }
}
