package app.docvault.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.docvault.data.remote.ServerStatus
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSize
import app.docvault.ui.theme.DvSpace
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** Stage 0 scaffolding: page title + design-system empty state. Real screens replace these per stage. */
@Composable
fun PlaceholderScreen(title: String, icon: ImageVector, message: String, footer: @Composable () -> Unit = {}) {
    val c = DocVaultTheme.colors
    Column(
        Modifier.fillMaxSize().background(c.bgCanvas).padding(horizontal = DvSpace.pageInset),
    ) {
        Text(
            title,
            style = DocVaultTheme.type.display,
            color = c.textPrimary,
            modifier = Modifier.padding(top = DvSpace.s6, bottom = DvSpace.s4).semantics { heading() },
        )
        // EmptyState (DS-3): icon in a tinted 56 tile, title-weight line, one sentence.
        Column(
            Modifier.fillMaxWidth().weight(1f),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(56.dp).background(c.brandTint, RoundedCornerShape(DvRadius.md)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = c.brandPrimary, modifier = Modifier.size(DvSize.iconNav))
            }
            Text(
                message,
                style = DocVaultTheme.type.body,
                color = c.textBody,
                modifier = Modifier.padding(top = DvSpace.s4),
            )
        }
        footer()
    }
}

/** Debug builds only: shows whether the app can reach the API's readiness endpoint. */
@Composable
fun DiagnosticsRow() {
    val config = koinInject<app.docvault.di.AppConfig>()
    if (!config.isDebug) return
    val vm = koinViewModel<DiagnosticsViewModel>()
    val state by vm.state.collectAsStateWithLifecycle()
    val c = DocVaultTheme.colors
    val (label, tint) = when (val s = state) {
        DiagnosticsViewModel.State.Checking -> "Checking server connection…" to c.infoTint
        is DiagnosticsViewModel.State.Done -> when (val st = s.status) {
            ServerStatus.Ready -> "Server connection: connected" to c.successTint
            is ServerStatus.Degraded -> "Server connection: ${st.failing.joinToString()} unavailable" to c.warningTint
            ServerStatus.Unreachable -> "Server connection: can't reach ${config.apiBaseUrl}" to c.errorTint
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(bottom = DvSpace.s4)
            .background(tint.background, RoundedCornerShape(DvRadius.md))
            .heightIn(min = DvSize.touchMin).padding(horizontal = DvSpace.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = DocVaultTheme.type.bodySmall, color = tint.content, modifier = Modifier.weight(1f))
        TextButton(onClick = vm::refresh) { Text("Check again", style = DocVaultTheme.type.label) }
    }
}

/** "Upload on mobile data" (SCR-p42), also reachable from Profile until the full Profile screen (Stage 8). */
@Composable
fun MobileDataRow() {
    val controller = koinInject<app.docvault.data.documents.LibraryController>()
    val on by controller.settings.uploadOnMobileData.collectAsStateWithLifecycle()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val c = DocVaultTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(bottom = DvSpace.s4)
            .background(c.bgSurface, RoundedCornerShape(DvRadius.md))
            .heightIn(min = DvSize.touchMin)
            .toggleable(value = on, role = androidx.compose.ui.semantics.Role.Switch) { scope.launch { controller.settings.setUploadOnMobileData(it) } }
            .padding(horizontal = DvSpace.s3, vertical = DvSpace.s2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Upload on mobile data", style = DocVaultTheme.type.body, color = c.textPrimary)
            Text(if (on) "On · uploads use Wi-Fi or mobile data" else "Off · uploads wait for Wi-Fi", style = DocVaultTheme.type.meta, color = c.textSecondary)
        }
        androidx.compose.material3.Switch(
            checked = on,
            onCheckedChange = null, // the row toggles (one TalkBack stop with its label)
            colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = c.brandPrimary, uncheckedThumbColor = c.textSecondary, uncheckedTrackColor = c.bgSubtle, uncheckedBorderColor = c.textSecondary),
        )
    }
}

/**
 * Profile footer (SCR-p38 "Sign out"): best-effort server logout, then a full local wipe (OFF-8). When
 * uploads or offline edits haven't reached the server, it asks first: those would be lost.
 */
@Composable
fun SignOutRow() {
    val auth = koinInject<app.docvault.data.auth.AuthRepository>()
    val controller = koinInject<app.docvault.data.documents.LibraryController>()
    val state by auth.state.collectAsStateWithLifecycle()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var confirm by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Pair<Int, Int>?>(null) }
    val email = (state as? app.docvault.data.auth.AuthState.SignedIn)?.email ?: return
    Text(
        "Signed in as $email",
        style = DocVaultTheme.type.meta,
        color = DocVaultTheme.colors.textSecondary,
        modifier = Modifier.padding(bottom = DvSpace.s2),
    )
    app.docvault.ui.components.DvButton(
        label = "Sign out",
        onClick = {
            scope.launch {
                val pending = controller.pendingWork()
                if (pending.first + pending.second > 0) confirm = pending else auth.signOut()
            }
        },
        variant = app.docvault.ui.components.ButtonVariant.Secondary,
        modifier = Modifier.padding(bottom = DvSpace.s4),
    )
    confirm?.let { (uploads, edits) ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(SignOutCopy.title(uploads, edits)) },
            text = { Text(SignOutCopy.BODY) },
            confirmButton = {
                TextButton(onClick = { confirm = null; scope.launch { auth.signOut() } }) {
                    Text("Sign out", color = DocVaultTheme.colors.statusError)
                }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

object SignOutCopy {
    fun title(uploads: Int, edits: Int): String {
        val parts = listOfNotNull(
            uploads.takeIf { it > 0 }?.let { if (it == 1) "1 waiting upload" else "$it waiting uploads" },
            edits.takeIf { it > 0 }?.let { if (it == 1) "1 unsent edit" else "$it unsent edits" },
        )
        return "Sign out and discard ${parts.joinToString(" and ")}?"
    }
    const val BODY = "They haven't reached your library yet, so signing out removes them from this phone. Everything already in your library stays in your account."
}
