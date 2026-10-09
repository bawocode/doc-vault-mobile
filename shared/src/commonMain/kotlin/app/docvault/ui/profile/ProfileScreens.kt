package app.docvault.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.docvault.data.auth.ClosedAccount
import app.docvault.data.privacy.PrivacyApi
import app.docvault.data.remote.ApiException
import app.docvault.platform.AuthOutcome
import app.docvault.platform.formatShortDate
import app.docvault.platform.rememberDeviceAuth
import app.docvault.platform.rememberShareText
import app.docvault.ui.components.ButtonVariant
import app.docvault.ui.components.DvButton
import app.docvault.ui.components.DvTextField
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.screens.DiagnosticsRow
import app.docvault.ui.screens.MobileDataRow
import app.docvault.ui.screens.SignOutRow
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSize
import app.docvault.ui.theme.DvSpace
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

// ---- Shared pieces ----------------------------------------------------------------------------

@Composable
private fun Page(onBack: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
    val c = DocVaultTheme.colors
    Column(Modifier.fillMaxSize().background(c.bgCanvas)) {
        if (onBack != null) {
            Row(Modifier.fillMaxWidth().padding(start = DvSpace.s1, top = DvSpace.s2)) {
                IconButton(onClick = onBack) { Icon(DvIcons.Back, contentDescription = "Back", tint = c.textPrimary) }
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(start = DvSpace.pageInset, end = DvSpace.pageInset, top = if (onBack == null) DvSpace.s6 else 0.dp, bottom = DvSpace.s6),
            content = content,
        )
    }
}

@Composable
private fun Title(text: String, sub: String? = null) {
    val c = DocVaultTheme.colors
    Text(text, style = DocVaultTheme.type.display, color = c.textPrimary, modifier = Modifier.semantics { heading() })
    sub?.let { Text(it, style = DocVaultTheme.type.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = DvSpace.s1)) }
    Spacer(Modifier.height(DvSpace.s5))
}

@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) {
    val c = DocVaultTheme.colors
    Column(
        Modifier.fillMaxWidth().padding(bottom = DvSpace.s4)
            .background(c.bgSurface, RoundedCornerShape(DvRadius.lg))
            .border(1.dp, c.borderDefault, RoundedCornerShape(DvRadius.lg)),
        content = content,
    )
}

/** One settings row: title, one line of detail, a chevron when it opens something. */
@Composable
private fun SettingRow(
    title: String,
    detail: String?,
    onClick: (() -> Unit)? = null,
    titleColor: androidx.compose.ui.graphics.Color = DocVaultTheme.colors.textPrimary,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = DocVaultTheme.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = DvSize.touchMin)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = DvSpace.s4, vertical = DvSpace.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = DocVaultTheme.type.body, color = titleColor)
            detail?.let { Text(it, style = DocVaultTheme.type.meta, color = c.textSecondary, modifier = Modifier.padding(top = 2.dp)) }
        }
        when {
            trailing != null -> trailing()
            onClick != null -> Icon(DvIcons.Chevron, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(DvSize.icon))
        }
    }
}

/**
 * A setting with an on/off switch. The whole row is one toggleable control (Role.Switch), so TalkBack
 * reads the title, detail and state together and the row is the touch target; the Switch is visual only.
 */
@Composable
private fun SwitchSettingRow(title: String, detail: String?, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    val c = DocVaultTheme.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = DvSize.touchMin)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = DvSpace.s4, vertical = DvSpace.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = DocVaultTheme.type.body, color = if (enabled) c.textPrimary else c.textSecondary)
            detail?.let { Text(it, style = DocVaultTheme.type.meta, color = c.textSecondary, modifier = Modifier.padding(top = 2.dp)) }
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled, colors = brandSwitchColors(), modifier = Modifier.padding(start = DvSpace.s3))
    }
}

@Composable
private fun brandSwitchColors() = DocVaultTheme.colors.let { c ->
    SwitchDefaults.colors(checkedTrackColor = c.brandPrimary, uncheckedThumbColor = c.textSecondary, uncheckedTrackColor = c.bgSubtle, uncheckedBorderColor = c.textSecondary)
}

@Composable
private fun ErrorLine(text: String?) {
    text ?: return
    Text(text, style = DocVaultTheme.type.bodySmall, color = DocVaultTheme.colors.statusError, modifier = Modifier.padding(vertical = DvSpace.s2))
}

