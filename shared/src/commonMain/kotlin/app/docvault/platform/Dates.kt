package app.docvault.platform

/** "Today" or a short local date ("28 Sep 2026") for an ISO-8601 instant; the input when unparsable. */
expect fun formatShortDate(isoInstant: String): String
