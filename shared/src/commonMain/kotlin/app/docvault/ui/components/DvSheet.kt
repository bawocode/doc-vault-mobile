package app.docvault.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.docvault.ui.adaptive.rememberAdaptiveInfo
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSpace

/**
 * A modal sheet that fits the window (Material 3 adaptive): a bottom sheet on phones, a centred
 * dialog on tablets, unfolded foldables and landscape (a bottom sheet stretched across a wide screen
 * is hard to reach and to read).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DvSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = DocVaultTheme.colors
    val info = rememberAdaptiveInfo()
    if (info.compact) {
        ModalBottomSheet(onDismissRequest = onDismiss, containerColor = c.bgSurface, content = content)
    } else {
        Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(
                color = c.bgSurface,
                shape = RoundedCornerShape(DvRadius.sheet),
                modifier = Modifier.padding(DvSpace.s6).widthIn(max = 560.dp).fillMaxWidth().heightIn(max = (info.heightDp * 0.9f).dp),
            ) {
                Column(Modifier.padding(top = DvSpace.s5), content = content)
            }
        }
    }
}