private fun shortDate(iso: String) = runCatching { formatShortDate(iso) }.getOrDefault(iso.take(10))

// ---- Profile (SCR-p38) ------------------------------------------------------------------------

@Composable
fun ProfileScreen(vm: ProfileViewModel, onPrivacy: () -> Unit, onNotifications: () -> Unit = {}, onSignInMethods: () -> Unit = {}, onFolders: () -> Unit = {}, onReminders: () -> Unit = {}) {
    val state by vm.state.collectAsStateWithLifecycle()
    val deviceAuth = rememberDeviceAuth()
    val scope = rememberCoroutineScope()
    // Reloads the account when the plan changes (a purchase on this or another phone).
    val plan by org.koin.compose.koinInject<app.docvault.data.billing.Premium>().plan.collectAsState(null)
    LaunchedEffect(plan) { vm.refresh() }
    ProfileContent(
        state,
        lockAvailable = deviceAuth.available,
        lockLabel = if (deviceAuth.label == "Face ID") "Face ID" else "screen lock",
        onPrivacy = onPrivacy,
        onLock = { on ->
            if (!on) vm.setLock(false)
            else scope.launch {
                // Turning it on proves the check works, so nobody locks themselves out.
                if (deviceAuth.authenticate("Turn on app lock", "Confirm it's you") == AuthOutcome.Success) vm.setLock(true)
            }
        },
        onClearOffline = vm::clearOffline,
        onNotifications = onNotifications,
        onSignInMethods = onSignInMethods,
        onFolders = onFolders,
        onReminders = onReminders,
    ) {
        PremiumSection()
        MobileDataRow()
        AdsAndCrashRows()
        DiagnosticsRow()
        SignOutRow()
    }
}

