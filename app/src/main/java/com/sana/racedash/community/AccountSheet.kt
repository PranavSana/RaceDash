package com.sana.racedash.community

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sana.racedash.ui.components.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSheet(viewModel: AccountViewModel, dismissWhenReady: Boolean = true, onDismiss: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var create by remember { mutableStateOf(false) }
    var reset by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { viewModel.clearMessage() }
    LaunchedEffect(state.canParticipate) { if (dismissWhenReady && state.canParticipate) onDismiss() }
    ModalBottomSheet(
        onDismissRequest = { if (!state.busy) onDismiss() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RD.Shape, containerColor = MaterialTheme.colorScheme.surface, modifier = Modifier.widthIn(max = 560.dp)
    ) {
        Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            RDLabel("RaceDash account")
            RDDisplay(if (state.uid != null) "Choose your username" else if (reset) "Reset password" else if (create) "Create account" else "Sign in", size = 28)
            if (state.loading) CommunityLoading()
            else if (state.uid != null) {
                Caption("Your public display name. 1–12 letters, numbers or underscores. You can’t change it later.", maxLines = 4)
                CommunityField(username, { if (it.trim().length <= 12) username = it; viewModel.clearMessage() }, "Username", enabled = !state.busy)
                AccountAction("Use username", state.busy || username.isBlank()) { viewModel.claim(username) }
            } else {
                if (!reset) {
                    AccountAction("Continue with Google", state.busy) {
                        val resourceId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
                        viewModel.google(context, if (resourceId == 0) "" else context.getString(resourceId))
                    }
                    RDLabel("Or email and password")
                }
                CommunityField(email, { email = it }, "Email", enabled = !state.busy, keyboard = KeyboardType.Email)
                if (!reset) CommunityField(password, { password = it }, "Password", enabled = !state.busy, password = true)
                AccountAction(if (reset) "Send reset link" else if (create) "Create account" else "Sign in", state.busy || email.isBlank() || (!reset && password.isEmpty())) {
                    if (reset) viewModel.reset(email) else viewModel.email(email, password, create)
                }
                TextButton(onClick = { create = !reset && !create; reset = false; viewModel.clearMessage() }, enabled = !state.busy) {
                    Text(if (reset || create) "Already have an account? Sign in" else "Create an account")
                }
                if (!reset) TextButton(onClick = { reset = true; viewModel.clearMessage() }, enabled = !state.busy) { Text("Forgot password?") }
            }
            if (state.busy) CommunityLoading()
            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth())
                if (state.uid != null) TextButton(onClick = viewModel::reloadProfile, enabled = !state.busy) { Text("Reload account") }
            }
            state.message?.let { Text(it, color = RD.ink) }
            TextButton(onClick = onDismiss, enabled = !state.busy) { Text("Continue browsing") }
            val onLegal = com.sana.racedash.legal.LocalRDLegal.current
            TextButton(onClick = { onLegal("privacy") }) { Text("Privacy Policy") }
            TextButton(onClick = { onLegal("terms") }) { Text("Terms of Use") }
            Caption("Your email stays private. Your RaceDash username is displayed with Community posts.", maxLines = 3)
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
        keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboard),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = RD.Red, cursorColor = RD.Red,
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
                TextButton(onClick = { viewModel.signOut(context) }, enabled = !state.busy) { Text("Sign out") }
                DeleteAccountAction(viewModel)
            }
            state.error?.let { Caption(it, maxLines = 3) }
            state.message?.let { Caption(it, maxLines = 5) }
        }
    }
    if (show) AccountSheet(viewModel) { show = false }
}
