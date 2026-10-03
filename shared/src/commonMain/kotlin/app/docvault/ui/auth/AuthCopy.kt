package app.docvault.ui.auth

import app.docvault.data.remote.ApiException

/** A banner the auth screens show: bold lead + one sentence with the next step (DS-5 error rule). */
data class BannerText(val lead: String, val message: String)

/**
 * User-facing copy is owned by the app and keyed by API error code (api-contract §2), so it stays
 * consistent and localisable. Plain words, always ending with what to do next (HO-2 copy rules).
 */
object AuthCopy {
    const val EMAIL_INVALID = "Enter a full email address, like name@example.com"
    const val CODE_INCOMPLETE = "Enter the 6-digit code from the email"

    fun banner(e: Throwable): BannerText = when {
        e is ApiException.Network -> BannerText("Couldn't reach DocVault.", "Check your connection and try again.")
        e is ApiException.Http -> when (e.code) {
            "CODE_INVALID" -> BannerText("That code didn't work.", "Check the latest email or send a new code.")
            "CODE_EXPIRED" -> BannerText("That code has expired.", "Send a new code to continue.")
            "RATE_LIMITED" -> BannerText(
                "Too many attempts.",
                e.intDetail("retryAfterSeconds")?.let { "Try again in ${minutes(it)}." } ?: "Wait a moment and try again.",
            )
            "EMAIL_UNAVAILABLE" -> BannerText("We couldn't send the email.", "Try again in a moment.")
            "DEPENDENCY_UNAVAILABLE" -> BannerText("Sign-in is unavailable right now.", "Try again in a moment.")
            "VALIDATION_FAILED" -> BannerText("Something doesn't look right.", "Check the details and try again.")
            else -> BannerText("Something went wrong.", "Try again in a moment.")
        }
        else -> BannerText("Something went wrong.", "Try again in a moment.")
    }

    private fun minutes(seconds: Int): String {
        val m = (seconds + 59) / 60
        return if (m <= 1) "a minute" else "$m minutes"
    }
}

private val EMAIL = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$")

/** Format check only; the server decides the rest. Matches the design's "bawo@example" error case. */
fun isPlausibleEmail(email: String): Boolean = EMAIL.matches(email.trim())