@Composable
fun ProfileContent(
    state: ProfileState,
    lockAvailable: Boolean,
    lockLabel: String,
    onPrivacy: () -> Unit,
    onLock: (Boolean) -> Unit,
    onClearOffline: () -> Unit,
    onNotifications: () -> Unit = {},
    onSignInMethods: () -> Unit = {},
    onFolders: () -> Unit = {},
    onReminders: () -> Unit = {},
    footer: @Composable () -> Unit = {},
) {
    val c = DocVaultTheme.colors
    var confirmClear by remember { mutableStateOf(false) }
    Page(onBack = null) {
        Title("Profile")
        val me = state.me
        if (me == null) {
            Text(if (state.refreshFailed) "Can't load your account while offline." else "Loading your account…", style = DocVaultTheme.type.body, color = c.textSecondary)
            Spacer(Modifier.height(DvSpace.s4))
        } else {
            Row(Modifier.padding(bottom = DvSpace.s5), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(56.dp).background(c.brandTint, CircleShape), contentAlignment = Alignment.Center) {
                    Text(PrivacyCopy.initials(me), style = DocVaultTheme.type.section, color = c.brandPrimary)
                }
                Column(Modifier.padding(start = DvSpace.s3)) {
                    me.displayName?.takeIf { it.isNotBlank() }?.let { Text(it, style = DocVaultTheme.type.section, color = c.textPrimary) }
                    Text(me.email, style = DocVaultTheme.type.body, color = c.textPrimary)
                    Text("Signed in with ${PrivacyCopy.signedInWith(me.signInMethods)}", style = DocVaultTheme.type.meta, color = c.textSecondary)
                }
            }
            Group {
                SettingRow("Storage", "${PrivacyCopy.storage(me)}\n${PrivacyCopy.counts(me)}")
                SettingRow("Plan", if (me.plan == "free") "Free" else me.plan.replaceFirstChar { it.uppercase() })
                SettingRow("Sign-in methods", PrivacyCopy.signedInWith(me.signInMethods), onClick = onSignInMethods)
            }
        }
        Group {
            SettingRow("Privacy and your data", "How files are stored, export, delete", onClick = onPrivacy)
            SwitchSettingRow(
                "Lock with $lockLabel",
                if (lockAvailable) "Ask every time the app opens" else "Set up a screen lock on this phone first",
                checked = state.lockOn,
                onChange = onLock,
                enabled = lockAvailable || state.lockOn,
            )
            SettingRow("Notifications", "Documents ready · Export ready", onClick = onNotifications)
            SettingRow("Folders DocVault checks", "Find new documents in folders you choose", onClick = onFolders)
            SettingRow("Reminders", "Due dates you asked to be reminded about", onClick = onReminders)
            SettingRow("Appearance", "Follows system (light / dark)")
            SettingRow(
                "Offline documents",
                PrivacyCopy.offline(state.offlineFiles),
                trailing = {
                    if ((state.offlineFiles?.first ?: 0) > 0) TextButton(onClick = { confirmClear = true }) {
                        Text("Clear", style = DocVaultTheme.type.label, color = c.brandPrimary)
                    }
                },
            )
        }
        footer()
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Remove offline copies?") },
            text = { Text("Files saved on this phone are removed. They stay in your library and download again when you open them.") },
            confirmButton = { TextButton(onClick = { confirmClear = false; onClearOffline() }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

// ---- Privacy and your data (SCR-p39) ----------------------------------------------------------

@Composable
fun PrivacyScreen(vm: PrivacyViewModel, onBack: () -> Unit, onExport: () -> Unit, onLinks: () -> Unit, onDeleteAll: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refresh() }
    PrivacyContent(state, onBack, onExport, onLinks, onDeleteAll)
}

@Composable
fun PrivacyContent(state: PrivacyState, onBack: () -> Unit, onExport: () -> Unit, onLinks: () -> Unit, onDeleteAll: () -> Unit) {
    val c = DocVaultTheme.colors
    Page(onBack) {
        Title("Privacy and your data", "How your documents are handled")
        PrivacyCopy.FACTS.forEach { (lead, rest) ->
            Row(Modifier.padding(bottom = DvSpace.s3)) {
                Icon(DvIcons.Lock, contentDescription = null, tint = c.brandPrimary, modifier = Modifier.padding(top = 2.dp, end = DvSpace.s3).size(DvSize.icon))
                Text("$lead $rest", style = DocVaultTheme.type.bodySmall, color = c.textBody)
            }
        }
        Spacer(Modifier.height(DvSpace.s3))
        Group {
            SettingRow("Export all documents and data", PrivacyCopy.exportRow(state.export, ::shortDate), onClick = onExport)
            SettingRow("Shared links", PrivacyCopy.links(state.links, ::shortDate), onClick = onLinks)
        }
        Text("Delete", style = DocVaultTheme.type.section, color = c.textPrimary, modifier = Modifier.padding(top = DvSpace.s2).semantics { heading() })
        Text("Both are permanent. We'll show exactly what goes before you confirm.", style = DocVaultTheme.type.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = DvSpace.s1, bottom = DvSpace.s3))
        Group {
            SettingRow("Delete one document…", "From its card: press and hold, then Delete")
            SettingRow("Delete all data and close account…", null, onClick = onDeleteAll, titleColor = c.statusError)
        }
    }
}

// ---- Export (SCR-p41) -------------------------------------------------------------------------

@Composable
fun ExportScreen(vm: ExportViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val uri = LocalUriHandler.current
    ExportContent(state, onBack, onStart = vm::start, onCancel = { vm.cancel() }, onResume = { vm.resume() }, onDownload = uri::openUri)
}

@Composable
fun ExportContent(state: ExportState, onBack: () -> Unit, onStart: () -> Unit, onCancel: () -> Unit, onResume: () -> Unit, onDownload: (String) -> Unit) {
    val c = DocVaultTheme.colors
    Page(onBack) {
        Title("Export all data")
        val e = state.export
        when {
            state.loading -> Text("Checking for an export…", style = DocVaultTheme.type.body, color = c.textSecondary)
            e != null && e.active -> {
                Text("Preparing your export", style = DocVaultTheme.type.section, color = c.textPrimary)
                LinearProgressIndicator(
                    progress = { PrivacyCopy.percent(e) / 100f },
                    color = c.brandPrimary, trackColor = c.bgSubtle,
                    modifier = Modifier.fillMaxWidth().padding(vertical = DvSpace.s3),
                )
                Text("${PrivacyCopy.percent(e)} % · ${PrivacyCopy.exportProgress(e)}", style = DocVaultTheme.type.bodySmall, color = c.textBody)
                Text(PrivacyCopy.EXPORT_BACKGROUND, style = DocVaultTheme.type.bodySmall, color = c.textSecondary, modifier = Modifier.padding(vertical = DvSpace.s4))
                DvButton("Continue in background", onClick = onBack, variant = ButtonVariant.Secondary)
                Spacer(Modifier.height(DvSpace.s2))
                DvButton("Cancel export", onClick = onCancel, variant = ButtonVariant.Tertiary, loading = state.busy)
            }
            e?.status == "ready" -> {
                Text("Your export is ready", style = DocVaultTheme.type.section, color = c.textPrimary)
                Text(
                    listOfNotNull(e.sizeBytes?.let { app.docvault.ui.library.LibraryCopy.size(it) }, e.expiresAt?.let { "link works until ${shortDate(it)}" }).joinToString(" · "),
                    style = DocVaultTheme.type.bodySmall, color = c.textBody, modifier = Modifier.padding(vertical = DvSpace.s3),
                )
                DvButton("Download ZIP", onClick = { e.downloadUrl?.let(onDownload) }, enabled = e.downloadUrl != null)
                Spacer(Modifier.height(DvSpace.s2))
                DvButton("Start a new export", onClick = onStart, variant = ButtonVariant.Tertiary, loading = state.busy)
            }
            e?.status == "failed" -> {
                Text("Export stopped at ${PrivacyCopy.percent(e)} %. Nothing was lost.", style = DocVaultTheme.type.section, color = c.textPrimary)
                Text("Resume picks up where it stopped.", style = DocVaultTheme.type.bodySmall, color = c.textBody, modifier = Modifier.padding(vertical = DvSpace.s3))
                DvButton("Resume", onClick = onResume, loading = state.busy)
                Spacer(Modifier.height(DvSpace.s2))
                DvButton("Cancel export", onClick = onCancel, variant = ButtonVariant.Tertiary)
            }
            else -> {
                Text(
                    when (e?.status) {
                        "expired" -> "Your last export's link has expired."
                        "cancelled" -> "Your last export was cancelled."
                        else -> "Get a copy of everything in DocVault."
                    },
                    style = DocVaultTheme.type.body, color = c.textBody, modifier = Modifier.padding(bottom = DvSpace.s4),
                )
                DvButton("Export everything", onClick = onStart, loading = state.busy)
            }
        }
        ErrorLine(state.error)
        Text("What's in the export", style = DocVaultTheme.type.section, color = c.textPrimary, modifier = Modifier.padding(top = DvSpace.s6, bottom = DvSpace.s2).semantics { heading() })
        Text(PrivacyCopy.EXPORT_WHATS_IN, style = DocVaultTheme.type.bodySmall, color = c.textBody)
    }
}

// ---- Shared links (PRIV-5) --------------------------------------------------------------------

@Composable
fun SharedLinksScreen(vm: SharedLinksViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val c = DocVaultTheme.colors
    var revoking by remember { mutableStateOf<app.docvault.data.privacy.ShareLinkDto?>(null) }
    Page(onBack) {
        Title("Shared links", "Anyone with a link can download that one file until it expires.")
        val links = state.links
        when {
            links == null && state.error == null -> Text("Loading…", style = DocVaultTheme.type.body, color = c.textSecondary)
            links != null && links.isEmpty() -> Text(
                "No shared links. To share a file, press and hold its card in your library and choose Share link.",
                style = DocVaultTheme.type.body, color = c.textSecondary,
            )
            links != null -> Group {
                links.forEach { l ->
                    SettingRow(
                        l.documentTitle,
                        if (l.active) "Expires ${shortDate(l.expiresAt)} · ${when (l.useCount) { 0 -> "not opened yet"; 1 -> "opened once"; else -> "opened ${l.useCount} times" }}"
                        else "Expired ${shortDate(l.expiresAt)}",
                        trailing = {
                            if (l.active) TextButton(onClick = { revoking = l }) { Text("Revoke", style = DocVaultTheme.type.label, color = c.statusError) }
                        },
                    )
                }
            }
        }
        ErrorLine(state.error)
    }
    revoking?.let { l ->
        AlertDialog(
            onDismissRequest = { revoking = null },
            title = { Text("Revoke this link?") },
            text = { Text("The link to \"${l.documentTitle}\" stops working straight away. Anyone who already downloaded the file keeps their copy.") },
            confirmButton = { TextButton(onClick = { revoking = null; vm.revoke(l.id) }) { Text("Revoke", color = c.statusError) } },
            dismissButton = { TextButton(onClick = { revoking = null }) { Text("Cancel") } },
        )
    }
}

/** "Share link…" from a card: pick how long it lasts (7 days by default), then the system share sheet. */
@Composable
fun ShareLinkDialog(documentId: String, title: String, onDismiss: () -> Unit) {
    val api = koinInject<PrivacyApi>()
    val share = rememberShareText()
    val scope = rememberCoroutineScope()
    val c = DocVaultTheme.colors
    var days by remember { mutableStateOf(7) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Share \"$title\"") },
        text = {
            Column {
                Text("Anyone with the link can download this file. You can revoke it any time in Profile › Privacy.", style = DocVaultTheme.type.bodySmall, color = c.textBody)
                Text("Link works for", style = DocVaultTheme.type.label, color = c.textPrimary, modifier = Modifier.padding(top = DvSpace.s3, bottom = DvSpace.s1))
                listOf(1, 7, 30).forEach { d ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = DvSize.touchMin).selectable(selected = days == d, role = Role.RadioButton, onClick = { days = d }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = days == d, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = c.brandPrimary))
                        Text(PrivacyCopy.shareExpiry(d), style = DocVaultTheme.type.body, color = c.textPrimary, modifier = Modifier.padding(start = DvSpace.s2))
                    }
                }
                ErrorLine(error)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        try {
                            val link = api.createShareLink(documentId, days)
                            onDismiss()
                            share(link.url)
                        } catch (e: ApiException) {
                            error = PrivacyCopy.error(e)
                        } finally {
                            busy = false
                        }
                    }
                },
            ) { Text(if (busy) "Creating…" else "Create link") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ---- Delete all (SCR-p40) ---------------------------------------------------------------------

@Composable
fun DeleteAllScreen(vm: DeleteAllViewModel, onBack: () -> Unit, onExport: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val deviceAuth = rememberDeviceAuth()
    val scope = rememberCoroutineScope()
    DeleteAllContent(
        state, onBack, onExport, onTick = vm::tick, onType = vm::type,
        onDelete = {
            scope.launch {
                // The phone's own check first (PRIV-4); phones without a screen lock rely on the emailed code.
                when (deviceAuth.authenticate("Delete all data", "Confirm it's you to delete your account")) {
                    AuthOutcome.Success, AuthOutcome.Unavailable -> vm.confirmed()
                    AuthOutcome.Cancelled -> Unit
                }
            }
        },
        onSubmitCode = vm::submitCode, onResend = vm::confirmed, onCodeBack = vm::back,
    )
}

@Composable
fun DeleteAllContent(
    state: DeleteState,
    onBack: () -> Unit,
    onExport: () -> Unit,
    onTick: (Boolean) -> Unit,
    onType: (String) -> Unit,
    onDelete: () -> Unit,
    onSubmitCode: (String) -> Unit,
    onResend: () -> Unit,
    onCodeBack: () -> Unit,
) {
    val c = DocVaultTheme.colors
    when (val step = state.step) {
        DeleteStep.Form, DeleteStep.SendingCode -> Page(onBack) {
            Title("Delete all data")
            Text("This removes everything in DocVault and closes your account", style = DocVaultTheme.type.section, color = c.textPrimary, modifier = Modifier.padding(bottom = DvSpace.s3))
            PrivacyCopy.deleteItems(state.me).forEach {
                Row(Modifier.padding(bottom = DvSpace.s2)) {
                    Text("•", style = DocVaultTheme.type.body, color = c.statusError, modifier = Modifier.padding(end = DvSpace.s2))
                    Text(it, style = DocVaultTheme.type.bodySmall, color = c.textBody)
                }
            }
            Text(PrivacyCopy.DELETE_RUNS, style = DocVaultTheme.type.bodySmall, color = c.textSecondary, modifier = Modifier.padding(vertical = DvSpace.s3))
            DvButton("Export everything first (recommended)", onClick = onExport, variant = ButtonVariant.Secondary)
            Row(
                Modifier.fillMaxWidth().padding(top = DvSpace.s4).toggleable(value = state.ticked, role = Role.Checkbox, onValueChange = onTick),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = state.ticked, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = c.statusError))
                Text(PrivacyCopy.DELETE_TICK, style = DocVaultTheme.type.bodySmall, color = c.textPrimary, modifier = Modifier.padding(start = DvSpace.s2))
            }
            DvTextField(
                label = "Type DELETE to confirm",
                value = state.typed,
                onValueChange = onType,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                modifier = Modifier.padding(top = DvSpace.s3),
            )
            ErrorLine(state.error)
            Spacer(Modifier.height(DvSpace.s4))
            DvButton(
                "Delete everything",
                variant = ButtonVariant.Destructive,
                enabled = state.canDelete,
                loading = step == DeleteStep.SendingCode,
                onClick = onDelete,
            )
            Spacer(Modifier.height(DvSpace.s2))
            DvButton("Keep my account", onClick = onBack, variant = ButtonVariant.Tertiary)
        }
        is DeleteStep.EnterCode, DeleteStep.Deleting -> Page(onBack = onCodeBack) {
            var code by remember { mutableStateOf("") }
            Title("Confirm with the code we emailed")
            Text(
                "We sent a 6-digit code to ${(step as? DeleteStep.EnterCode)?.sentTo ?: state.me?.email ?: "your email address"}. Enter it to delete your account.",
                style = DocVaultTheme.type.bodySmall, color = c.textBody, modifier = Modifier.padding(bottom = DvSpace.s3),
            )
            DvTextField(
                label = "Code",
                value = code,
                onValueChange = { v -> code = v.filter(Char::isDigit).take(6) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                autofill = ContentType.SmsOtpCode,
                error = state.error,
                enabled = step != DeleteStep.Deleting,
            )
            Spacer(Modifier.height(DvSpace.s4))
            DvButton(
                "Delete my account",
                variant = ButtonVariant.Destructive,
                enabled = code.length == 6,
                loading = step == DeleteStep.Deleting,
                onClick = { onSubmitCode(code) },
            )
            Spacer(Modifier.height(DvSpace.s2))
            DvButton("Send a new code", onClick = onResend, variant = ButtonVariant.Tertiary, enabled = step != DeleteStep.Deleting)
        }
    }
}

