package app.docvault.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.docvault.ui.components.ButtonVariant
import app.docvault.ui.components.DvButton
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.components.FontScaleCap
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSize
import app.docvault.ui.theme.DvSpace
import app.docvault.ui.theme.tabular

/** Loads a card's thumbnail; null in previews/tests, which then show the file-type tile. */
val LocalThumbnailLoader = compositionLocalOf<(suspend (CardModel) -> ImageBitmap?)?> { null }

/** Card actions. Each is optional so read-only renderings (tests, previews) can omit them. */
data class CardActions(
    val onOpen: (CardModel) -> Unit = {},
    val onDelete: (CardModel) -> Unit = {},
    val onPause: (String) -> Unit = {},
    val onResume: (String) -> Unit = {},
    val onRetry: (String) -> Unit = {},
    val onKeepFile: (String) -> Unit = {},
    val onReview: (CardModel) -> Unit = {},
    val onMove: (CardModel) -> Unit = {},
    /** Add to / remove from Favourites (card menu). */
    val onFavourite: ((CardModel, Boolean) -> Unit)? = null,
    /** Dropped on a category tile while dragging (CAT-4). */
    val onDropOnCategory: (CardModel, String) -> Unit = { _, _ -> },
    /** "Share link…" (PRIV-5); null hides it (screens without the share dialog). */
    val onShare: ((CardModel) -> Unit)? = null,
)

/**
 * DocumentCard (DS-4). Anatomy top to bottom: thumbnail (44 × 56, file-type label) · title (2 lines)
 * + category badge · metadata · state area (stepper, failure, scanned note, summary). Tap opens;
 * the ⋯ menu lives on long-press. Read by screen readers as one sentence.
 */
@Composable
fun DocumentCard(
    card: CardModel,
    actions: CardActions = CardActions(),
    selecting: Boolean = false,
    selected: Boolean = false,
    onToggle: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    /** Drag onto a category tile (Library only); null where there are no drop targets. */
    drag: CardDragState? = null,
) {
    val c = DocVaultTheme.colors
    var menu by remember { mutableStateOf(false) }
    var rootPos by remember { mutableStateOf(Offset.Zero) }
    val draggable = drag != null && !selecting && (card is CardModel.Ready || card is CardModel.Processing)
    val draggingMe = drag?.card?.id == card.id
    // Long-press opens the menu; moving the finger after the press turns it into a drag instead.
    if (draggingMe && drag?.moving == true) LaunchedEffect(Unit) { menu = false }
    val haptics = LocalHapticFeedback.current
    Box(modifier.graphicsLayer { alpha = if (draggingMe && drag?.moving == true) 0.4f else 1f }) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(DvRadius.lg))
                .background(c.bgSurface)
                .border(BorderStroke(if (selected) 2.dp else 1.dp, if (selected) c.borderFocus else c.borderDefault), RoundedCornerShape(DvRadius.lg))
                .combinedClickable(
                    onClick = { if (selecting) onToggle(card.id) else actions.onOpen(card) },
                    onLongClick = { if (!selecting) menu = true },
                    onClickLabel = if (selecting) "Select" else "Open",
                    onLongClickLabel = "More actions",
                )
                // One TalkBack stop per card (Stage 11 audit): the whole sentence here; buttons inside
                // (Review, Retry, Pause) stay separate stops.
                .semantics {
                    contentDescription = card.spokenSummary()
                    if (selecting) {
                        this.selected = selected
                        stateDescription = if (selected) "Selected" else "Not selected"
                    }
                }
                .onGloballyPositioned { rootPos = it.positionInRoot() }
                .then(
                    if (!draggable) Modifier
                    else Modifier.pointerInput(card.id) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { at -> haptics.performHapticFeedback(HapticFeedbackType.LongPress); drag!!.start(card, rootPos + at) },
                            onDrag = { change, by -> change.consume(); drag!!.move(by) },
                            onDragEnd = { drag!!.drop()?.let { (dropped, categoryId) -> actions.onDropOnCategory(dropped, categoryId) } },
                            onDragCancel = { drag!!.cancel() },
                        )
                    },
                )
                .padding(DvSpace.s4),
        ) {
            // The visible header is drawn only; TalkBack hears card.spokenSummary() once, on the card.
            Row(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
                DocumentThumbnail(card)
                Column(Modifier.weight(1f).padding(start = DvSpace.s3)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            card.title,
                            style = DocVaultTheme.type.cardTitle,
                            color = c.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if ((card as? CardModel.Ready)?.favourite == true) {
                            Icon(DvIcons.StarFilled, contentDescription = null, tint = c.statusWarning, modifier = Modifier.padding(end = DvSpace.s1).size(18.dp))
                        }
                        (card as? CardModel.Ready)?.category?.let { CategoryBadge(it) }
                        if (selecting) SelectionMark(selected)
                    }
                    metaOf(card)?.let {
                        Text(
                            it,
                            style = DocVaultTheme.type.meta.tabular(),
                            color = c.textSecondary,
                            modifier = Modifier.padding(top = DvSpace.s1),
                        )
                    }
                }
            }
            StateArea(card, actions, enabled = !selecting)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            val fav = (card as? CardModel.Ready)?.favourite
            if (fav != null && actions.onFavourite != null) {
                DropdownMenuItem(
                    text = { Text(if (fav) "Remove from favourites" else "Add to favourites") },
                    leadingIcon = { Icon(if (fav) DvIcons.StarFilled else DvIcons.Star, contentDescription = null) },
                    onClick = { menu = false; actions.onFavourite.invoke(card, !fav) },
                )
            }
            if (card is CardModel.Ready || card is CardModel.Processing || card is CardModel.Failed) {
                DropdownMenuItem(
                    text = { Text("Move to category…") },
                    leadingIcon = { Icon(DvIcons.Folder, contentDescription = null) },
                    onClick = {
                        menu = false
                        actions.onMove(card)
                    },
                )
            }
            if (card is CardModel.Ready && actions.onShare != null) {
                DropdownMenuItem(
                    text = { Text("Share link…") },
                    leadingIcon = { Icon(DvIcons.Share, contentDescription = null) },
                    onClick = {
                        menu = false
                        actions.onShare(card)
                    },
                )
            }
            DropdownMenuItem(
                text = { Text("Delete…", color = c.statusError) },
                leadingIcon = { Icon(DvIcons.Trash, contentDescription = null, tint = c.statusError) },
                onClick = {
                    menu = false
                    actions.onDelete(card)
                },
            )
        }
    }
}

