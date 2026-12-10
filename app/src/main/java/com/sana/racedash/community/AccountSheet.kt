package com.sana.racedash.community

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.R
import com.sana.racedash.ui.components.*
import com.sana.racedash.ui.theme.AccentRed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSheet(viewModel: AccountViewModel, dismissWhenReady: Boolean = true, signInOnly: Boolean = false, onDismiss: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var create by remember { mutableStateOf(false) }
    var reset by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { viewModel.clearMessage() }
    val ready = if (signInOnly) state.uid != null else state.canParticipate
    LaunchedEffect(ready) { if (dismissWhenReady && ready) onDismiss() }
    if (signInOnly && ready) return
    ModalBottomSheet(
        onDismissRequest = { if (!state.busy) onDismiss() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RD.Shape, containerColor = MaterialTheme.colorScheme.surface, modifier = Modifier.widthIn(max = 560.dp)
    ) {
        Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                RDLabel("RaceDash account")
                RDDisplay(if (state.uid != null) "Choose your username" else if (reset) "Reset password" else if (create) "Create account" else "Sign in", size = 28)
            }
            if (state.loading) CommunityLoading()
            else if (state.uid != null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Caption("Your public display name. 1–12 letters, numbers or underscores. You can’t change it later.", maxLines = Int.MAX_VALUE)
                    CommunityField(username, { if (it.trim().length <= 12) username = it; viewModel.clearMessage() }, "Username", enabled = !state.busy)
                    AccountSubmit("Use username", state.busy || username.isBlank()) { viewModel.claim(username) }
                }
            } else {
                if (!reset) {
                    GoogleAccountAction(enabled = !state.busy) {
                        val resourceId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
                        viewModel.google(context, if (resourceId == 0) "" else context.getString(resourceId))
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!reset) RDLabel("Or email and password")
                    CommunityField(email, { email = it }, "Email", enabled = !state.busy, keyboard = KeyboardType.Email)
                    if (!reset) CommunityField(password, { password = it }, "Password", enabled = !state.busy, password = true)
                    AccountSubmit(if (reset) "Send reset link" else if (create) "Create account" else "Sign in", state.busy || email.isBlank() || (!reset && password.isEmpty())) {
                        if (reset) viewModel.reset(email) else viewModel.email(email, password, create)
                    }
                    val switchMode = { create = !reset && !create; reset = false; viewModel.clearMessage() }
                    if (reset) {
                        AccountSecondaryAction("Already have an account? Sign in", !state.busy, Modifier.fillMaxWidth(), switchMode)
                    } else {
                        AccountActionPair(
                            if (create) "Already have an account? Sign in" else "Create account", "Forgot password?",
                            switchMode, { reset = true; viewModel.clearMessage() }, enabled = !state.busy,
                        )
                    }
                }
            }
            if (state.busy) CommunityLoading()
            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth())
                if (state.uid != null) TextButton(onClick = viewModel::reloadProfile, enabled = !state.busy) { Text("Reload account") }
            }
            state.message?.let { Text(it, color = RD.ink) }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                AccountSecondaryAction("Continue browsing", !state.busy, Modifier.fillMaxWidth(), onDismiss)
                Caption("Use RaceDash without signing in.", maxLines = Int.MAX_VALUE)
            }
            val onLegal = com.sana.racedash.legal.LocalRDLegal.current
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                AccountActionPair("Privacy Policy", "Terms of Use", { onLegal("privacy") }, { onLegal("terms") }, outlined = false)
                Caption("Your email stays private. Your RaceDash username is displayed with Community posts.", maxLines = Int.MAX_VALUE)
            }
        }
    }
}

private val GoogleButtonFont = FontFamily(Font(R.font.google_sans_medium, FontWeight.Medium))

