package app.docvault.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.docvault.ui.components.BannerTone
import app.docvault.ui.components.ButtonVariant
import app.docvault.ui.components.DvBanner
import app.docvault.ui.components.DvButton
import app.docvault.ui.components.DvTextField
import app.docvault.ui.icons.DvIcons
import app.docvault.ui.theme.DocVaultTheme
import app.docvault.ui.theme.DvRadius
import app.docvault.ui.theme.DvSize
import app.docvault.ui.theme.DvSpace

/** Shared page frame: canvas, 20 pt inset, safe areas, scroll for large text sizes (A11Y-1). */
@Composable
private fun AuthPage(onBack: (() -> Unit)?, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(DocVaultTheme.colors.bgCanvas).safeDrawingPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = DvSpace.pageInset),
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.padding(top = DvSpace.s2).size(DvSize.touchMin)) {
                Icon(DvIcons.Back, contentDescription = "Back", tint = DocVaultTheme.colors.textPrimary)
            }
        } else {
            Spacer(Modifier.height(DvSpace.s7))
        }
        content()
    }
}

@Composable
private fun PageTitle(text: String) {
    Text(
        text,
        style = DocVaultTheme.type.display,
        color = DocVaultTheme.colors.textPrimary,
        modifier = Modifier.padding(top = DvSpace.s4, bottom = DvSpace.s3).semantics { heading() },
    )
}

/**
 * Onboarding (SCR-p6). Google and passkey buttons appear when the server offers them and the phone
 * can do them (Stage 9); email always works.
 */
@Composable
fun OnboardingScreen(
    onContinueWithEmail: () -> Unit,
    showGoogle: Boolean = false,
    showPasskey: Boolean = false,
    busy: String? = null,
    error: String? = null,
    onGoogle: () -> Unit = {},
    onPasskey: () -> Unit = {},
) {
    val c = DocVaultTheme.colors
    AuthPage(onBack = null) {
        Box(Modifier.size(64.dp).background(c.brandPrimary, RoundedCornerShape(DvRadius.lg)), contentAlignment = Alignment.Center) {
            Icon(DvIcons.Document, contentDescription = null, tint = c.textOnBrand, modifier = Modifier.size(30.dp))
        }
        PageTitle("Your documents,\nunderstood.")
        Text(
            "Add your PDFs and Word files. DocVault reads them so you can find any file, see what it says, and get answers that point to the exact page.",
            style = DocVaultTheme.type.body,
            color = c.textBody,
        )
        Spacer(Modifier.height(DvSpace.s6))
        ValueProp(DvIcons.Search, "Find anything", "Search by a word you remember or what the file was about.")
        ValueProp(DvIcons.Summary, "Understand at a glance", "Every file gets a short summary and key points — no opening needed.")
        ValueProp(DvIcons.Ask, "Ask, with proof", "Answers come with citations that open the page they came from.")
        Row(
            Modifier.fillMaxWidth().padding(vertical = DvSpace.s5)
                .background(c.bgSurface, RoundedCornerShape(DvRadius.lg))
                .border(1.dp, c.borderDefault, RoundedCornerShape(DvRadius.lg))
                .padding(DvSpace.s4),
        ) {
            Icon(DvIcons.Lock, contentDescription = null, tint = c.statusSuccess, modifier = Modifier.size(22.dp))
            Text(
                "Your files are stored encrypted, only you can see them, and they are never used to train AI models. You can export or delete everything at any time.",
                style = DocVaultTheme.type.bodySmall,
                color = c.textBody,
                modifier = Modifier.padding(start = DvSpace.s3),
            )
        }
        if (showGoogle) {
            DvButton("Continue with Google", onGoogle, variant = ButtonVariant.Secondary, loading = busy == "google", enabled = busy == null)
            Spacer(Modifier.height(DvSpace.s3))
        }
        if (showPasskey) {
            DvButton("Sign in with a passkey", onPasskey, variant = ButtonVariant.Secondary, loading = busy == "passkey", enabled = busy == null)
            Spacer(Modifier.height(DvSpace.s3))
        }
        DvButton("Continue with email", onContinueWithEmail, enabled = busy == null)
        error?.let {
            Text(it, style = DocVaultTheme.type.bodySmall, color = c.statusError, modifier = Modifier.padding(top = DvSpace.s3))
        }
        Spacer(Modifier.height(DvSpace.s6))
    }
}

@Composable
private fun ValueProp(icon: ImageVector, title: String, body: String) {
    val c = DocVaultTheme.colors
    Row(Modifier.fillMaxWidth().padding(bottom = DvSpace.s4)) {
        Box(Modifier.size(40.dp).background(c.brandTint, RoundedCornerShape(DvRadius.md)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = c.brandPrimary, modifier = Modifier.size(DvSize.icon))
        }
        Column(Modifier.padding(start = DvSpace.s4)) {
            Text(title, style = DocVaultTheme.type.cardTitle, color = c.textPrimary)
            Text(body, style = DocVaultTheme.type.bodySmall, color = c.textBody)
        }
    }
}

