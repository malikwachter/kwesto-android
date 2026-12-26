package de.kwesto.ui.login

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import de.kwesto.BuildConfig
import de.kwesto.LocalNetwork
import de.kwesto.LoginState
import de.kwesto.Message
import de.kwesto.R
import de.kwesto.ui.about.AboutDialog
import de.kwesto.ui.theme.Hero
import de.kwesto.ui.theme.Kwesto
import de.kwesto.ui.theme.KwestoTheme
import de.kwesto.ui.theme.Pixel
import de.kwesto.ui.theme.PixelButton
import de.kwesto.ui.theme.PixelCard
import de.kwesto.ui.theme.PixelEye
import de.kwesto.ui.theme.PixelLink
import de.kwesto.ui.theme.titleStyle
import de.kwesto.ui.web.openOutside

/** What the login screen can ask the app to do. */
class LoginActions(
    val onLocalNetworkAnswer: (Boolean) -> Unit = {},
    val onAddressChange: (String) -> Unit = {},
    val onConnect: () -> Unit = {},
    val onChangeServer: () -> Unit = {},
    val onNameChange: (String) -> Unit = {},
    val onPasswordChange: (String) -> Unit = {},
    val onLogIn: () -> Unit = {},
    val onModeChange: (LoginState.Mode) -> Unit = {},
    val onPasswordRepeatChange: (String) -> Unit = {},
    val onSignUp: () -> Unit = {},
    val onCodeChange: (String) -> Unit = {},
    val onRecoveryCode: (Boolean) -> Unit = {},
    val onLeaveCode: () -> Unit = {},
    val onOthers: () -> Unit = {},
    val onLeave: () -> Unit = {},
)

/** The native login: the hero, the title, and a card with step 1 (server) or step 2 (name, password). */
@Composable
fun LoginScreen(state: LoginState, actions: LoginActions) {
    val c = Kwesto.colors
    // Android 17+ and a server at home: Android's own dialog for the local network permission.
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        actions.onLocalNetworkAnswer(it)
    }
    LaunchedEffect(state.askLocalNetwork) {
        if (state.askLocalNetwork) askPermission.launch(LocalNetwork.PERMISSION)
    }
    // Adding an account: back leads to the game of the one that is logged in.
    BackHandler(enabled = state.canLeave && !state.busy, onBack = actions.onLeave)
    Box(
        Modifier
            .fillMaxSize()
            .background(c.night)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Hero(Modifier.size(96.dp))
            Spacer(Modifier.height(20.dp))
            Text(stringResource(R.string.app_name).uppercase(), style = titleStyle())
            Text(
                stringResource(R.string.tagline),
                style = MaterialTheme.typography.bodyMedium,
                color = c.muted,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(28.dp))

            PixelCard(Modifier.fillMaxWidth()) {
                AnimatedContent(
                    targetState = state.step,
                    transitionSpec = {
                        val forward = targetState == LoginState.Step.CREDENTIALS
                        (slideInHorizontally { if (forward) it / 4 else -it / 4 } + fadeIn()) togetherWith fadeOut()
                    },
                    label = "step",
                ) { step ->
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        when (step) {
                            LoginState.Step.SERVER -> ServerStep(state, actions)
                            LoginState.Step.CREDENTIALS -> CredentialsStep(state, actions)
                        }
                        state.notice?.let { Note(it, c.green) }
                        state.error?.let { Note(it, c.red) }
                        if (state.busy) {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth().height(6.dp),
                                color = c.gold,
                                trackColor = c.night,
                                strokeCap = androidx.compose.ui.graphics.StrokeCap.Butt,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            if (state.others > 0) PixelLink(stringResource(R.string.accounts_others, state.others), actions.onOthers)
            LegalLinks(state)
            // The version and "About" (license, source code, libraries: the GPL wants them reachable).
            var about by rememberSaveable { mutableStateOf(false) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Kwesto Android ${versionName(BuildConfig.VERSION_NAME)} ·",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.muted,
                )
                PixelLink(stringResource(R.string.about), { about = true })
            }
            if (about) AboutDialog(onDismiss = { about = false })
        }
    }
}

@Composable
private fun ServerStep(state: LoginState, actions: LoginActions) {
    Text(stringResource(R.string.server_title).uppercase(), style = MaterialTheme.typography.titleMedium, color = Kwesto.colors.gold)
    Text(stringResource(R.string.server_hint), style = MaterialTheme.typography.bodyMedium, color = Kwesto.colors.muted)
    PixelField(
        value = state.address,
        onChange = actions.onAddressChange,
        label = stringResource(R.string.server_label),
        placeholder = stringResource(R.string.server_placeholder),
        keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
        onDone = actions.onConnect,
        enabled = !state.busy,
    )
    PixelButton(stringResource(R.string.server_connect), actions.onConnect, Modifier.fillMaxWidth(), enabled = !state.busy)
}

