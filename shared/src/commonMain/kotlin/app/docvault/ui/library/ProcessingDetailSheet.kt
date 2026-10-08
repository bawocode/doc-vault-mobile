package app.docvault.ui.library

import app.docvault.ui.components.DvSheet
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.docvault.data.documents.DocumentDetailDto
import app.docvault.ui.components.DvButton
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvSpace

/** Processing detail (SCR-p44): tap a processing card to see each stage and what it's doing. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProcessingDetailSheet(card: CardModel.Processing, load: suspend (String) -> DocumentDetailDto?, onDismiss: () -> Unit, onOpen: (() -> Unit)? = null) {
    val c = DocVaultTheme.colors
    val detail by produceState<DocumentDetailDto?>(null, card) { value = load(card.id) }
    DvSheet(onDismiss) {
        Column(Modifier.padding(horizontal = DvSpace.pageInset).padding(bottom = DvSpace.s6)) {
            Text(card.title, style = DocVaultTheme.type.section, color = c.textPrimary, modifier = Modifier.semantics { heading() })
            Text(card.meta, style = DocVaultTheme.type.meta, color = c.textSecondary, modifier = Modifier.padding(top = DvSpace.s1))
            val read = detail?.processing?.lastOrNull { it.stage == "read" }
            val scanned = detail?.ocr == true
            StageRow(1, "Uploaded", "Encrypted and stored", done = true, active = false)
            StageRow(
                2, "Reading the text",
                when {
                    scanned -> "This page looks scanned, so we're reading it as an image. Text may contain small errors."
                    read?.status == "queued" -> "Waiting for a reader — usually a few seconds"
                    else -> "Finding pages, headings and passages"
                },
                done = card.step.ordinal > Step.Read.ordinal, active = card.step == Step.Read,
            )
            StageRow(3, "Writing the summary and key points", "Usually under 30 s for one page", done = false, active = card.step == Step.Summarise)
            StageRow(4, "Ready", "Category and tags suggested for you to confirm", done = false, active = false)
            // Readable while it's being read: the copy kept from the upload (or the server's original).
            onOpen?.let { DvButton("Open document", it, modifier = Modifier.padding(top = DvSpace.s4)) }
            DvButton("Done", onDismiss, variant = app.docvault.ui.components.ButtonVariant.Secondary, modifier = Modifier.padding(top = DvSpace.s2))
        }
    }
}

@Composable
private fun StageRow(n: Int, title: String, body: String, done: Boolean, active: Boolean) {
    val c = DocVaultTheme.colors
    Row(Modifier.padding(top = DvSpace.s4), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(24.dp).background(if (done || active) c.brandPrimary else c.bgSubtle, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (done) {
                Icon(DvIcons.Check, contentDescription = "Done", tint = c.textOnBrand, modifier = Modifier.size(14.dp))
            } else {
                Text("$n", style = DocVaultTheme.type.label, color = if (active) c.textOnBrand else c.textSecondary)
            }
        }
        Column(Modifier.padding(start = DvSpace.s3)) {
            Text(
                if (active) "$title…" else title,
                style = DocVaultTheme.type.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (active) c.brandPrimary else c.textPrimary,
            )
            Text(body, style = DocVaultTheme.type.meta, color = c.textSecondary)
        }
    }
}