/** Deletion complete (SCR-p41). Shown after this phone has been wiped; Done returns to sign-in. */
@Composable
fun AccountClosedScreen(closed: ClosedAccount, onDone: () -> Unit) {
    val c = DocVaultTheme.colors
    Page(onBack = null) {
        Box(Modifier.size(56.dp).background(c.successTint.background, RoundedCornerShape(DvRadius.md)), contentAlignment = Alignment.Center) {
            Icon(DvIcons.Check, contentDescription = null, tint = c.successTint.content)
        }
        Spacer(Modifier.height(DvSpace.s4))
        Title("Everything has been deleted")
        Text(PrivacyCopy.closedBody(closed.documents), style = DocVaultTheme.type.body, color = c.textBody)
        Text("Confirmation", style = DocVaultTheme.type.section, color = c.textPrimary, modifier = Modifier.padding(top = DvSpace.s5, bottom = DvSpace.s1))
        Text("Reference ${closed.reference} · a receipt is on its way to ${closed.email}", style = DocVaultTheme.type.bodySmall, color = c.textBody)
        Spacer(Modifier.height(DvSpace.s6))
        DvButton("Done", onClick = onDone)
    }
}

// ---- App lock (AUTH-9) ------------------------------------------------------------------------

/** Covers the app until the phone's own check passes. Asks straight away; "Unlock" asks again. */
@Composable
fun LockScreen(onUnlocked: () -> Unit) {
    val c = DocVaultTheme.colors
    val deviceAuth = rememberDeviceAuth()
    val scope = rememberCoroutineScope()
    val ask: () -> Unit = {
        scope.launch {
            when (deviceAuth.authenticate("Unlock DocVault", "Confirm it's you")) {
                AuthOutcome.Success -> onUnlocked()
                // The screen lock was removed from the phone: the app can't ask, so it opens (UI gate only).
                AuthOutcome.Unavailable -> onUnlocked()
                AuthOutcome.Cancelled -> Unit
            }
        }
    }
    LaunchedEffect(Unit) { ask() }
    Column(
        Modifier.fillMaxSize().background(c.bgCanvas).padding(DvSpace.pageInset),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(56.dp).background(c.brandTint, RoundedCornerShape(DvRadius.md)), contentAlignment = Alignment.Center) {
            Icon(DvIcons.Lock, contentDescription = null, tint = c.brandPrimary, modifier = Modifier.size(DvSize.iconNav))
        }
        Text("DocVault is locked", style = DocVaultTheme.type.title1, color = c.textPrimary, modifier = Modifier.padding(top = DvSpace.s4, bottom = DvSpace.s5))
        DvButton("Unlock", onClick = ask, fullWidth = false)
    }
}