@Composable
private fun CredentialsStep(state: LoginState, actions: LoginActions) {
    val c = Kwesto.colors
    val focus = LocalFocusManager.current
    var showPassword by rememberSaveable { mutableStateOf(false) }
    val signup = state.signingUp

    Text(
        stringResource(if (signup) R.string.signup_title else R.string.login_title).uppercase(),
        style = MaterialTheme.typography.titleMedium,
        color = c.gold,
    )
    ServerStrip(state, actions)
    if (state.needsCode) return CodeStep(state, actions)
    // Only if the server's admin lets anybody create an account.
    if (state.info?.signup == true) ModeTabs(state.mode, enabled = !state.busy, onChange = actions.onModeChange)

    val next: () -> Unit = { focus.moveFocus(androidx.compose.ui.focus.FocusDirection.Down) }
    val eye: @Composable () -> Unit = {
        val label = stringResource(if (showPassword) R.string.password_hide else R.string.password_show)
        Box(
            Modifier
                .size(48.dp)
                .clickable(role = Role.Button) { showPassword = !showPassword }
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            PixelEye(open = !showPassword, color = c.muted, modifier = Modifier.size(22.dp))
        }
    }
    PixelField(
        value = state.name,
        onChange = actions.onNameChange,
        label = stringResource(R.string.login_name),
        keyboard = KeyboardOptions(imeAction = ImeAction.Next, autoCorrectEnabled = false),
        onDone = next,
        enabled = !state.busy,
        autofill = if (signup) ContentType.NewUsername else ContentType.Username,
        supporting = if (signup) stringResource(R.string.signup_name_hint) else null,
    )
    PixelField(
        value = state.password,
        onChange = actions.onPasswordChange,
        label = stringResource(R.string.login_password),
        keyboard = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = if (signup) ImeAction.Next else ImeAction.Go,
        ),
        onDone = if (signup) next else actions.onLogIn,
        enabled = !state.busy,
        autofill = if (signup) ContentType.NewPassword else ContentType.Password,
        hidden = !showPassword,
        trailing = eye,
        supporting = if (signup) stringResource(R.string.signup_password_hint) else null,
    )
    if (signup) {
        PixelField(
            value = state.passwordRepeat,
            onChange = actions.onPasswordRepeatChange,
            label = stringResource(R.string.password_repeat),
            keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
            onDone = actions.onSignUp,
            enabled = !state.busy,
            autofill = ContentType.NewPassword,
            hidden = !showPassword,
        )
        Text(stringResource(R.string.signup_privacy), style = MaterialTheme.typography.bodySmall, color = c.muted)
        PixelButton(
            stringResource(R.string.signup_go),
            actions.onSignUp,
            Modifier.fillMaxWidth(),
            enabled = !state.busy,
            color = c.green,
        )
    } else {
        PixelButton(stringResource(R.string.login_go), actions.onLogIn, Modifier.fillMaxWidth(), enabled = !state.busy)
    }
}

/**
 * Two-factor login: the password was right, the account also wants the code from the authenticator
 * app. Or, with the phone gone, one of the recovery codes (letters: a normal keyboard then).
 */
@Composable
private fun CodeStep(state: LoginState, actions: LoginActions) {
    val c = Kwesto.colors
    Text(
        stringResource(if (state.recoveryCode) R.string.code_recovery_hint else R.string.code_hint, state.name.trim()),
        style = MaterialTheme.typography.bodyMedium,
        color = c.text,
    )
    PixelField(
        value = state.code,
        onChange = actions.onCodeChange,
        label = stringResource(if (state.recoveryCode) R.string.code_recovery else R.string.code_label),
        keyboard = KeyboardOptions(
            keyboardType = if (state.recoveryCode) KeyboardType.Password else KeyboardType.NumberPassword,
            imeAction = ImeAction.Go,
            autoCorrectEnabled = false,
        ),
        onDone = actions.onLogIn,
        enabled = !state.busy,
        autofill = if (state.recoveryCode) null else ContentType.SmsOtpCode,
        autoFocus = true,
    )
    PixelButton(stringResource(R.string.login_go), actions.onLogIn, Modifier.fillMaxWidth(), enabled = !state.busy)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        PixelLink(stringResource(R.string.code_back), actions.onLeaveCode)
        PixelLink(
            stringResource(if (state.recoveryCode) R.string.code_use_app else R.string.code_use_recovery),
            { actions.onRecoveryCode(!state.recoveryCode) },
        )
    }
}

/** Which server: a small strip with the address, its version and "change". */
@Composable
private fun ServerStrip(state: LoginState, actions: LoginActions) {
    val c = Kwesto.colors
    Row(
        Modifier.fillMaxWidth().background(c.night).border(Pixel.frame, c.border).padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(state.address, style = MaterialTheme.typography.bodyMedium, color = c.text, maxLines = 1)
            state.info?.let {
                Text(
                    stringResource(R.string.server_version, versionName(it.version)),
                    style = MaterialTheme.typography.labelSmall,
                    color = c.muted,
                )
            }
        }
        PixelLink(stringResource(R.string.server_change), actions.onChangeServer)
    }
}

