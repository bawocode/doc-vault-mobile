package app.docvault.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSize
import app.docvault.ui.theme.DvSpace

/**
 * TextField (DS-3, HO-3): label above and always visible (never placeholder-only), 48 tall, radius 12,
 * 2 px brand border when focused, error border + message with icon that screen readers announce.
 * `onBlur` drives "validate on blur, not on every keystroke" (SCR-p8 annotation).
 */
@Composable
fun DvTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    helper: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    focusRequester: FocusRequester = remember { FocusRequester() },
    onBlur: () -> Unit = {},
    enabled: Boolean = true,
    /** Autofill hint: email for sign-in, one-time code for the emailed code (AUTH-1). */
    autofill: ContentType? = null,
    /** False for longer text (an email body): wraps and grows. */
    singleLine: Boolean = true,
) {
    val c = DocVaultTheme.colors
    var focused by remember { mutableStateOf(false) }
    val borderColor = when {
        error != null -> c.statusError
        focused -> c.borderFocus
        else -> c.borderDefault
    }
    Column(modifier.fillMaxWidth()) {
        // The visible label is presentation only: the field itself carries the accessible name, so
        // screen readers announce "Email, edit box" once instead of reading the label separately.
        Text(
            label,
            style = DocVaultTheme.type.bodySmall,
            color = c.textPrimary,
            modifier = Modifier.padding(bottom = DvSpace.s2).clearAndSetSemantics {},
        )
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            minLines = if (singleLine) 1 else 6,
            textStyle = DocVaultTheme.type.body.copy(color = c.textPrimary),
            cursorBrush = SolidColor(c.brandPrimary),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .onFocusChanged { state ->
                    if (focused && !state.isFocused) onBlur()
                    focused = state.isFocused
                }
                .semantics {
                    contentDescription = label
                    if (error != null) error(error)
                    if (autofill != null) contentType = autofill
                },
            decorationBox = { inner ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = DvSize.control)
                        .background(c.bgSurface, RoundedCornerShape(DvRadius.md))
                        .border(if (focused || error != null) 2.dp else 1.dp, borderColor, RoundedCornerShape(DvRadius.md))
                        .padding(horizontal = DvSpace.s4, vertical = if (singleLine) 0.dp else DvSpace.s3),
                    verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
                ) { inner() }
            },
        )
        when {
            error != null -> Row(
                Modifier.padding(top = DvSpace.s2).semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(DvIcons.Alert, contentDescription = null, tint = c.statusError, modifier = Modifier.size(16.dp))
                Text(error, style = DocVaultTheme.type.meta, color = c.statusError, modifier = Modifier.padding(start = DvSpace.s1))
            }
            helper != null -> Text(helper, style = DocVaultTheme.type.meta, color = c.textSecondary, modifier = Modifier.padding(top = DvSpace.s2))
        }
    }
}
