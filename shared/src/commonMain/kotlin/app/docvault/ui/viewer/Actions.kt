package app.docvault.ui.viewer

import app.docvault.data.intelligence.EntityRefDto
import app.docvault.data.intelligence.FactDto
import app.docvault.platform.Ymd

/**
 * Document-to-action (Document Intelligence P4): what each extracted item can lead to. Every action
 * produces a draft or opens a system screen (calendar, mail, phone) after a tap; nothing runs by
 * itself, and nothing is sent by DocVault.
 */
sealed interface DocAction {
    val label: String

    data class Remind(val fact: FactDto) : DocAction { override val label = "Remind me" }
    data class AddToCalendar(val fact: FactDto) : DocAction { override val label = "Add to calendar" }
    data class FindContact(val entity: EntityRefDto) : DocAction { override val label = "Find contact" }
    data class AllWith(val name: String) : DocAction { override val label = "All documents" }
    data class DraftEmail(val purpose: String) : DocAction {
        override val label = when (purpose) { "notice" -> "Draft notice email"; "renewal" -> "Draft renewal email"; else -> "Draft email" }
    }
}

private val AGREEMENTS = setOf("lease", "employment_contract", "insurance_policy", "subscription", "loan_agreement", "warranty")
private val ENDINGS = setOf("end", "expiry", "renewal", "notice_deadline", "termination")

internal fun actionsFor(f: FactDto, docType: String?, entities: List<EntityRefDto>, today: Ymd): List<DocAction> {
    val out = mutableListOf<DocAction>()
    val date = f.valueDate?.let(Ymd::parse)
    if (f.kind == "date_event" && date != null) {
        if (date >= today) out += DocAction.Remind(f)
        out += DocAction.AddToCalendar(f)
        if (f.type in ENDINGS && docType in AGREEMENTS && date >= today) {
            out += DocAction.DraftEmail(if (f.type == "renewal" || f.type == "expiry") "renewal" else "notice")
        }
    }
    if (f.kind == "party") {
        entities.firstOrNull { it.name.equals(f.valueText.trim(), ignoreCase = true) }?.let { out += DocAction.FindContact(it) }
        out += DocAction.AllWith(f.valueText.trim())
    }
    return out
}

/** An all-day calendar event (RFC 5545) the phone's calendar app can add; no calendar permission needed. */
internal fun icsFor(uid: String, title: String, date: Ymd, description: String, stamp: String): String {
    fun esc(s: String) = s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\n", "\\n")
    val start = date.iso().replace("-", "")
    val next = app.docvault.ui.viewer.nextDay(date).iso().replace("-", "")
    return listOf(
        "BEGIN:VCALENDAR",
        "VERSION:2.0",
        "PRODID:-//DocVault//Document dates//EN",
        "BEGIN:VEVENT",
        "UID:$uid@docvault",
        "DTSTAMP:$stamp",
        "DTSTART;VALUE=DATE:$start",
        "DTEND;VALUE=DATE:$next",
        "SUMMARY:${esc(title)}",
        "DESCRIPTION:${esc(description)}",
        "END:VEVENT",
        "END:VCALENDAR",
    ).joinToString("\r\n", postfix = "\r\n")
}

internal fun nextDay(d: Ymd): Ymd {
    val leap = d.year % 4 == 0 && (d.year % 100 != 0 || d.year % 400 == 0)
    val days = intArrayOf(31, if (leap) 29 else 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)[d.month - 1]
    return when {
        d.day < days -> d.copy(day = d.day + 1)
        d.month < 12 -> Ymd(d.year, d.month + 1, 1)
        else -> Ymd(d.year + 1, 1, 1)
    }
}

/** mailto: with subject and body, percent-encoded (RFC 6068), for "Open in mail app". */
internal fun mailtoUri(to: String?, subject: String, body: String): String {
    fun enc(s: String) = buildString {
        for (b in s.encodeToByteArray()) {
            val c = b.toInt() and 0xff
            if ((c in 'a'.code..'z'.code) || (c in 'A'.code..'Z'.code) || (c in '0'.code..'9'.code) || c == '-'.code || c == '.'.code || c == '_'.code || c == '~'.code) append(c.toChar())
            else append('%').append(c.toString(16).uppercase().padStart(2, '0'))
        }
    }
    return "mailto:${to?.let(::enc)?.replace("%40", "@") ?: ""}?subject=${enc(subject)}&body=${enc(body)}"
}