/** "Log in | New account": two pixel tabs, the chosen one gold like the page's active tab. */
@Composable
private fun ModeTabs(mode: LoginState.Mode, enabled: Boolean, onChange: (LoginState.Mode) -> Unit) {
    val c = Kwesto.colors
    Row(Modifier.fillMaxWidth().border(Pixel.frame, c.border).selectableGroup()) {
        listOf(LoginState.Mode.LOGIN to R.string.mode_login, LoginState.Mode.SIGNUP to R.string.mode_signup)
            .forEach { (value, label) ->
                val chosen = mode == value
                Box(
                    Modifier
                        .weight(1f)
                        .background(if (chosen) c.gold else c.night)
                        .selectable(chosen, enabled = enabled, role = Role.Tab) { onChange(value) }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(label).uppercase(),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (chosen) c.ink else c.muted,
                    )
                }
            }
    }
}

/** A text field like the page's inputs: square, night background, dark frame, gold when focused. */
@Composable
private fun PixelField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    keyboard: KeyboardOptions,
    onDone: () -> Unit,
    enabled: Boolean,
    placeholder: String? = null,
    autofill: ContentType? = null,
    hidden: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    supporting: String? = null,
    autoFocus: Boolean = false,
) {
    val c = Kwesto.colors
    val focusRequester = remember { FocusRequester() }
    if (autoFocus) LaunchedEffect(Unit) { focusRequester.requestFocus() }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .then(if (autofill != null) Modifier.semantics { contentType = autofill } else Modifier),
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it, color = c.muted) } },
        singleLine = true,
        enabled = enabled,
        shape = RectangleShape,
        keyboardOptions = keyboard,
        keyboardActions = KeyboardActions(onAny = { onDone() }),
        visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = trailing,
        supportingText = supporting?.let { { Text(it, color = c.muted) } },
        textStyle = MaterialTheme.typography.bodyLarge,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = c.night,
            unfocusedContainerColor = c.night,
            disabledContainerColor = c.night,
            focusedBorderColor = c.gold,
            unfocusedBorderColor = c.border,
            disabledBorderColor = c.border,
            focusedLabelColor = c.gold,
            unfocusedLabelColor = c.muted,
            cursorColor = c.gold,
            focusedTextColor = c.text,
            unfocusedTextColor = c.text,
            disabledTextColor = c.muted,
        ),
    )
}

@Composable
private fun Note(message: Message, color: androidx.compose.ui.graphics.Color) {
    val args = message.args.toTypedArray()
    Text(
        message.count?.let { pluralStringResource(message.id, it, *args) } ?: stringResource(message.id, *args),
        style = MaterialTheme.typography.bodyMedium,
        color = color,
        // Read out by TalkBack when it appears (an error after "Let's go", "logged out").
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** Imprint and privacy notice of the server, if its admin filled them in; they open in the browser. */
@Composable
private fun LegalLinks(state: LoginState) {
    val origin = state.origin ?: return
    val legal = state.info?.legal.orEmpty()
    if (state.step != LoginState.Step.CREDENTIALS || legal.isEmpty()) return
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.Center) {
        if ("imprint" in legal) {
            PixelLink(stringResource(R.string.imprint), { openOutside(context, "$origin/#imprint".toUri()) })
        }
        if ("privacy" in legal) {
            PixelLink(stringResource(R.string.privacy), { openOutside(context, "$origin/#privacy".toUri()) })
        }
    }
}

/** Like the page: "v0.6.1", or "dev" for a build without a version tag. */
private fun versionName(version: String) = if (version.firstOrNull()?.isDigit() == true) "v$version" else version

@Preview(showBackground = true)
@Composable
private fun ServerStepPreview() = KwestoTheme(dark = true) {
    LoginScreen(LoginState(address = "kwesto.example.com"), LoginActions())
}

@Preview(showBackground = true)
@Composable
private fun SignupPreview() = KwestoTheme(dark = true) {
    LoginScreen(
        LoginState(
            step = LoginState.Step.CREDENTIALS, address = "kwesto.example.com", origin = "https://kwesto.example.com",
            info = de.kwesto.data.ServerInfo("0.7.0", listOf("privacy"), signup = true), mode = LoginState.Mode.SIGNUP,
        ),
        LoginActions(),
    )
}

@Preview(showBackground = true)
@Composable
private fun CredentialsStepPreview() = KwestoTheme(dark = false) {
    LoginScreen(
        LoginState(step = LoginState.Step.CREDENTIALS, address = "kwesto.example.com", origin = "https://kwesto.example.com"),
        LoginActions(),
    )
}

@Preview(name = "Two-factor code")
@Composable
private fun CodeStepPreview() = KwestoTheme(dark = true) {
    LoginScreen(
        LoginState(
            step = LoginState.Step.CREDENTIALS, address = "kwesto.example.com", origin = "https://kwesto.example.com",
            name = "player", needsCode = true,
        ),
        LoginActions(),
    )
}
