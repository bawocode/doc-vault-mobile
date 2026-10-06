package app.docvault.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/**
 * Limits how far the user's font size scales [content] (Stage 11 accessibility audit). Only for text in
 * fixed-size chrome that has a full-size equivalent elsewhere: file-type badges on thumbnails (the meta
 * line repeats the type) and bottom-bar labels (TalkBack reads them; icons identify the tab).
 */
@Composable
fun FontScaleCap(max: Float, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    if (d.fontScale <= max) content()
    else CompositionLocalProvider(LocalDensity provides Density(d.density, max), content = content)
}