private fun metaOf(card: CardModel): String? = when (card) {
    is CardModel.Uploading -> card.meta
    is CardModel.Processing -> card.meta
    is CardModel.Ready -> card.meta
    is CardModel.Failed -> null
}

@Composable
private fun StateArea(card: CardModel, actions: CardActions, enabled: Boolean) {
    val c = DocVaultTheme.colors
    when (card) {
        is CardModel.Uploading -> {
            if (card.failure != null) {
                FailureBox(card.failure, card.id, actions, enabled)
                return
            }
            LinearProgressIndicator(
                progress = { card.fraction },
                modifier = Modifier.fillMaxWidth().padding(top = DvSpace.s3).height(4.dp).clip(CircleShape),
                color = c.brandPrimary,
                trackColor = c.bgSubtle,
                drawStopIndicator = {},
            )
            StageStepper(Step.Upload, uploading = true)
            if (card.waitingForNetwork) InfoLine(LibraryCopy.WAITING_NETWORK)
            if (enabled) {
                Row(Modifier.padding(top = DvSpace.s2)) {
                    DvButton(
                        label = if (card.paused) LibraryCopy.RESUME else LibraryCopy.PAUSE,
                        onClick = { if (card.paused) actions.onResume(card.id) else actions.onPause(card.id) },
                        variant = ButtonVariant.Tertiary,
                        height = DvSize.controlSmall,
                        fullWidth = false,
                    )
                }
            }
        }
        is CardModel.Processing -> {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().padding(top = DvSpace.s3).height(4.dp).clip(CircleShape),
                color = c.brandPrimary,
                trackColor = c.bgSubtle,
            )
            StageStepper(card.step, uploading = false)
        }
        is CardModel.Failed -> FailureBox(card.failure, card.id, actions, enabled)
        is CardModel.Ready -> {
            Column(Modifier.clearAndSetSemantics {}) { // all in card.spokenSummary()
                card.nextEvent?.let {
                    Text(
                        it,
                        style = DocVaultTheme.type.meta.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                        color = c.brandPrimary,
                        modifier = Modifier.padding(top = DvSpace.s2)
                            .background(c.brandTint, RoundedCornerShape(DvRadius.sm))
                            .padding(horizontal = DvSpace.s2, vertical = 2.dp),
                    )
                }
                if (card.scanned) {
                    Text(
                        LibraryCopy.SCANNED,
                        style = DocVaultTheme.type.meta,
                        color = c.warningTint.content,
                        modifier = Modifier.padding(top = DvSpace.s2)
                            .background(c.warningTint.background, RoundedCornerShape(DvRadius.sm))
                            .padding(horizontal = DvSpace.s2, vertical = 2.dp),
                    )
                }
                if (card.fileOnly) {
                    Text(
                        "Kept as a file — not searchable",
                        style = DocVaultTheme.type.meta,
                        color = c.textSecondary,
                        modifier = Modifier.padding(top = DvSpace.s2),
                    )
                }
                card.summary?.let {
                    Text(
                        it,
                        style = DocVaultTheme.type.bodySmall,
                        color = c.textBody,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = DvSpace.s2),
                    )
                }
                if (card.keyPoints.isNotEmpty()) {
                    Column(Modifier.padding(top = DvSpace.s2), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        card.keyPoints.forEach { point ->
                            Row {
                                Text("•", style = DocVaultTheme.type.bodySmall, color = c.textSecondary, modifier = Modifier.padding(end = DvSpace.s2))
                                Text(point, style = DocVaultTheme.type.bodySmall, color = c.textBody, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                if (card.tags.isNotEmpty()) {
                    Row(Modifier.padding(top = DvSpace.s2), horizontalArrangement = Arrangement.spacedBy(DvSpace.s1)) {
                        card.tags.take(4).forEach { tag ->
                            Text(
                                tag,
                                style = DocVaultTheme.type.label,
                                color = c.textBody,
                                maxLines = 1,
                                modifier = Modifier.background(c.bgSubtle, RoundedCornerShape(DvRadius.pill)).padding(horizontal = DvSpace.s2, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
            if (card.reviewPending && enabled) {
                Row(
                    Modifier.fillMaxWidth().padding(top = DvSpace.s3)
                        .background(c.brandTint, RoundedCornerShape(DvRadius.md))
                        .padding(start = DvSpace.s3, top = DvSpace.s1, bottom = DvSpace.s1),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        card.suggestedCategory?.let { "File this under $it?" } ?: "Review suggested tags",
                        style = DocVaultTheme.type.bodySmall,
                        color = c.brandPressed,
                        modifier = Modifier.weight(1f).clearAndSetSemantics {}, // said in the card summary
                    )
                    DvButton("Review", { actions.onReview(card) }, variant = ButtonVariant.Tertiary, height = DvSize.controlSmall, fullWidth = false)
                }
            }
        }
    }
}

@Composable
private fun FailureBox(failure: LibraryCopy.Failure, id: String, actions: CardActions, enabled: Boolean) {
    val c = DocVaultTheme.colors
    Column(
        Modifier.fillMaxWidth().padding(top = DvSpace.s3)
            .background(c.errorTint.background, RoundedCornerShape(DvRadius.md))
            .padding(DvSpace.s3),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(DvIcons.Alert, contentDescription = null, tint = c.errorTint.content, modifier = Modifier.size(18.dp))
            Text(
                failure.headline,
                style = DocVaultTheme.type.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = c.errorTint.content,
                modifier = Modifier.padding(start = DvSpace.s2),
            )
        }
        Text(failure.body, style = DocVaultTheme.type.bodySmall, color = c.errorTint.content, modifier = Modifier.padding(top = DvSpace.s1))
        if (enabled && (failure.canRetry || failure.canKeepFile)) {
            Row(Modifier.padding(top = DvSpace.s2), horizontalArrangement = Arrangement.spacedBy(DvSpace.s2)) {
                if (failure.canRetry) {
                    DvButton(LibraryCopy.RETRY_READING, { actions.onRetry(id) }, variant = ButtonVariant.Secondary, height = DvSize.controlSmall, fullWidth = false)
                }
                if (failure.canKeepFile) {
                    DvButton(LibraryCopy.KEEP_FILE_ONLY, { actions.onKeepFile(id) }, variant = ButtonVariant.Tertiary, height = DvSize.controlSmall, fullWidth = false)
                }
            }
        }
    }
}

/** Four named stages; the active one is brand-coloured and ends with an ellipsis (DS-3). */
@Composable
fun StageStepper(current: Step, uploading: Boolean) {
    val c = DocVaultTheme.colors
    val labels = listOf(
        if (uploading) "Uploading" else "Uploaded",
        if (current.ordinal > Step.Read.ordinal) "Read" else "Reading",
        "Summarising",
        "Ready",
    )
    Row(Modifier.fillMaxWidth().padding(top = DvSpace.s2), horizontalArrangement = Arrangement.spacedBy(DvSpace.s3)) {
        Step.entries.forEachIndexed { i, step ->
            val active = step == current
            val done = step.ordinal < current.ordinal
            Text(
                if (active) labels[i] + "…" else labels[i],
                style = DocVaultTheme.type.label.copy(fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal),
                color = when {
                    active -> c.brandPrimary
                    done -> c.textBody
                    else -> c.textSecondary
                },
            )
        }
    }
}

@Composable
private fun InfoLine(text: String) {
    val c = DocVaultTheme.colors
    Row(Modifier.padding(top = DvSpace.s2), verticalAlignment = Alignment.CenterVertically) {
        Icon(DvIcons.Info, contentDescription = null, tint = c.statusInfo, modifier = Modifier.size(16.dp))
        Text(text, style = DocVaultTheme.type.meta, color = c.infoTint.content, modifier = Modifier.padding(start = DvSpace.s1))
    }
}

@Composable
private fun CategoryBadge(name: String) {
    val c = DocVaultTheme.colors
    Text(
        name,
        style = DocVaultTheme.type.label,
        color = c.brandPressed,
        modifier = Modifier.padding(start = DvSpace.s2)
            .background(c.brandTint, RoundedCornerShape(DvRadius.pill))
            .padding(horizontal = DvSpace.s2, vertical = 2.dp),
    )
}

@Composable
private fun SelectionMark(selected: Boolean) {
    val c = DocVaultTheme.colors
    Box(
        Modifier.padding(start = DvSpace.s2).size(24.dp)
            .background(if (selected) c.brandPrimary else c.bgSurface, CircleShape)
            .border(2.dp, if (selected) c.brandPrimary else c.borderDefault, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(DvIcons.Check, contentDescription = null, tint = c.textOnBrand, modifier = Modifier.size(16.dp))
    }
}

/** Page-1 thumbnail (44 × 56) with the file-type label; a labelled tile until an image exists. */
@Composable
fun DocumentThumbnail(card: CardModel) {
    val c = DocVaultTheme.colors
    val loader = LocalThumbnailLoader.current
    val image by produceState<ImageBitmap?>(null, card.id, card.thumbnailVersion, card.hasLocalThumb) {
        value = loader?.invoke(card)
    }
    Box(
        Modifier.width(DvSize.thumbWidth).height(DvSize.thumbHeight)
            .clip(RoundedCornerShape(DvRadius.sm))
            .background(c.bgSubtle)
            .border(1.dp, c.borderDefault, RoundedCornerShape(DvRadius.sm))
            .clearAndSetSemantics {},
        contentAlignment = Alignment.BottomStart,
    ) {
        image?.let {
            Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        }
        FontScaleCap(1.3f) { // fixed-size thumbnail; the meta line repeats the type at full size
            Text(
                LibraryCopy.fileLabel(card.fileType),
                style = DocVaultTheme.type.label.copy(fontWeight = FontWeight.Bold),
                color = c.textOnBrand,
                maxLines = 1,
                modifier = Modifier.padding(3.dp)
                    .background(if (card.fileType == "docx") c.statusInfo else c.statusError, RoundedCornerShape(3.dp))
                    .padding(horizontal = 3.dp),
            )
        }
    }
}

@Composable
fun ProvideThumbnails(loader: suspend (CardModel) -> ImageBitmap?, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalThumbnailLoader provides loader, content = content)
}