/** Email step (SCR-p7, SCR-p8 states). Passkey and Apple/Google buttons arrive in Stage 9. */
@Composable
fun SignInScreen(vm: SignInViewModel, onBack: () -> Unit, onCodeSent: (String) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val emailFocus = remember { FocusRequester() }
    LaunchedEffect(vm) {
        vm.effects.collect { e ->
            when (e) {
                is SignInViewModel.Effect.CodeSent -> onCodeSent(e.email)
                SignInViewModel.Effect.FocusEmail -> emailFocus.requestFocus()
            }
        }
    }
    SignInContent(s, emailFocus, onBack, vm::onEmailChange, vm::onEmailBlur, vm::onContinue)
}

@Composable
fun SignInContent(
    s: SignInViewModel.State,
    emailFocus: FocusRequester,
    onBack: () -> Unit,
    onEmailChange: (String) -> Unit,
    onEmailBlur: () -> Unit,
    onContinue: () -> Unit,
) {
    AuthPage(onBack) {
        PageTitle("Sign in or create an account")
        Text(
            "We'll check whether you already have an account and take you to the right place.",
            style = DocVaultTheme.type.body,
            color = DocVaultTheme.colors.textBody,
        )
        Spacer(Modifier.height(DvSpace.s5))
        s.banner?.let { DvBanner(it.lead, it.message, BannerTone.Error, Modifier.padding(bottom = DvSpace.s4)) }
        DvTextField(
            label = "Email",
            value = s.email,
            onValueChange = onEmailChange,
            error = s.emailError,
            focusRequester = emailFocus,
            onBlur = onEmailBlur,
            autofill = ContentType.EmailAddress,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Go, autoCorrectEnabled = false),
            keyboardActions = KeyboardActions(onGo = { onContinue() }),
        )
        Spacer(Modifier.height(DvSpace.s4))
        DvButton(
            label = when {
                s.slow -> "Taking longer than usual — try again"
                s.sending -> "Sending code…"
                else -> "Continue"
            },
            onClick = onContinue,
            loading = s.sending && !s.slow,
        )
        Spacer(Modifier.height(DvSpace.s7))
        Text(
            "By continuing you agree to the Terms and Privacy policy. We only use your email to sign you in.",
            style = DocVaultTheme.type.meta,
            color = DocVaultTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = DvSpace.s6),
        )
    }
}

/** Code step (design proposal derived from SignIn-Error, SCR-p8). */
@Composable
fun CodeScreen(vm: CodeViewModel, email: String, onBack: () -> Unit) {
    LaunchedEffect(email) { vm.start(email) }
    val s by vm.state.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    CodeContent(s.copy(email = s.email.ifEmpty { email }), focus, onBack, vm::onCodeChange, vm::onContinue, vm::onResend)
}

@Composable
fun CodeContent(
    s: CodeViewModel.State,
    focus: FocusRequester,
    onBack: () -> Unit,
    onCodeChange: (String) -> Unit,
    onContinue: () -> Unit,
    onResend: () -> Unit,
) {
    AuthPage(onBack) {
        PageTitle("Check your email")
        Text(
            "We sent a 6-digit code to ${s.email}. It expires in 10 minutes.",
            style = DocVaultTheme.type.body,
            color = DocVaultTheme.colors.textBody,
        )
        Spacer(Modifier.height(DvSpace.s5))
        s.banner?.let {
            DvBanner(it.lead, it.message, if (s.bannerIsError) BannerTone.Error else BannerTone.Success, Modifier.padding(bottom = DvSpace.s4))
        }
        DvTextField(
            label = "Code",
            value = s.code,
            onValueChange = onCodeChange,
            error = s.codeError,
            focusRequester = focus,
            autofill = ContentType.SmsOtpCode,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onContinue() }),
            enabled = !s.verifying,
        )
        Spacer(Modifier.height(DvSpace.s4))
        DvButton(if (s.verifying) "Signing in…" else "Continue", onContinue, loading = s.verifying)
        Spacer(Modifier.height(DvSpace.s3))
        DvButton(
            label = if (s.resendIn > 0) "Send a new code (${s.resendIn}s)" else "Send a new code",
            onClick = onResend,
            variant = ButtonVariant.Secondary,
            enabled = s.resendIn == 0,
            loading = s.resending,
        )
        DvButton("Use a different email", onBack, variant = ButtonVariant.Tertiary)
    }
}