// ---- Notifications (SCR-p44) ------------------------------------------------------------------

@Composable
fun NotificationsScreen(vm: NotificationsViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val ask = app.docvault.platform.rememberNotificationPermission { vm.refresh() }
    LaunchedEffect(Unit) { vm.refresh() }
    NotificationsContent(state, onBack, onAllow = ask, onDocumentReady = vm::setDocumentReady, onShowTitles = vm::setShowTitles)
}

@Composable
fun NotificationsContent(
    state: NotificationsState,
    onBack: () -> Unit,
    onAllow: () -> Unit,
    onDocumentReady: (Boolean) -> Unit,
    onShowTitles: (Boolean) -> Unit,
) {
    val c = DocVaultTheme.colors
    Page(onBack) {
        Title("Notifications", "A short note when something you started has finished.")
        when {
            !state.pushConfigured -> Text(
                "Notifications aren't set up in this version of the app yet. Your choices below are saved and apply once they are.",
                style = DocVaultTheme.type.bodySmall, color = c.textSecondary, modifier = Modifier.padding(bottom = DvSpace.s4),
            )
            !state.systemAllowed -> Column(Modifier.padding(bottom = DvSpace.s4)) {
                Text("Notifications are off for DocVault on this phone.", style = DocVaultTheme.type.bodySmall, color = c.textBody)
                Spacer(Modifier.height(DvSpace.s2))
                DvButton("Allow notifications", onClick = onAllow, variant = ButtonVariant.Secondary)
            }
        }
        Group {
            SwitchSettingRow(
                "Documents ready",
                "When files you added have been read · batched, one note per minute at most",
                checked = state.documentReady,
                onChange = onDocumentReady,
            )
            SwitchSettingRow(
                "Show document titles",
                if (state.showTitles) "“Lease Agreement” is ready" else "1 document is ready",
                checked = state.showTitles,
                onChange = onShowTitles,
                enabled = state.documentReady,
            )
            SettingRow("Export ready", "Always sent: you asked for it")
        }
        ErrorLine(state.error)
    }
}

