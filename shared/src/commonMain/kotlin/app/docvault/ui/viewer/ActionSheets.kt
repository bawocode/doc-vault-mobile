package app.docvault.ui.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.docvault.data.intelligence.CompareDto
import app.docvault.data.intelligence.ContactListDto
import app.docvault.data.intelligence.DraftEmailDto
import app.docvault.data.intelligence.EntityRefDto
import app.docvault.data.intelligence.FactDto
import app.docvault.data.intelligence.IntelligenceApi
import app.docvault.data.remote.ApiException
import app.docvault.platform.rememberShareText
import app.docvault.ui.components.ButtonVariant
import app.docvault.ui.components.DvButton
import app.docvault.ui.components.DvSheet
import app.docvault.ui.components.DvTextField
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSpace
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/** Find contact: emails, phones and addresses for a party, found across the user's documents. */
@Composable
fun ContactsSheet(entity: EntityRefDto, onCopy: (String) -> Unit, onDismiss: () -> Unit) {
    val c = DocVaultTheme.colors
    val api = koinInject<IntelligenceApi>()
    val uri = LocalUriHandler.current
    var result by remember(entity.id) { mutableStateOf<ContactListDto?>(null) }
    var failed by remember(entity.id) { mutableStateOf(false) }
    LaunchedEffect(entity.id) { runCatching { api.contacts(entity.id) }.onSuccess { result = it }.onFailure { failed = true } }
    DvSheet(onDismiss) {
        Column(Modifier.padding(horizontal = DvSpace.pageInset).padding(bottom = DvSpace.s6), verticalArrangement = Arrangement.spacedBy(DvSpace.s2)) {
            Text("Contact details for ${entity.name}", style = DocVaultTheme.type.title1, color = c.textPrimary, modifier = Modifier.semantics { heading() })
            Text("Found in your documents. Check them before you use them.", style = DocVaultTheme.type.meta, color = c.textSecondary)
            val r = result
            when {
                failed -> Text("Couldn't look this up. Check your connection and try again.", style = DocVaultTheme.type.bodySmall, color = c.textBody)
                r == null -> Text("Looking…", style = DocVaultTheme.type.meta, color = c.textSecondary)
                r.items.isEmpty() -> Text("No email, phone number or address for ${entity.name} was found in your documents.", style = DocVaultTheme.type.bodySmall, color = c.textBody)
                else -> r.items.forEach { k ->
                    Column(Modifier.fillMaxWidth().background(c.bgSubtle, RoundedCornerShape(DvRadius.md)).padding(start = DvSpace.s3, top = DvSpace.s2)) {
                        Text(when (k.kind) { "email" -> "Email"; "phone" -> "Phone"; else -> "Address" }, style = DocVaultTheme.type.meta, color = c.textSecondary)
                        Text(k.value, style = DocVaultTheme.type.body.copy(fontWeight = FontWeight.SemiBold), color = c.textPrimary)
                        Text("${k.documentTitle} · p.${k.page}", style = DocVaultTheme.type.meta, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row {
                            when (k.kind) {
                                "email" -> TextButton(onClick = { runCatching { uri.openUri("mailto:${k.value}") } }) { Text("Email", style = DocVaultTheme.type.label, color = c.brandPrimary) }
                                "phone" -> TextButton(onClick = { runCatching { uri.openUri("tel:${k.value.filter { ch -> ch.isDigit() || ch == '+' }}") } }) { Text("Call", style = DocVaultTheme.type.label, color = c.brandPrimary) }
                            }
                            TextButton(onClick = { onCopy(k.value) }) { Text("Copy", style = DocVaultTheme.type.label, color = c.brandPrimary) }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Draft email: the model writes it from the document's details; it's shown, editable, as an "AI draft",
 * and the user sends it (or not) from their own mail app. DocVault never sends anything.
 */
@Composable
fun DraftEmailSheet(documentId: String, purpose: String, onDismiss: () -> Unit) {
    val c = DocVaultTheme.colors
    val api = koinInject<IntelligenceApi>()
    val uri = LocalUriHandler.current
    val share = rememberShareText()
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf<DraftEmailDto?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var subject by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(documentId, purpose, attempt) {
        error = null
        try {
            val d = api.draftEmail(documentId, purpose)
            draft = d; subject = d.subject; body = d.body
        } catch (e: ApiException.Network) {
            error = "You're offline. Drafting needs a connection."
        } catch (e: ApiException) {
            error = "Couldn't write a draft right now. Try again in a moment."
        }
    }
    DvSheet(onDismiss) {
        Column(Modifier.padding(horizontal = DvSpace.pageInset).padding(bottom = DvSpace.s6).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(DvSpace.s2)) {
            Text(if (purpose == "notice") "Draft notice email" else if (purpose == "renewal") "Draft renewal email" else "Draft email", style = DocVaultTheme.type.title1, color = c.textPrimary, modifier = Modifier.semantics { heading() })
            val d = draft
            when {
                error != null -> {
                    Text(error!!, style = DocVaultTheme.type.bodySmall, color = c.textBody)
                    DvButton("Try again", { attempt++ }, variant = ButtonVariant.Secondary)
                }
                d == null -> Text("Writing a draft from this document's details… this can take a minute.", style = DocVaultTheme.type.bodySmall, color = c.textBody)
                else -> {
                    Text(
                        "AI draft · check every detail before sending. It is not legal advice.",
                        style = DocVaultTheme.type.meta, color = c.warningTint.content,
                        modifier = Modifier.background(c.warningTint.background, RoundedCornerShape(DvRadius.sm)).padding(horizontal = DvSpace.s2, vertical = 2.dp),
                    )
                    Text(d.to?.let { "To: $it" } ?: "To: add the recipient in your mail app", style = DocVaultTheme.type.bodySmall, color = c.textBody)
                    DvTextField(label = "Subject", value = subject, onValueChange = { subject = it.take(200) })
                    DvTextField(label = "Email", value = body, onValueChange = { body = it.take(4000) }, singleLine = false)
                    DvButton("Open in mail app", { runCatching { uri.openUri(mailtoUri(d.to, subject, body)) }.onFailure { share("$subject\n\n$body") } })
                    DvButton("Share…", { share("$subject\n\n$body") }, variant = ButtonVariant.Secondary)
                }
            }
        }
    }
}

/** Compare with previous: two versions side by side, changes first, each value with its passage. */
@Composable
fun CompareSheet(compare: CompareDto, onOpenPassage: (Passage) -> Unit, onOpenPrevious: (FactDto?) -> Unit, onDismiss: () -> Unit) {
    val c = DocVaultTheme.colors
    val prev = compare.previous ?: return
    var showSame by remember { mutableStateOf(false) }
    DvSheet(onDismiss) {
        Column(Modifier.padding(horizontal = DvSpace.pageInset).padding(bottom = DvSpace.s6).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(DvSpace.s2)) {
            Text("Compared with the previous version", style = DocVaultTheme.type.title1, color = c.textPrimary, modifier = Modifier.semantics { heading() })
            Text("Before: ${prev.title}\nNow: ${compare.document.title}", style = DocVaultTheme.type.meta, color = c.textSecondary)
            val changed = compare.rows.filter { it.changed }
            val same = compare.rows.filterNot { it.changed }
            if (changed.isEmpty()) Text("No differences found in the extracted details.", style = DocVaultTheme.type.bodySmall, color = c.textBody)
            (changed + if (showSame) same else emptyList()).forEach { r ->
                Column(
                    Modifier.fillMaxWidth().background(c.bgSurface, RoundedCornerShape(DvRadius.md))
                        .border(1.dp, if (r.changed) c.brandTintBorder else c.borderDefault, RoundedCornerShape(DvRadius.md)).padding(DvSpace.s3),
                ) {
                    Text(r.label, style = DocVaultTheme.type.meta, color = c.textSecondary)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            r.before?.let(::display) ?: "—",
                            style = DocVaultTheme.type.body, color = c.textSecondary, modifier = Modifier.weight(1f)
                                .clickable(enabled = r.before != null, role = Role.Button, onClickLabel = "Open the previous version") { onOpenPrevious(r.before) },
                        )
                        Text(" → ", style = DocVaultTheme.type.body, color = c.textSecondary)
                        Text(
                            r.after?.let(::display) ?: "—",
                            style = DocVaultTheme.type.body.copy(fontWeight = if (r.changed) FontWeight.SemiBold else FontWeight.Normal), color = c.textPrimary,
                            modifier = Modifier.weight(1f).clickable(enabled = r.after != null, role = Role.Button, onClickLabel = "Show on the page") {
                                r.after?.let { onOpenPassage(Passage(it.page, it.charStart, it.charEnd)) }
                            },
                        )
                    }
                    if (r.changed) Text(if (r.before == null) "New in this version" else if (r.after == null) "Not in this version" else "Changed", style = DocVaultTheme.type.label, color = c.brandPrimary)
                }
            }
            if (same.isNotEmpty()) TextButton(onClick = { showSame = !showSame }) {
                Text(if (showSame) "Hide unchanged" else "Show unchanged (${same.size})", style = DocVaultTheme.type.label, color = c.brandPrimary)
            }
            Text("Compared from details AI extracted · check the passages.", style = DocVaultTheme.type.meta, color = c.textSecondary)
        }
    }
}