@Composable
private fun GoogleAccountAction(enabled: Boolean, onClick: () -> Unit) {
    // Google's approved colors/type belong to this provider button; the rest of the form uses RD tokens.
    val background = if (RD.dark) Color(0xFF131314) else Color.White
    val foreground = if (RD.dark) Color(0xFFE3E3E3) else Color(0xFF1F1F1F)
    OutlinedButton(
        onClick = rememberHapticClick(onClick = onClick), enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RD.Shape,
        border = BorderStroke(1.dp, if (RD.dark) Color(0xFF8E918F) else Color(0xFF747775)),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = background, contentColor = foreground,
            disabledContainerColor = background, disabledContentColor = foreground.copy(alpha = .6f)),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Image(painterResource(R.drawable.google_g), contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text("Continue with Google", fontFamily = GoogleButtonFont, fontWeight = FontWeight.Medium,
            fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun AccountSubmit(text: String, disabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = rememberHapticClick(onClick = onClick), enabled = !disabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RD.Shape,
        border = if (disabled) BorderStroke(1.dp, RD.hair) else null,
        colors = ButtonDefaults.buttonColors(containerColor = AccentRed, contentColor = Color.White,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant, disabledContentColor = RD.secondary),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
    ) { Text(text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center) }
}

@Composable
internal fun AccountSecondaryAction(text: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit, contentColor: Color = RD.ink) {
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 48.dp),
        shape = RD.Shape, border = BorderStroke(1.dp, RD.hair),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = contentColor, disabledContentColor = RD.tertiary),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
    ) { Text(text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center) }
}

@Composable
internal fun AccountActionPair(
    first: String, second: String, onFirst: () -> Unit, onSecond: () -> Unit,
    enabled: Boolean = true, outlined: Boolean = true,
) {
    val style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
    val action: @Composable (String, Modifier, () -> Unit) -> Unit = { text, modifier, click ->
        if (outlined) AccountSecondaryAction(text, enabled, modifier, click)
        else TextButton(onClick = click, modifier = modifier.heightIn(min = 48.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = RD.secondary),
        ) { Text(text, style = style, textAlign = TextAlign.Center) }
    }
    AccountActionLayout(first, second,
        firstAction = { action(first, it, onFirst) },
        secondAction = { action(second, it, onSecond) })
}

@Composable
internal fun AccountActionLayout(
    first: String, second: String,
    firstAction: @Composable (Modifier) -> Unit, secondAction: @Composable (Modifier) -> Unit,
) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
    val labelWidth = with(LocalDensity.current) {
        maxOf(measurer.measure(AnnotatedString(first), style).size.width,
            measurer.measure(AnnotatedString(second), style).size.width).toDp()
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (labelWidth + 24.dp <= (maxWidth - 8.dp) / 2) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                firstAction(Modifier.weight(1f))
                secondAction(Modifier.weight(1f))
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                firstAction(Modifier.fillMaxWidth())
                secondAction(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
internal fun AccountAction(text: String, disabled: Boolean, onClick: () -> Unit) {
    // Keep the house button's geometry while exposing a real disabled state to accessibility.
    if (disabled) TextButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RD.Shape) { Text(text) }
    else PillButton(text, onClick, Modifier.fillMaxWidth(), accent = true)
}

@Composable
internal fun CommunityField(
    value: String, onChange: (String) -> Unit, label: String, enabled: Boolean = true,
    password: Boolean = false, keyboard: KeyboardType = KeyboardType.Text, multiline: Boolean = false
) {
    OutlinedTextField(
        value = value, onValueChange = onChange, enabled = enabled, label = { Text(label) },
        singleLine = !multiline, minLines = if (multiline) 3 else 1, maxLines = if (multiline) 8 else 1,
        modifier = Modifier.fillMaxWidth(), shape = RD.Shape,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboard,
            capitalization = if (multiline) androidx.compose.ui.text.input.KeyboardCapitalization.Sentences else androidx.compose.ui.text.input.KeyboardCapitalization.None),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = MaterialTheme.colorScheme.primary, cursorColor = MaterialTheme.colorScheme.primary,
            focusedTextColor = RD.ink, unfocusedTextColor = RD.ink)
    )
}

@Composable
fun CommunityAccountSection(viewModel: AccountViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var show by remember { mutableStateOf(false) }
    SectionHeader("Account")
    RDCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.loading) CommunityLoading()
            else if (state.uid == null) {
                Caption("Sign in to rate races and join discussions.", maxLines = 2)
                PillButton("Sign in", { show = true }, primary = false)
            } else {
                Text(state.username?.let { "@$it" } ?: "Choose a username to participate", color = RD.ink)
                if (state.username == null) PillButton("Choose username", { show = true }, primary = false)
                AccountActionLayout("Sign out", "Delete account",
                    firstAction = { AccountSecondaryAction("Sign out", !state.busy, it, { viewModel.signOut(context) }) },
                    secondAction = { DeleteAccountAction(viewModel, modifier = it, outlined = true) })
            }
            state.error?.let { Caption(it, maxLines = 3) }
            state.message?.let { Caption(it, maxLines = 5) }
        }
    }
    if (show) AccountSheet(viewModel) { show = false }
}
