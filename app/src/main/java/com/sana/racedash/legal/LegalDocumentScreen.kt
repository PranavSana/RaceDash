package com.sana.racedash.legal

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sana.racedash.community.AccountViewModel
import com.sana.racedash.community.AccountDataControls
import com.sana.racedash.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun LegalDocumentScreen(route: String, accountViewModel: AccountViewModel, onBack: () -> Unit) {
    val document = LegalDocuments.documents.firstOrNull { it.route == route }
    val context = LocalContext.current.applicationContext
    val content by produceState<Result<String>?>(null, document) {
        value = withContext(Dispatchers.IO) { runCatching { LegalDocuments.content(context, requireNotNull(document)) } }
    }
    Column(Modifier.fillMaxSize()) {
        RDTopBar(document?.title ?: "Document unavailable", onBack, onSettings = null)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (content == null) com.sana.racedash.community.CommunityLoading()
                else if (content?.isFailure == true) RDState("Document unavailable", "Please reopen this page. Legal documents are included with RaceDash and do not need a connection.")
                else SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        content?.getOrNull().orEmpty().trim().split(Regex("\\n\\s*\\n")).forEach { block ->
                            val isHeading = block.startsWith("#")
                            val level = block.takeWhile { it == '#' }.length
                            val text = block.removePrefix("#".repeat(level)).trim().replace("**", "")
                                .lines().joinToString("\n") { if (it.startsWith("- ")) "• ${it.drop(2)}" else it }
                            Text(text, color = if (isHeading) RD.ink else RD.secondary,
                                fontSize = (if (!isHeading) 14 else if (level == 1) 28 else 18).sp,
                                lineHeight = (if (isHeading && level == 1) 32 else if (isHeading) 24 else 22).sp,
                                fontWeight = if (isHeading) FontWeight.Medium else FontWeight.Normal,
                                modifier = Modifier.then(if (isHeading) Modifier.semantics { heading() } else Modifier))
                        }
                    }
                }
                if (route == "account-data") AccountDataControls(accountViewModel)
            }
        }
    }
}