// ---- Sign-in methods (PROF-1, Stage 9) --------------------------------------------------------

@Composable
fun SignInMethodsScreen(vm: app.docvault.ui.auth.SignInMethodsViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val native = app.docvault.platform.rememberNativeAuth(null)
    val c = DocVaultTheme.colors
    var removing by remember { mutableStateOf<app.docvault.data.auth.PasskeyDto?>(null) }
    Page(onBack) {
        Title("Sign-in methods", "Ways you can get into your account.")
        Group {
            state.methods.filter { it != "passkey" }.forEach { m ->
                SettingRow(app.docvault.ui.auth.NativeCopy.method(m), if (m == "email") "A 6-digit code sent to your email" else "Linked")
            }
            state.passkeys.orEmpty().forEach { p ->
                SettingRow(
                    p.label?.let { "Passkey · $it" } ?: "Passkey",
                    p.lastUsedAt?.let { "Last used ${shortDate(it)}" } ?: "Added ${shortDate(p.createdAt)}",
                    trailing = { TextButton(onClick = { removing = p }) { Text("Remove", style = DocVaultTheme.type.label, color = c.statusError) } },
                )
            }
        }
        if (state.serverPasskeys && native.passkeys) {
            Text(
                "A passkey lets you sign in with your fingerprint, face or screen lock — no code to wait for.",
                style = DocVaultTheme.type.bodySmall, color = c.textBody, modifier = Modifier.padding(bottom = DvSpace.s3),
            )
            DvButton("Add a passkey", onClick = { vm.addPasskey(native::createPasskey, "This phone") }, loading = state.busy)
        }
        ErrorLine(state.error)
    }
    removing?.let { p ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove this passkey?") },
            text = { Text("You can still sign in with an email code. To remove it from the phone too, delete it in your password manager.") },
            confirmButton = { TextButton(onClick = { removing = null; vm.remove(p.id) }) { Text("Remove", color = c.statusError) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } },
        )
    }
}
