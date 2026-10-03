package app.docvault.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSize

enum class ButtonVariant { Primary, Secondary, Tertiary, Destructive }

/**
 * Button (DS-3, HO-3): primary · secondary · tertiary · destructive; 48 (default) or 40.
 * Loading swaps in a spinner but keeps the label and width and disables the button; disabled is 40 %
 * opacity of the fill with the label unchanged.
 */
@Composable
fun DvButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ButtonVariant = ButtonVariant.Primary,
    height: Dp = DvSize.control,
    loading: Boolean = false,
    enabled: Boolean = true,
    fullWidth: Boolean = true,
) {
    val c = DocVaultTheme.colors
    val shape = RoundedCornerShape(DvRadius.md)
    val base = modifier.heightIn(min = height).let { if (fullWidth) it.fillMaxWidth() else it }
        .semantics { if (loading) stateDescription = "Loading" }
    val active = enabled && !loading
    val content: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp).padding(end = 0.dp),
                    strokeWidth = 2.dp,
                    color = if (variant == ButtonVariant.Primary || variant == ButtonVariant.Destructive) c.textOnBrand else c.brandPrimary,
                )
                Text("  ")
            }
            Text(label, style = DocVaultTheme.type.section)
        }
    }
    when (variant) {
        ButtonVariant.Primary, ButtonVariant.Destructive -> {
            val fill = if (variant == ButtonVariant.Primary) c.brandPrimary else c.statusError
            Button(
                onClick = onClick,
                enabled = active,
                modifier = base,
                shape = shape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = fill,
                    contentColor = c.textOnBrand,
                    // Loading keeps full colour (it's busy, not unavailable); disabled is 40 % fill.
                    disabledContainerColor = if (loading) fill else fill.copy(alpha = 0.4f),
                    disabledContentColor = c.textOnBrand,
                ),
            ) { content() }
        }
        ButtonVariant.Secondary -> OutlinedButton(
            onClick = onClick,
            enabled = active,
            modifier = base,
            shape = shape,
            border = BorderStroke(1.dp, c.borderDefault),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = c.bgSurface,
                contentColor = c.textPrimary,
                disabledContainerColor = c.bgSurface,
                disabledContentColor = c.textPrimary.copy(alpha = if (loading) 1f else 0.4f),
            ),
        ) { content() }
        ButtonVariant.Tertiary -> TextButton(
            onClick = onClick,
            enabled = active,
            modifier = base,
            shape = shape,
            colors = ButtonDefaults.textButtonColors(
                containerColor = Color.Transparent,
                contentColor = c.brandPrimary,
                disabledContentColor = c.brandPrimary.copy(alpha = 0.4f),
            ),
        ) { content() }
    }
}
